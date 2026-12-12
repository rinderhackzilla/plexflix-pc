package com.plexcinema.playback

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import com.plexcinema.domain.model.PlexPlaybackSessionInfo
import okhttp3.OkHttpClient

/**
 * Library hero (Joe 2026-12-07): a looping, muted trailer preview. No timeline, no scrobble and no audio focus,
 * so the preview never changes anything on the server; the full-screen trailer still goes through the player.
 */
object PlexPreviewPlayer {
    @OptIn(UnstableApi::class)
    fun create(context: Context, okHttpClient: OkHttpClient, session: PlexPlaybackSessionInfo): ExoPlayer {
        val dataSource = OkHttpDataSource.Factory(okHttpClient).setDefaultRequestProperties(session.requestHeaders)
        return ExoPlayer.Builder(context.applicationContext)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .build()
            .apply {
                volume = 0f
                repeatMode = Player.REPEAT_MODE_ONE
                setMediaItem(MediaItem.fromUri(session.streamUrl))
                playWhenReady = true
                prepare()
            }
    }
}
