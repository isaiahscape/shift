package app.shift.player.playback.audio.bitperfect.usb

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import app.shift.player.playback.audio.bitperfect.BitPerfectOutput
import dev.usbdac.DacCapabilities
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

/** Whether the DAC has a volume of its own. */
internal sealed interface DacVolumeInfo {
    /** [minDb] and [maxDb] are null until the DAC has been opened once. */
    data class Own(val minDb: Double? = null, val maxDb: Double? = null) : DacVolumeInfo
    data object None : DacVolumeInfo
}

/** What the attached DAC says it is. Whatever it has not said yet is null or empty. */
internal data class DacInfo(
    val name: String,
    val maker: String?,
    /** Vendor and product, as `35d8:011d`. */
    val usbId: String,
    /** The USB Audio Class version: `1.0`, `2.0` or `3.0`. */
    val audioClass: String?,
    val sampleRatesHz: List<Int>,
    val bitDepths: List<Int>,
    val volume: DacVolumeInfo?,
    /** The only DAC attached, so an output Android names must be this one. */
    val only: Boolean,
)

/** What a DAC answered when Direct USB opened it: more than Android tells. */
internal data class DacFacts(val sampleRatesHz: List<Int>, val bitDepths: List<Int>, val volume: DacVolumeInfo) {
    companion object {
        fun of(capabilities: DacCapabilities) = DacFacts(
            sampleRatesHz = capabilities.pcmSampleRates,
            bitDepths = capabilities.pcmBitDepths,
            volume = capabilities.volume?.let { DacVolumeInfo.Own(it.minDb, it.maxDb) } ?: DacVolumeInfo.None,
        )
    }
}

/**
 * The attached USB DAC, for showing. Never an identity to save anything under: that stays with the
 * raw names the DAC and Android give. The serial number is never shown.
 */
internal object ConnectedDac {
    /** A longer maker is a company's full name, which would push the product out of a one-line row. */
    private const val MAX_MAKER_CHARS = 16

    private val _info = MutableStateFlow<DacInfo?>(null)
    val info: StateFlow<DacInfo?> = _info.asStateFlow()

    private val executor = Executors.newSingleThreadExecutor {
        Thread(it, "Shift-DAC-info").apply { isDaemon = true }
    }

    /** What [DacFacts] an attached device gave, by its id, which lasts as long as it stays attached. */
    @Volatile private var opened: Pair<Int, DacFacts>? = null

    /** Direct USB opened [deviceId]. */
    fun onOpened(context: Context, deviceId: Int, facts: DacFacts) {
        opened = deviceId to facts
        refresh(context)
    }

    /** Reads the DAC again, off the calling thread and in order. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        executor.execute { _info.value = runCatching { read(app) }.getOrNull() }
    }

    /** The name to show for a USB output that Android calls [androidName]. */
    fun nameFor(androidName: String): String {
        val known = _info.value
        // Asked for before the first reading is done, right after a plug: the name alone is quick to get.
        val name = if (known != null) known.name.takeIf { known.only } else onlyName()
        return name ?: androidName
    }

    private fun onlyName(): String? = runCatching {
        UsbDirectDevices.applicationContext()?.let(UsbDirectDevices::manager)?.deviceList?.values
            ?.filter(UsbDirectDevices::isAudioPlaybackDevice)?.singleOrNull()?.let(::nameOf)
    }.getOrNull()

    fun nameOf(device: UsbDevice): String? = displayName(device.manufacturerName, device.productName)

    /** The maker and the product in the DAC's own spelling, the maker once; null when it gives no product. */
    internal fun displayName(maker: String?, product: String?): String? {
        val name = tidy(product) ?: return null
        val brand = tidy(maker)?.takeIf { it.length <= MAX_MAKER_CHARS } ?: return name
        return if (name.contains(brand, ignoreCase = true)) name else "$brand $name"
    }

    private fun tidy(text: String?): String? =
        text?.filter { it >= ' ' }?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }

    /** From the protocol number of the DAC's audio interfaces. */
    internal fun audioClass(protocol: Int?): String? = when (protocol) {
        0x00 -> "1.0"
        0x20 -> "2.0"
        0x30 -> "3.0"
        else -> null
    }

    /** The depths behind Android's encodings; float says nothing about the DAC. */
    internal fun depthsOf(encodings: List<Int>): List<Int> = encodings.mapNotNull {
        when (it) {
            AudioFormat.ENCODING_PCM_16BIT -> 16
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
            AudioFormat.ENCODING_PCM_32BIT -> 32
            else -> null
        }
    }.distinct().sorted()

    internal fun playbackDepths(raw: ByteArray): List<Int> = runCatching { UsbDescriptors.parse(raw) }.getOrNull()
        ?.alternates.orEmpty()
        .filter { alternate -> alternate.pcm && alternate.endpoints.any { it.address and 0x80 == 0 } }
        .map { it.bits }.filter { it > 0 }.distinct().sorted()

    /** Puts the sources together: what the DAC answered itself comes before what Android tells. */
    internal fun describe(
        maker: String?,
        product: String?,
        usbId: String,
        protocol: Int?,
        only: Boolean,
        facts: DacFacts?,
        descriptorDepths: List<Int>,
        androidRates: List<Int>,
        androidDepths: List<Int>,
        ownVolume: Boolean?,
    ) = DacInfo(
        name = displayName(maker, product) ?: "USB DAC",
        maker = tidy(maker),
        usbId = usbId,
        audioClass = audioClass(protocol),
        sampleRatesHz = (facts?.sampleRatesHz?.takeIf { it.isNotEmpty() } ?: androidRates)
            .filter { it > 0 }.distinct().sorted(),
        bitDepths = facts?.bitDepths?.takeIf { it.isNotEmpty() }?.distinct()?.sorted()
            ?: descriptorDepths.ifEmpty { androidDepths },
        volume = facts?.volume ?: when (ownVolume) {
            true -> DacVolumeInfo.Own()
            false -> DacVolumeInfo.None
            null -> null
        },
        only = only,
    )

    private fun read(context: Context): DacInfo? {
        val manager = UsbDirectDevices.manager(context) ?: return null
        val device = UsbDirectDevices.audioDevice(manager)
        if (device == null) {
            opened = null
            return null
        }
        val only = manager.deviceList.values.count(UsbDirectDevices::isAudioPlaybackDevice) == 1
        val output = context.getSystemService(AudioManager::class.java)
            ?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            ?.filter { it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET }
            ?.takeIf { only }?.firstOrNull()
        return describe(
            maker = device.manufacturerName,
            product = device.productName,
            usbId = "${UsbDescriptors.hex4(device.vendorId)}:${UsbDescriptors.hex4(device.productId)}",
            protocol = audioProtocol(device),
            only = only,
            facts = opened?.takeIf { it.first == device.deviceId }?.second,
            descriptorDepths = UsbDirectDevices.rawDescriptors(manager, device)?.let(::playbackDepths).orEmpty(),
            androidRates = output?.sampleRates?.toList().orEmpty(),
            androidDepths = depthsOf(output?.encodings?.toList().orEmpty()),
            ownVolume = BitPerfectOutput.ownVolumeKnown(context, device),
        )
    }

    /** The streaming interface that plays, or the first audio one. */
    private fun audioProtocol(device: UsbDevice): Int? {
        val audio = (0 until device.interfaceCount).map(device::getInterface)
            .filter { it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == 2 }
        val plays = audio.firstOrNull { face ->
            (0 until face.endpointCount).any { face.getEndpoint(it).direction == UsbConstants.USB_DIR_OUT }
        }
        return (plays ?: audio.firstOrNull())?.interfaceProtocol
    }
}
