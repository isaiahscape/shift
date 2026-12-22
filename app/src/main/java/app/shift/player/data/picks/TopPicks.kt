package app.shift.player.data.picks

import app.shift.player.data.model.Song
import app.shift.player.data.normalizedGenre
import app.shift.player.data.stats.ListeningStats
import app.shift.player.data.stats.RankedEntry
import app.shift.player.data.stats.RankedSong
import java.util.Locale
import kotlin.math.ln
import kotlin.math.pow
import kotlin.random.Random

/**
 * What Home's Top picks row leads to, worked out on the device from its own
 * listening history. A part with nothing in it is empty or null, and has no card.
 */
internal data class TopPicks(
    val mixes: List<PickMix> = emptyList(),
    /** What is being played most lately, most played first. */
    val onRepeat: List<Song> = emptyList(),
    /** The newest songs in the library, newest first. */
    val recent: List<Song> = emptyList(),
    val artist: PickArtist? = null,
) {
    companion object {
        /**
         * The page ids of On repeat and the mixes. Under `local:` like every page
         * made on this device, in a segment of their own so neither is mistaken
         * for a device folder or a downloaded playlist.
         */
        const val PREFIX = "local:pick:"
        const val REPEAT_ID = PREFIX + "repeat"
        private const val MIX_PREFIX = PREFIX + "mix:"

        fun isPick(browseId: String?): Boolean = browseId?.startsWith(PREFIX) == true

        /** Named by its artist, not its place in the row, so it is still found the next day. */
        fun mixId(artist: String): String = MIX_PREFIX + artist

        fun mixArtist(browseId: String): String? =
            browseId.takeIf { it.startsWith(MIX_PREFIX) }?.removePrefix(MIX_PREFIX)?.takeIf { it.isNotEmpty() }
    }
}

/** One of Your mixes: songs around [artist]. */
internal data class PickMix(val artist: String, val songs: List<Song>) {
    val id: String get() = TopPicks.mixId(artist)
}

internal data class PickArtist(val name: String, val browseId: String, val artworkUrl: String?)

/**
 * Turns a row of the listening history back into a song that can be played now,
 * or null when it can't be: its file is gone, or what holds it is out of reach.
 *
 * [elsewhere] answers for what is not a file in the library: a download, or a
 * song on a server.
 */
internal class PickResolver(library: List<Song>, private val elsewhere: (Song) -> Song?) {
    private val byId = HashMap<String, Song>(library.size * 2)
    private val byName = HashMap<String, Song>(library.size)

    init {
        library.forEach { byId.putIfAbsent(it.videoId, it) }
        library.forEach { song ->
            song.localUri?.let { byId.putIfAbsent(it, song) }
            byName.putIfAbsent(nameKey(song), song)
        }
    }

    fun resolve(song: Song): Song? {
        byId[song.videoId]?.let { return it }
        // A file's id is its address, which changes when the file is moved and
        // means nothing on another phone the history came from. The song may
        // still be here under another one.
        if (isFileId(song.videoId)) byName[nameKey(song)]?.let { return it }
        return elsewhere(song)
    }

    private fun nameKey(song: Song) =
        song.title.trim().lowercase(Locale.ROOT) + "\n" + song.artist.trim().lowercase(Locale.ROOT)
}

internal fun isFileId(id: String): Boolean = id.startsWith("content://") || id.startsWith("file://")

/** On repeat: [played] lately, by how often. Empty until there are [MIN_REPEAT] of them. */
internal fun onRepeatPicks(played: List<RankedSong>, resolve: (Song) -> Song?): List<Song> =
    played.asSequence()
        .filter { it.plays >= REPEAT_PLAYS }
        .sortedWith(compareByDescending<RankedSong> { it.plays }.thenByDescending { it.ms })
        .mapNotNull { resolve(it.song) }
        .distinctBy { it.videoId }
        .take(MAX_REPEAT)
        .toList()
        .takeIf { it.size >= MIN_REPEAT }
        .orEmpty()

/** The first of [artists], most played first, that has a page to open. */
internal fun topArtistPick(
    artists: List<RankedEntry>,
    pageOf: (RankedEntry) -> String?,
    coverOf: (RankedEntry) -> String?,
): PickArtist? = artists.asSequence()
    .take(ARTISTS_TRIED)
    .filterNot { isUnknownArtist(it.title) }
    .firstNotNullOfOrNull { entry -> pageOf(entry)?.let { PickArtist(entry.title, it, coverOf(entry)) } }

/**
 * Makes Your mixes.
 *
 * Each is built around an artist played a lot: some of theirs, then songs by
 * artists filed under the same genre, then other songs often played when the
 * files carry no genre. What has been played counts for more, but anything in
 * the library can come up.
 *
 * Everything random is drawn from the [day], the artist and the song, so a mix
 * stays as it is all day, whatever order the library is read in, and is a new
 * one tomorrow.
 *
 * @param lately the last months' listening, which picks the artists.
 * @param ever all of it, for when lately is too little to pick from.
 */
internal class MixMaker(
    lately: List<RankedSong>,
    ever: List<RankedSong>,
    library: List<Song>,
    private val day: Long,
    resolve: (Song) -> Song?,
) {
    /** What has been played, by id, with how much more likely that makes it. */
    private val weights = LinkedHashMap<String, Double>()
    private val played = ArrayList<Song>()
    private val byArtist = LinkedHashMap<String, MutableList<Song>>()
    private val byGenre = LinkedHashMap<String, MutableList<Song>>()

    /** The artists to build around, most played first: their key, and their name. */
    private val seeds = LinkedHashMap<String, String>()

    init {
        fun take(rows: List<RankedSong>, weightOf: (RankedSong) -> Double) {
            rows.forEach { row ->
                val song = resolve(row.song) ?: return@forEach
                if (song.videoId in weights) return@forEach
                weights[song.videoId] = weightOf(row)
                played += song
            }
        }
        take(lately) { 2.0 + ln(1.0 + it.ms / 60_000.0) }
        take(ever) { 2.0 }
        (played + library).distinctBy { it.videoId }.forEach { song ->
            val artist = artistKey(song) ?: return@forEach
            byArtist.getOrPut(artist) { ArrayList() } += song
            genresOf(song).forEach { byGenre.getOrPut(it) { ArrayList() } += song }
        }
        listOf(lately, ever).forEach { rows ->
            val ms = LinkedHashMap<String, Long>()
            val names = HashMap<String, String>()
            rows.forEach { row ->
                val name = ListeningStats.primaryArtist(row.song.artist) ?: return@forEach
                val key = name.lowercase(Locale.ROOT)
                if (key !in byArtist || isUnknownArtist(name)) return@forEach
                names.putIfAbsent(key, name)
                ms[key] = (ms[key] ?: 0L) + row.ms
            }
            ms.entries.sortedByDescending { it.value }.forEach { seeds.putIfAbsent(it.key, names.getValue(it.key)) }
        }
    }

    fun all(): List<PickMix> = seeds.values.asSequence()
        .take(SEEDS_TRIED)
        .mapNotNull(::mix)
        .take(MAX_MIXES)
        .toList()

    /** The mix around [artist], or null where there is too little to make one of. */
    fun mix(artist: String): PickMix? {
        val seed = artist.lowercase(Locale.ROOT)
        val own = byArtist[seed] ?: return null
        val chosen = LinkedHashMap<String, Song>()
        val perArtist = HashMap<String, Int>()
        fun add(from: List<Song>, upTo: Int, each: Int) {
            for (song in drawn(from, seed)) {
                if (chosen.size >= upTo) return
                val key = artistKey(song) ?: continue
                val had = perArtist[key] ?: 0
                if (had >= each || song.videoId in chosen) continue
                chosen[song.videoId] = song
                perArtist[key] = had + 1
            }
        }
        add(own, MIX_OWN, MIX_OWN)
        val genres = own.flatMapTo(LinkedHashSet(), ::genresOf)
        val alike = genres.flatMap { byGenre[it].orEmpty() }.distinctBy { it.videoId }
        add(alike.filterNot { artistKey(it) == seed }, MIX_SONGS, MIX_EACH)
        add(played.filterNot { artistKey(it) == seed }, MIX_SONGS, MIX_EACH)
        if (chosen.size < MIN_MIX || perArtist.size < 2) return null
        val lead = chosen.values.first()
        val rest = chosen.values.drop(1).sortedBy { roll(it, seed, "order") }
        return PickMix(artist, spreadByArtist(lead, rest))
    }

    /** [from] in a weighted random order: what has been played tends to the front. */
    private fun drawn(from: List<Song>, seed: String): List<Song> =
        from.sortedByDescending { roll(it, seed, "pick").pow(1.0 / (weights[it.videoId] ?: 1.0)) }

    private fun roll(song: Song, seed: String, what: String): Double =
        Random("$day|$seed|$what|${song.videoId}".hashCode()).nextDouble()
}

/** [lead], then [rest] in its order, but with no artist twice in a row while there is another to put between. */
internal fun spreadByArtist(lead: Song, rest: List<Song>): List<Song> {
    val left = rest.toMutableList()
    val out = arrayListOf(lead)
    while (left.isNotEmpty()) {
        val last = artistKey(out.last())
        val crowd = left.groupingBy(::artistKey).eachCount().maxByOrNull { it.value }
        // An artist with over half of what is left has to go now, or they end up in a run at the end.
        val next = crowd?.takeIf { it.key != last && it.value * 2 > left.size }
            ?.let { most -> left.indexOfFirst { artistKey(it) == most.key } }
            ?: left.indexOfFirst { artistKey(it) != last }.coerceAtLeast(0)
        out += left.removeAt(next)
    }
    return out
}

/** The lead artist, as the Replay counts them, or null for a song that names nobody. */
internal fun artistKey(song: Song): String? =
    ListeningStats.primaryArtist(song.artist)?.takeUnless(::isUnknownArtist)?.lowercase(Locale.ROOT)

private fun isUnknownArtist(name: String): Boolean =
    name.isBlank() || name.trim().trim('<', '>').lowercase(Locale.ROOT).let { it == "unknown artist" || it == "unknown" }

/** A file's genre tag can name several. */
private fun genresOf(song: Song): List<String> =
    song.normalizedGenre()?.split(';', '/', ',').orEmpty()
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotEmpty() && it != "unknown" }

/** Heard once is not on repeat. */
private const val REPEAT_PLAYS = 2
private const val MIN_REPEAT = 3
private const val MAX_REPEAT = 30

private const val MAX_MIXES = 6
private const val SEEDS_TRIED = 20
private const val MIX_SONGS = 25
private const val MIX_OWN = 10
private const val MIX_EACH = 3
private const val MIN_MIX = 8

private const val ARTISTS_TRIED = 20
