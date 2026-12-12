package com.plexcinema.integrations.plex

import com.plexcinema.core.common.AppText
import com.plexcinema.core.common.AppDispatchers
import com.plexcinema.core.common.AppError
import com.plexcinema.core.common.AppLogger
import com.plexcinema.core.common.AppResult
import com.plexcinema.core.common.SecretRedactor
import com.plexcinema.domain.model.MediaRef
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexAudioStreamInfo
import com.plexcinema.domain.model.PlexExternalSubtitle
import com.plexcinema.domain.model.PlexMediaPartInfo
import com.plexcinema.domain.model.PlexMediaMarker
import com.plexcinema.domain.model.PlexMarkerType
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.PlexServerSessionSnapshot
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.usecase.LogoCandidate
import com.plexcinema.domain.usecase.LogoSelector
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder

@Serializable
private data class PlaybackMetadataWrapperDto(
    @SerialName("MediaContainer")
    val mediaContainer: PlaybackMetadataContainerDto? = null
)

@Serializable
private data class PlaybackMetadataContainerDto(
    val generalDecisionCode: Int? = null,
    val generalDecisionText: String? = null,
    val directPlayDecisionCode: Int? = null,
    val directPlayDecisionText: String? = null,
    val transcodeDecisionCode: Int? = null,
    val transcodeDecisionText: String? = null,
    @SerialName("Metadata")
    val metadata: List<PlaybackItemDto> = emptyList()
)

@Serializable
private data class PlaybackTagDto(
    val tag: String = ""
)

@Serializable
private data class PlaybackItemDto(
    val ratingKey: String = "",
    val title: String = "",
    val type: String? = null,
    val grandparentTitle: String? = null,
    val grandparentRatingKey: String? = null,
    val parentIndex: Int? = null,
    val index: Int? = null,
    val duration: Long? = null,
    val viewOffset: Long? = null,
    val year: Int? = null,
    @SerialName("Genre")
    val genres: List<PlaybackTagDto> = emptyList(),
    /** PMS emits a singleton object for one marker and an array for multiple markers. */
    @SerialName("Marker")
    val markers: JsonElement? = null,
    /** PLAY-008: like markers, a singleton object or an array. */
    @SerialName("Chapter")
    val chapters: JsonElement? = null,
    @SerialName("Media")
    val media: List<PlaybackMediaDto> = emptyList(),
    @SerialName("Image")
    val images: List<PlaybackImageDto> = emptyList(),
    @SerialName("Player")
    val player: PlaybackSessionPlayerDto? = null,
    @SerialName("Session")
    val session: PlaybackSessionInfoDto? = null,
    @SerialName("TranscodeSession")
    val transcodeSession: PlaybackTranscodeSessionDto? = null
)

@Serializable
private data class PlaybackMarkerDto(
    val id: String? = null,
    val type: String? = null,
    val startTimeOffset: Long? = null,
    val endTimeOffset: Long? = null,
    @SerialName("final") val finalMarker: Boolean? = null
)

@Serializable
private data class PlaybackImageDto(
    val type: String? = null,
    val url: String? = null
)

@Serializable
private data class PlaybackSessionPlayerDto(
    val machineIdentifier: String? = null,
    val product: String? = null,
    val state: String? = null
)

@Serializable
private data class PlaybackSessionInfoDto(
    val id: String? = null,
    val location: String? = null
)

@Serializable
private data class PlaybackTranscodeSessionDto(
    val key: String? = null,
    val videoDecision: String? = null,
    val audioDecision: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val sourceVideoCodec: String? = null,
    val sourceAudioCodec: String? = null,
    val audioChannels: Int? = null,
    val transcodeHwRequested: Boolean? = null,
    val transcodeHwFullPipeline: Boolean? = null
)

@Serializable
private data class PlaybackMediaDto(
    val container: String? = null,
    val videoCodec: String? = null,
    val videoProfile: String? = null,
    val videoResolution: String? = null,
    val bitrate: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val audioCodec: String? = null,
    val audioChannels: Int? = null,
    val duration: Long? = null,
    @SerialName("Part")
    val parts: List<PlaybackPartDto> = emptyList()
)

@Serializable
private data class PlaybackPartDto(
    val id: Long = 0L,
    val key: String = "",
    val container: String? = null,
    val decision: String? = null,
    val duration: Long? = null,
    @SerialName("Stream")
    val streams: List<PlaybackStreamDto> = emptyList()
)

@Serializable
private data class PlaybackStreamDto(
    val id: Long = 0L,
    val streamType: Int = 0,
    val key: String? = null,
    val codec: String? = null,
    val profile: String? = null,
    val bitDepth: Int? = null,
    val chromaSubsampling: String? = null,
    val decision: String? = null,
    val selected: Boolean = false,
    val default: Boolean = false,
    val forced: Boolean = false,
    val channels: Int? = null,
    val audioChannelLayout: String? = null,
    val bitrate: Int? = null,
    val width: Int? = null,
    val height: Int? = null,
    val language: String? = null,
    val languageCode: String? = null,
    val displayTitle: String? = null,
    val colorTrc: String? = null,
    @SerialName("DOVIPresent")
    val doviPresent: Boolean = false
)

data class PlexDecisionResult(
    val generalDecisionCode: Int? = null,
    val generalDecisionText: String? = null,
    val directPlayDecisionCode: Int?,
    val directPlayDecisionText: String?,
    val transcodeDecisionCode: Int?,
    val transcodeDecisionText: String?,
    val resolvedPartKey: String?
)

/**
 * Offizielle Plex-PMS-Playback-Endpunkte (HTTPS-only, X-Plex-Token ausschließlich im Header):
 * - GET /library/metadata/{ratingKey}
 * - GET /video/:/transcode/universal/decision
 * - Direct Play Stream: GET {part.key} (mit X-Plex-Token Header via OkHttpDataSource)
 * - GET /:/timeline
 * - GET /video/:/transcode/universal/ping & /stop
 */
class PlexPlaybackApi(
    private val httpClient: OkHttpClient,
    private val dispatchers: AppDispatchers,
    private val logger: AppLogger,
    private val config: PlexClientConfig = PlexClientConfig()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    suspend fun fetchPlayableMediaPart(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<PlexMediaPartInfo> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = baseRequest("$cleanBase/library/metadata/$ratingKey?includeMarkers=1&includeChapters=1", clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Metadaten-Zugriff abgelehnt (HTTP ${resp.code}).", "Metadata access rejected (HTTP ${resp.code}).")))
                }
                if (resp.code == 404) {
                    return@withContext AppResult.Error(AppError.NotFound(AppText.pick("Medium #$ratingKey nicht gefunden.", "Item #$ratingKey not found.")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Metadaten-Abruf fehlgeschlagen (HTTP ${resp.code}).", "Metadata request failed (HTTP ${resp.code}).")))
                }
                val body = resp.body?.string().orEmpty()
                val wrapper = json.decodeFromString<PlaybackMetadataWrapperDto>(body)
                val item = wrapper.mediaContainer?.metadata?.firstOrNull()
                    ?: return@withContext AppResult.Error(AppError.NotFound(AppText.pick("Keine Medieninformationen für #$ratingKey.", "No media information for #$ratingKey.")))
                val media = item.media.firstOrNull()
                    ?: return@withContext AppResult.Error(AppError.NotFound(AppText.pick("Kein abspielbarer Media-Eintrag für '${item.title}'.", "No playable media entry for '${item.title}'.")))
                val part = media.parts.firstOrNull { it.key.isNotBlank() }
                    ?: return@withContext AppResult.Error(AppError.NotFound(AppText.pick("Kein abspielbarer Media-Part für '${item.title}'.", "No playable media part for '${item.title}'.")))

                val videoStream = part.streams.firstOrNull { it.streamType == 1 }
                val hasDovi = videoStream?.doviPresent == true
                val hasHdr10 = videoStream?.colorTrc.equals("smpte2084", ignoreCase = true) ||
                    videoStream?.colorTrc.equals("arib-std-b67", ignoreCase = true)

                val audioStreams = part.streams.mapNotNull { stream ->
                    if (stream.streamType != 2) return@mapNotNull null
                    PlexAudioStreamInfo(
                        id = stream.id,
                        codec = stream.codec?.trim()?.takeIf { it.isNotEmpty() },
                        profile = stream.profile?.trim()?.takeIf { it.isNotEmpty() },
                        channels = stream.channels?.takeIf { it > 0 },
                        channelLayout = stream.audioChannelLayout?.trim()?.takeIf { it.isNotEmpty() },
                        bitrateKbps = stream.bitrate?.takeIf { it > 0 },
                        language = stream.language?.trim()?.takeIf { it.isNotEmpty() },
                        languageCode = stream.languageCode?.trim()?.takeIf { it.isNotEmpty() },
                        displayTitle = stream.displayTitle?.trim()?.takeIf { it.isNotEmpty() },
                        isDefault = stream.default,
                        isSelected = stream.selected
                    )
                }
                val selectedAudioStream = audioStreams.firstOrNull { it.isSelected }
                    ?: audioStreams.firstOrNull { it.isDefault }
                    ?: audioStreams.firstOrNull()

                val externalSubtitles = part.streams.mapNotNull { stream ->
                    if (stream.streamType != 3) return@mapNotNull null
                    val rawKey = stream.key?.trim().orEmpty()
                    if (rawKey.isBlank()) return@mapNotNull null // eingebettete Spur -> Media3 liest direkt aus Container
                    val codec = stream.codec?.trim()?.lowercase().orEmpty()
                    if (codec !in SUPPORTED_SIDECAR_CODECS) return@mapNotNull null
                    val label = stream.displayTitle?.takeIf { it.isNotBlank() }
                        ?: stream.language?.takeIf { it.isNotBlank() }
                        ?: stream.languageCode?.uppercase()?.takeIf { it.isNotBlank() }
                        ?: "Untertitel (${codec.uppercase()})"
                    PlexExternalSubtitle(
                        id = if (stream.id > 0L) stream.id.toString() else rawKey,
                        key = rawKey,
                        codec = codec,
                        languageCode = stream.languageCode?.trim()?.takeIf { it.isNotBlank() },
                        displayTitle = label,
                        isForced = stream.forced,
                        isSelected = stream.selected
                    )
                }

                val durationMs = item.duration ?: media.duration ?: part.duration ?: 0L
                val markers = markerDtos(item.markers).mapNotNull { marker ->
                    val start = marker.startTimeOffset ?: return@mapNotNull null
                    val end = marker.endTimeOffset ?: return@mapNotNull null
                    if (start < 0L || end <= start) return@mapNotNull null
                    val clampedEnd = if (durationMs > 0L) end.coerceAtMost(durationMs) else end
                    if (clampedEnd <= start) return@mapNotNull null
                    PlexMediaMarker(
                        id = marker.id,
                        type = when (marker.type?.lowercase()) {
                            "intro" -> PlexMarkerType.INTRO
                            "credits" -> PlexMarkerType.CREDITS
                            else -> PlexMarkerType.UNKNOWN
                        },
                        startTimeOffsetMs = start,
                        endTimeOffsetMs = clampedEnd,
                        isFinal = marker.finalMarker
                    )
                }

                val chapters = chapterList(item.chapters, durationMs)

                val isEpisode = item.type.equals("episode", ignoreCase = true)
                val episodeCode = if (isEpisode && item.parentIndex != null && item.index != null) {
                    "S%02dE%02d".format(item.parentIndex, item.index)
                } else {
                    null
                }
                val episodeNumberCode = if (isEpisode && item.parentIndex != null && item.index != null) {
                    "S%02d · E%02d".format(item.parentIndex, item.index)
                } else {
                    null
                }
                val subtitle = listOfNotNull(
                    item.grandparentTitle?.takeIf { it.isNotBlank() },
                    episodeCode
                ).joinToString(" · ").takeIf { it.isNotBlank() }

                val episodeDisplayLine = if (isEpisode) {
                    listOfNotNull(
                        episodeNumberCode,
                        item.title.trim().takeIf { it.isNotEmpty() }
                    ).joinToString(" – ").takeIf { it.isNotBlank() }
                } else {
                    null
                }

                val logoCandidates = if (!isEpisode) {
                    item.images
                        .filter { it.type.equals("clearLogo", ignoreCase = true) }
                        .mapNotNull { img ->
                            val raw = img.url?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
                                ?: return@mapNotNull null
                            val resolved = when {
                                raw.startsWith("https://", ignoreCase = true) -> raw
                                raw.startsWith("http://", ignoreCase = true) -> null
                                else -> {
                                    val normalized = when {
                                        raw.startsWith("/") -> raw
                                        raw.startsWith("metadata://", ignoreCase = true) -> raw
                                        else -> "/$raw"
                                    }
                                    val encoded = URLEncoder.encode(normalized, "UTF-8")
                                    "$cleanBase/photo/:/transcode?width=640&height=240&minSize=1&upscale=1&url=$encoded"
                                }
                            } ?: return@mapNotNull null
                            LogoCandidate(url = resolved, isTransparentPng = true)
                        }
                } else {
                    emptyList()
                }
                val resolvedLogoUrl = LogoSelector.selectBest(logoCandidates)

                AppResult.Success(
                    PlexMediaPartInfo(
                        ratingKey = item.ratingKey.ifBlank { ratingKey },
                        title = item.title.ifBlank { "Film #$ratingKey" },
                        subtitle = subtitle,
                        partId = part.id.toString(),
                        partKey = part.key,
                        container = part.container ?: media.container,
                        videoCodec = media.videoCodec ?: videoStream?.codec,
                        videoProfile = videoStream?.profile ?: media.videoProfile,
                        videoBitDepth = videoStream?.bitDepth,
                        videoChromaSubsampling = videoStream?.chromaSubsampling,
                        videoResolution = media.videoResolution,
                        videoBitrateKbps = videoStream?.bitrate ?: media.bitrate,
                        videoWidth = videoStream?.width ?: media.width,
                        videoHeight = videoStream?.height ?: media.height,
                        audioCodec = media.audioCodec ?: selectedAudioStream?.codec,
                        audioChannels = media.audioChannels ?: selectedAudioStream?.channels,
                        durationMs = durationMs,
                        viewOffsetMs = item.viewOffset ?: 0L,
                        hasHdr10 = hasHdr10,
                        hasDolbyVision = hasDovi,
                        externalSubtitles = externalSubtitles,
                        audioStreams = audioStreams,
                        logoUrl = resolvedLogoUrl,
                        parentSeriesRatingKey = if (isEpisode) item.grandparentRatingKey?.trim()?.takeIf { it.isNotEmpty() } else null,
                        isEpisode = isEpisode,
                        episodeDisplayLine = episodeDisplayLine,
                        markers = markers,
                        chapters = chapters,
                        seasonNumber = if (isEpisode) item.parentIndex else null,
                        episodeNumber = if (isEpisode) item.index else null,
                        year = item.year,
                        genres = item.genres.map { it.tag.trim() }.filter { it.isNotEmpty() }
                    )
                )
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /library/metadata/$ratingKey", t))
        }
    }

    suspend fun requestPlaybackDecision(
        serverBaseUrl: String,
        ratingKey: String,
        sessionId: String,
        clientIdentifier: String,
        serverToken: String,
        mode: PlaybackMode = PlaybackMode.DIRECT_PLAY,
        qualityPreference: VideoQualityPreference = VideoQualityPreference.ORIGINAL
    ): AppResult<PlexDecisionResult> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val urlBuilder = "$cleanBase/video/:/transcode/universal/decision".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("hasMDE", "1")
            ?.addQueryParameter("path", "/library/metadata/$ratingKey")
            ?.addQueryParameter("mediaIndex", "0")
            ?.addQueryParameter("partIndex", "0")
            ?.addQueryParameter("fastSeek", "1")
            ?.addQueryParameter("session", sessionId)
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Decision-URL", "Invalid decision URL")))

        val extraHeaders = mutableMapOf<String, String>()
        when (mode) {
            PlaybackMode.DIRECT_PLAY -> {
                urlBuilder
                    .addQueryParameter("protocol", "http")
                    .addQueryParameter("directPlay", "1")
                    .addQueryParameter("directStream", "1")
                    .addQueryParameter("directStreamAudio", "1")
            }
            PlaybackMode.DIRECT_STREAM -> {
                urlBuilder
                    .addQueryParameter("protocol", "hls")
                    .addQueryParameter("directPlay", "0")
                    .addQueryParameter("directStream", "1")
                    .addQueryParameter("directStreamAudio", "0")
                    .addQueryParameter("location", "lan")
                    .addQueryParameter("audioBoost", "100")
                    .addQueryParameter("mediaBufferSize", "102400")
                    .addQueryParameter("autoAdjustQuality", "0")
                extraHeaders["X-Plex-Client-Profile-Name"] = "Generic"
                extraHeaders["X-Plex-Client-Profile-Extra"] = FIRE_TV_HLS_AUDIO_PROFILE_EXTRA
            }
            PlaybackMode.TRANSCODE -> {
                urlBuilder
                    .addQueryParameter("protocol", "hls")
                    .addQueryParameter("directPlay", "0")
                    .addQueryParameter("directStream", "0")
                    .addQueryParameter("directStreamAudio", "0")
                    .addQueryParameter("location", "lan")
                    .addQueryParameter("audioBoost", "100")
                    .addQueryParameter("mediaBufferSize", "102400")
                    .addQueryParameter("autoAdjustQuality", "0")
                appendTranscodeQualityParams(urlBuilder, qualityPreference)
                extraHeaders["X-Plex-Client-Profile-Name"] = "Generic"
                extraHeaders["X-Plex-Client-Profile-Extra"] = FIRE_TV_HLS_TRANSCODE_PROFILE_EXTRA
            }
        }

        val url = urlBuilder.build().toString()
        val req = baseRequest(url, clientIdentifier, serverToken, sessionId, extraHeaders)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Playback-Decision abgelehnt (HTTP ${resp.code}).", "Playback decision rejected (HTTP ${resp.code}).")))
                }
                if (!resp.isSuccessful) {
                    logger.w("PLEX_PLAYBACK", "Playback-Decision fehlgeschlagen: HTTP ${resp.code} (mode=$mode)")
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Playback-Decision fehlgeschlagen (HTTP ${resp.code}).", "Playback decision failed (HTTP ${resp.code}).")))
                }
                val body = resp.body?.string().orEmpty()
                val container = json.decodeFromString<PlaybackMetadataWrapperDto>(body).mediaContainer
                val resolvedPartKey = container?.metadata?.firstOrNull()?.media?.firstOrNull()?.parts?.firstOrNull()?.key
                    ?.takeIf { it.isNotBlank() }
                AppResult.Success(
                    PlexDecisionResult(
                        generalDecisionCode = container?.generalDecisionCode,
                        generalDecisionText = container?.generalDecisionText,
                        directPlayDecisionCode = container?.directPlayDecisionCode,
                        directPlayDecisionText = container?.directPlayDecisionText,
                        transcodeDecisionCode = container?.transcodeDecisionCode,
                        transcodeDecisionText = container?.transcodeDecisionText,
                        resolvedPartKey = resolvedPartKey
                    )
                )
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /video/:/transcode/universal/decision", t))
        }
    }

    fun buildDirectPlaySession(
        serverBaseUrl: String,
        serverId: String,
        sessionId: String,
        clientIdentifier: String,
        serverToken: String,
        partInfo: PlexMediaPartInfo,
        decision: PlexDecisionResult?,
        startPositionMs: Long = partInfo.viewOffsetMs.coerceIn(0L, (partInfo.durationMs - 5_000L).coerceAtLeast(0L)),
        qualityPreference: VideoQualityPreference = VideoQualityPreference.ORIGINAL
    ): PlexPlaybackSessionInfo {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val effectivePartKey = decision?.resolvedPartKey ?: partInfo.partKey
        val normalizedKey = if (effectivePartKey.startsWith("/")) effectivePartKey else "/$effectivePartKey"
        val streamUrl = "$cleanBase$normalizedKey"

        val headers = playbackHeaders(clientIdentifier, serverToken, sessionId)

        val detail = buildString {
            append("Direct Play")
            decision?.directPlayDecisionCode?.let { append(" (PMS Code $it") }
            decision?.directPlayDecisionText?.takeIf { it.isNotBlank() }?.let { append(": $it") }
            if (decision?.directPlayDecisionCode != null) append(")")
        }

        // Vollständige HTTPS-URLs für externe Sidecar-Untertitel ohne Token im Query-String (ADR-005 / ADR-010)
        val externalSubtitleUrls = partInfo.externalSubtitles.associate { sub ->
            val subPath = if (sub.key.startsWith("/")) sub.key else "/${sub.key}"
            sub.id to "$cleanBase$subPath"
        }

        return PlexPlaybackSessionInfo(
            sessionId = sessionId,
            mediaRef = MediaRef(serverId, partInfo.ratingKey),
            title = partInfo.title,
            subtitle = partInfo.subtitle,
            streamUrl = streamUrl,
            requestHeaders = headers,
            mode = PlaybackMode.DIRECT_PLAY,
            durationMs = partInfo.durationMs,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            partInfo = partInfo,
            decisionCode = decision?.directPlayDecisionCode,
            decisionDetail = detail,
            externalSubtitleUrls = externalSubtitleUrls,
            logoUrl = partInfo.logoUrl,
            episodeDisplayLine = partInfo.episodeDisplayLine,
            requestedQuality = qualityPreference
        )
    }

    /**
     * Erstellt eine offizielle Plex Universal-Transcoder HLS-Session für Direct Stream (z. B. DTS/TrueHD -> E-AC-3/AAC
     * bei unverändertem Video) oder vollständiges Transcoding. X-Plex-Token wird ausschließlich im Header gesendet.
     */
    fun buildTranscodeOrDirectStreamSession(
        serverBaseUrl: String,
        serverId: String,
        sessionId: String,
        clientIdentifier: String,
        serverToken: String,
        partInfo: PlexMediaPartInfo,
        mode: PlaybackMode,
        decision: PlexDecisionResult?,
        startPositionMs: Long,
        qualityPreference: VideoQualityPreference = VideoQualityPreference.ORIGINAL
    ): PlexPlaybackSessionInfo {
        val cleanBase = serverBaseUrl.trimEnd('/')
        val isDirectStream = mode == PlaybackMode.DIRECT_STREAM
        val profileExtra = if (isDirectStream) {
            FIRE_TV_HLS_AUDIO_PROFILE_EXTRA
        } else {
            FIRE_TV_HLS_TRANSCODE_PROFILE_EXTRA
        }

        val streamUrlBuilder = "$cleanBase/video/:/transcode/universal/start.m3u8".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("hasMDE", "1")
            ?.addQueryParameter("path", "/library/metadata/${partInfo.ratingKey}")
            ?.addQueryParameter("mediaIndex", "0")
            ?.addQueryParameter("partIndex", "0")
            ?.addQueryParameter("protocol", "hls")
            ?.addQueryParameter("fastSeek", "1")
            ?.addQueryParameter("directPlay", "0")
            ?.addQueryParameter("directStream", if (isDirectStream) "1" else "0")
            ?.addQueryParameter("directStreamAudio", "0")
            ?.addQueryParameter("location", "lan")
            ?.addQueryParameter("audioBoost", "100")
            ?.addQueryParameter("mediaBufferSize", "102400")
            ?.addQueryParameter("autoAdjustQuality", "0")
            ?.addQueryParameter("session", sessionId)
        if (!isDirectStream && streamUrlBuilder != null) {
            appendTranscodeQualityParams(streamUrlBuilder, qualityPreference)
        }
        val streamUrl = streamUrlBuilder
            ?.build()
            ?.toString()
            ?: "$cleanBase/video/:/transcode/universal/start.m3u8?path=/library/metadata/${partInfo.ratingKey}&protocol=hls&directPlay=0&session=$sessionId"

        val headers = playbackHeaders(clientIdentifier, serverToken, sessionId) + mapOf(
            "X-Plex-Client-Profile-Name" to "Generic",
            "X-Plex-Client-Profile-Extra" to profileExtra
        )
        val modeLabel = if (isDirectStream) "Direct Stream (Audio-Transcode)" else "Transcode"
        val detail = buildString {
            append(modeLabel)
            val code = decision?.transcodeDecisionCode ?: decision?.generalDecisionCode
            val text = decision?.transcodeDecisionText ?: decision?.generalDecisionText
            code?.let { append(" (PMS Code $it") }
            text?.takeIf { it.isNotBlank() }?.let { append(": $it") }
            if (code != null) append(")")
        }

        return PlexPlaybackSessionInfo(
            sessionId = sessionId,
            mediaRef = MediaRef(serverId, partInfo.ratingKey),
            title = partInfo.title,
            subtitle = partInfo.subtitle,
            streamUrl = streamUrl,
            requestHeaders = headers,
            mode = mode,
            durationMs = partInfo.durationMs,
            startPositionMs = startPositionMs.coerceAtLeast(0L),
            partInfo = partInfo,
            decisionCode = decision?.transcodeDecisionCode ?: decision?.generalDecisionCode,
            decisionDetail = detail,
            logoUrl = partInfo.logoUrl,
            episodeDisplayLine = partInfo.episodeDisplayLine,
            requestedQuality = qualityPreference
        )
    }

    private fun appendTranscodeQualityParams(
        urlBuilder: okhttp3.HttpUrl.Builder,
        qualityPreference: VideoQualityPreference
    ) {
        val maxBitrate = qualityPreference.maxBitrateKbps ?: return
        urlBuilder
            .addQueryParameter("maxVideoBitrate", maxBitrate.toString())
            .addQueryParameter("videoBitrate", maxBitrate.toString())
            .addQueryParameter("videoQuality", "100")
        qualityPreference.plexResolution?.let { res ->
            urlBuilder.addQueryParameter("videoResolution", res)
        }
    }

    private fun playbackHeaders(
        clientIdentifier: String,
        serverToken: String,
        sessionId: String
    ): Map<String, String> = mapOf(
        "X-Plex-Token" to serverToken,
        "X-Plex-Client-Identifier" to clientIdentifier,
        "X-Plex-Product" to config.product,
        "X-Plex-Version" to config.version,
        "X-Plex-Platform" to config.platform,
        "X-Plex-Device" to config.device,
        "X-Plex-Session-Identifier" to sessionId
    )

    suspend fun reportTimeline(
        serverBaseUrl: String,
        ratingKey: String,
        sessionId: String,
        state: String,
        positionMs: Long,
        durationMs: Long,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val url = "$cleanBase/:/timeline".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("ratingKey", ratingKey)
            ?.addQueryParameter("key", "/library/metadata/$ratingKey")
            ?.addQueryParameter("identifier", "com.plexapp.plugins.library")
            ?.addQueryParameter("state", state)
            ?.addQueryParameter("time", safePos.toString())
            ?.addQueryParameter("duration", safeDur.toString())
            ?.addQueryParameter("playbackTime", safePos.toString())
            ?.build()
            ?.toString()
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Timeline-URL", "Invalid timeline URL")))

        val req = baseRequest(url, clientIdentifier, serverToken, sessionId)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Timeline abgelehnt (HTTP ${resp.code}).", "Timeline rejected (HTTP ${resp.code}).")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Timeline fehlgeschlagen (HTTP ${resp.code}).", "Timeline failed (HTTP ${resp.code}).")))
                }
                AppResult.Success(Unit)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /:/timeline", t))
        }
    }

    suspend fun scrobble(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<Unit> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val url = "$cleanBase/:/scrobble".toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("key", ratingKey)
            ?.addQueryParameter("identifier", "com.plexapp.plugins.library")
            ?.build()
            ?.toString()
            ?: return@withContext AppResult.Error(AppError.Unknown(AppText.pick("Ungültige Scrobble-URL", "Invalid scrobble URL")))

        val req = baseRequest(url, clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Scrobble abgelehnt (HTTP ${resp.code}).", "Scrobble rejected (HTTP ${resp.code}).")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Scrobble fehlgeschlagen (HTTP ${resp.code}).", "Scrobble failed (HTTP ${resp.code}).")))
                }
                AppResult.Success(Unit)
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /:/scrobble", t))
        }
    }

    /**
     * Liest aktive Wiedergabesitzungen direkt vom PMS (GET /status/sessions),
     * um den realen Playback-Modus (Direct Play / Direct Stream / Transcoding),
     * Video-/Audio-Codecs und Transcode-Gründe ohne Annahmen zu verifizieren.
     */
    suspend fun fetchActiveServerSession(
        serverBaseUrl: String,
        ratingKey: String,
        clientIdentifier: String,
        serverToken: String
    ): AppResult<PlexServerSessionSnapshot?> = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) {
            return@withContext AppResult.Error(AppError.CleartextBlocked(cleanBase))
        }
        val req = baseRequest("$cleanBase/status/sessions", clientIdentifier, serverToken)
        try {
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    return@withContext AppResult.Error(AppError.Auth(AppText.pick("Session-Status abgelehnt (HTTP ${resp.code}).", "Session status rejected (HTTP ${resp.code}).")))
                }
                if (!resp.isSuccessful) {
                    return@withContext AppResult.Error(AppError.Network(AppText.pick("Session-Status fehlgeschlagen (HTTP ${resp.code}).", "Session status failed (HTTP ${resp.code}).")))
                }
                val body = resp.body?.string().orEmpty()
                val sessions = json.decodeFromString<PlaybackMetadataWrapperDto>(body)
                    .mediaContainer?.metadata.orEmpty()

                // Striktes Matching auf den eigenen Plexflix-Client (machineIdentifier) und das aktive Medium,
                // damit niemals eine fremde Wiedergabesitzung eines anderen Geräts in der Diagnose erscheint.
                val match = sessions.firstOrNull { item ->
                    item.ratingKey == ratingKey &&
                        item.player?.machineIdentifier.equals(clientIdentifier, ignoreCase = true)
                } ?: return@withContext AppResult.Success(null)

                val media = match.media.firstOrNull()
                val part = media?.parts?.firstOrNull()
                val videoStream = part?.streams?.firstOrNull { it.streamType == 1 && it.selected }
                    ?: part?.streams?.firstOrNull { it.streamType == 1 }
                val audioStream = part?.streams?.firstOrNull { it.streamType == 2 && it.selected }
                    ?: part?.streams?.firstOrNull { it.streamType == 2 }
                val tc = match.transcodeSession

                val videoDecision = tc?.videoDecision ?: videoStream?.decision ?: part?.decision
                val audioDecision = tc?.audioDecision ?: audioStream?.decision ?: part?.decision
                val partDecision = part?.decision

                val isVideoTranscode = videoDecision.equals("transcode", ignoreCase = true)
                val isAudioTranscode = audioDecision.equals("transcode", ignoreCase = true)
                val isTranscoding = tc != null && (isVideoTranscode || isAudioTranscode)

                val verifiedMode = when {
                    isVideoTranscode -> PlaybackMode.TRANSCODE
                    isAudioTranscode || partDecision.equals("copy", ignoreCase = true) ||
                        videoDecision.equals("copy", ignoreCase = true) -> PlaybackMode.DIRECT_STREAM
                    partDecision.equals("directplay", ignoreCase = true) ||
                        (videoDecision.equals("directplay", ignoreCase = true) &&
                            (audioDecision == null || audioDecision.equals("directplay", ignoreCase = true))) -> PlaybackMode.DIRECT_PLAY
                    else -> null
                }

                val transcodeReason = when {
                    tc != null && isVideoTranscode && isAudioTranscode ->
                        AppText.pick("Video (${tc.sourceVideoCodec ?: "?"} → ${tc.videoCodec ?: "?"}) & Audio (${tc.sourceAudioCodec ?: "?"} → ${tc.audioCodec ?: "?"}) werden transkodiert", "Video (${tc.sourceVideoCodec ?: "?"} → ${tc.videoCodec ?: "?"}) & audio (${tc.sourceAudioCodec ?: "?"} → ${tc.audioCodec ?: "?"}) are transcoded")
                    tc != null && isVideoTranscode ->
                        AppText.pick("Video wird transkodiert (${tc.sourceVideoCodec ?: "?"} → ${tc.videoCodec ?: "?"})", "Video is transcoded (${tc.sourceVideoCodec ?: "?"} → ${tc.videoCodec ?: "?"})")
                    tc != null && isAudioTranscode ->
                        AppText.pick("Audio wird transkodiert (${tc.sourceAudioCodec ?: "?"} → ${tc.audioCodec ?: "?"}), Video bleibt unverändert", "Audio is transcoded (${tc.sourceAudioCodec ?: "?"} → ${tc.audioCodec ?: "?"}), video stays unchanged")
                    else -> null
                }

                AppResult.Success(
                    PlexServerSessionSnapshot(
                        verifiedMode = verifiedMode,
                        partDecision = partDecision,
                        videoDecision = videoDecision,
                        audioDecision = audioDecision,
                        videoCodec = tc?.videoCodec ?: videoStream?.codec ?: media?.videoCodec,
                        audioCodec = tc?.audioCodec ?: audioStream?.codec ?: media?.audioCodec,
                        audioChannels = tc?.audioChannels ?: audioStream?.channels ?: media?.audioChannels,
                        isTranscoding = isTranscoding,
                        transcodeReason = transcodeReason,
                        playerState = match.player?.state,
                        sessionLocation = match.session?.location
                    )
                )
            }
        } catch (t: Throwable) {
            AppResult.Error(mapException("GET /status/sessions", t))
        }
    }

    suspend fun pingSession(
        serverBaseUrl: String,
        sessionId: String,
        clientIdentifier: String,
        serverToken: String
    ) = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) return@withContext
        val url = "$cleanBase/video/:/transcode/universal/ping?session=$sessionId"
        runCatching {
            httpClient.newCall(baseRequest(url, clientIdentifier, serverToken, sessionId)).execute().close()
        }
    }

    suspend fun stopSession(
        serverBaseUrl: String,
        sessionId: String,
        clientIdentifier: String,
        serverToken: String
    ) = withContext(dispatchers.io) {
        val cleanBase = serverBaseUrl.trimEnd('/')
        if (!cleanBase.startsWith("https://", ignoreCase = true)) return@withContext
        val url = "$cleanBase/video/:/transcode/universal/stop?session=$sessionId"
        runCatching {
            httpClient.newCall(baseRequest(url, clientIdentifier, serverToken, sessionId)).execute().close()
        }
    }

    private fun baseRequest(
        url: String,
        clientIdentifier: String,
        serverToken: String,
        sessionId: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ): Request = Request.Builder()
        .url(url)
        .header("Accept", "application/json")
        .header("X-Plex-Product", config.product)
        .header("X-Plex-Version", config.version)
        .header("X-Plex-Platform", config.platform)
        .header("X-Plex-Device", config.device)
        .header("X-Plex-Client-Identifier", clientIdentifier)
        .header("X-Plex-Token", serverToken)
        .apply {
            if (!sessionId.isNullOrBlank()) {
                header("X-Plex-Session-Identifier", sessionId)
            }
            extraHeaders.forEach { (k, v) -> header(k, v) }
        }
        .get()
        .build()

    /** PLAY-008: valid chapters inside the duration, sorted by start, duplicates by start dropped. */
    private fun chapterList(element: JsonElement?, durationMs: Long): List<com.plexcinema.domain.model.PlexChapter> {
        val objects = when (element) {
            is JsonArray -> element.mapNotNull { it as? JsonObject }
            is JsonObject -> listOf(element)
            else -> emptyList()
        }
        return objects.mapIndexedNotNull { i, obj ->
            fun primitive(name: String): JsonPrimitive? = obj[name] as? JsonPrimitive
            val start = primitive("startTimeOffset")?.longOrNull ?: return@mapIndexedNotNull null
            if (start < 0L || (durationMs > 0L && start >= durationMs)) return@mapIndexedNotNull null
            com.plexcinema.domain.model.PlexChapter(
                index = primitive("index")?.contentOrNull?.toIntOrNull() ?: (i + 1),
                startTimeOffsetMs = start,
                endTimeOffsetMs = primitive("endTimeOffset")?.longOrNull,
                title = primitive("tag")?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            )
        }.sortedBy { it.startTimeOffsetMs }.distinctBy { it.startTimeOffsetMs }
    }

    private fun markerDtos(element: JsonElement?): List<PlaybackMarkerDto> = when (element) {
        is JsonArray -> element.mapNotNull(::markerDto)
        is JsonObject -> listOfNotNull(markerDto(element))
        else -> emptyList()
    }

    private fun markerDto(element: JsonElement): PlaybackMarkerDto? {
        val marker = element as? JsonObject ?: return null
        fun primitive(name: String): JsonPrimitive? = marker[name] as? JsonPrimitive
        val start = primitive("startTimeOffset")?.longOrNull
        val end = primitive("endTimeOffset")?.longOrNull
        return PlaybackMarkerDto(
            id = primitive("id")?.contentOrNull,
            type = primitive("type")?.contentOrNull,
            startTimeOffset = start,
            endTimeOffset = end,
            finalMarker = primitive("final")?.booleanOrNull
                ?: primitive("final")?.contentOrNull?.let { it == "1" || it.equals("true", ignoreCase = true) }
        )
    }

    private fun mapException(opLabel: String, t: Throwable): AppError {
        val safeMsg = SecretRedactor.redactUrlOrText(t.message ?: t::class.simpleName.orEmpty())
        logger.w("PLEX_PLAYBACK", "$opLabel Fehler: ${t::class.simpleName} - $safeMsg")
        return when {
            t::class.simpleName == "CleartextBlockedException" -> AppError.CleartextBlocked(safeMsg)
            t is IOException -> AppError.Network(AppText.pick("$opLabel Netzwerk-/TLS-Fehler: $safeMsg", "$opLabel network/TLS error: $safeMsg"), t)
            else -> AppError.Unknown(AppText.pick("$opLabel Antwortfehler: $safeMsg", "$opLabel response error: $safeMsg"), t)
        }
    }

    companion object {
        private val SUPPORTED_SIDECAR_CODECS = setOf("srt", "subrip", "vtt", "webvtt", "ass", "ssa", "ttml")

        // Offizielles Plex Client-Profile-Extra für Fire TV + Amazon Home Theater (DD+ / AC-3 / AAC Ziel-Audio)
        internal const val FIRE_TV_HLS_AUDIO_PROFILE_EXTRA =
            "add-transcode-target(type=videoProfile&context=streaming&protocol=hls&container=mpegts&videoCodec=h264,hevc&audioCodec=eac3,ac3,aac&replace=true)"
        internal const val FIRE_TV_HLS_TRANSCODE_PROFILE_EXTRA =
            "add-transcode-target(type=videoProfile&context=streaming&protocol=hls&container=mpegts&videoCodec=h264&audioCodec=eac3,ac3,aac&replace=true)"
    }
}
