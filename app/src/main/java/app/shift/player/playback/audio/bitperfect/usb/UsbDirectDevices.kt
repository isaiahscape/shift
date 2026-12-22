/*
 * Copyright (C) 2026 BitChord Project
 *
 * Adapted in part from Mornye (https://github.com/mornyeapp/Mornye),
 * android/app/src/main/kotlin/com/zarz/mornye/UsbDirectPlayback.kt,
 * Copyright 2026 zarzet.
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 */
package app.shift.player.playback.audio.bitperfect.usb

import android.app.Activity
import android.app.Application
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.shift.player.data.settings.AppSettings
import app.shift.player.data.settings.BitPerfectMode
import java.lang.ref.WeakReference

/**
 * The USB side of the direct driver that is not about streaming: which
 * attached device is a USB audio DAC, Android's permission to open it and its
 * descriptors.
 *
 * Permission is asked for once per attachment, while the mode is on and only
 * while Shift is open: never over another app. Until then the DAC plays
 * through Android. The answer arrives asynchronously, and [onChanged] tells
 * the player to re-decide its output. Descriptors are read once per
 * attachment, because the playback thread asks "could this track go direct?"
 * for every format.
 */
internal object UsbDirectDevices {

    private const val TAG = "UsbDirectDevices"
    /** Lets a just-answered permission broadcast arrive before deciding whether to ask. */
    internal const val PROMPT_GRACE_MS = 350L
    /**
     * How long a DAC has to stay attached before it is asked about. Some drop off and come back
     * as a new device right after a plug (0.7 s, in one recording), which closes the dialog.
     */
    internal const val ATTACH_SETTLE_MS = 1_200L

    private var appContext: Context? = null
    private var permissionAction = ""
    private var requestedDeviceId: Int? = null
    /** When the DAC was last seen being plugged in; null for one attached since before Shift looked. */
    private var attachedAtMs: Long? = null
    private val declined = HashSet<Int>()
    private val descriptors = HashMap<Int, ByteArray>()
    private var resumedActivityRef: WeakReference<Activity>? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingPrompt: Runnable? = null

    /** A DAC was attached, detached, granted or refused: whatever is playing should decide again. */
    @Volatile var onChanged: (() -> Unit)? = null

    /** Told when a device goes away, so an open stream on it stops at once. */
    @Volatile var onDetached: ((Int) -> Unit)? = null

    internal fun applicationContext(): Context? = appContext

    /** Pure policy deciding whether to issue a new `UsbManager.requestPermission` call. */
    internal fun shouldRequestPermission(
        deviceId: Int,
        hasPermission: Boolean,
        appOpen: Boolean,
        declinedIds: Set<Int>,
        requestedDeviceId: Int?,
        force: Boolean,
    ): Boolean = when {
        // Not open: the next resume asks instead, so a game is never interrupted.
        hasPermission || !appOpen -> false
        force -> true
        else -> deviceId !in declinedIds && requestedDeviceId != deviceId
    }

    /** How long to wait before asking about a DAC plugged in [sinceAttachMs] ago, or null when that was not seen. */
    internal fun promptDelay(sinceAttachMs: Long?): Long =
        if (sinceAttachMs == null) PROMPT_GRACE_MS else maxOf(PROMPT_GRACE_MS, ATTACH_SETTLE_MS - sinceAttachMs)

    /** Whether access is being asked for, or is about to be. */
    val awaitingAnswer: Boolean
        @Synchronized get() = requestedDeviceId != null || pendingPrompt != null

    private fun cancelPendingPromptLocked() {
        pendingPrompt?.let { mainHandler.removeCallbacks(it) }
        pendingPrompt = null
    }

    private fun currentForegroundActivity(): Activity? {
        val activity = resumedActivityRef?.get() ?: return null
        return if (!activity.isFinishing && !activity.isDestroyed) activity else null
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            @Suppress("DEPRECATION")
            val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE) ?: return
            when (intent.action) {
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    synchronized(this@UsbDirectDevices) {
                        descriptors.remove(device.deviceId)
                        declined.remove(device.deviceId)
                        if (requestedDeviceId == device.deviceId) requestedDeviceId = null
                    }
                    onDetached?.invoke(device.deviceId)
                    onChanged?.invoke()
                }
                UsbManager.ACTION_USB_DEVICE_ATTACHED -> {
                    synchronized(this@UsbDirectDevices) {
                        declined.remove(device.deviceId)
                        if (requestedDeviceId == device.deviceId) requestedDeviceId = null
                        if (isAudioPlaybackDevice(device)) {
                            // The wait starts over: a prompt already due was timed for an earlier attach.
                            attachedAtMs = SystemClock.elapsedRealtime()
                            cancelPendingPromptLocked()
                        }
                    }
                    // Always notify observers so BitPerfectOutput and OutputTriggers see the new DAC.
                    onChanged?.invoke()
                    if (manager(context)?.hasPermission(device) != true) schedulePermissionRequest()
                }
                permissionAction -> {
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    synchronized(this@UsbDirectDevices) {
                        if (requestedDeviceId == device.deviceId) requestedDeviceId = null
                        // A prompt already due is left alone: a DAC that dropped off closes its own
                        // dialog as refused, just as the one it came back as is waiting to be asked.
                        if (granted) declined.remove(device.deviceId) else declined.add(device.deviceId)
                    }
                    Log.i(TAG, "USB permission for ${device.productName}: $granted")
                    // A refusal too: a song waiting for the answer goes on through Android's output.
                    onChanged?.invoke()
                }
            }
        }
    }

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        val app = context.applicationContext
        appContext = app
        permissionAction = "${app.packageName}.USB_AUDIO_PERMISSION"
        val filter = IntentFilter(permissionAction).apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            app.registerReceiver(receiver, filter)
        }
    }

    fun manager(context: Context): UsbManager? = context.getSystemService(UsbManager::class.java)

    /** Whether [device] looks like a USB Audio playback device (filtering out capture-only mics/webcams). */
    fun isAudioPlaybackDevice(device: UsbDevice): Boolean {
        var hasAudioStreaming = false
        var hasIsoOut = false
        var hasIsoIn = false
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass != UsbConstants.USB_CLASS_AUDIO || iface.interfaceSubclass != 2) continue
            hasAudioStreaming = true
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                if (ep.type != UsbConstants.USB_ENDPOINT_XFER_ISOC) continue
                if (ep.direction == UsbConstants.USB_DIR_OUT) hasIsoOut = true else hasIsoIn = true
            }
        }
        return hasAudioStreaming && (hasIsoOut || !hasIsoIn)
    }

    private fun hasIsoOutAudioEndpoint(device: UsbDevice): Boolean {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass != UsbConstants.USB_CLASS_AUDIO || iface.interfaceSubclass != 2) continue
            for (e in 0 until iface.endpointCount) {
                val ep = iface.getEndpoint(e)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_ISOC && ep.direction == UsbConstants.USB_DIR_OUT) {
                    return true
                }
            }
        }
        return false
    }

    /** The first attached device with a USB Audio playback streaming interface, by device id. */
    fun audioDevice(manager: UsbManager): UsbDevice? {
        val candidates = runCatching { manager.deviceList.values }.getOrDefault(emptyList())
            .sortedBy { it.deviceId }
            .filter(::isAudioPlaybackDevice)
        return candidates.firstOrNull(::hasIsoOutAudioEndpoint) ?: candidates.firstOrNull()
    }

    /**
     * Asks for the attached DAC shortly, if Shift is open; otherwise the next resume does. Debounced:
     * a prompt already due is kept. What is attached, granted or declined is read when it comes due,
     * and one that comes due with Shift no longer open is dropped.
     */
    @Synchronized
    fun schedulePermissionRequest() {
        if (AppSettings.effectiveBitPerfectMode() != BitPerfectMode.USB_DIRECT) return
        if (pendingPrompt != null || currentForegroundActivity() == null) return
        val task = Runnable {
            synchronized(this@UsbDirectDevices) { pendingPrompt = null }
            if (AppSettings.effectiveBitPerfectMode() == BitPerfectMode.USB_DIRECT) requestPermission()
        }
        pendingPrompt = task
        mainHandler.postDelayed(task, promptDelay(attachedAtMs?.let { SystemClock.elapsedRealtime() - it }))
    }

    /**
     * Asks Android for permission to the attached DAC, once per attachment unless [force] is true,
     * and only from a Shift screen that is up. [force] while there is none lets the next resume ask.
     */
    @Synchronized
    fun requestPermission(force: Boolean = false) {
        val activity = currentForegroundActivity()
        val context: Context = activity ?: appContext ?: return
        val manager = manager(context) ?: return
        val device = audioDevice(manager) ?: return
        if (force) {
            declined.remove(device.deviceId)
            if (requestedDeviceId == device.deviceId) requestedDeviceId = null
        }
        if (!shouldRequestPermission(
                deviceId = device.deviceId,
                hasPermission = manager.hasPermission(device),
                appOpen = activity != null,
                declinedIds = declined,
                requestedDeviceId = requestedDeviceId,
                force = force,
            )
        ) return
        // The answer comes back to [receiver].
        init(context)
        cancelPendingPromptLocked()
        requestedDeviceId = device.deviceId
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val intent = PendingIntent.getBroadcast(
            context,
            device.deviceId,
            Intent(permissionAction).setPackage(context.packageName),
            flags,
        )
        runCatching { manager.requestPermission(device, intent) }
            .onFailure {
                requestedDeviceId = null
                Log.w(TAG, "USB permission request failed", it)
            }
    }

    /** The DAC's descriptors, read once per attachment; null without permission. */
    @Synchronized
    fun rawDescriptors(manager: UsbManager, device: UsbDevice): ByteArray? {
        descriptors[device.deviceId]?.let { return it }
        if (!manager.hasPermission(device)) return null
        val connection = runCatching { manager.openDevice(device) }.getOrNull() ?: return null
        return try {
            connection.rawDescriptors?.also { descriptors[device.deviceId] = it }
        } finally {
            connection.close()
        }
    }

    /**
     * Follows which Shift screen is up, and asks for a USB DAC whenever one comes up while Direct
     * USB is on, without touching MainActivity.
     */
    fun installForegroundPrompt(app: Application) {
        app.registerActivityLifecycleCallbacks(
            object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) {
                    synchronized(this@UsbDirectDevices) {
                        resumedActivityRef = WeakReference(activity)
                    }
                    if (AppSettings.effectiveBitPerfectMode() == BitPerfectMode.USB_DIRECT) {
                        init(activity)
                        schedulePermissionRequest()
                    }
                }
                override fun onActivityCreated(a: Activity, s: Bundle?) = Unit
                override fun onActivityStarted(a: Activity) = Unit
                override fun onActivityPaused(a: Activity) {
                    synchronized(this@UsbDirectDevices) {
                        if (resumedActivityRef?.get() === a) resumedActivityRef = null
                    }
                }
                override fun onActivityStopped(a: Activity) = Unit
                override fun onActivitySaveInstanceState(a: Activity, o: Bundle) = Unit
                override fun onActivityDestroyed(a: Activity) = Unit
            },
        )
    }
}
