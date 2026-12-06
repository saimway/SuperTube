/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

import android.net.Uri
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.player.MusicSkipPolicy.SeekDirection
import io.github.aedev.flow.player.MusicSkipPolicy.TransitionKind
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicSkipPolicyTest {
    private val testDispatcher = UnconfinedTestDispatcher()

    private fun track(id: String) = MusicTrack(videoId = id, title = "Title $id", artist = "Artist", thumbnailUrl = "", duration = 200)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockkStatic(Uri::class)
        every { Uri.parse(any()) } returns mockk(relaxed = true)
        EnhancedMusicPlayerManager.clearPendingForwardSkip()
    }

    @After
    fun tearDown() {
        EnhancedMusicPlayerManager.onServiceStopped()
        EnhancedMusicPlayerManager.clearPendingForwardSkip()
        unmockkStatic(Uri::class)
        Dispatchers.resetMain()
    }

    @Test
    fun `in-app next STOP_OR_IDLE transition counts as forward skip only with pending forward skip`() {
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.STOP_OR_IDLE,
                hasPendingForwardSkip = true,
            ),
        ).isTrue()

        // Pause / dismiss notification / stream error stop has no pending forward skip
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.STOP_OR_IDLE,
                hasPendingForwardSkip = false,
            ),
        ).isFalse()
    }

    @Test
    fun `clicking another track via PLAYLIST_CHANGED never penalizes outgoing track`() {
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.PLAYLIST_CHANGED,
                hasPendingForwardSkip = false,
            ),
        ).isFalse()
    }

    @Test
    fun `service teardown and auto advance never count as user skips`() {
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.TEARDOWN,
                hasPendingForwardSkip = true,
            ),
        ).isFalse()
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.AUTO_OR_REPEAT,
                hasPendingForwardSkip = true,
            ),
        ).isFalse()
    }

    @Test
    fun `notification seek discriminates forward next from backward previous`() {
        val prevDir =
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 2,
                newIndex = 1,
                itemCount = 5,
                repeatModeAll = false,
            )
        assertThat(prevDir).isEqualTo(SeekDirection.BACKWARD)
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.SEEK,
                hasPendingForwardSkip = false,
                seekDirection = prevDir,
            ),
        ).isFalse()

        val nextDir =
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 2,
                newIndex = 3,
                itemCount = 5,
                repeatModeAll = false,
            )
        assertThat(nextDir).isEqualTo(SeekDirection.FORWARD)
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.SEEK,
                hasPendingForwardSkip = false,
                seekDirection = nextDir,
            ),
        ).isTrue()
    }

    @Test
    fun `repeat-all wrap and explicit session seek direction resolve accurately`() {
        assertThat(
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 3,
                newIndex = 0,
                itemCount = 4,
                repeatModeAll = true,
            ),
        ).isEqualTo(SeekDirection.FORWARD)

        assertThat(
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 0,
                newIndex = 3,
                itemCount = 4,
                repeatModeAll = true,
            ),
        ).isEqualTo(SeekDirection.BACKWARD)

        // Two-item playlist wrap uses explicit command direction over index heuristic
        assertThat(
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 1,
                newIndex = 0,
                itemCount = 2,
                repeatModeAll = true,
                explicitDirection = SeekDirection.BACKWARD,
            ),
        ).isEqualTo(SeekDirection.BACKWARD)

        assertThat(
            MusicSkipPolicy.resolveSeekDirection(
                prevIndex = 1,
                newIndex = 0,
                itemCount = 2,
                repeatModeAll = true,
                explicitDirection = SeekDirection.FORWARD,
            ),
        ).isEqualTo(SeekDirection.FORWARD)
    }

    @Test
    fun `error recovery skips never count as user skips`() {
        assertThat(
            MusicSkipPolicy.isUserForwardSkip(
                kind = TransitionKind.SEEK,
                hasPendingForwardSkip = true,
                seekDirection = SeekDirection.FORWARD,
                isErrorRecoverySkip = true,
            ),
        ).isFalse()
    }

    @Test
    fun `shouldRecordSkip enforces forward skip, non-history, minimum play time, and under-25-percent cap`() {
        assertThat(
            MusicSkipPolicy.shouldRecordSkip(
                isUserForwardSkip = true,
                alreadyHistory = false,
                playedMs = 5_000L,
                durationMs = 200_000L,
            ),
        ).isTrue()

        // Below 2.5s buffer/accidental tap guard
        assertThat(
            MusicSkipPolicy.shouldRecordSkip(
                isUserForwardSkip = true,
                alreadyHistory = false,
                playedMs = 1_500L,
                durationMs = 200_000L,
            ),
        ).isFalse()

        // Already reached verified history or >= 25%
        assertThat(
            MusicSkipPolicy.shouldRecordSkip(
                isUserForwardSkip = true,
                alreadyHistory = true,
                playedMs = 5_000L,
                durationMs = 200_000L,
            ),
        ).isFalse()
        assertThat(
            MusicSkipPolicy.shouldRecordSkip(
                isUserForwardSkip = true,
                alreadyHistory = false,
                playedMs = 60_000L,
                durationMs = 200_000L,
            ),
        ).isFalse()
    }

    @Test
    fun `matchesPendingForwardSkip respects track ids, video-switch alt id, and TTL expiry`() {
        val now = 1_000_000L
        val pending = MusicSkipPolicy.PendingForwardSkip("songA", "songB", markedAtMs = now)

        assertThat(MusicSkipPolicy.matchesPendingForwardSkip(pending, "songA", null, now + 5_000L)).isTrue()
        assertThat(MusicSkipPolicy.matchesPendingForwardSkip(pending, "videoSwapA", "songA", now + 5_000L)).isTrue()
        assertThat(MusicSkipPolicy.matchesPendingForwardSkip(pending, "other", null, now + 5_000L)).isFalse()
        assertThat(
            MusicSkipPolicy.matchesPendingForwardSkip(
                pending,
                "songA",
                null,
                now + MusicSkipPolicy.PENDING_SKIP_TTL_MS + 1L,
            ),
        ).isFalse()
    }

    @Test
    fun `EnhancedMusicPlayerManager playNext and forward queue clicks mark skip while playPrevious and direct playTrack do not`() {
        val q = listOf(track("s0"), track("s1"), track("s2"))
        EnhancedMusicPlayerManager.playTrack(q[1], audioUrl = "", queue = q, startIndex = 1)

        // Direct playTrack does not mark forward skip
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s1")).isFalse()

        // playNext marks forward skip for outgoing s1 -> s2 and preserves it through setPendingTrack(s2)
        EnhancedMusicPlayerManager.playNext()
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s1")).isTrue()
        // Consumed once
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s1")).isFalse()

        // playPrevious clears any pending forward skip and does not mark s1
        EnhancedMusicPlayerManager.playTrack(q[1], audioUrl = "", queue = q, startIndex = 1)
        EnhancedMusicPlayerManager.playNext()
        EnhancedMusicPlayerManager.playPrevious()
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s1")).isFalse()

        // Forward queue tap marks forward skip; backward/same queue tap clears it
        EnhancedMusicPlayerManager.playTrack(q[0], audioUrl = "", queue = q, startIndex = 0)
        EnhancedMusicPlayerManager.playFromQueue(2)
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s0")).isTrue()

        EnhancedMusicPlayerManager.playTrack(q[2], audioUrl = "", queue = q, startIndex = 2)
        EnhancedMusicPlayerManager.playFromQueue(0)
        assertThat(EnhancedMusicPlayerManager.consumePendingForwardSkip("s2")).isFalse()

        // Song/Video swap variant resolves forward skip via altFromTrackId
        EnhancedMusicPlayerManager.playTrack(q[0], audioUrl = "", queue = q, startIndex = 0)
        EnhancedMusicPlayerManager.playNext()
        assertThat(
            EnhancedMusicPlayerManager.consumePendingForwardSkip(
                fromTrackId = "video_variant_s0",
                altFromTrackId = "s0",
            ),
        ).isTrue()
    }
}
