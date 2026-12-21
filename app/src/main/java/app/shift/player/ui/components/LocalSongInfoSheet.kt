package app.shift.player.ui.components

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import app.shift.player.data.FastAudioTagReader
import app.shift.player.data.LocalAudioMetadata
import app.shift.player.data.model.Song
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class LocalSongDetails(
    val format: String?,
    val sampleRateHz: Int?,
    val bitsPerSample: Int?,
    val channels: Int?,
    val bitrateKbps: Int?,
    val durationText: String?,
    val isHiRes: Boolean,
    val title: String,
    val artist: String,
    val album: String?,
    val albumArtist: String?,
    val trackNumber: Int?,
    val discNumber: Int?,
    val genre: String?,
    val year: String?,
    val hasEmbeddedArt: Boolean?,
    val fileName: String?,
    val folderPath: String?,
    val fullPath: String?,
    val fileSizeBytes: Long?,
    val dateAddedSec: Long?,
    val dateModifiedSec: Long?,
)

internal fun initialDetails(song: Song): LocalSongDetails {
    val file = song.localPath?.let(::File)
    val ext = song.localFormat ?: file?.extension?.takeIf { it.isNotBlank() }?.uppercase(Locale.ROOT)
    return LocalSongDetails(
        format = ext,
        sampleRateHz = song.localSampleRateHz,
        bitsPerSample = song.localBitsPerSample,
        channels = song.localChannels,
        bitrateKbps = null,
        durationText = song.durationText,
        isHiRes = song.sourceHiRes,
        title = song.title,
        artist = song.artist,
        album = song.albumName,
        albumArtist = song.localAlbumArtist,
        trackNumber = song.trackNumber,
        discNumber = song.localDiscNumber,
        genre = FastAudioTagReader.cleanId3Genre(song.localGenre, allowBareNumeric = false),
        year = song.localYear?.takeIf { it in 1000..2999 }?.toString(),
        hasEmbeddedArt = null,
        fileName = file?.name,
        folderPath = file?.parentFile?.name,
        fullPath = song.localPath ?: song.localUri,
        fileSizeBytes = song.localFileSizeBytes,
        dateAddedSec = song.localDateAddedSeconds,
        dateModifiedSec = song.localDateModifiedSeconds,
    )
}

internal fun loadLocalSongDetails(context: Context, song: Song): LocalSongDetails {
    val base = initialDetails(song)
    val file = song.localPath?.let(::File)?.takeIf { it.exists() && it.canRead() }
    val ext = file?.extension?.lowercase(Locale.ROOT)
        ?: song.localFormat?.lowercase(Locale.ROOT)
    val fast = file?.let { FastAudioTagReader.readFile(it) }

    var hasArt: Boolean? = null
    var sr = base.sampleRateHz ?: fast?.sampleRateHz
    var bps = base.bitsPerSample ?: fast?.bitsPerSample
    val ch = base.channels ?: fast?.channels
    var sizeBytes = base.fileSizeBytes ?: file?.length()?.takeIf { it > 0L }

    if (file != null && ext in setOf("flac", "mp3")) {
        hasArt = FastAudioTagReader.readEmbeddedPictureFile(file, maxBytes = 1024 * 1024) != null
    }

    val ret = LocalAudioMetadata.extractFromRetriever(
        context = context,
        file = file,
        uriString = song.localUri,
        includeBitrate = true,
        includeArtworkCheck = hasArt == null,
    )
    val bitrateKbps = ret.bitrateKbps
    val genre = LocalAudioMetadata.resolveGenre(song, fast, ret)
    val year = LocalAudioMetadata.resolveYear(song, fast, ret)?.toString()
    if (sr == null) sr = ret.sampleRateHz
    if (bps == null) bps = ret.bitsPerSample
    if (hasArt == null) hasArt = ret.hasEmbeddedArt

    if (sizeBytes == null && !song.localUri.isNullOrBlank()) {
        sizeBytes = runCatching {
            context.contentResolver.openAssetFileDescriptor(Uri.parse(song.localUri), "r")?.use { it.length }
        }.getOrNull()?.takeIf { it > 0L }
    }

    val hiRes = base.isHiRes || FastAudioTagReader.isHiResAudio(ext, sr, bps)
    return base.copy(
        format = base.format ?: ext?.uppercase(Locale.ROOT),
        sampleRateHz = sr,
        bitsPerSample = bps,
        channels = ch,
        bitrateKbps = bitrateKbps,
        isHiRes = hiRes,
        genre = genre,
        year = year,
        hasEmbeddedArt = hasArt,
        fileSizeBytes = sizeBytes,
    )
}

private val shareIoScope = kotlinx.coroutines.CoroutineScope(
    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
)

internal fun shareLocalSongs(context: Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    val needsDiskStaging = songs.any { song ->
        val raw = song.localUri
        raw.isNullOrBlank() || !raw.startsWith("content://")
    }
    if (!needsDiskStaging) {
        val entries = buildShareEntries(context, songs, stagingSubDir = null)
        launchShareChooser(context, entries)
        return
    }
    val appContext = context.applicationContext
    val activityRef = java.lang.ref.WeakReference(context as? android.app.Activity)
    shareIoScope.launch {
        val batchDir = File(File(appContext.cacheDir, "shared"), "s_${System.currentTimeMillis()}_${java.util.UUID.randomUUID().toString().take(6)}")
        val entries = buildShareEntries(appContext, songs, stagingSubDir = batchDir)
        if (entries.isEmpty()) {
            runCatching { batchDir.deleteRecursively() }
            return@launch
        }
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
            val targetContext: Context = activityRef.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: appContext
            launchShareChooser(targetContext, entries)
        }
    }
}

private fun buildShareEntries(
    context: Context,
    songs: List<Song>,
    stagingSubDir: File?,
): List<Pair<Uri, String>> {
    val usedNames = HashSet<String>(songs.size)
    val entries = ArrayList<Pair<Uri, String>>(songs.size)
    if (stagingSubDir != null) {
        val shareRoot = File(context.cacheDir, "shared")
        val cutoff = System.currentTimeMillis() - 2L * 60 * 60 * 1000L
        shareRoot.listFiles()?.forEach { old ->
            if (old.lastModified() < cutoff) runCatching { old.deleteRecursively() }
        }
    }
    for (song in songs) {
        val resolved = resolveShareUri(context, song, usedNames, stagingSubDir) ?: continue
        val displayName = shareDisplayName(song)
        entries.add(resolved to displayName)
    }
    return entries
}

private fun launchShareChooser(context: Context, entries: List<Pair<Uri, String>>) {
    if (entries.isEmpty()) return
    val uris = ArrayList<Uri>(entries.size)
    entries.mapTo(uris) { it.first }
    val shareTitle = if (entries.size == 1) {
        entries.first().second
    } else {
        "${entries.first().second} (+${entries.size - 1})"
    }
    val clip = android.content.ClipData.newUri(context.contentResolver, shareTitle, uris.first()).apply {
        for (i in 1 until uris.size) {
            addItem(android.content.ClipData.Item(uris[i]))
        }
    }
    val intent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
            type = shareMimeType(entries.first().second)
            putExtra(Intent.EXTRA_STREAM, uris.first())
            putExtra(Intent.EXTRA_TITLE, shareTitle)
            putExtra(Intent.EXTRA_SUBJECT, shareTitle)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "audio/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_TITLE, shareTitle)
            putExtra(Intent.EXTRA_SUBJECT, shareTitle)
            clipData = clip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
    val chooser = Intent.createChooser(intent, shareTitle).apply {
        if (context !is android.app.Activity) {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    runCatching {
        context.startActivity(chooser)
    }
}

private const val MAX_STAGED_SHARE_BYTES = 250L * 1024L * 1024L

internal fun shareDisplayName(song: Song): String {
    val fromPath = song.localPath?.substringAfterLast('/')?.trim()?.takeIf { it.isNotEmpty() }
    if (fromPath != null) return fromPath
    val ext = song.localFormat?.lowercase(Locale.ROOT)?.takeIf { it.matches(Regex("[a-z0-9]{2,5}")) }
    val base = song.title.trim().ifEmpty { "audio" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    return if (ext != null) "$base.$ext" else base
}

internal fun uniqueStagedShareName(rawName: String, usedNames: MutableSet<String>): String {
    val clean = rawName.ifBlank { "audio" }.replace(Regex("[\\\\/:*?\"<>|]"), "_")
    if (usedNames.add(clean.lowercase(Locale.ROOT))) return clean
    val dot = clean.lastIndexOf('.')
    val stem = if (dot > 0) clean.substring(0, dot) else clean
    val ext = if (dot > 0) clean.substring(dot) else ""
    var n = 2
    while (true) {
        val candidate = "$stem ($n)$ext"
        if (usedNames.add(candidate.lowercase(Locale.ROOT))) return candidate
        n++
    }
}

private fun shareMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "flac" -> "audio/flac"
    "mp3" -> "audio/mpeg"
    "m4a", "mp4", "alac", "aac" -> "audio/mp4"
    "ogg", "oga" -> "audio/ogg"
    "opus" -> "audio/opus"
    "wav" -> "audio/wav"
    "aiff", "aif" -> "audio/aiff"
    else -> "audio/*"
}

private fun resolveShareUri(
    context: Context,
    song: Song,
    usedNames: MutableSet<String>,
    stagingSubDir: File?,
): Uri? {
    val raw = song.localUri
    if (!raw.isNullOrBlank() && raw.startsWith("content://")) {
        return runCatching { Uri.parse(raw) }.getOrNull()
    }
    val file = song.localPath?.let(::File)?.takeIf { it.exists() && it.isFile && it.canRead() } ?: return null
    val directProvider = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
    if (directProvider != null) return directProvider
    // Raw SD/USB path outside FileProvider roots: stage a temporary copy inside cache/shared/<batch>/
    // with the real filename so Android 7+ never throws FileUriExposedException and parallel shares don't collide.
    if (file.length() > MAX_STAGED_SHARE_BYTES) return null
    val dir = (stagingSubDir ?: File(context.cacheDir, "shared")).apply { mkdirs() }
    val safeName = uniqueStagedShareName(file.name.ifBlank { shareDisplayName(song) }, usedNames)
    val staged = File(dir, safeName)
    return runCatching {
        file.inputStream().use { input ->
            staged.outputStream().use { output -> input.copyTo(output) }
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", staged)
    }.onFailure {
        runCatching { staged.delete() }
    }.getOrNull()
}

internal fun formatSampleRate(hz: Int): String {
    val khz = hz / 1_000.0
    return if (hz % 1_000 == 0) "${hz / 1_000} kHz" else String.format(Locale.US, "%.1f kHz", khz)
}

internal fun formatChannels(ch: Int): String = when (ch) {
    1 -> "Mono (1 ch)"
    2 -> "Stereo (2 ch)"
    6 -> "5.1 (6 ch)"
    8 -> "7.1 (8 ch)"
    else -> "$ch ch"
}

internal fun formatFileSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

internal fun formatTimestamp(seconds: Long): String = runCatching {
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(seconds * 1_000L))
}.getOrDefault("")
