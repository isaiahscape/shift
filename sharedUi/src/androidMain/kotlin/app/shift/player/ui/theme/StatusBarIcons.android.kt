package app.shift.player.ui.theme

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * Draws just the status bar glyphs dark or light, leaving the navigation bar
 * exactly as the page underneath already set it.
 *
 * The player's artwork luminance is only sampled from the top of the cover,
 * under the status bar — it says nothing about the navigation bar. Driving
 * [isAppearanceLightNavigationBars] off it anyway used to also trip Android's
 * automatic nav-bar contrast scrim on light artwork, painting the transparent,
 * page-colored navigation bar solid white.
 */
@Composable
actual fun StatusBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = dark
    }
}

@Composable
actual fun HideStatusBar(hidden: Boolean) = HideBars(hidden, status = true, navigation = false)

@Composable
actual fun HideNavigationBar(hidden: Boolean) = HideBars(hidden, status = false, navigation = true)

@Composable
actual fun HideSystemBars(hidden: Boolean) = HideBars(hidden, status = true, navigation = true)

@Composable
private fun HideBars(hidden: Boolean, status: Boolean, navigation: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    DisposableEffect(window, hidden) {
        if (!hidden) return@DisposableEffect onDispose {}
        val release = HiddenBars.acquire(window, view, status, navigation)
        onDispose { release() }
    }
}

/**
 * Every request to hide a system bar, counted per window, so two parts of the
 * player can ask at once: the player hides the navigation bar in landscape
 * while Stage hides it for its own inline lyrics, and the first to let go must
 * not bring it back under the other. Each bar is shown again, and the window's
 * own [WindowInsetsControllerCompat.getSystemBarsBehavior] restored, only once
 * the last request for it is gone. Composition runs on the main thread, so the
 * counts need no lock.
 */
private object HiddenBars {
    private class Requests(val behavior: Int) {
        var status = 0
        var navigation = 0
        var intoCutout = false
    }

    private val byWindow = java.util.WeakHashMap<Window, Requests>()

    fun acquire(window: Window, view: View, status: Boolean, navigation: Boolean): () -> Unit {
        val controller = WindowCompat.getInsetsController(window, view)
        val requests = byWindow.getOrPut(window) { Requests(controller.systemBarsBehavior) }
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (status) {
            if (requests.status++ == 0) {
                requests.intoCutout = enterCutout(window)
                controller.hide(WindowInsetsCompat.Type.statusBars())
            }
        }
        if (navigation) {
            if (requests.navigation++ == 0) controller.hide(WindowInsetsCompat.Type.navigationBars())
        }
        var released = false
        return {
            if (!released) {
                released = true
                release(window, controller, requests, status, navigation)
            }
        }
    }

    private fun release(
        window: Window,
        controller: WindowInsetsControllerCompat,
        requests: Requests,
        status: Boolean,
        navigation: Boolean,
    ) {
        if (status && --requests.status == 0) {
            controller.show(WindowInsetsCompat.Type.statusBars())
            if (requests.intoCutout) leaveCutout(window)
            requests.intoCutout = false
        }
        if (navigation && --requests.navigation == 0) {
            controller.show(WindowInsetsCompat.Type.navigationBars())
        }
        if (requests.status == 0 && requests.navigation == 0) {
            controller.systemBarsBehavior = requests.behavior
            byWindow.remove(window)
        }
    }

    // Before Android 15 a window left on the default cutout mode is only let
    // into the cutout while the status bar is there to cover it: hide the bar
    // and the whole window is pushed down below the camera, a black band where
    // the artwork was. 15+ lays every window out edge to edge regardless, and
    // the default there already reaches further than short edges would, so it
    // is left alone.
    private fun enterCutout(window: Window): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ||
            window.attributes.layoutInDisplayCutoutMode !=
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        ) {
            return false
        }
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return true
    }

    private fun leaveCutout(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
actual fun stableStatusBarInsets(): WindowInsets = WindowInsets.statusBarsIgnoringVisibility

// Walks up the Compose view hierarchy to find a DialogWindowProvider (e.g. modal player) before falling back to Activity context.
fun findWindow(view: android.view.View): android.view.Window? {
    var parent = view.parent
    while (parent != null) {
        if (parent is androidx.compose.ui.window.DialogWindowProvider) {
            return parent.window
        }
        parent = parent.parent
    }
    var context = view.context
    while (context is android.content.ContextWrapper) {
        if (context is Activity) {
            return context.window
        }
        context = context.baseContext
    }
    return null
}
