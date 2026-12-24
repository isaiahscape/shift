package app.shift.player.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads one QR code with the scanner that Google Play services brings. It is a
 * screen of theirs that hands back the text alone, so Shift needs no camera
 * permission and never sees a picture.
 */
internal class CodeScanner(private val context: Context) {

    /** What the code says, or null when the scanner was closed. Throws when it can't open. */
    suspend fun scan(): String? = suspendCancellableCoroutine { waiting ->
        val options = GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .enableAutoZoom()
            .build()
        GmsBarcodeScanning.getClient(context, options).startScan()
            .addOnSuccessListener { if (waiting.isActive) waiting.resume(it.rawValue) }
            .addOnCanceledListener { if (waiting.isActive) waiting.resume(null) }
            .addOnFailureListener { if (waiting.isActive) waiting.resumeWithException(it) }
    }
}

/** Null on a device without Google Play services, which has no such scanner. */
@Composable
internal fun rememberCodeScanner(): CodeScanner? {
    val context = LocalContext.current
    return remember(context) {
        CodeScanner(context).takeIf {
            GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
        }
    }
}
