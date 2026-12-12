package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Tracks
import com.plexcinema.domain.model.PlexAudioStreamInfo
import java.util.Locale

data class AudioTrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val languageLabel: String,
    val codecLabel: String?,
    val channelLabel: String?,
    val extraLabel: String?,
    val isSelected: Boolean,
    val isSupported: Boolean,
    val languageCode: String? = null,
    val bitrateKbps: Int? = null,
    val isDefault: Boolean = false
) {
    val displayTitle: String
        get() = listOfNotNull(
            languageLabel,
            extraLabel?.takeIf { it.isNotBlank() && !it.equals(languageLabel, ignoreCase = true) }
        ).joinToString(" · ")

    val displayDetails: String
        get() = listOfNotNull(
            codecLabel,
            channelLabel,
            bitrateKbps?.takeIf { it > 0 }?.let { PlaybackTrackMapper.formatBitrate(it) },
            if (isDefault && !isSelected) AppText.pick("Standard", "Default") else null
        ).joinToString(" · ")
}

data class SubtitleTrackOption(
    val id: String,
    val groupIndex: Int,
    val trackIndex: Int,
    val languageLabel: String,
    val formatLabel: String?,
    val extraLabel: String?,
    val isSelected: Boolean,
    val isSupported: Boolean,
    val isForced: Boolean = false
) {
    val displayTitle: String
        get() = listOfNotNull(
            languageLabel,
            extraLabel?.takeIf { it.isNotBlank() && !it.equals(languageLabel, ignoreCase = true) },
            if (isForced) "Forced" else null
        ).joinToString(" · ")
}

object PlaybackTrackMapper {

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    fun extractAudioTracks(
        tracks: Tracks,
        plexAudioStreams: List<PlexAudioStreamInfo> = emptyList()
    ): List<AudioTrackOption> {
        val result = mutableListOf<AudioTrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                result += mapAudioTrackFormat(
                    groupIndex = groupIndex,
                    trackIndex = trackIndex,
                    language = format.language,
                    sampleMimeType = format.sampleMimeType,
                    codecs = format.codecs,
                    channelCount = format.channelCount,
                    bitrateBps = format.bitrate,
                    selectionFlags = format.selectionFlags,
                    label = format.label,
                    isSelected = group.isTrackSelected(trackIndex),
                    isSupported = group.isTrackSupported(trackIndex),
                    plexAudioStreams = plexAudioStreams
                )
            }
        }
        return result
    }

    internal fun mapAudioTrackFormat(
        groupIndex: Int,
        trackIndex: Int,
        language: String?,
        sampleMimeType: String?,
        codecs: String?,
        channelCount: Int,
        bitrateBps: Int,
        selectionFlags: Int,
        label: String?,
        isSelected: Boolean,
        isSupported: Boolean,
        plexAudioStreams: List<PlexAudioStreamInfo> = emptyList()
    ): AudioTrackOption {
        val langLabel = formatLanguage(language)
        val codecLabel = formatAudioCodec(sampleMimeType, codecs)
        val channelLabel = formatChannels(channelCount)
        val formatBitrateKbps = bitrateBps.takeIf { it > 0 && it != Format.NO_VALUE }?.div(1000)
        val matchedPlex = findMatchingPlexStream(
            plexStreams = plexAudioStreams,
            languageCode = language,
            channelCount = channelCount,
            codecLabel = codecLabel
        )
        val isDefault = (selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0 ||
            (matchedPlex?.isDefault == true)
        return AudioTrackOption(
            id = "audio-$groupIndex-$trackIndex",
            groupIndex = groupIndex,
            trackIndex = trackIndex,
            languageLabel = langLabel,
            codecLabel = codecLabel,
            channelLabel = matchedPlex?.channelLayout ?: channelLabel,
            extraLabel = label?.trim()?.takeIf { it.isNotBlank() } ?: matchedPlex?.displayTitle,
            isSelected = isSelected,
            isSupported = isSupported,
            languageCode = normalizeLanguageCode(language ?: matchedPlex?.languageCode),
            bitrateKbps = formatBitrateKbps ?: matchedPlex?.bitrateKbps,
            isDefault = isDefault
        )
    }

    internal fun normalizeLanguageCode(code: String?): String? {
        val clean = code?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() && it != "und" } ?: return null
        return when (clean) {
            "ger", "deu", "de" -> "de"
            "eng", "en" -> "en"
            "fre", "fra", "fr" -> "fr"
            "spa", "es" -> "es"
            "ita", "it" -> "it"
            "jpn", "ja" -> "ja"
            "kor", "ko" -> "ko"
            "tur", "tr" -> "tr"
            "pol", "pl" -> "pl"
            "rus", "ru" -> "ru"
            "por", "pt" -> "pt"
            "dut", "nld", "nl" -> "nl"
            else -> clean.substringBefore('-')
        }
    }

    private fun findMatchingPlexStream(
        plexStreams: List<PlexAudioStreamInfo>,
        languageCode: String?,
        channelCount: Int,
        codecLabel: String?
    ): PlexAudioStreamInfo? {
        if (plexStreams.isEmpty()) return null
        val normLang = normalizeLanguageCode(languageCode)
        return plexStreams.firstOrNull { stream ->
            val streamLang = normalizeLanguageCode(stream.languageCode ?: stream.language)
            val langOk = normLang == null || streamLang == null || normLang == streamLang
            val chOk = channelCount <= 0 || stream.channels == null || stream.channels == channelCount
            val codecOk = codecLabel == null || stream.codec == null ||
                codecLabel.contains(stream.codec!!, ignoreCase = true) ||
                (stream.codec.equals("eac3", true) && codecLabel.contains("Dolby", true)) ||
                (stream.codec.equals("ac3", true) && codecLabel.contains("Dolby", true))
            langOk && chOk && codecOk
        }
    }

    fun extractSubtitleTracks(tracks: Tracks): List<SubtitleTrackOption> {
        val result = mutableListOf<SubtitleTrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_TEXT) return@forEachIndexed
            for (trackIndex in 0 until group.length) {
                val format = group.getTrackFormat(trackIndex)
                val supported = group.isTrackSupported(trackIndex)
                val selected = group.isTrackSelected(trackIndex)
                val isForced = (format.selectionFlags and C.SELECTION_FLAG_FORCED) != 0
                result += SubtitleTrackOption(
                    id = "sub-$groupIndex-$trackIndex",
                    groupIndex = groupIndex,
                    trackIndex = trackIndex,
                    languageLabel = formatLanguage(format.language),
                    formatLabel = formatSubtitleCodec(format.sampleMimeType, format.codecs),
                    extraLabel = format.label?.trim()?.takeIf { it.isNotBlank() },
                    isSelected = selected,
                    isSupported = supported,
                    isForced = isForced
                )
            }
        }
        return result
    }

    fun formatLanguage(code: String?, displayLocale: Locale = if (AppText.english) Locale.ENGLISH else Locale.GERMAN): String {
        val clean = code?.trim()?.takeIf { it.isNotBlank() && !it.equals("und", ignoreCase = true) }
            ?: return AppText.pick("Unbekannte Sprache", "Unknown language")
        val normalized = when (clean.lowercase(Locale.ROOT)) {
            "ger", "deu", "de" -> "de"
            "eng", "en" -> "en"
            "fre", "fra", "fr" -> "fr"
            "spa", "es" -> "es"
            "ita", "it" -> "it"
            "jpn", "ja" -> "ja"
            "kor", "ko" -> "ko"
            "tur", "tr" -> "tr"
            "pol", "pl" -> "pl"
            "rus", "ru" -> "ru"
            "por", "pt" -> "pt"
            "dut", "nld", "nl" -> "nl"
            else -> clean
        }
        val locale = Locale.forLanguageTag(normalized)
        val display = locale.getDisplayLanguage(displayLocale)
        return if (display.isNotBlank() && !display.equals(normalized, ignoreCase = true)) {
            display.replaceFirstChar { it.titlecase(displayLocale) }
        } else {
            clean.uppercase(Locale.ROOT)
        }
    }

    fun formatAudioCodec(mimeType: String?, codecs: String?): String? {
        val m = mimeType?.lowercase(Locale.ROOT).orEmpty()
        val c = codecs?.lowercase(Locale.ROOT).orEmpty()
        return when {
            m.contains("eac3-joc") || c.contains("ec+3") -> "Dolby Atmos (DD+)"
            m.contains("eac3") || c.contains("ec-3") -> "Dolby Digital Plus"
            m.contains("ac3") || c.contains("ac-3") -> "Dolby Digital"
            m.contains("ac4") -> "Dolby AC-4"
            m.contains("true-hd") || m.contains("truehd") -> "Dolby TrueHD"
            m.contains("dts-hd") || c.contains("dtsh") -> "DTS-HD"
            m.contains("dts") || c.contains("dts") -> "DTS"
            m.contains("mp4a") || m.contains("aac") -> "AAC"
            m.contains("opus") -> "Opus"
            m.contains("flac") -> "FLAC"
            m.contains("mpeg") || m.contains("mp3") -> "MP3"
            m.contains("raw") || m.contains("pcm") -> "PCM"
            m.isNotBlank() -> m.substringAfter('/').uppercase(Locale.ROOT)
            c.isNotBlank() -> c.uppercase(Locale.ROOT)
            else -> null
        }
    }

    fun formatChannels(channelCount: Int): String? {
        return when (channelCount) {
            Format.NO_VALUE, 0 -> null
            1 -> "1.0 Mono"
            2 -> "2.0 Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${channelCount}ch"
        }
    }

    fun formatBitrate(kbps: Int): String? {
        if (kbps <= 0) return null
        return if (kbps >= 1000) {
            String.format(Locale.US, "%.1f Mbps", kbps / 1000f)
        } else {
            "$kbps kbps"
        }
    }

    fun formatSubtitleCodec(mimeType: String?, codecs: String?): String? {
        val m = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            m.contains("subrip") -> "SRT"
            m.contains("vtt") -> "WebVTT"
            m.contains("ssa") || m.contains("ass") -> "ASS/SSA"
            m.contains("pgs") -> "PGS"
            m.contains("vobsub") -> "VobSub"
            m.contains("ttml") -> "TTML"
            m.contains("cea-608") -> "CEA-608"
            m.contains("cea-708") -> "CEA-708"
            m.isNotBlank() -> m.substringAfter('/').uppercase(Locale.ROOT)
            !codecs.isNullOrBlank() -> codecs.uppercase(Locale.ROOT)
            else -> null
        }
    }
}
