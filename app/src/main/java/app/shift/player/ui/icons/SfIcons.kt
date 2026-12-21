package app.shift.player.ui.icons

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BlurOff
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Cached
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Gradient
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.SlowMotionVideo
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SurroundSound
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import com.composables.sfsymbols.SfSymbols
import com.composables.sfsymbols.monochrome.SFArrowUpArrowDown
import com.composables.sfsymbols.monochrome.SFArrowUpCircle
import com.composables.sfsymbols.monochrome.SFArrowUturnBackward
import com.composables.sfsymbols.monochrome.SFCheckmark
import com.composables.sfsymbols.monochrome.SFCheckmarkCircle
import com.composables.sfsymbols.monochrome.SFChevronBackward
import com.composables.sfsymbols.monochrome.SFChevronRight
import com.composables.sfsymbols.monochrome.SFDotRadiowavesLeftAndRight
import com.composables.sfsymbols.monochrome.SFHeart
import com.composables.sfsymbols.monochrome.SFHeartFill
import com.composables.sfsymbols.monochrome.SFInfoCircle
import com.composables.sfsymbols.monochrome.SFLadybug
import com.composables.sfsymbols.monochrome.SFLine3Horizontal
import com.composables.sfsymbols.monochrome.SFMoonZzz
import com.composables.sfsymbols.monochrome.SFMusicMicrophone
import com.composables.sfsymbols.monochrome.SFPencil
import com.composables.sfsymbols.monochrome.SFPin
import com.composables.sfsymbols.monochrome.SFPlay
import com.composables.sfsymbols.monochrome.SFShuffle
import com.composables.sfsymbols.monochrome.SFSliderHorizontal3
import com.composables.sfsymbols.monochrome.SFSparkles
import com.composables.sfsymbols.monochrome.SFSquareStack
import com.composables.sfsymbols.monochrome.SFStar
import com.composables.sfsymbols.monochrome.SFStarFill
import com.composables.sfsymbols.monochrome.SFTextBadgeMinus
import com.composables.sfsymbols.monochrome.SFTextBadgePlus
import com.composables.sfsymbols.monochrome.SFTextLineFirstAndArrowtriangleForward
import com.composables.sfsymbols.monochrome.SFTextLineLastAndArrowtriangleForward
import com.composables.sfsymbols.monochrome.SFTrash
import com.composables.sfsymbols.monochrome.SFVideo
import com.composables.sfsymbols.monochrome.SFXmark

/**
 * The icons the settings pages and the menus draw, named for
 * what they stand for here rather than for the symbol, so a call site reads
 * `SfIcons.Download` and the choice of symbol lives in one place.
 *
 * The symbols come from Jetpack_SF_Symbols, the port Convx uses. Apple licenses
 * SF Symbols for apps on its own platforms; using them here was a deliberate
 * choice by the project owner.
 *
 * The port's ready-made vectors are Apple's Regular weight, drawn at 85% opacity,
 * which reads thin and grey beside Convx — that draws them at Bold through the
 * port's own renderer. Here each is rebuilt fully opaque and traced with a stroke
 * of its own colour, which thickens every line evenly to about Bold, and stays a
 * plain vector that drops into any `Icon`.
 */
object SfIcons {
    // ---- Settings ----
    // Material's filled icons, as the rest of the Material Expressive app draws
    // them. The navigation glyphs (back, chevron, tick, drag handle) stay SF
    // Symbols, matching the menus below.
    val AccountPlaceholder: ImageVector get() = Icons.Filled.AccountCircle
    val Add: ImageVector get() = Icons.Filled.Add
    val Animation: ImageVector get() = Icons.AutoMirrored.Filled.DirectionsRun
    val Appearance: ImageVector get() = Icons.Filled.Brush
    val Apps: ImageVector get() = Icons.Filled.Apps
    val ArrowBack: ImageVector by lazy { bold(SfSymbols.Monochrome.SFChevronBackward) }
    val AutoAwesome: ImageVector get() = Icons.Filled.AutoAwesome
    val BarChart: ImageVector get() = Icons.Filled.BarChart
    val Bluetooth: ImageVector get() = Icons.Filled.Headphones
    val BlurOff: ImageVector get() = Icons.Filled.BlurOff
    val BlurOn: ImageVector get() = Icons.Filled.BlurOn
    val Brightness: ImageVector get() = Icons.Filled.LightMode
    val Cached: ImageVector get() = Icons.Filled.Cached
    val Check: ImageVector by lazy { bold(SfSymbols.Monochrome.SFCheckmark) }
    val ChevronRight: ImageVector by lazy { bold(SfSymbols.Monochrome.SFChevronRight) }
    val Clock: ImageVector get() = Icons.Filled.Schedule
    val Cloud: ImageVector get() = Icons.Filled.Cloud
    val CloudUpload: ImageVector get() = Icons.Filled.CloudUpload
    val Phone: ImageVector get() = Icons.Filled.PhoneAndroid
    val CloudDone: ImageVector get() = Icons.Filled.CloudDone
    val CloudOff: ImageVector get() = Icons.Filled.CloudOff
    val ContentCopy: ImageVector get() = Icons.Filled.ContentCopy
    val DeleteSweep: ImageVector get() = Icons.Filled.DeleteSweep
    val Dns: ImageVector get() = Icons.Filled.Dns
    val Download: ImageVector get() = Icons.Filled.Download
    val DragHandle: ImageVector by lazy { bold(SfSymbols.Monochrome.SFLine3Horizontal) }
    val Draw: ImageVector get() = Icons.Filled.Edit
    val ErrorOutline: ImageVector get() = Icons.Filled.Error
    val Extension: ImageVector get() = Icons.Filled.Extension
    val FileDownload: ImageVector get() = Icons.Filled.FileDownload
    val FileDownloadOff: ImageVector get() = Icons.Filled.CloudOff
    val FileUpload: ImageVector get() = Icons.Filled.FileUpload
    val FilterAlt: ImageVector get() = Icons.Filled.FilterList
    val Folder: ImageVector get() = Icons.Filled.Folder
    val Font: ImageVector get() = Icons.Filled.TextFields
    val FrameRate: ImageVector get() = Icons.Filled.Timer
    val Fullscreen: ImageVector get() = Icons.Filled.Fullscreen
    val Gradient: ImageVector get() = Icons.Filled.Gradient
    val GraphicEq: ImageVector get() = Icons.Filled.GraphicEq
    val Groups: ImageVector get() = Icons.Filled.Groups
    val History: ImageVector get() = Icons.Filled.History
    val Key: ImageVector get() = Icons.Filled.VpnKey
    val Label: ImageVector get() = Icons.AutoMirrored.Filled.Label
    val Language: ImageVector get() = Icons.Filled.Language
    val LibraryMusic: ImageVector get() = Icons.Filled.LibraryMusic
    val LocalOffer: ImageVector get() = Icons.Filled.LocalOffer
    val Lock: ImageVector get() = Icons.Filled.Lock
    val Login: ImageVector get() = Icons.AutoMirrored.Filled.Login
    val Logout: ImageVector get() = Icons.AutoMirrored.Filled.Logout
    val Miscellaneous: ImageVector get() = Icons.Filled.MoreHoriz
    val MotionPhotosOff: ImageVector get() = Icons.Filled.SlowMotionVideo
    val MusicNote: ImageVector get() = Icons.Filled.MusicNote
    val MusicOff: ImageVector get() = Icons.Filled.MusicOff
    val Notes: ImageVector get() = Icons.AutoMirrored.Filled.Notes
    val Performance: ImageVector get() = Icons.Filled.Speed
    val Person: ImageVector get() = Icons.Filled.Person
    val PlayCircle: ImageVector get() = Icons.Filled.PlayCircleFilled
    val PlaylistPlay: ImageVector get() = Icons.AutoMirrored.Filled.PlaylistPlay
    val RadioButtonChecked: ImageVector get() = Icons.Filled.RadioButtonChecked
    val Settings: ImageVector get() = Icons.Filled.Settings
    val Share: ImageVector get() = Icons.Filled.Share
    val ShowChart: ImageVector get() = Icons.AutoMirrored.Filled.ShowChart
    val SignalCellularAlt: ImageVector get() = Icons.Filled.SignalCellularAlt
    val SmartButton: ImageVector get() = Icons.Filled.TouchApp
    val Storage: ImageVector get() = Icons.Filled.Storage
    val SurroundSound: ImageVector get() = Icons.Filled.SurroundSound
    val SwitchAccount: ImageVector get() = Icons.Filled.SwitchAccount
    val Translate: ImageVector get() = Icons.Filled.Translate
    val Tune: ImageVector get() = Icons.Filled.Tune
    val Usb: ImageVector get() = Icons.Filled.Usb
    val VisibilityOff: ImageVector get() = Icons.Filled.VisibilityOff
    val VolumeOff: ImageVector get() = Icons.AutoMirrored.Filled.VolumeOff
    val VolumeUp: ImageVector get() = Icons.AutoMirrored.Filled.VolumeUp
    val Warning: ImageVector get() = Icons.Filled.Warning
    val Watch: ImageVector get() = Icons.Filled.Watch
    val Waves: ImageVector get() = Icons.Filled.Waves
    val WebAssetOff: ImageVector get() = Icons.Filled.Block
    val Wifi: ImageVector get() = Icons.Filled.Wifi
    val YourData: ImageVector get() = Icons.Filled.Archive

    // ---- Menus ----
    val AddToPlaylist: ImageVector by lazy { bold(SfSymbols.Monochrome.SFTextBadgePlus) }
    val Album: ImageVector by lazy { bold(SfSymbols.Monochrome.SFSquareStack) }
    val Artist: ImageVector by lazy { bold(SfSymbols.Monochrome.SFMusicMicrophone) }
    val Bug: ImageVector by lazy { bold(SfSymbols.Monochrome.SFLadybug) }
    val Close: ImageVector by lazy { bold(SfSymbols.Monochrome.SFXmark) }
    val Downloaded: ImageVector by lazy { bold(SfSymbols.Monochrome.SFCheckmarkCircle) }
    val Heart: ImageVector by lazy { bold(SfSymbols.Monochrome.SFHeart) }
    val HeartFill: ImageVector by lazy { bold(SfSymbols.Monochrome.SFHeartFill) }
    val Info: ImageVector by lazy { bold(SfSymbols.Monochrome.SFInfoCircle) }
    val Open: ImageVector by lazy { bold(SfSymbols.Monochrome.SFChevronRight) }
    val Pencil: ImageVector by lazy { bold(SfSymbols.Monochrome.SFPencil) }
    val Pin: ImageVector by lazy { bold(SfSymbols.Monochrome.SFPin) }
    val Play: ImageVector by lazy { bold(SfSymbols.Monochrome.SFPlay) }
    val PlayLast: ImageVector by lazy { bold(SfSymbols.Monochrome.SFTextLineLastAndArrowtriangleForward) }
    val PlayNext: ImageVector by lazy { bold(SfSymbols.Monochrome.SFTextLineFirstAndArrowtriangleForward) }
    val Radio: ImageVector by lazy { bold(SfSymbols.Monochrome.SFDotRadiowavesLeftAndRight) }
    val RemoveFromPlaylist: ImageVector by lazy { bold(SfSymbols.Monochrome.SFTextBadgeMinus) }
    val Reorder: ImageVector by lazy { bold(SfSymbols.Monochrome.SFArrowUpArrowDown) }
    val Revert: ImageVector by lazy { bold(SfSymbols.Monochrome.SFArrowUturnBackward) }
    val Shuffle: ImageVector by lazy { bold(SfSymbols.Monochrome.SFShuffle) }
    val SleepTimer: ImageVector by lazy { bold(SfSymbols.Monochrome.SFMoonZzz) }
    val Sliders: ImageVector by lazy { bold(SfSymbols.Monochrome.SFSliderHorizontal3) }
    val Star: ImageVector by lazy { bold(SfSymbols.Monochrome.SFStar) }
    val StarFill: ImageVector by lazy { bold(SfSymbols.Monochrome.SFStarFill) }
    val Trash: ImageVector by lazy { bold(SfSymbols.Monochrome.SFTrash) }
    val Upgrade: ImageVector by lazy { bold(SfSymbols.Monochrome.SFSparkles) }
    val Upload: ImageVector by lazy { bold(SfSymbols.Monochrome.SFArrowUpCircle) }
    val Video: ImageVector by lazy { bold(SfSymbols.Monochrome.SFVideo) }

    /** Added to every line, in the symbols' own units: Regular's ~1.7 to Bold's ~2.6. */
    internal const val BOLD_STROKE = 0.9f

    /**
     * The port cuts every symbol to its own bounds, so drawn as it comes each one
     * is stretched to fill whatever box it is given: a square gear fills it, a wide
     * two-person glyph shrinks to fit its width, and a row of them reads as a jumble
     * of sizes. Apple sets them all at one point size instead. So does this: every
     * symbol goes onto one square canvas of [CANVAS] units, at the units it was
     * drawn in, centred — only one too large for the canvas is scaled to fit.
     */
    internal const val CANVAS = 31f

    /** A [width]×[height] drawing, in symbol units, centred on the shared canvas. */
    internal inline fun canvas(
        name: String,
        width: Float,
        height: Float,
        autoMirror: Boolean = false,
        content: ImageVector.Builder.() -> Unit,
    ): ImageVector {
        val fit = minOf(1f, CANVAS / width, CANVAS / height)
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = CANVAS,
            viewportHeight = CANVAS,
            autoMirror = autoMirror,
        ).apply {
            addGroup(
                translationX = (CANVAS - width * fit) / 2f,
                translationY = (CANVAS - height * fit) / 2f,
                scaleX = fit,
                scaleY = fit,
            )
            content()
            clearGroup()
        }.build()
    }

    /** Grown by half the stroke on every side, which the added line reaches into. */
    private fun bold(regular: ImageVector): ImageVector {
        val pad = BOLD_STROKE / 2f
        return canvas(
            name = regular.name + ".bold",
            width = regular.viewportWidth + pad * 2f,
            height = regular.viewportHeight + pad * 2f,
            autoMirror = regular.autoMirror,
        ) {
            addGroup(translationX = pad, translationY = pad)
            copyInto(this, regular.root)
            clearGroup()
        }
    }

    /**
     * Adds every node of [group] to [builder], each fully opaque and traced with
     * [extraStroke] more line — Bold's by default. Give it Apple's own Regular
     * vectors: a symbol already made bold here would be thickened twice.
     */
    internal fun copyInto(builder: ImageVector.Builder, group: VectorGroup, extraStroke: Float = BOLD_STROKE) {
        for (node in group) {
            when (node) {
                is VectorGroup -> {
                    builder.addGroup(
                        name = node.name,
                        rotate = node.rotation,
                        pivotX = node.pivotX,
                        pivotY = node.pivotY,
                        scaleX = node.scaleX,
                        scaleY = node.scaleY,
                        translationX = node.translationX,
                        translationY = node.translationY,
                        clipPathData = node.clipPathData,
                    )
                    copyInto(builder, node, extraStroke)
                    builder.clearGroup()
                }
                is VectorPath -> builder.addPath(
                    pathData = node.pathData,
                    pathFillType = node.pathFillType,
                    name = node.name,
                    fill = node.fill,
                    fillAlpha = 1f,
                    // A filled shape's outline traced in its own colour: every
                    // line grows by the stroke's width, half on each side.
                    stroke = node.stroke ?: node.fill,
                    strokeAlpha = 1f,
                    strokeLineWidth = node.strokeLineWidth + extraStroke,
                    strokeLineCap = node.strokeLineCap,
                    strokeLineJoin = StrokeJoin.Round,
                    strokeLineMiter = node.strokeLineMiter,
                )
            }
        }
    }
}
