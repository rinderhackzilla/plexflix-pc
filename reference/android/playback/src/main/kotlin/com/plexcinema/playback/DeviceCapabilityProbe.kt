package com.plexcinema.playback

import android.content.Context
import android.hardware.display.DisplayManager
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodecList
import android.os.Build
import android.view.Display

data class DeviceCapabilities(
    val model: String,
    val sdkInt: Int,
    val hdrTypes: List<String>,
    val audioEncodings: List<String>,
    val videoDecoders: List<String>
)

/**
 * Rein lesende Erkennung realer Geräte- und Sink-Fähigkeiten (Basis für ADR-003 & Hardware-Spike).
 * Keine eigene Player-Abstraktionsschicht über Media3 (ADR-002).
 */
class DeviceCapabilityProbe(private val context: Context) {

    fun probe(): DeviceCapabilities {
        val hdrTypes = readHdrTypes()
        val audioEncodings = readAudioEncodings()
        val decoders = readHardwareVideoDecoders()

        return DeviceCapabilities(
            model = "${Build.MANUFACTURER} ${Build.MODEL}",
            sdkInt = Build.VERSION.SDK_INT,
            hdrTypes = hdrTypes,
            audioEncodings = audioEncodings,
            videoDecoders = decoders
        )
    }

    private fun readHdrTypes(): List<String> {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return emptyList()
        val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return emptyList()
        val caps = display.hdrCapabilities ?: return emptyList()
        val result = mutableListOf<String>()
        for (type in caps.supportedHdrTypes) {
            when (type) {
                Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> result += "Dolby Vision"
                Display.HdrCapabilities.HDR_TYPE_HDR10 -> result += "HDR10"
                Display.HdrCapabilities.HDR_TYPE_HLG -> result += "HLG"
                else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
                    type == Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS
                ) {
                    result += "HDR10+"
                }
            }
        }
        return result.distinct()
    }

    private fun readAudioEncodings(): List<String> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val encodings = linkedSetOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            outputs.forEach { device: AudioDeviceInfo ->
                device.encodings.forEach { enc ->
                    encodings += mapEncodingName(enc)
                }
            }
        }
        return if (encodings.isEmpty()) listOf("API < 30: detaillierte Encodings via ADB/AudioCapabilities prüfen") else encodings.toList()
    }

    private fun mapEncodingName(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_AC3 -> "Dolby Digital (AC-3)"
        AudioFormat.ENCODING_E_AC3 -> "Dolby Digital Plus (E-AC-3)"
        AudioFormat.ENCODING_DTS -> "DTS"
        AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
        AudioFormat.ENCODING_DOLBY_TRUEHD -> "Dolby TrueHD"
        else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && encoding == AudioFormat.ENCODING_E_AC3_JOC) {
            "Dolby Atmos (E-AC-3 JOC)"
        } else {
            "Encoding($encoding)"
        }
    }

    private fun readHardwareVideoDecoders(): List<String> {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        return list
            .filter { !it.isEncoder && it.supportedTypes.any { t -> t.startsWith("video/") } }
            .map { info ->
                val types = info.supportedTypes.filter { it.startsWith("video/") }.joinToString(",")
                "${info.name} [$types]"
            }
            .distinct()
            .take(12)
    }
}
