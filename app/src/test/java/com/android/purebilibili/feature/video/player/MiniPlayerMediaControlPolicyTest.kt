package com.android.purebilibili.feature.video.player

import androidx.media3.common.Player
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MiniPlayerMediaControlPolicyTest {

    @Test
    fun `mini player entry preserves active playback intent`() {
        assertTrue(
            shouldResumePlaybackOnMiniPlayerEntry(
                isPlaying = false,
                playWhenReady = true,
                playbackState = Player.STATE_BUFFERING
            )
        )
        assertFalse(
            shouldResumePlaybackOnMiniPlayerEntry(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_READY
            )
        )
    }

    @Test
    fun `pip action remains pause when playback intent is active but isPlaying is stale`() {
        assertEquals(
            MiniPlayerManager.ACTION_PAUSE,
            resolvePipPlaybackControlType(
                isPlaying = false,
                playWhenReady = true,
                playbackState = Player.STATE_READY
            )
        )
        assertEquals(
            MiniPlayerManager.ACTION_PAUSE,
            resolvePipPlaybackControlType(
                isPlaying = false,
                playWhenReady = true,
                playbackState = Player.STATE_BUFFERING
            )
        )
    }

    @Test
    fun `pip action becomes play only for paused ready playback`() {
        assertEquals(
            MiniPlayerManager.ACTION_PLAY,
            resolvePipPlaybackControlType(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_READY
            )
        )
    }

    @Test
    fun `explicit pause control pauses instead of toggling stale paused state back to play`() {
        val player = mockk<Player>(relaxed = true)
        every { player.playbackState } returns Player.STATE_READY
        every { player.mediaItemCount } returns 1
        every { player.isPlaying } returns false
        every { player.playWhenReady } returns false

        applyPlaybackMediaControlToPlayer(player, MediaControlType.PAUSE)

        verify(exactly = 1) { player.pause() }
        verify(exactly = 0) { player.play() }
    }

    @Test
    fun `explicit play control resumes without depending on current isPlaying`() {
        val player = mockk<Player>(relaxed = true)
        every { player.playbackState } returns Player.STATE_READY
        every { player.mediaItemCount } returns 1
        every { player.isPlaying } returns false
        every { player.playWhenReady } returns false

        applyPlaybackMediaControlToPlayer(player, MediaControlType.PLAY)

        verify(exactly = 1) { player.playWhenReady = true }
        verify(exactly = 1) { player.play() }
        verify(exactly = 0) { player.pause() }
    }

    @Test
    fun `mini player entry resumes active playback intent`() {
        assertTrue(
            shouldResumePlaybackOnMiniPlayerEntry(
                isPlaying = true,
                playWhenReady = true,
                playbackState = Player.STATE_READY
            )
        )
        assertTrue(
            shouldResumePlaybackOnMiniPlayerEntry(
                isPlaying = false,
                playWhenReady = true,
                playbackState = Player.STATE_READY
            )
        )
    }

    @Test
    fun `pip media control immediately syncs observable playing state`() {
        assertTrue(resolvePlayingStateAfterMediaControl(MediaControlType.PLAY, playerIsPlaying = false))
        assertFalse(resolvePlayingStateAfterMediaControl(MediaControlType.PAUSE, playerIsPlaying = true))
        assertFalse(resolvePlayingStateAfterMediaControl(MediaControlType.PLAY_PAUSE, playerIsPlaying = true))
        assertTrue(resolvePlayingStateAfterMediaControl(MediaControlType.PLAY_PAUSE, playerIsPlaying = false))
        assertTrue(resolvePlayingStateAfterMediaControl(MediaControlType.SEEK_FORWARD_10S, playerIsPlaying = true))
        assertFalse(resolvePlayingStateAfterMediaControl(MediaControlType.SEEK_BACKWARD_10S, playerIsPlaying = false))
    }

    @Test
    fun `pip action types include seek controls only for seekable vod`() {
        assertEquals(
            listOf(
                MiniPlayerManager.ACTION_SEEK_BACKWARD_10S,
                MiniPlayerManager.ACTION_PAUSE,
                MiniPlayerManager.ACTION_SEEK_FORWARD_10S,
            ),
            resolvePipActionTypes(
                isPlaying = true,
                playWhenReady = true,
                playbackState = Player.STATE_READY,
                isLiveMode = false,
                isSeekable = true,
            ),
        )
        assertEquals(
            listOf(MiniPlayerManager.ACTION_PAUSE),
            resolvePipActionTypes(
                isPlaying = true,
                playWhenReady = true,
                playbackState = Player.STATE_READY,
                isLiveMode = true,
                isSeekable = true,
            ),
        )
        assertEquals(
            listOf(MiniPlayerManager.ACTION_PLAY),
            resolvePipActionTypes(
                isPlaying = false,
                playWhenReady = false,
                playbackState = Player.STATE_READY,
                isLiveMode = false,
                isSeekable = false,
            ),
        )
    }

    @Test
    fun `pip seek actions clamp position and ignore non-seekable streams`() {
        assertEquals(MediaControlType.SEEK_BACKWARD_10S, resolveMediaControlType(MiniPlayerManager.ACTION_SEEK_BACKWARD_10S))
        assertEquals(MediaControlType.SEEK_FORWARD_10S, resolveMediaControlType(MiniPlayerManager.ACTION_SEEK_FORWARD_10S))

        val player = mockk<Player>(relaxed = true)
        every { player.isCurrentMediaItemSeekable } returns true
        every { player.duration } returns 60_000L
        every { player.currentPosition } returns 4_000L

        assertTrue(applyPlaybackMediaControlToPlayer(player, MediaControlType.SEEK_BACKWARD_10S))
        verify(exactly = 1) { player.seekTo(0L) }

        every { player.currentPosition } returns 55_000L
        assertTrue(applyPlaybackMediaControlToPlayer(player, MediaControlType.SEEK_FORWARD_10S))
        verify(exactly = 1) { player.seekTo(60_000L) }

        every { player.isCurrentMediaItemSeekable } returns false
        assertFalse(applyPlaybackMediaControlToPlayer(player, MediaControlType.SEEK_FORWARD_10S))
    }
}
