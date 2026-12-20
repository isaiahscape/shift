package computer.iroh

import android.content.Context

/**
 * Replaces the AAR's `IrohAndroid` wrapper so Shift can load the on-demand
 * `libiroh_ffi.so` via `System.load(absolutePath)` without triggering
 * `System.loadLibrary("iroh_ffi")` (the upstream binary ships without a
 * `DT_SONAME`, so `loadLibrary` fails when the `.so` lives outside the APK's
 * `nativeLibraryDir`).
 */
object IrohAndroid {
    @JvmStatic
    external fun installAndroidContext(context: Context)
}
