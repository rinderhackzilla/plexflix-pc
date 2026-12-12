package com.plexcinema.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3MediaItem
import androidx.media3.common.MimeTypes
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexPlaybackSessionInfo

/**
 * Erzeugt Media3-`SubtitleConfiguration`-Einträge für externe Plex-Sidecar-Untertitel (M6.3 AP2).
 *
 * Hinweis zu HLS (`DIRECT_STREAM` / `TRANSCODE`): Sidecar-Dateien werden vorerst gezielt nur im
 * `DIRECT_PLAY` an Media3 angehängt, um mögliche PTS-Zeitversätze bei PMS-HLS-Segmenten zu vermeiden.
 */
object SidecarSubtitleMapper {

    fun mimeTypeForCodec(codec: String): String? = when (codec.trim().lowercase()) {
        "srt", "subrip" -> MimeTypes.APPLICATION_SUBRIP
        "vtt", "webvtt" -> MimeTypes.TEXT_VTT
        "ass", "ssa" -> MimeTypes.TEXT_SSA
        "ttml" -> MimeTypes.APPLICATION_TTML
        else -> null
    }

    fun toSubtitleConfigurations(sessionInfo: PlexPlaybackSessionInfo): List<Media3MediaItem.SubtitleConfiguration> {
        if (sessionInfo.mode != PlaybackMode.DIRECT_PLAY) return emptyList()
        if (sessionInfo.partInfo.externalSubtitles.isEmpty()) return emptyList()

        return sessionInfo.partInfo.externalSubtitles.mapNotNull { sub ->
            val url = sessionInfo.externalSubtitleUrls[sub.id]?.takeIf { it.startsWith("https://", ignoreCase = true) }
                ?: return@mapNotNull null
            val mimeType = mimeTypeForCodec(sub.codec) ?: return@mapNotNull null
            val selectionFlags = if (sub.isForced) C.SELECTION_FLAG_FORCED else 0
            val label = if (sub.displayTitle.contains("Extern", ignoreCase = true)) {
                sub.displayTitle
            } else {
                "${sub.displayTitle} (Extern)"
            }
            Media3MediaItem.SubtitleConfiguration.Builder(Uri.parse(url))
                .setId("ext_${sub.id}")
                .setMimeType(mimeType)
                .setLanguage(sub.languageCode)
                .setLabel(label)
                .setSelectionFlags(selectionFlags)
                .build()
        }
    }
}
