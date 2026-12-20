package app.shift.player.ui.expressive

import androidx.compose.animation.core.animate
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.shift.player.data.model.Song
import app.shift.player.data.settings.AppAccent
import app.shift.player.data.settings.AppSettings
import app.shift.player.ui.components.rememberRemoteArtworkUrl
import app.shift.player.ui.theme.CoverColors
import app.shift.player.ui.theme.coverColors
import app.shift.player.ui.theme.rememberArtworkPlayerAnalysis
import app.shift.player.ui.theme.towards

/**
 * The colours of [song]'s cover for the floating bar, the mini player and the
 * song menu, read from the analysis Now Playing already made of it.
 *
 * All of them fade together when the song changes. While the next cover is
 * still being read the last colours stay, so the bar never flashes its resting
 * look in between. With no song, no cover, "Match album art" off or a black and
 * white accent they are the app's own.
 *
 * A state rather than a value, for the few small pieces drawn in it to read:
 * nothing above them recomposes while it fades.
 *
 * [deep] asks for the cover's dark set whatever the theme: the mini player and
 * the queue over it are the song's own deep colour on a light page too. Where
 * there is no cover to take it from they are the app's own, as ever.
 */
@Composable
internal fun rememberCoverColors(song: Song?, deep: Boolean = false): State<CoverColors> =
    rememberCoverColors(rememberRemoteArtworkUrl(song), deep)

/** The same for an album, artist or playlist, which has a picture and no song. */
@Composable
internal fun rememberCoverColors(artworkUrl: String?, deep: Boolean = false): State<CoverColors> {
    val scheme = MaterialTheme.colorScheme
    val match by AppSettings.matchAlbumArt.collectAsStateWithLifecycle()
    val accent by AppSettings.appAccent.collectAsStateWithLifecycle()
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()
    val dark = deep || scheme.background.luminance() < 0.5f
    val fromCover = match && accent != AppAccent.BLACK_AND_WHITE && artworkUrl != null
    val cover = rememberArtworkPlayerAnalysis(artworkUrl.takeIf { fromCover })

    val resting = remember(scheme) { coverColors(scheme) }
    val read = remember(cover.accent, dark) { cover.accent?.let { coverColors(it, dark) } }
    // The theme they were made for goes with them: held over a switch between
    // Light and Dark, the last song's colours would be the wrong way round.
    var held by remember { mutableStateOf<Pair<CoverColors, Boolean>?>(null) }
    val target = when {
        !fromCover || cover.unavailable -> resting
        read != null -> read
        else -> held?.takeIf { it.second == dark }?.first ?: resting
    }

    val shown = remember { mutableStateOf(target) }
    LaunchedEffect(target, dark, reduceAnimation) {
        held = target to dark
        val from = shown.value
        if (from == target) return@LaunchedEffect
        if (reduceAnimation) {
            shown.value = target
        } else {
            animate(0f, 1f, animationSpec = ColorFade) { fraction, _ ->
                shown.value = from.towards(target, fraction)
            }
        }
    }
    return shown
}

private val ColorFade = androidx.compose.animation.core.tween<Float>(durationMillis = 420)
