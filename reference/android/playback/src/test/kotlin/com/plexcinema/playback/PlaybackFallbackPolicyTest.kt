package com.plexcinema.playback

import androidx.media3.common.PlaybackException
import com.plexcinema.domain.model.PlaybackMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackFallbackPolicyTest {

    @Test
    fun `audio track error in DIRECT_PLAY falls back to DIRECT_STREAM`() {
        val decision = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_PLAY,
            errorCode = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY)
        )
        assertNotNull(decision)
        assertEquals(PlaybackMode.DIRECT_STREAM, decision!!.nextMode)
    }

    @Test
    fun `decoder error in DIRECT_PLAY steps down to DIRECT_STREAM and then TRANSCODE`() {
        val step1 = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_PLAY,
            errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY)
        )
        assertNotNull(step1)
        assertEquals(PlaybackMode.DIRECT_STREAM, step1!!.nextMode)

        val step2 = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_STREAM,
            errorCode = PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY, PlaybackMode.DIRECT_STREAM)
        )
        assertNotNull(step2)
        assertEquals(PlaybackMode.TRANSCODE, step2!!.nextMode)

        val step3 = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.TRANSCODE,
            errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY, PlaybackMode.DIRECT_STREAM, PlaybackMode.TRANSCODE)
        )
        assertNull(step3)
    }

    @Test
    fun `container parsing error in DIRECT_PLAY falls back to DIRECT_STREAM`() {
        val decision = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_PLAY,
            errorCode = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY)
        )
        assertNotNull(decision)
        assertEquals(PlaybackMode.DIRECT_STREAM, decision!!.nextMode)
    }

    @Test
    fun `network, HTTP, timeout, and DRM errors never trigger transcode fallback`() {
        val nonFallbackCodes = listOf(
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_TIMEOUT,
            PlaybackException.ERROR_CODE_DRM_PROVISIONING_FAILED
        )
        for (code in nonFallbackCodes) {
            assertNull(
                "Error code $code must not trigger fallback",
                PlaybackFallbackPolicy.decide(
                    currentMode = PlaybackMode.DIRECT_PLAY,
                    errorCode = code,
                    attemptedModes = setOf(PlaybackMode.DIRECT_PLAY)
                )
            )
        }
    }

    @Test
    fun `loop protection prevents repeating already attempted modes`() {
        val skipDirectStream = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_PLAY,
            errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY, PlaybackMode.DIRECT_STREAM)
        )
        assertNotNull(skipDirectStream)
        assertEquals(PlaybackMode.TRANSCODE, skipDirectStream!!.nextMode)

        val exhausted = PlaybackFallbackPolicy.decide(
            currentMode = PlaybackMode.DIRECT_STREAM,
            errorCode = PlaybackException.ERROR_CODE_DECODING_FAILED,
            attemptedModes = setOf(PlaybackMode.DIRECT_PLAY, PlaybackMode.DIRECT_STREAM, PlaybackMode.TRANSCODE)
        )
        assertNull(exhausted)
    }
}
