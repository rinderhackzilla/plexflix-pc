package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlaybackPlan
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.VideoQualityPreference

/**
 * Hybrider PlaybackPlanner gemäß ADR-003:
 * Unterscheidet zwischen Direct Play, Direct Stream und Transcode auf Basis
 * realer Medieninformationen (PMS) und Geräte-Capabilities.
 * Für M6.1 wird gezielt der Direct-Play-Pfad priorisiert.
 */
object PlaybackPlanner {

    private val directPlayContainers = setOf("mp4", "mkv", "mov", "webm", "m4v", "ts", "mpegts")
    private val directPlayVideoCodecs = setOf("h264", "avc", "hevc", "h265", "vp9", "av1")
    private val directPlayAudioCodecs = setOf("aac", "ac3", "eac3", "mp3", "opus", "flac", "pcm")
    private val directStreamAudioOnlyCodecs = setOf("truehd", "dts", "dca", "dtshd")

    fun plan(
        part: PlexMediaPartInfo,
        caps: DeviceCapabilities? = null,
        qualityPreference: VideoQualityPreference = VideoQualityPreference.ORIGINAL
    ): PlaybackPlan {
        val basePlan = planBase(part, caps)
        if (qualityPreference == VideoQualityPreference.ORIGINAL || basePlan.mode == PlaybackMode.TRANSCODE) {
            return basePlan
        }

        val maxHeight = qualityPreference.maxHeight ?: return basePlan
        val maxBitrateKbps = qualityPreference.maxBitrateKbps ?: return basePlan
        val sourceHeight = part.videoHeight ?: parseResolutionHeight(part.videoResolution)
        val sourceBitrateKbps = part.videoBitrateKbps

        val fitsHeight = sourceHeight != null && sourceHeight <= maxHeight
        val fitsBitrate = sourceBitrateKbps != null && sourceBitrateKbps <= maxBitrateKbps

        if (fitsHeight && fitsBitrate) {
            return basePlan
        }

        val sourceSummary = listOfNotNull(
            sourceHeight?.let { "${it}p" } ?: part.videoResolution?.let { it },
            sourceBitrateKbps?.let { "${it} kbps" }
        ).joinToString(" / ").ifBlank { AppText.pick("unbekannte Quelldaten", "unknown source data") }

        return PlaybackPlan(
            mode = PlaybackMode.TRANSCODE,
            reason = AppText.pick("Qualitätslimit '${qualityPreference.displayName}' aktiv (Quelle: $sourceSummary) → Transcoding.", "Quality limit '${qualityPreference.displayName}' active (source: $sourceSummary) → Transcoding."),
            directPlaySupported = false
        )
    }

    internal fun parseResolutionHeight(raw: String?): Int? {
        val norm = raw?.trim()?.lowercase().orEmpty()
        if (norm.isEmpty()) return null
        if (norm == "4k" || norm == "2160" || norm == "2160p") return 2160
        if (norm == "sd") return 480
        return norm.removeSuffix("p").toIntOrNull()
    }

    private fun planBase(part: PlexMediaPartInfo, caps: DeviceCapabilities?): PlaybackPlan {
        val container = part.container?.lowercase()?.trim().orEmpty()
        val video = part.videoCodec?.lowercase()?.trim().orEmpty()
        val audio = part.audioCodec?.lowercase()?.trim().orEmpty()

        val videoSupported = video.isEmpty() || video in directPlayVideoCodecs
        if (!videoSupported) {
            return PlaybackPlan(
                mode = PlaybackMode.TRANSCODE,
                reason = AppText.pick("Video-Codec '${part.videoCodec}' erfordert Transcoding.", "Video codec '${part.videoCodec}' requires transcoding."),
                directPlaySupported = false
            )
        }

        val unsupportedProfileReason = checkUnsupportedVideoProfile(
            videoCodec = video,
            profile = part.videoProfile,
            bitDepth = part.videoBitDepth,
            chromaSubsampling = part.videoChromaSubsampling
        )
        if (unsupportedProfileReason != null) {
            return PlaybackPlan(
                mode = PlaybackMode.TRANSCODE,
                reason = unsupportedProfileReason,
                directPlaySupported = false
            )
        }

        val containerSupported = container.isEmpty() || container in directPlayContainers
        val audioSupported = audio.isEmpty() || audio in directPlayAudioCodecs

        if (audio in directStreamAudioOnlyCodecs) {
            return PlaybackPlan(
                mode = PlaybackMode.DIRECT_STREAM,
                reason = AppText.pick("Audio-Codec '${part.audioCodec}' wird auf Fire TV / Echo Studio per Direct Stream angepasst (Video bleibt Direct).", "Audio codec '${part.audioCodec}' is adapted for Fire TV / Echo Studio via Direct Stream (video stays direct)."),
                directPlaySupported = false
            )
        }

        if (!containerSupported || !audioSupported) {
            return PlaybackPlan(
                mode = PlaybackMode.DIRECT_STREAM,
                reason = AppText.pick("Container '${part.container}' oder Audio '${part.audioCodec}' erfordert Direct Stream.", "Container '${part.container}' or audio '${part.audioCodec}' requires Direct Stream."),
                directPlaySupported = false
            )
        }

        val hdrNote = if (part.hasDolbyVision && caps != null && caps.hdrTypes.none { it.contains("Dolby Vision", ignoreCase = true) }) {
            AppText.pick(" (Hinweis: TV meldet kein Dolby Vision – HDR-Fallback aktiv)", " (note: TV reports no Dolby Vision – HDR fallback active)")
        } else {
            ""
        }

        return PlaybackPlan(
            mode = PlaybackMode.DIRECT_PLAY,
            reason = AppText.pick("Direct Play geeignet (${part.videoCodec ?: "?"}/${part.audioCodec ?: "?"}/${part.container ?: "?"})$hdrNote.", "Direct Play suitable (${part.videoCodec ?: "?"}/${part.audioCodec ?: "?"}/${part.container ?: "?"})$hdrNote."),
            directPlaySupported = true
        )
    }

    /**
     * Prüft bekannte Hardware-Decoder-Grenzen (verifiziert auf Fire TV Stick 4K Max / MT8696):
     * - HEVC: Hardware-Decoder unterstützt nur Main (8-Bit 4:2:0) & Main 10 (10-Bit 4:2:0),
     *   kein HEVC RExt / Profile 4 (4:2:2, 4:4:4, 12-Bit).
     * - H.264: Hardware-Decoder unterstützt nur 8-Bit 4:2:0 (kein Hi10P / High 10 / 4:2:2 / 4:4:4).
     */
    internal fun checkUnsupportedVideoProfile(
        videoCodec: String,
        profile: String?,
        bitDepth: Int?,
        chromaSubsampling: String?
    ): String? {
        val normProfile = profile?.lowercase()?.trim().orEmpty()
        val normChroma = chromaSubsampling?.lowercase()?.trim().orEmpty()
        val non420Chroma = normChroma.isNotEmpty() && normChroma != "4:2:0"

        if (videoCodec in setOf("hevc", "h265")) {
            val isRextProfile = normProfile.contains("rext") ||
                normProfile.contains("4:2:2") ||
                normProfile.contains("4:4:4") ||
                normProfile.contains("12") ||
                normProfile == "4"
            if (isRextProfile || non420Chroma || (bitDepth != null && bitDepth > 10)) {
                return AppText.pick("HEVC-Profil '${profile ?: "?"}' (${bitDepth ?: "?"}-Bit, ${chromaSubsampling ?: "?"}) wird vom Hardware-Decoder nicht unterstützt → Transcoding.", "HEVC profile '${profile ?: "?"}' (${bitDepth ?: "?"}-bit, ${chromaSubsampling ?: "?"}) is not supported by the hardware decoder → Transcoding.")
            }
        }

        if (videoCodec in setOf("h264", "avc")) {
            val isHi10OrNon420 = normProfile.contains("high 10") ||
                normProfile.contains("hi10") ||
                normProfile.contains("4:2:2") ||
                normProfile.contains("4:4:4")
            if (isHi10OrNon420 || non420Chroma || (bitDepth != null && bitDepth > 8)) {
                return AppText.pick("H.264-Profil '${profile ?: "?"}' (${bitDepth ?: "?"}-Bit, ${chromaSubsampling ?: "?"}) wird vom Hardware-Decoder nicht unterstützt → Transcoding.", "H.264 profile '${profile ?: "?"}' (${bitDepth ?: "?"}-bit, ${chromaSubsampling ?: "?"}) is not supported by the hardware decoder → Transcoding.")
            }
        }
        return null
    }
}
