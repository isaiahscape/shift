package app.shift.player.data.cider

import app.shift.player.data.lyrics.CiderLyrics
import app.shift.player.data.lyrics.LyricLine
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/** A Cider the user approved Shift in. [token] only ever goes to [address], so the two are saved as one. */
@Serializable
data class CiderPc(val address: String, val token: String, val canSetVolume: Boolean = false)

sealed interface CiderCommand {
    data class SetPlaying(val playing: Boolean) : CiderCommand
    data object Next : CiderCommand
    data object Previous : CiderCommand
    data class Seek(val positionMs: Long) : CiderCommand
    data class SetVolume(val level: Float) : CiderCommand
    data class SetShuffle(val on: Boolean) : CiderCommand
    data class SetRepeat(val mode: CiderRepeat) : CiderCommand

    /** These three take places in the whole queue: see [CiderQueue]. */
    data class Jump(val place: Int) : CiderCommand
    data class Move(val from: Int, val to: Int) : CiderCommand
    data class Remove(val place: Int) : CiderCommand
}

/**
 * The address of a computer running Cider, from what was typed, or null when
 * it is not one. Plain `http` only on the home network, as the token travels
 * with every request; anywhere else it has to be `https`.
 */
fun ciderPcUrl(raw: String): HttpUrl? {
    val text = raw.trim()
    if (text.isEmpty()) return null
    val url = (if ("://" in text) text else "http://$text").toHttpUrlOrNull() ?: return null
    if (url.username.isNotEmpty() || url.password.isNotEmpty()) return null
    if (url.encodedPath != "/" || url.query != null || url.fragment != null) return null
    if (url.isHttps) return url
    if (!isHomeHost(url.host)) return null
    return if (url.port == 80) url.newBuilder().port(CIDER_PORT).build() else url
}

private fun isHomeHost(host: String): Boolean {
    if (':' in host) return host == "::1" || host == "0:0:0:0:0:0:0:1" || Regex("f[cd]..:.*|fe[89ab].:.*").matches(host)
    val parts = host.split('.').map { it.toIntOrNull() }
    if (parts.size != 4 || parts.any { it == null }) return '.' !in host || host.endsWith(".local")
    val (a, b) = parts.map { it!! }
    return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) ||
        (a == 169 && b == 254) || (a == 100 && b in 64..127)
}

/** Reads what the computer is playing. [atMs] is when that was true, on the phone's monotonic clock. */
internal fun parseCiderPc(json: String, atMs: Long, canSetVolume: Boolean): CiderPlayback? {
    val data = requireNotNull(ciderJson.decodeFromString<PcAnswer>(json).data) { "not a Cider answer" }
    val song = data.nowPlaying ?: return null
    val title = song.name?.takeIf { it.isNotBlank() } ?: return null
    return CiderPlayback(
        status = if (data.state == "playing") CiderStatus.Playing else CiderStatus.Paused,
        title = title,
        artist = song.artistName.orEmpty(),
        album = song.albumName.orEmpty(),
        artworkUrl = song.artwork?.url?.replace("{w}", "600")?.replace("{h}", "600")
            ?.takeIf { it.startsWith("https://") },
        durationMs = (song.durationInMillis ?: 0.0).toLong().coerceAtLeast(0),
        positionMs = ((data.time?.currentTime ?: 0.0) * 1_000).toLong().coerceAtLeast(0),
        anchorMs = atMs,
        rate = data.rate?.takeIf { it.isFinite() && it > 0 } ?: 1.0,
        shuffle = data.shuffleMode == true,
        repeat = when (data.repeatMode) {
            "one" -> CiderRepeat.One
            "all" -> CiderRepeat.All
            else -> CiderRepeat.Off
        },
        volume = data.volume?.toFloat()?.takeIf { canSetVolume && it in 0f..1f },
        canControl = true,
    )
}

/** Cider's own API on the computer: what is playing, and the controls. The token is never logged. */
internal class CiderPcClient(
    private val pc: CiderPc,
    baseClient: OkHttpClient,
    private val elapsedMs: () -> Long,
) {
    private val address = requireNotNull(ciderPcUrl(pc.address)) { "saved address is not one" }
    private val http = baseClient.forCider(address, TIMEOUT_SEC)

    /** For what Cider has to ask Apple Music about first, which it takes up to 30 seconds for. */
    private val patientHttp by lazy { baseClient.forCider(address, PATIENT_SEC) }

    suspend fun read(): CiderReading {
        val request = request("api/v2/playback")
        val sentAt = elapsedMs()
        return try {
            http.fetch(request) { response ->
                val answeredAt = elapsedMs()
                when {
                    response.code == 401 || response.code == 403 -> CiderReading.Failed(CiderProblem.NotPaired)
                    !response.isSuccessful -> CiderReading.Failed(CiderProblem.Unreachable)
                    else -> CiderReading.Read(
                        parseCiderPc(response.cappedText().orEmpty(), (sentAt + answeredAt) / 2, pc.canSetVolume),
                        nextMs = PC_POLL_MS,
                    )
                }
            }
        } catch (_: IOException) {
            CiderReading.Failed(CiderProblem.Unreachable)
        } catch (_: IllegalArgumentException) {
            // Something else answers at this address.
            CiderReading.Failed(CiderProblem.Unreachable)
        }
    }

    /**
     * Sent once and never repeated: a lost answer must not skip two songs.
     * Whether it worked shows in the next [read].
     */
    suspend fun send(command: CiderCommand) {
        val request = when (command) {
            is CiderCommand.SetPlaying -> request("api/v2/playback/${if (command.playing) "play" else "pause"}", "POST")
            CiderCommand.Next -> request("api/v2/playback/next", "POST")
            CiderCommand.Previous -> request("api/v2/playback/previous", "POST")
            is CiderCommand.Seek -> request("api/v2/playback/seek", "POST") { put("position", command.positionMs / 1_000.0) }
            is CiderCommand.SetVolume -> request("api/v2/audio/volume", "PATCH") { put("volume", command.level.coerceIn(0f, 1f)) }
            is CiderCommand.SetShuffle -> request("api/v2/playback/shuffle", "PUT") { put("enabled", command.on) }
            is CiderCommand.SetRepeat -> request("api/v2/playback/repeat", "PUT") {
                put(
                    "mode",
                    when (command.mode) {
                        CiderRepeat.Off -> "none"
                        CiderRepeat.One -> "one"
                        CiderRepeat.All -> "all"
                    },
                )
            }
            is CiderCommand.Jump -> request("api/v2/queue/jump", "POST") { put("index", command.place) }
            is CiderCommand.Move -> request("api/v2/queue/move", "POST") {
                put("from", command.from)
                put("to", command.to)
            }
            is CiderCommand.Remove -> request("api/v2/queue/items/${command.place}", "DELETE")
        }
        try {
            http.fetch(request) { }
        } catch (_: IOException) {
            // The next read tells.
        }
    }

    suspend fun playlists(skip: Int): CiderAnswer<CiderPage<CiderPlaylist>> =
        ask({ addPathSegments("api/v2/library/playlists").page(skip, CIDER_PAGE) }, ::parseCiderPlaylists)

    suspend fun songs(playlistId: String, skip: Int): CiderAnswer<CiderPage<CiderTrack>> = ask(
        { addPathSegments("api/v2/library/playlists").addPathSegment(playlistId).addPathSegment("songs").page(skip, CIDER_PAGE) },
        ::parseCiderSongs,
    )

    suspend fun queue(first: Int, limit: Int): CiderAnswer<CiderQueue> =
        ask({ addPathSegments("api/v2/queue").page(first, limit) }, { parseCiderQueue(it, first) })

    /** Empty where Cider has none. Asked for with the document it reads itself, which says the most. */
    suspend fun lyrics(): CiderAnswer<List<LyricLine>> = ask(
        { addPathSegments("api/v2/lyrics/current").addQueryParameter("words", "true").addQueryParameter("ttml", "true") },
        CiderLyrics::parse,
        missing = emptyList(),
    )

    /**
     * Whether the token reaches all that Shift uses. Each part is asked for its
     * smallest answer; one that fails for another reason is not held against it.
     */
    suspend fun hasFullAccess(): Boolean {
        val parts = listOf<suspend () -> CiderAnswer<*>>(
            { queue(0, 1) },
            { songStatus() },
            { ask({ addPathSegments("api/v2/lyrics/languages") }, { }) },
        )
        return parts.none { (it() as? CiderAnswer.Failed)?.problem == CiderProblem.NotAllowed }
    }

    suspend fun songStatus(): CiderAnswer<CiderSongStatus> =
        ask({ addPathSegments("api/v2/library/now-playing/status") }, ::parseCiderSongStatus)

    /** Changes the listener's Apple Music library, for the song playing. Whether Cider did. */
    suspend fun change(change: CiderSongChange): Boolean {
        val request = when (change) {
            CiderSongChange.Love -> request("api/v2/library/now-playing/love", "POST")
            CiderSongChange.Dislike -> request("api/v2/library/now-playing/dislike", "POST")
            CiderSongChange.ClearRating -> request("api/v2/library/now-playing/rating", "DELETE")
            CiderSongChange.AddToLibrary -> request("api/v2/library/now-playing/add", "POST")
            CiderSongChange.RemoveFromLibrary -> request("api/v2/library/now-playing", "DELETE")
        }
        return try {
            patientHttp.fetch(request) { it.isSuccessful }
        } catch (_: IOException) {
            false
        }
    }

    /** Whether Cider took it on. It starts a few seconds later. */
    suspend fun play(playlistId: String, shuffle: Boolean): Boolean {
        val request = request("api/v2/playback/play-collection", "POST") {
            put("type", "playlists")
            put("id", playlistId)
            put("shuffle", shuffle)
        }
        return try {
            patientHttp.fetch(request) { it.isSuccessful }
        } catch (_: IOException) {
            false
        }
    }

    private fun HttpUrl.Builder.page(skip: Int, limit: Int) =
        addQueryParameter("offset", skip.toString()).addQueryParameter("limit", limit.toString())

    /** [missing] is what a 404 means, where it is an answer rather than a fault. */
    private suspend fun <T> ask(
        url: HttpUrl.Builder.() -> Unit,
        parse: (String) -> T,
        missing: T? = null,
    ): CiderAnswer<T> {
        val request = Request.Builder()
            .url(address.reachable().newBuilder().apply(url).build())
            .header("apptoken", pc.token)
            .build()
        return try {
            patientHttp.fetch(request) { response ->
                val text = response.cappedText(MAX_LIST_BYTES).orEmpty()
                when {
                    response.isSuccessful -> CiderAnswer.Ok(parse(text))
                    response.code == 404 && missing != null -> CiderAnswer.Ok(missing)
                    response.code != 401 && response.code != 403 -> CiderAnswer.Failed(CiderProblem.Unreachable)
                    "INSUFFICIENT_SCOPE" in text -> CiderAnswer.Failed(CiderProblem.NotAllowed)
                    else -> CiderAnswer.Failed(CiderProblem.NotPaired)
                }
            }
        } catch (_: IOException) {
            CiderAnswer.Failed(CiderProblem.Unreachable)
        } catch (_: IllegalArgumentException) {
            CiderAnswer.Failed(CiderProblem.Unreachable)
        }
    }

    private fun request(path: String, method: String = "GET", body: JsonObjectBuilder.() -> Unit = {}): Request =
        Request.Builder()
            .url(address.reachable().newBuilder().addPathSegments(path).build())
            .header("apptoken", pc.token)
            .method(method, if (method == "GET" || method == "DELETE") null else buildJsonObject(body).asBody())
            .build()

    private companion object {
        const val TIMEOUT_SEC = 4L
        const val PATIENT_SEC = 35L
    }
}

sealed interface CiderPairing {
    data class Paired(val pc: CiderPc) : CiderPairing
    data class Failed(val reason: Reason) : CiderPairing

    enum class Reason { Unreachable, NotApproved, Busy, WrongCode }
}

/**
 * Asks the Cider at [url] to let Shift in. Cider opens a window on the computer
 * and answers once the user has decided there, or after two minutes. What
 * controls the player is asked for: not the account, which is the user's Apple
 * Music sign-in, nor plugins or settings.
 */
internal suspend fun pairWithCider(
    url: HttpUrl,
    baseClient: OkHttpClient,
): CiderPairing {
    val request = Request.Builder()
        .url(url.reachable().newBuilder().addPathSegments("api/v2/auth/request").build())
        .post(
            buildJsonObject {
                put("app_name", "Shift")
                putJsonArray("scopes") {
                    add("playback")
                    add("audio")
                    add("queue")
                    add("library")
                    add("lyrics")
                }
            }.asBody(),
        )
        .build()
    return try {
        baseClient.forCider(url, PAIRING_SEC).fetch(request) { response ->
            when (response.code) {
                200 -> {
                    val data = ciderJson.decodeFromString<PairAnswer>(response.cappedText().orEmpty()).data
                    val token = data?.token?.takeIf { it.isNotBlank() }
                    when {
                        data == null || token == null -> CiderPairing.Failed(CiderPairing.Reason.Unreachable)
                        // Each can be unticked in Cider's window. Without this one nothing works.
                        "playback" !in data.scopes -> CiderPairing.Failed(CiderPairing.Reason.NotApproved)
                        else -> CiderPairing.Paired(CiderPc(url.toString(), token, "audio" in data.scopes))
                    }
                }
                403, 408 -> CiderPairing.Failed(CiderPairing.Reason.NotApproved)
                409, 429 -> CiderPairing.Failed(CiderPairing.Reason.Busy)
                else -> CiderPairing.Failed(CiderPairing.Reason.Unreachable)
            }
        }
    } catch (_: IOException) {
        CiderPairing.Failed(CiderPairing.Reason.Unreachable)
    } catch (_: IllegalArgumentException) {
        CiderPairing.Failed(CiderPairing.Reason.Unreachable)
    }
}

/**
 * Pairs from the code Cider draws for its own remote app (Connections, Legacy
 * pairing), which holds the address and a token already allowed. It is tried
 * before it is kept: a code can be old, or from a network this phone is not on.
 *
 * What its token may do is up to Cider, and scanning again gives the same one.
 * Where it falls short, Cider is asked for the rest, which it puts to the user;
 * [onAsking] says that it does. Without their yes the code's own token is kept.
 */
internal suspend fun pairFromCode(
    text: String,
    baseClient: OkHttpClient,
    onAsking: () -> Unit = {},
    elapsedMs: () -> Long,
): CiderPairing {
    val pc = parseCiderCode(text) ?: return CiderPairing.Failed(CiderPairing.Reason.WrongCode)
    val client = CiderPcClient(pc, baseClient, elapsedMs)
    return when (val reading = client.read()) {
        is CiderReading.Read -> {
            val address = ciderPcUrl(pc.address)
            if (address == null || client.hasFullAccess()) {
                CiderPairing.Paired(pc)
            } else {
                onAsking()
                pairWithCider(address, baseClient) as? CiderPairing.Paired ?: CiderPairing.Paired(pc)
            }
        }
        is CiderReading.Failed -> CiderPairing.Failed(
            if (reading.problem == CiderProblem.NotPaired) CiderPairing.Reason.NotApproved else CiderPairing.Reason.Unreachable,
        )
    }
}

internal fun parseCiderCode(text: String): CiderPc? {
    val code = try {
        ciderJson.decodeFromString<PairingCode>(text)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val token = code.token?.takeIf { it.isNotBlank() } ?: return null
    val address = code.address?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    // Over a tunnel Cider is reached from anywhere, and only by https.
    val tunnel = code.method == "tunnel"
    val url = ciderPcUrl(if (tunnel && "://" !in address) "https://$address" else address)
        ?.takeIf { it.isHttps || !tunnel }
        ?: return null
    // Such a token is not limited to parts of Cider.
    return CiderPc(url.toString(), token, canSetVolume = true)
}

/**
 * The address to ask for in place of a home one. Android lets a release build
 * use plain http for names alone, never for a range of numbers, so one name is
 * allowed ([HOME_NAME], in `network_security_config.xml`) and [HomeDns] says
 * where it is. That leaves plain http blocked for everything else.
 */
private fun HttpUrl.reachable(): HttpUrl = if (isHttps) this else newBuilder().host(HOME_NAME).build()

private const val HOME_NAME = "cider.local"

/** Finds [host], and only at home: a name must not lead the token out to the internet in clear text. */
internal data class HomeDns(private val host: String, private val system: Dns = Dns.SYSTEM) : Dns {
    override fun lookup(hostname: String): List<InetAddress> =
        system.lookup(host).filter { isHomeHost(it.hostAddress.orEmpty().substringBefore('%')) }
            .ifEmpty { throw UnknownHostException("not on the home network") }
}

/** Cider answers only to the number of the computer it runs on, not to a name for it. */
private val sayTheNumber = Interceptor { chain ->
    val request = chain.request()
    val number = chain.connection()?.route()?.socketAddress?.address?.hostAddress?.substringBefore('%')
    if (request.isHttps || number == null) {
        chain.proceed(request)
    } else {
        val host = if (':' in number) "[$number]" else number
        chain.proceed(request.newBuilder().header("Host", "$host:${request.url.port}").build())
    }
}

/** No redirects, which could take the token elsewhere, and no silent second try of a command. */
private fun OkHttpClient.forCider(address: HttpUrl, timeoutSec: Long): OkHttpClient = newBuilder()
    .apply {
        if (!address.isHttps) {
            dns(HomeDns(address.host))
            addNetworkInterceptor(sayTheNumber)
            // A proxy would be asked for a name that only Shift knows.
            proxy(Proxy.NO_PROXY)
        }
    }
    .cache(null)
    .followRedirects(false)
    .followSslRedirects(false)
    .retryOnConnectionFailure(false)
    .connectTimeout(3, TimeUnit.SECONDS)
    .readTimeout(timeoutSec, TimeUnit.SECONDS)
    .callTimeout(timeoutSec, TimeUnit.SECONDS)
    .build()

private fun JsonObject.asBody() = toString().toRequestBody("application/json".toMediaType())

private const val CIDER_PORT = 10767

/** Cider itself gives up after two minutes. */
private const val PAIRING_SEC = 125L

@Serializable
private data class PcAnswer(val data: PcPlayback? = null)

@Serializable
private data class PcPlayback(
    val state: String? = null,
    val nowPlaying: PcSong? = null,
    val time: PcTime? = null,
    val volume: Double? = null,
    val repeatMode: String? = null,
    val shuffleMode: Boolean? = null,
    val rate: Double? = null,
)

@Serializable
private data class PcSong(
    val name: String? = null,
    val artistName: String? = null,
    val albumName: String? = null,
    val artwork: PcArtwork? = null,
    val durationInMillis: Double? = null,
)

@Serializable
private data class PcArtwork(val url: String? = null)

@Serializable
private data class PcTime(val currentTime: Double? = null)

@Serializable
private data class PairingCode(val address: String? = null, val token: String? = null, val method: String? = null)

@Serializable
private data class PairAnswer(val data: PairData? = null)

@Serializable
private data class PairData(val token: String? = null, val scopes: List<String> = emptyList())
