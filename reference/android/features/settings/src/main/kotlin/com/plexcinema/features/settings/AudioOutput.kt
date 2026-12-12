package com.plexcinema.features.settings

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import com.plexcinema.core.common.AppText
import kotlinx.coroutines.delay

/** Fire OS: wireless Echo speakers as TV output (Alexa Home Theater). Not an Android constant. */
private const val TYPE_FIRE_OS_ECHO = 31

/** Name of the output Android really routes media to right now. */
@Composable
internal fun rememberAudioOutputLabel(): String = produceState("…") {
    var track: AudioTrack? = null
    val device = try {
        // The route is only known for a playing track, so play a moment of silence.
        track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setBufferSizeInBytes(19_200)
            .build()
        track.play()
        track.write(ByteArray(19_200), 0, 19_200, AudioTrack.WRITE_NON_BLOCKING)
        delay(500)
        track.routedDevice
    } catch (e: IllegalStateException) {
        null
    } catch (e: UnsupportedOperationException) {
        null
    } finally {
        track?.release()
    }
    value = audioOutputLabel(device?.type, device?.productName?.toString().orEmpty(), device?.encodings ?: IntArray(0))
}.value

internal fun audioOutputLabel(type: Int?, name: String, encodings: IntArray): String = when (type) {
    TYPE_FIRE_OS_ECHO -> AppText.pick("Echo-Lautsprecher (Alexa Heimkino)", "Echo speakers (Alexa Home Theater)")
    AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> {
        val format = when {
            AudioFormat.ENCODING_E_AC3_JOC in encodings -> "Dolby Atmos"
            AudioFormat.ENCODING_E_AC3 in encodings -> "Dolby Digital Plus"
            AudioFormat.ENCODING_AC3 in encodings -> "Dolby Digital"
            else -> "Stereo"
        }
        AppText.pick("Fernseher oder Receiver über HDMI · $format", "TV or receiver via HDMI · $format")
    }
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
    AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER ->
        listOf("Bluetooth", name).filter { it.isNotBlank() }.joinToString(" · ")
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_LINE_ANALOG ->
        AppText.pick("Kopfhörer oder Kabelanschluss", "Headphones or wired output")
    AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET ->
        listOf("USB", name).filter { it.isNotBlank() }.joinToString(" · ")
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AppText.pick("Eingebaute Lautsprecher", "Built-in speakers")
    else -> AppText.pick("Nicht erkannt", "Not detected")
}
