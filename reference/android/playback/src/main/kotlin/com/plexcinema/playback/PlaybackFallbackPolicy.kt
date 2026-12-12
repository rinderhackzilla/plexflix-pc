package com.plexcinema.playback

import com.plexcinema.core.common.AppText
import androidx.media3.common.PlaybackException
import com.plexcinema.domain.model.PlaybackMode

data class FallbackDecision(
    val nextMode: PlaybackMode,
    val reason: String
)

/**
 * Entscheidet bei Media3-Decoder-/Container-Fehlern über einen automatischen,
 * schleifengeschützten Fallback (`DIRECT_PLAY → DIRECT_STREAM → TRANSCODE`) gemäß M6.3 AP1.
 *
 * Netzwerk-, Auth- und DRM-Fehler lösen niemals einen Transcode-Fallback aus.
 */
object PlaybackFallbackPolicy {

    private val audioFallbackCodes = setOf(
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED
    )

    @androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
    private val decoderAndContainerFallbackCodes = setOf(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_RESOURCES_RECLAIMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
        PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED
    )

    fun decide(
        currentMode: PlaybackMode,
        errorCode: Int,
        attemptedModes: Set<PlaybackMode>
    ): FallbackDecision? {
        if (currentMode == PlaybackMode.TRANSCODE) return null

        val isAudioError = errorCode in audioFallbackCodes
        val isDecoderOrContainerError = errorCode in decoderAndContainerFallbackCodes
        if (!isAudioError && !isDecoderOrContainerError) {
            // IO-/Netzwerk-/Timeout-/DRM-Fehler -> normale Fehlerkarte mit "Erneut versuchen"
            return null
        }

        val tried = attemptedModes + currentMode
        return when (currentMode) {
            PlaybackMode.DIRECT_PLAY -> when {
                PlaybackMode.DIRECT_STREAM !in tried -> FallbackDecision(
                    nextMode = PlaybackMode.DIRECT_STREAM,
                    reason = if (isAudioError) {
                        AppText.pick("Automatischer Fallback: Audio-Decoder-/Ausgabefehler im Direct Play → Direct Stream", "Automatic fallback: audio decoder/output error in Direct Play → Direct Stream")
                    } else {
                        AppText.pick("Automatischer Fallback: Decoder-/Containerfehler im Direct Play → Direct Stream", "Automatic fallback: decoder/container error in Direct Play → Direct Stream")
                    }
                )
                PlaybackMode.TRANSCODE !in tried -> FallbackDecision(
                    nextMode = PlaybackMode.TRANSCODE,
                    reason = AppText.pick("Automatischer Fallback: Direct Stream bereits versucht → Transcoding", "Automatic fallback: Direct Stream already tried → Transcoding")
                )
                else -> null
            }
            PlaybackMode.DIRECT_STREAM -> {
                if (PlaybackMode.TRANSCODE !in tried) {
                    FallbackDecision(
                        nextMode = PlaybackMode.TRANSCODE,
                        reason = if (isAudioError) {
                            AppText.pick("Automatischer Fallback: Audio-Fehler im Direct Stream → Transcoding", "Automatic fallback: audio error in Direct Stream → Transcoding")
                        } else {
                            AppText.pick("Automatischer Fallback: Video-/Decoderfehler im Direct Stream → Transcoding", "Automatic fallback: video/decoder error in Direct Stream → Transcoding")
                        }
                    )
                } else {
                    null
                }
            }
            PlaybackMode.TRANSCODE -> null
        }
    }
}
