package app.shift.player.ui.expressive

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import app.shift.player.ui.icons.ShiftIcons

/** One set of rounded Material glyphs for every menu, so the same action looks the same in each. */
internal object MenuIcons {
    val Back get() = Icons.AutoMirrored.Rounded.ArrowBack
    val AddToPlaylist get() = Icons.AutoMirrored.Rounded.PlaylistAdd
    val RemoveFromPlaylist get() = Icons.Rounded.PlaylistRemove
    val PlayNext get() = Icons.AutoMirrored.Rounded.PlaylistPlay
    val AddToQueue get() = Icons.AutoMirrored.Rounded.QueueMusic
    val Playlist get() = Icons.AutoMirrored.Rounded.QueueMusic
    val Play get() = Icons.Rounded.PlayArrow
    val Shuffle get() = Icons.Rounded.Shuffle
    val Repeat get() = Icons.Rounded.Repeat
    val RepeatOne get() = Icons.Rounded.RepeatOne
    val Infinity get() = Icons.Rounded.AllInclusive
    val Waveform get() = Icons.Rounded.GraphicEq
    val SleepTimer get() = Icons.Rounded.Bedtime
    val Star get() = Icons.Rounded.Star
    val StarOutline get() = Icons.Rounded.StarBorder
    val Album get() = Icons.Rounded.Album
    val Artist get() = Icons.Rounded.Person
    val Folder get() = Icons.Rounded.Folder
    val Open get() = Icons.Rounded.FolderOpen
    val Info get() = Icons.Rounded.Info
    val SelectSongs get() = Icons.Rounded.Checklist
    val Layout get() = Icons.Rounded.Dashboard
    val Download get() = Icons.Rounded.Download
    val Downloaded get() = Icons.Rounded.DownloadDone
    val Waiting get() = Icons.Rounded.Schedule
    val Failed get() = Icons.Rounded.ErrorOutline
    val Upload get() = Icons.Rounded.CloudUpload
    val Delete get() = Icons.Rounded.Delete
    val DeleteForever get() = Icons.Rounded.DeleteForever
    val Hide get() = Icons.Rounded.VisibilityOff
    val Edit get() = Icons.Rounded.Edit
    val Image get() = Icons.Rounded.Image
    val Reset get() = Icons.Rounded.RestartAlt
    val Offset get() = Icons.Rounded.Tune
    val Log get() = Icons.Rounded.BugReport
    val Pin get() = Icons.Rounded.PushPin
    val Reorder get() = Icons.Rounded.SwapVert
    val Share get() = Icons.Rounded.Share
    val ExcludeFolder get() = Icons.Rounded.FolderOff
    val Check get() = Icons.Rounded.Check
    val Close get() = Icons.Rounded.Close
    val Lyrics get() = ShiftIcons.LyricsQuote
}
