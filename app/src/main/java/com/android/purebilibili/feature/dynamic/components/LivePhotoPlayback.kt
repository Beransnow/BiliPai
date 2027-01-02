package com.android.purebilibili.feature.dynamic.components

import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.android.purebilibili.R
import com.android.purebilibili.core.player.withDynamicScheduling
import com.android.purebilibili.feature.video.state.withCompactPreviewLoadControl

internal fun normalizeLivePhotoVideoUrl(value: String?): String? {
    val url = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return when {
        url.startsWith("//") -> "https:$url"
        url.startsWith("https://") -> url
        url.startsWith("http://") -> "https://" + url.removePrefix("http://")
        else -> null
    }
}

internal fun shouldLivePhotoAutoResume(
    isPlaying: Boolean,
    isLifecycleResumed: Boolean,
): Boolean = isPlaying && isLifecycleResumed

private const val BROWSER_USER_AGENT =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

/** A looping live photo video aligned with the still image; uses a TextureView for Compose transforms and never intercepts gestures. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun LivePhotoPlayback(
    videoUrl: String,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = true,
    isMuted: Boolean = false,
    retryTrigger: Int = 0,
    playerRef: ((Player?) -> Unit)? = null,
    onErrorStateChanged: ((Boolean) -> Unit)? = null,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestOnErrorStateChanged by rememberUpdatedState(onErrorStateChanged)
    var hasFrame by remember(videoUrl) { mutableStateOf(false) }
    var failed by remember(videoUrl) { mutableStateOf(false) }
    val audioAttributes = remember {
        AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
    }
    val player = remember(context, videoUrl) {
        val http = com.android.purebilibili.core.player.PlaybackHttpDataSourceFactory.create(
            headers = mapOf(
                "Referer" to "https://www.bilibili.com/",
                "User-Agent" to BROWSER_USER_AGENT
            )
        )
        ExoPlayer.Builder(context)
            .withCompactPreviewLoadControl()
            .withDynamicScheduling()
            .setAudioAttributes(audioAttributes, !isMuted)
            .setMediaSourceFactory(DefaultMediaSourceFactory(http))
            .build().apply {
                volume = if (isMuted) 0f else 1f
                repeatMode = Player.REPEAT_MODE_ALL
            }
    }
    LaunchedEffect(failed, videoUrl) {
        latestOnErrorStateChanged?.invoke(failed)
    }
    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                hasFrame = true
                failed = false
            }
            override fun onPlayerError(error: PlaybackException) {
                hasFrame = false
                failed = true
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    failed = false
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                player.pause()
            } else if (event == Lifecycle.Event.ON_RESUME) {
                if (shouldLivePhotoAutoResume(isPlaying = latestIsPlaying, isLifecycleResumed = true)) {
                    player.play()
                }
            }
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        player.setMediaItem(MediaItem.fromUri(videoUrl))
        player.prepare()
        player.playWhenReady = shouldLivePhotoAutoResume(
            isPlaying = latestIsPlaying,
            isLifecycleResumed = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED),
        )
        playerRef?.invoke(player)
        onDispose {
            latestOnErrorStateChanged?.invoke(false)
            playerRef?.invoke(null)
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
            player.release()
        }
    }
    LaunchedEffect(player, isPlaying) {
        if (shouldLivePhotoAutoResume(isPlaying, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))) {
            player.play()
        } else {
            player.pause()
        }
    }
    LaunchedEffect(player, isMuted) {
        player.setAudioAttributes(audioAttributes, !isMuted)
        player.volume = if (isMuted) 0f else 1f
    }
    LaunchedEffect(player, retryTrigger) {
        if (retryTrigger > 0) {
            failed = false
            player.seekTo(0)
            player.prepare()
            if (shouldLivePhotoAutoResume(latestIsPlaying, lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))) {
                player.play()
            }
        }
    }
    Box(modifier = modifier) {
        AndroidView(
            factory = { viewContext ->
                val playerView = (LayoutInflater.from(viewContext).inflate(R.layout.live_photo_player, null) as PlayerView).apply {
                    this.player = player
                }
                object : FrameLayout(viewContext) {
                    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean = false
                    override fun onTouchEvent(ev: MotionEvent?): Boolean = false
                }.apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    addView(playerView)
                }
            },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (hasFrame) 1f else 0f },
            onRelease = { container ->
                ((container as? ViewGroup)?.getChildAt(0) as? PlayerView)?.player = null
                (container as? ViewGroup)?.removeAllViews()
            },
        )
    }
}
