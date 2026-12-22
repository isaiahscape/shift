package app.shift.player.data.metadata.applemusic

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.text.Normalizer
import java.util.Locale

/**
 * Pure parsing and matching for Apple Music metadata: no I/O, never throws.
 *
 * Two inputs: iTunes Search/Lookup JSON (names, ids, dates, label, covers,
 * songs) and the public Apple Music web pages, whose `serialized-server-data`
 * script carries the biography, artist photo, similar artists, album notes and
 * motion art in a structure that does not depend on the page's language.
 * JSON-LD and Open Graph tags are the fallback for the artist biography and
 * photo. Matching rules follow Flick's (MIT, see NOTICE).
 */
object AppleMusicParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Credits that name nobody in particular; never looked up. */
    val GENERIC_ARTIST_NAMES: Set<String> = setOf(
        "unknown",
        "unknown artist",
        "various",
        "various artists",
        "va",
        "v.a.",
        "v.a",
        "<unknown>",
    )

    fun isGenericName(name: String): Boolean {
        val norm = name.trim().lowercase(Locale.ROOT)
        return norm.isEmpty() || norm in GENERIC_ARTIST_NAMES
    }

    /** The only host motion-art videos are accepted from. */
    const val MOTION_HOST = "mvod.itunes.apple.com"

    private val WHITESPACE = Regex("\\s+")
    private val STOREFRONT = Regex("^[a-z]{2}$")
    private val SIZE_SEGMENT = Regex("(\\d+)x(\\d+)([a-z]*)\\.(jpg|jpeg|png|webp)$", RegexOption.IGNORE_CASE)
    private val COPYRIGHT_MARK = Regex("(?:℗|©|\\([PpCc]\\))\\s*(?:\\d{4}(?:\\s*[-–,]\\s*\\d{4})?)?\\s*")
    private val LICENSED_TO = Regex("(?:under (?:exclusive )?licen[cs]e to|distributed by|marketed by)\\s+", RegexOption.IGNORE_CASE)
    private val HTML_BREAK = Regex("(?i)<br\\s*/?>|</p>")
    private val HTML_TAG = Regex("<[^>]+>")
    private val SENTENCE_END = Regex("[.!?\\n]")
    private val DATE = Regex("^\\d{4}-\\d{2}-\\d{2}")

    // ── Names ────────────────────────────────────────────────────────────────

    /** Case, width, curly quotes and spacing don't identify a name. */
    fun normalize(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFKC)
            .lowercase(Locale.ROOT)
            .replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"')
            .replace(WHITESPACE, " ")
            .trim()

    /** "Album (Deluxe Edition)" → "Album": cut at the first edition marker. */
    fun baseName(value: String): String {
        var end = value.length
        for (marker in listOf(" (", " [", " - ", ": ")) {
            val index = value.indexOf(marker)
            if (index in 1 until end) end = index
        }
        return value.substring(0, end).trim()
    }

    /** A two-letter lowercase storefront, else `us`. */
    fun storefront(country: String?): String {
        val value = country?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return if (STOREFRONT.matches(value)) value else "us"
    }

    // ── iTunes Search / Lookup ───────────────────────────────────────────────

    private fun results(body: String): List<JsonObject> {
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() as? JsonObject ?: return emptyList()
        return (root["results"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
    }

    fun parseArtists(body: String): List<AmArtist> = results(body).mapNotNull { result ->
        if (result.str("wrapperType") != "artist") return@mapNotNull null
        val id = result.id("artistId") ?: return@mapNotNull null
        val name = result.str("artistName") ?: return@mapNotNull null
        AmArtist(id = id, name = name, genre = result.str("primaryGenreName"))
    }

    /**
     * The artist [query] names: the same normalized name, else the same base
     * name ("Band" for "Band (UK)"). Never just iTunes' first result: an artist
     * Apple doesn't know would get somebody else's biography and photo.
     */
    fun bestArtist(query: String, candidates: List<AmArtist>): AmArtist? {
        val wanted = normalize(query)
        candidates.firstOrNull { normalize(it.name) == wanted }?.let { return it }
        val wantedBase = normalize(baseName(query))
        if (wantedBase.isEmpty()) return null
        return candidates.firstOrNull { normalize(baseName(it.name)) == wantedBase }
    }

    fun parseAlbums(body: String): List<AmAlbum> = results(body).mapNotNull { result ->
        if (result.str("wrapperType") != "collection") return@mapNotNull null
        val id = result.id("collectionId") ?: return@mapNotNull null
        val name = result.str("collectionName") ?: return@mapNotNull null
        AmAlbum(
            id = id,
            name = name,
            artistName = result.str("artistName").orEmpty(),
            artworkUrl = artworkUrl(result.str("artworkUrl100"), 1500),
            releaseDate = result.str("releaseDate")?.let { DATE.find(it)?.value ?: it },
            genre = result.str("primaryGenreName"),
            trackCount = (result["trackCount"] as? JsonPrimitive)?.intOrNull,
            label = labelFromCopyright(result.str("copyright")),
        )
    }

    /**
     * The release in [candidates] that [requested] names: exact name, then
     * base name ("Album" for "Album (Deluxe)"), then containment when both
     * base names have at least four characters. An exact edition always wins
     * over a looser match, so "Fearless (Taylor's Version)" never resolves to
     * "Fearless" while the former is listed.
     */
    fun bestAlbum(requested: String, candidates: List<AmAlbum>): AmAlbum? {
        val wanted = normalize(requested)
        candidates.firstOrNull { normalize(it.name) == wanted }?.let { return it }
        val wantedBase = normalize(baseName(requested))
        if (wantedBase.isEmpty()) return null
        candidates.firstOrNull { normalize(baseName(it.name)) == wantedBase }?.let { return it }
        if (wantedBase.length < 4) return null
        return candidates.firstOrNull {
            val base = normalize(baseName(it.name))
            base.length >= 4 && (base.contains(wantedBase) || wantedBase.contains(base))
        }
    }

    fun parseSongs(body: String): List<AmSong> = results(body).mapNotNull { result ->
        if (result.str("wrapperType") != "track") return@mapNotNull null
        val title = result.str("trackName") ?: return@mapNotNull null
        AmSong(
            title = title,
            artist = result.str("artistName"),
            album = result.str("collectionName"),
            durationMs = (result["trackTimeMillis"] as? JsonPrimitive)?.longOrNull,
            trackNumber = (result["trackNumber"] as? JsonPrimitive)?.intOrNull,
            discNumber = (result["discNumber"] as? JsonPrimitive)?.intOrNull,
            id = result.id("trackId"),
        )
    }

    /**
     * The store whose titles are written the way [titles] are, for files named
     * in the original language while the listener's own store translates: the
     * country decides what a song is called there. Null when they are all in
     * Latin letters, which every store has.
     *
     * Characters alone don't tell Japanese from Chinese; [genre] does then, as
     * Apple files the first under genres of its own.
     */
    fun originalStorefront(titles: List<String>, genre: String? = null): String? {
        val scripts = titles.flatMapTo(HashSet()) { title ->
            title.filter(Char::isLetter).map { Character.UnicodeScript.of(it.code) }
        }
        return when {
            Character.UnicodeScript.HIRAGANA in scripts || Character.UnicodeScript.KATAKANA in scripts -> "jp"
            Character.UnicodeScript.HANGUL in scripts -> "kr"
            Character.UnicodeScript.HAN in scripts -> if (genre?.lowercase(Locale.ROOT) in JAPANESE_GENRES) "jp" else "tw"
            Character.UnicodeScript.THAI in scripts -> "th"
            Character.UnicodeScript.CYRILLIC in scripts -> "ru"
            Character.UnicodeScript.HEBREW in scripts -> "il"
            else -> null
        }
    }

    private val JAPANESE_GENRES = setOf("j-pop", "anime", "kayokyoku", "enka", "vocaloid", "visual kei")

    /**
     * The label from an iTunes copyright line: "℗ 2016 X under exclusive
     * license to XL Recordings Ltd" → "XL Recordings Ltd", "© 1997 Y" → "Y".
     * Null when nothing but a mark and a year is left.
     */
    fun labelFromCopyright(copyright: String?): String? {
        val text = copyright?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val mark = COPYRIGHT_MARK.findAll(text).lastOrNull()
        var rest = if (mark != null) text.substring(mark.range.last + 1) else text
        LICENSED_TO.findAll(rest).lastOrNull()?.let { rest = rest.substring(it.range.last + 1) }
        rest = rest.trim().trim(',', '.', ';', ' ')
        return rest.takeIf { value -> value.any(Char::isLetter) }
    }

    /**
     * Rewrites an Apple image address to [px] square: fills a `{w}x{h}{c}.{f}`
     * template or swaps the last `NNNxNNNbb.jpg` segment. Null when blank.
     */
    fun artworkUrl(url: String?, px: Int): String? {
        val trimmed = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val size = px.coerceIn(60, 3000)
        if (trimmed.contains("{w}")) {
            return trimmed.replace("{w}", "$size").replace("{h}", "$size")
                .replace("{c}", "bb").replace("{f}", "jpg")
        }
        return SIZE_SEGMENT.replace(trimmed) { match -> "${size}x${size}bb.${match.groupValues[4]}" }
    }

    // ── Apple Music web pages ──────────────────────────────────────────────────

    private fun document(html: String): Document? = runCatching { Jsoup.parse(html) }.getOrNull()

    /** The page's `sections`, from its `serialized-server-data` script. */
    private fun sections(doc: Document): List<JsonObject> {
        val raw = doc.getElementById("serialized-server-data")?.data()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<JsonObject>()
        collectSections(root, depth = 0, out = out)
        return out
    }

    private fun collectSections(element: JsonElement, depth: Int, out: MutableList<JsonObject>) {
        if (depth > 6) return
        when (element) {
            is JsonObject -> {
                (element["sections"] as? JsonArray)?.forEach { (it as? JsonObject)?.let(out::add) }
                element["data"]?.let { collectSections(it, depth + 1, out) }
            }
            is JsonArray -> element.forEach { collectSections(it, depth + 1, out) }
            else -> Unit
        }
    }

    private fun JsonObject.items(): List<JsonObject> =
        (this["items"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()

    /** Biography, photo and similar artists from an artist page. */
    fun parseArtistPage(html: String): AmArtistInfo? {
        val doc = document(html) ?: return null
        val sections = sections(doc)
        val header = sections.firstOrNull { it.str("id")?.contains("ArtistDetailHeader") == true }?.items()?.firstOrNull()
        val jsonLd = jsonLd(doc)

        val bio = listOfNotNull(
            header?.str("bio"),
            jsonLd?.str("description"),
            doc.meta("og:description"),
        ).firstNotNullOfOrNull { cleanText(it)?.takeUnless(::isPlaceholderBio) }

        val image = listOfNotNull(
            header?.obj("artwork")?.obj("dictionary")?.str("url"),
            jsonLd?.get("image")?.let(::jsonLdImage),
            doc.meta("og:image"),
        ).firstOrNull { !it.contains("meta/apple-music.png") }?.let { artworkUrl(it, 1500) }

        val similar = sections
            .firstOrNull { it.str("id")?.contains("SimilarArtists") == true }
            ?.items()
            ?.mapNotNull { it.str("title") }
            ?.distinctBy { it.lowercase(Locale.ROOT) }
            ?.take(SIMILAR_LIMIT)
            .orEmpty()

        return AmArtistInfo(bio = bio, imageUrl = image, similar = similar)
    }

    /** Editorial notes and motion art from an album page. */
    fun parseAlbumPage(html: String): AmAlbumPage? {
        val doc = document(html) ?: return null
        val header = sections(doc).firstOrNull { it.str("id")?.startsWith("album-detail-header") == true }?.items()?.firstOrNull()
            ?: return AmAlbumPage()
        val notes = header.obj("modalPresentationDescriptor")?.str("paragraphText")?.let(::cleanText)
        val square = header.obj("videoArtwork")?.obj("dictionary")?.obj("motionDetailSquare")?.str("video")?.let(::motionUrl)
        val tall = header.obj("tallVideoArtwork")?.obj("dictionary")?.obj("motionDetailTall")?.str("video")?.let(::motionUrl)
        val motion = when {
            square != null -> AmMotionArt(squareHls = square, tallHls = tall)
            tall != null -> AmMotionArt(squareHls = tall, tallHls = tall)
            else -> null
        }
        return AmAlbumPage(notes = notes, motion = motion)
    }

    /** Only https addresses on [MOTION_HOST] ending in `.m3u8`; anything else is dropped. */
    fun motionUrl(raw: String?): String? {
        val url = raw?.trim()?.toHttpUrlOrNull() ?: return null
        if (url.scheme != "https" || url.host != MOTION_HOST) return null
        if (!url.encodedPath.endsWith(".m3u8")) return null
        return url.toString()
    }

    private fun jsonLd(doc: Document): JsonObject? {
        for (script in doc.select("script[type=application/ld+json]")) {
            val element = runCatching { json.parseToJsonElement(script.data()) }.getOrNull() ?: continue
            val candidates = when (element) {
                is JsonObject -> listOf(element)
                is JsonArray -> element.mapNotNull { it as? JsonObject }
                else -> emptyList()
            }
            candidates.firstOrNull { "description" in it || "image" in it }?.let { return it }
        }
        return null
    }

    private fun jsonLdImage(value: JsonElement): String? = when (value) {
        is JsonPrimitive -> value.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
        is JsonObject -> value["url"]?.let(::jsonLdImage)
        is JsonArray -> value.firstNotNullOfOrNull(::jsonLdImage)
    }

    private fun Document.meta(property: String): String? =
        (selectFirst("meta[property=$property]") ?: selectFirst("meta[name=$property]"))
            ?.attr("content")?.trim()?.takeIf { it.isNotEmpty() }

    /** Tags out, entities decoded, paragraphs kept, runs of blank lines folded. */
    fun cleanText(raw: String): String? {
        val withBreaks = raw.replace(HTML_BREAK, "\n")
        val stripped = withBreaks.replace(HTML_TAG, " ")
        val decoded = Parser.unescapeEntities(stripped, false)
        val lines = decoded.replace("\r\n", "\n").replace('\r', '\n').split('\n')
            .map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
        val out = ArrayList<String>()
        for (line in lines) {
            if (line.isEmpty() && (out.isEmpty() || out.last().isEmpty())) continue
            out += line
        }
        while (out.isNotEmpty() && out.last().isEmpty()) out.removeAt(out.lastIndex)
        return out.joinToString("\n").takeIf { it.isNotEmpty() }
    }

    /** Apple's stand-in text ("Listen to X on Apple Music…") is not a biography. */
    fun isPlaceholderBio(bio: String): Boolean =
        bio.split(SENTENCE_END).first().lowercase(Locale.ROOT).contains("apple music")

    // ── JSON helpers ─────────────────────────────────────────────────────────

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.id(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }

    private const val SIMILAR_LIMIT = 12
}
