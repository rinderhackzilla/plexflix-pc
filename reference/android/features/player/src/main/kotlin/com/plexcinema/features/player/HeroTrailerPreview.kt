package com.plexcinema.features.player

import android.content.Context
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.plexcinema.core.common.AppResult
import com.plexcinema.domain.model.PlaybackMode
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import com.plexcinema.domain.model.VideoQualityPreference
import com.plexcinema.domain.repository.PlaybackBackend
import com.plexcinema.playback.DeviceCapabilityProbe
import com.plexcinema.playback.PlaybackPlanner
import com.plexcinema.playback.PlexPreviewPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import javax.inject.Inject

@HiltViewModel
class HeroTrailerViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val okHttpClient: OkHttpClient,
    private val playbackBackend: PlaybackBackend
) : ViewModel() {
    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()
    private var currentKey: String? = null
    private var session: PlexPlaybackSessionInfo? = null
    private var job: Job? = null

    fun play(ratingKey: String) {
        if (ratingKey == currentKey) return
        stop()
        currentKey = ratingKey
        job = viewModelScope.launch {
            val part = (playbackBackend.inspectPlayableMedia(ratingKey) as? AppResult.Success)?.data ?: return@launch
            val caps = withContext(Dispatchers.Default) { DeviceCapabilityProbe(appContext).probe() }
            val mode = PlaybackPlanner.plan(part, caps, VideoQualityPreference.ORIGINAL).mode
            val info = (playbackBackend.createPlaybackSession(ratingKey, part, mode, startPositionMs = 0L) as? AppResult.Success)?.data
                ?: return@launch
            session = info
            _player.value = PlexPreviewPlayer.create(appContext, okHttpClient, info)
        }
    }

    fun setAudible(audible: Boolean) {
        _player.value?.volume = if (audible) 1f else 0f
    }

    fun stop() {
        job?.cancel()
        _player.value?.release()
        _player.value = null
        session?.takeIf { it.mode != PlaybackMode.DIRECT_PLAY }?.let { s ->
            // A transcode of the preview must not keep running on the server.
            viewModelScope.launch { runCatching { playbackBackend.stopTranscodeSession(s.mediaRef.serverId, s.sessionId) } }
        }
        session = null
        currentKey = null
    }

    override fun onCleared() = stop()
}

/**
 * Muted, looping trailer behind the library hero; fades in with its first frame, so the backdrop stays until then.
 * [audible] turns the sound on while the trailer has the focus.
 */
@Composable
fun HeroTrailerPreview(ratingKey: String, audible: Boolean, modifier: Modifier = Modifier) {
    val viewModel: HeroTrailerViewModel = hiltViewModel()
    val player by viewModel.player.collectAsStateWithLifecycle()
    var firstFrame by remember(ratingKey) { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (firstFrame) 1f else 0f, tween(600), label = "hero_trailer_alpha")

    LaunchedEffect(ratingKey) { viewModel.play(ratingKey) }
    DisposableEffect(Unit) { onDispose { viewModel.stop() } }
    LaunchedEffect(player, audible) { viewModel.setAudible(audible) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }

    Box(modifier.clipToBounds().graphicsLayer { this.alpha = alpha }, contentAlignment = Alignment.Center) {
        // 16:9 across the full width; the hero is wider, so top and bottom are cropped like a backdrop.
        AndroidView(
            factory = { TextureView(it) },
            update = { view -> player?.setVideoTextureView(view) },
            modifier = Modifier.fillMaxWidth().wrapContentHeight(unbounded = true).aspectRatio(16f / 9f)
        )
    }
}
