package app.shift.player.playback.output

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import app.shift.player.data.AppDiagnostics
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.BitPerfectMode
import app.shift.player.playback.AudioRouting
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import app.shift.player.playback.audio.bitperfect.ExclusiveTransport
import app.shift.player.playback.audio.bitperfect.usb.UsbDirectDevices
import app.shift.player.playback.audio.bluetooth.BluetoothAudioTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Everything that can change the output: devices coming and going, USB,
 * Bluetooth, the listener's pick and the output settings. Each only reports to
 * [listener]; what to do with the players is decided there.
 */
internal class OutputTriggers(
    private val context: Context,
    private val scope: CoroutineScope,
    private val audioManager: AudioManager?,
    private val router: OutputRouter,
    private val bluetooth: BluetoothAudioTracker,
    private val bluetoothLoss: BluetoothLossGuard,
    private val listener: Listener,
) {
    interface Listener {
        /** The list of outputs is changing. */
        fun onDevicesChanging()

        /** A device or pick has changed, so earlier output failures no longer count. */
        fun forgetOutputFailures()

        /** The output changed; [rebuild] when the players must be replaced. */
        fun request(rebuild: Boolean)

        /** The route alone needs applying. */
        fun reroute()

        /** True when a player is actively set to play (`playWhenReady == true`). */
        fun isPlaying(): Boolean = false
    }

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<AudioDeviceInfo>) {
            BitPerfectOutput.onOutputDevicesChanged(context)
            listener.onDevicesChanging()
            listener.forgetOutputFailures()
            val addedUsb = addedDevices.any {
                it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
            }
            if (addedUsb) UsbDirectDevices.schedulePermissionRequest()
            // A new connection takes over; [AudioRouting.sync] drops any earlier pick.
            val arrived = router.syncArrivals()
            if (addedUsb) noteUsbArrival()
            if (plug.pending && onlyUsb(addedDevices)) {
                // One of several events of the same plug: the song plays on until it has settled.
                BitPerfectOutput.refreshReady(context)
                listener.reroute()
                return
            }
            if (!arrived && foldUsbHandoff(addedDevices)) return
            BitPerfectOutput.refreshReady(context)
            val shouldRebuild = rebuildsFor(addedDevices) && listener.isPlaying()
            listener.request(rebuild = shouldRebuild)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<AudioDeviceInfo>) {
            BitPerfectOutput.onOutputDevicesChanged(context)
            listener.onDevicesChanging()
            listener.forgetOutputFailures()
            // Also drops a pick whose device has gone.
            router.syncArrivals()
            bluetoothLoss.onRoute(router.routeKind(router.activeDevice()) == AudioRouting.Kind.BLUETOOTH)
            val modeBefore = BitPerfectOutput.currentMode
            // Only fold USB removal if the physical USB device is still attached (kernel driver handoff),
            // never when the user physically unplugged the USB DAC.
            val usbStillAttached = UsbDirectDevices.manager(context)?.let(UsbDirectDevices::audioDevice) != null
            if (usbStillAttached && foldUsbHandoff(removedDevices, claimInFlight = true)) return
            BitPerfectOutput.refreshReady(context)
            if (OutputTriggerPolicy.ignoresRemoval(BitPerfectOutput.hasActiveDirectUsb, onlyUsb(removedDevices))) return
            val unused = OutputTriggerPolicy.removalLeavesOutput(
                removed = removedDevices.map { it.id },
                removedUsb = removedDevices.any { AudioRouting.kindOf(it.type) == AudioRouting.Kind.USB },
                applied = router.appliedDeviceId,
                active = router.activeDevice()?.id,
                directHeld = BitPerfectOutput.hasActiveDirectUsb,
                targetsDirect = BitPerfectOutput.targetsDirectUsb,
                modeChanged = BitPerfectOutput.currentMode != modeBefore,
            )
            // A DAC that drops off while it settles was only played through Android, which moves the song itself.
            val dropsOff = onlyUsb(removedDevices) && !exclusiveOnUsb() && plug.isUnsettled(SystemClock.elapsedRealtime())
            val shouldRebuild = !unused && !dropsOff && rebuildsFor(removedDevices) && listener.isPlaying()
            listener.request(rebuild = shouldRebuild)
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            bluetoothLoss.onBecomingNoisy {
                router.routeKind(router.activeDevice()) == AudioRouting.Kind.BLUETOOTH
            }
        }
    }

    private val plug = UsbPlugSettle()
    private var plugJob: Job? = null
    /** The DAC last seen attached, so only a new one is a plug; null without one. */
    private var knownUsbId: Int? = null

    private fun attachedDacId(): Int? =
        UsbDirectDevices.manager(context)?.let(UsbDirectDevices::audioDevice)?.deviceId

    private fun exclusiveOnUsb() = BitPerfectOutput.hasActiveDirectUsb || BitPerfectOutput.status.value.active

    /**
     * Notes a DAC that was just plugged in. The change to it waits until it has settled, unless an
     * exclusive output plays already; see [UsbPlugSettle].
     */
    private fun noteUsbArrival() {
        val id = attachedDacId()
        if (id == null || id == knownUsbId) return
        knownUsbId = id
        if (exclusiveOnUsb()) return
        plug.onAttached(id, SystemClock.elapsedRealtime())
        followPlug()
    }

    /** Looks now, and again until the plug is settled. */
    private fun followPlug() {
        plugJob?.cancel()
        plugJob = scope.launch {
            while (plug.pending) {
                settlePlug()
                delay(plug.pollMs(SystemClock.elapsedRealtime()))
            }
        }
    }

    private suspend fun settlePlug() {
        val mode = BitPerfectOutput.currentMode
        val direct = mode == BitPerfectMode.USB_DIRECT
        val wanted = direct || mode == BitPerfectMode.USB_ANDROID
        val awaiting = UsbDirectDevices.awaitingAnswer
        // Asks Android several things, so not on the main thread.
        val (listed, offered) = withContext(Dispatchers.Default) {
            BitPerfectOutput.androidListsDac(context) to
                (wanted && !(direct && awaiting) && BitPerfectOutput.androidOffersExclusive(context))
        }
        // A song that began meanwhile may be opening the DAC this moment: see how that ends first.
        if (BitPerfectOutput.isOpening) return
        val now = SystemClock.elapsedRealtime()
        val step = plug.step(
            now,
            UsbPlugSettle.View(
                exclusivePlaying = exclusiveOnUsb(),
                exclusiveWanted = wanted,
                direct = direct,
                permitted = UsbDirectDevices.manager(context)?.let { manager ->
                    UsbDirectDevices.audioDevice(manager)?.let(manager::hasPermission)
                } == true,
                awaitingAnswer = awaiting,
                androidListed = listed,
                androidOffersExclusive = offered,
            ),
        )
        if (step != UsbPlugSettle.Step.ROUTE && step != UsbPlugSettle.Step.REBUILD) return
        AppDiagnostics.recordUsb(plug.summary(now, step))
        BitPerfectOutput.refreshReady(context)
        listener.forgetOutputFailures()
        listener.request(rebuild = step == UsbPlugSettle.Step.REBUILD && listener.isPlaying())
    }

    /** New players for another reason. They plan for the DAC as well, so a plug gives them time to. */
    private fun requestRebuild() {
        plug.onPlayersReplaced(SystemClock.elapsedRealtime())
        listener.request(rebuild = true)
    }

    private fun onlyUsb(devices: Array<AudioDeviceInfo>) =
        devices.all { AudioRouting.kindOf(it.type) == AudioRouting.Kind.USB }

    /**
     * [claimInFlight]: a USB output leaving is also what Direct USB's own claim does before the
     * stream is registered as open, so a removal is always folded as before.
     */
    private fun foldUsbHandoff(devices: Array<AudioDeviceInfo>, claimInFlight: Boolean = false): Boolean {
        val folds = OutputTriggerPolicy.foldsUsbHandoff(
            onlyUsb = devices.isNotEmpty() && onlyUsb(devices),
            mode = AppSettings.effectiveBitPerfectMode(),
            handbackRecent = BitPerfectOutput.directHandbackRecent,
            exclusivePlaying = claimInFlight ||
                BitPerfectOutput.hasActiveDirectUsb || BitPerfectOutput.status.value.active,
        )
        if (folds) {
            BitPerfectOutput.refreshReady(context)
            listener.reroute()
        }
        return folds
    }

    private fun rebuildsFor(devices: Array<AudioDeviceInfo>) = OutputTriggerPolicy.rebuildsForDevices(
        AppSettings.effectiveBitPerfectMode(),
        devices.any {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                ExclusiveTransport.isWiredHiResDevice(it) ||
                AudioRouting.kindOf(it.type) == AudioRouting.Kind.BLUETOOTH
        },
    )

    /** Starts following Android's devices; call before the first route is applied. */
    fun registerDevices() {
        // Seeds the connection order before the first callback lists what is already here.
        router.syncArrivals()
        knownUsbId = attachedDacId()
        audioManager?.registerAudioDeviceCallback(deviceCallback, null)
        ContextCompat.registerReceiver(
            context,
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** A codec change can flip float output; any other real change refreshes the readout. */
    fun observeBluetooth() {
        scope.launch {
            bluetooth.telemetry
                .map { it.copy(lastUpdatedMs = 0L) }
                .distinctUntilChanged()
                .collect { listener.request(rebuild = false) }
        }
    }

    /** Starts following the pick, the output settings and USB. */
    fun observe() {
        scope.launch {
            AudioRouting.selectedId.drop(1).collect {
                listener.forgetOutputFailures()
                BitPerfectOutput.refreshReady(context)
                if (!OutputTriggerPolicy.appliesPick(
                        BitPerfectOutput.hasActiveDirectUsb, BitPerfectOutput.targetsDirectUsb,
                    )
                ) {
                    return@collect
                }
                if (OutputTriggerPolicy.rebuildsForSelection(AppSettings.effectiveBitPerfectMode())) {
                    requestRebuild()
                } else {
                    listener.request(rebuild = false)
                }
            }
        }
        scope.launch {
            AppSettings.outputPcmMode.drop(1).collect { listener.request(rebuild = false) }
        }
        // Direct USB needs Android's permission to the DAC, asked for when the
        // mode is chosen and again whenever a DAC is attached, but only while Shift
        // is open. An attachment or permission change invalidates the active USB
        // session.
        UsbDirectDevices.init(context)
        BitPerfectOutput.watch(context)
        var usbAccess = BitPerfectOutput.usbAccessSignature(context)
        var lastIdleRebuildAccess: String? = null
        UsbDirectDevices.onChanged = {
            // A DAC plugged in or out while its interface is claimed shows only here.
            // Coalesce arrival, permission, and idle transitions into one decision so a
            // single USB event never triggers back-to-back ExoPlayer rebuilds.
            scope.launch {
                val arrived = router.syncArrivals()
                BitPerfectOutput.refreshReady(context)
                val access = BitPerfectOutput.usbAccessSignature(context)
                val previous = usbAccess
                val changed = access != previous
                usbAccess = access
                if (changed || access == null || BitPerfectOutput.hasActiveDirectUsb) {
                    lastIdleRebuildAccess = null
                }
                val directMode = AppSettings.effectiveBitPerfectMode() == BitPerfectMode.USB_DIRECT
                val newOrChangedDevice = changed && access != null && (
                    previous == null ||
                        previous.substringBefore(':') != access.substringBefore(':') ||
                        previous.substringAfter(':') != access.substringAfter(':')
                    )
                if (arrived || newOrChangedDevice) {
                    listener.forgetOutputFailures()
                }
                val hasPermission = UsbDirectDevices.manager(context)?.let { mgr ->
                    UsbDirectDevices.audioDevice(mgr)?.let(mgr::hasPermission) == true
                } == true
                val permittedDacIdle = directMode &&
                    BitPerfectOutput.targetsDirectUsb &&
                    !BitPerfectOutput.systemOutputOnly &&
                    !BitPerfectOutput.hasActiveDirectUsb && !BitPerfectOutput.status.value.active &&
                    hasPermission
                if (directMode && !hasPermission) {
                    UsbDirectDevices.schedulePermissionRequest()
                }
                // Only rebuild ExoPlayer when playback is actually active; while idle,
                // BitPerfectRoutingSink checks USB access fresh when the user presses Play.
                val playing = listener.isPlaying()
                // Who sets the DAC's loudness was chosen, or full scale agreed to: paused as well,
                // so the control on screen and the next press of play are the new one's.
                val volumeChosen = directMode && BitPerfectOutput.volumeChoiceChanged(previous, access)
                if (access == null) {
                    knownUsbId = null
                    // Never taken up, so nothing played for it: Android moves the song back by itself.
                    if (plug.onDetached(SystemClock.elapsedRealtime()) && !exclusiveOnUsb()) {
                        listener.reroute()
                        return@launch
                    }
                } else {
                    noteUsbArrival()
                    // The plug, its access and its outputs are one change, made once it has settled.
                    if (plug.pending && !volumeChosen) {
                        followPlug()
                        return@launch
                    }
                }
                val idleNeedsRebuild = permittedDacIdle && access != null && access != lastIdleRebuildAccess
                val shouldRebuild = when {
                    volumeChosen -> {
                        if (idleNeedsRebuild) lastIdleRebuildAccess = access
                        true
                    }
                    !playing -> false
                    directMode && (changed || idleNeedsRebuild) -> {
                        if (idleNeedsRebuild) lastIdleRebuildAccess = access
                        true
                    }
                    arrived && !BitPerfectOutput.hasActiveDirectUsb ->
                        OutputTriggerPolicy.rebuildsForSelection(AppSettings.effectiveBitPerfectMode())
                    else -> false
                }
                if (shouldRebuild) {
                    requestRebuild()
                } else if (arrived || changed) {
                    listener.reroute()
                }
            }
        }
        scope.launch {
            // The sinks decide per format, so the playing track only moves on
            // or off the exclusive output when its sink is configured again.
            AppSettings.bitPerfectMode.collect { mode ->
                BitPerfectOutput.refreshReady(context)
                // Scheduled, not asked here: choosing the mode asks at once below, and a second
                // request beside that one would put up a second dialog.
                if (mode == BitPerfectMode.USB_DIRECT) UsbDirectDevices.schedulePermissionRequest()
            }
        }
        scope.launch {
            AppSettings.bitPerfectMode.drop(1).collect { mode ->
                if (mode == BitPerfectMode.USB_DIRECT && !AppSettings.dolbyAtmos.value) {
                    UsbDirectDevices.requestPermission(force = true)
                }
                requestRebuild()
            }
        }
        scope.launch {
            AppSettings.dolbyAtmos.drop(1).collect {
                BitPerfectOutput.refreshReady(context)
                UsbDirectDevices.schedulePermissionRequest()
                requestRebuild()
            }
        }
        scope.launch {
            AppSettings.wiredHiResDriver.drop(1).collect {
                BitPerfectOutput.refreshReady(context)
                requestRebuild()
            }
        }
        scope.launch {
            AppSettings.convertForLimitedDac.drop(1).collect {
                if (AppSettings.effectiveBitPerfectMode() != BitPerfectMode.OFF) {
                    requestRebuild()
                }
            }
        }
        scope.launch {
            AppSettings.usbIgnoreAudioFocus.drop(1).collect { listener.reroute() }
        }
    }

    /** Stops following devices. The collectors end with their scope. */
    fun close() {
        UsbDirectDevices.onChanged = null
        plugJob?.cancel()
        audioManager?.unregisterAudioDeviceCallback(deviceCallback)
        runCatching { context.unregisterReceiver(noisyReceiver) }
    }
}
