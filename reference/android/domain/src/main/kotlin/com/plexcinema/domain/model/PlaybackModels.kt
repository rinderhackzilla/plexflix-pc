package com.plexcinema.domain.model

import com.plexcinema.core.common.AppText

enum class PlaybackMode {
    DIRECT_PLAY,
    DIRECT_STREAM,
    TRANSCODE
}

enum class VideoQualityPreference(
    val id: String,
    private val displayNameDe: String,
    private val displayNameEn: String,
    private val descriptionDe: String,
    private val descriptionEn: String,
    val maxBitrateKbps: Int?,
    val maxHeight: Int?,
    val plexResolution: String?
) {
    ORIGINAL(
        id = "original",
        displayNameDe = "Original",
        displayNameEn = "Original",
        descriptionDe = "Unveränderte Originalqualität (Direct Play bevorzugt)",
        descriptionEn = "Unchanged original quality (Direct Play preferred)",
        maxBitrateKbps = null,
        maxHeight = null,
        plexResolution = null
    ),
    P1080_12M(
        id = "1080p_12m",
        displayNameDe = "1080p (12 Mbit/s)",
        displayNameEn = "1080p (12 Mbps)",
        descriptionDe = "Begrenzt Transcoding auf maximal 1080p / 12 Mbit/s",
        descriptionEn = "Limits transcoding to 1080p / 12 Mbps",
        maxBitrateKbps = 12_000,
        maxHeight = 1080,
        plexResolution = "1920x1080"
    ),
    P720_8M(
        id = "720p_8m",
        displayNameDe = "720p (8 Mbit/s)",
        displayNameEn = "720p (8 Mbps)",
        descriptionDe = "Begrenzt Transcoding auf maximal 720p / 8 Mbit/s",
        descriptionEn = "Limits transcoding to 720p / 8 Mbps",
        maxBitrateKbps = 8_000,
        maxHeight = 720,
        plexResolution = "1280x720"
    ),
    P720_4M(
        id = "720p_4m",
        displayNameDe = "720p (4 Mbit/s)",
        displayNameEn = "720p (4 Mbps)",
        descriptionDe = "Begrenzt Transcoding auf maximal 720p / 4 Mbit/s",
        descriptionEn = "Limits transcoding to 720p / 4 Mbps",
        maxBitrateKbps = 4_000,
        maxHeight = 720,
        plexResolution = "1280x720"
    ),
    P480_2M(
        id = "480p_2m",
        displayNameDe = "480p (2 Mbit/s)",
        displayNameEn = "480p (2 Mbps)",
        descriptionDe = "Begrenzt Transcoding auf maximal 480p / 2 Mbit/s",
        descriptionEn = "Limits transcoding to 480p / 2 Mbps",
        maxBitrateKbps = 2_000,
        maxHeight = 480,
        plexResolution = "854x480"
    );

    val displayName: String get() = AppText.pick(displayNameDe, displayNameEn)

    val description: String get() = AppText.pick(descriptionDe, descriptionEn)

    companion object {
        fun fromId(id: String?): VideoQualityPreference =
            entries.firstOrNull { it.id == id } ?: ORIGINAL
    }
}

enum class PlexMarkerType { INTRO, CREDITS, UNKNOWN }

/** PMS marker offsets are media-relative milliseconds. Marker IDs are not unique. */
data class PlexMediaMarker(
    val id: String? = null,
    val type: PlexMarkerType = PlexMarkerType.UNKNOWN,
    val startTimeOffsetMs: Long,
    val endTimeOffsetMs: Long,
    val isFinal: Boolean? = null
)

/** PLAY-008: Plex chapter (`Chapter[]` with `includeChapters=1`), media-relative milliseconds. */
data class PlexChapter(
    val index: Int,
    val startTimeOffsetMs: Long,
    val endTimeOffsetMs: Long? = null,
    val title: String? = null
)

/**
 * Externe Sidecar-Untertitelspur aus Plex-`Part.Stream[]` (`streamType == 3` mit nicht-leerem `key`).
 * Eingebettete Untertitel haben `key == null` und werden direkt von Media3 aus dem Container gelesen.
 */
data class PlexExternalSubtitle(
    val id: String,
    val key: String,
    val codec: String,
    val languageCode: String? = null,
    val displayTitle: String,
    val isForced: Boolean = false,
    val isSelected: Boolean = false
)

data class PlexAudioStreamInfo(
    val id: Long = 0L,
    val codec: String? = null,
    val profile: String? = null,
    val channels: Int? = null,
    val channelLayout: String? = null,
    val bitrateKbps: Int? = null,
    val language: String? = null,
    val languageCode: String? = null,
    val displayTitle: String? = null,
    val isDefault: Boolean = false,
    val isSelected: Boolean = false
)

data class PlexMediaPartInfo(
    val ratingKey: String,
    val title: String,
    val subtitle: String? = null,
    val partId: String,
    val partKey: String,
    val container: String? = null,
    val videoCodec: String? = null,
    val videoProfile: String? = null,
    val videoBitDepth: Int? = null,
    val videoChromaSubsampling: String? = null,
    val videoResolution: String? = null,
    val videoBitrateKbps: Int? = null,
    val videoWidth: Int? = null,
    val videoHeight: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val durationMs: Long = 0L,
    val viewOffsetMs: Long = 0L,
    val hasHdr10: Boolean = false,
    val hasDolbyVision: Boolean = false,
    val externalSubtitles: List<PlexExternalSubtitle> = emptyList(),
    val audioStreams: List<PlexAudioStreamInfo> = emptyList(),
    val originalLanguageCode: String? = null,
    val logoUrl: String? = null,
    val parentSeriesRatingKey: String? = null,
    /** PLAY-001: true only when Plex reports `type=episode`; movies never carry episode labels, whatever their numbers say. */
    val isEpisode: Boolean = false,
    val episodeDisplayLine: String? = null,
    val markers: List<PlexMediaMarker> = emptyList(),
    /** PLAY-008: chapters sorted by start, empty when the file has none. */
    val chapters: List<PlexChapter> = emptyList(),
    /** PLAY-007.4: Metazeile im OSD (`S1 · E3`, Film `2012 · 12 Min · Genre`). */
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val year: Int? = null,
    val genres: List<String> = emptyList()
)

data class NextEpisodeInfo(
    val ratingKey: String,
    val seriesRatingKey: String,
    val seriesTitle: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val episodeTitle: String,
    val overview: String? = null,
    val artworkUrl: String? = null,
    val logoUrl: String? = null,
    val durationMinutes: Int? = null,
    /** PLAY-007: eigenes Episodenbild (368 × 207 px) ohne Fallback auf das Serien-Backdrop. */
    val episodeImageUrl: String? = null
)

/** PLAY-007: chronologische Nachbarn der laufenden Folge für die OSD-Buttons ⏮ / ⏭. */
data class AdjacentEpisodes(
    val previous: NextEpisodeInfo? = null,
    val next: NextEpisodeInfo? = null
)

data class PlaybackPlan(
    val mode: PlaybackMode,
    val reason: String,
    val directPlaySupported: Boolean
)

data class PlexPlaybackSessionInfo(
    val sessionId: String,
    val mediaRef: MediaRef,
    val title: String,
    val subtitle: String? = null,
    val streamUrl: String,
    val requestHeaders: Map<String, String>,
    val mode: PlaybackMode,
    val durationMs: Long,
    val startPositionMs: Long,
    val partInfo: PlexMediaPartInfo,
    val decisionCode: Int? = null,
    val decisionDetail: String = "",
    val externalSubtitleUrls: Map<String, String> = emptyMap(),
    val logoUrl: String? = null,
    val episodeDisplayLine: String? = null,
    val requestedQuality: VideoQualityPreference = VideoQualityPreference.ORIGINAL
)

/**
 * Reale Wiedergabesitzung, wie sie der Plex Media Server unter GET /status/sessions meldet.
 * Keine Schätzwerte: fehlende Felder bleiben null und werden in der Diagnose als "nicht ermittelt" gezeigt.
 */
data class PlexServerSessionSnapshot(
    val verifiedMode: PlaybackMode?,
    val partDecision: String? = null,
    val videoDecision: String? = null,
    val audioDecision: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val isTranscoding: Boolean = false,
    val transcodeReason: String? = null,
    val playerState: String? = null,
    val sessionLocation: String? = null
)

/**
 * Kombiniertes Diagnosemodell für den separaten Entwicklerdiagnose-Bereich (ADR-010).
 * Enthält bewusst weder Tokens noch Session-IDs.
 */
data class PlaybackDiagnosticsSnapshot(
    val title: String = "",
    val ratingKey: String = "",
    val plannedMode: PlaybackMode = PlaybackMode.DIRECT_PLAY,
    val planReason: String = "",
    val decisionDetail: String = "",
    val streamSummary: String = "",
    val startPositionMs: Long = 0L,
    val videoDecoderName: String? = null,
    val audioDecoderName: String? = null,
    val videoFormatSummary: String? = null,
    val audioFormatSummary: String? = null,
    val droppedFrames: Int = 0,
    val serverSession: PlexServerSessionSnapshot? = null,
    val serverVerificationNote: String = AppText.pick("nicht ermittelt", "not determined"),
    val lastSyncEvent: String = AppText.pick("ausstehend", "pending"),
    val lastErrorSummary: String? = null
)
