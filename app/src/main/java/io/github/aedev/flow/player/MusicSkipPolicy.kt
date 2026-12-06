/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.player

/**
 * Classifies outgoing track transitions for skip-learning and automix pruning.
 *
 * Rules:
 * - Natural endings/repeats, clicks to pick a different track ([TransitionKind.PLAYLIST_CHANGED]
 *   without an active forward queue skip), backward Previous navigation, pauses/stops, and service
 *   teardown NEVER record a skip penalty.
 * - Only genuine forward queue advances — in-app Next / later-queue jumps (which tear down and
 *   replace the Media3 playlist via `stop()` + `setMediaItems()`) or external Next / forward
 *   `SEEK_TO_MEDIA_ITEM` commands — qualify as user forward skips.
 */
internal object MusicSkipPolicy {
    enum class TransitionKind {
        AUTO_OR_REPEAT,
        PLAYLIST_CHANGED,
        SEEK,
        STOP_OR_IDLE,
        TEARDOWN,
    }

    enum class SeekDirection {
        UNKNOWN,
        FORWARD,
        BACKWARD,
    }

    data class PendingForwardSkip(
        val fromTrackId: String,
        val toTrackId: String,
        val markedAtMs: Long,
    )

    const val MIN_SKIP_PLAYED_MS = 2_500L
    const val MAX_SKIP_FRACTION = 0.25
    const val PENDING_SKIP_TTL_MS = 15_000L

    fun resolveSeekDirection(
        prevIndex: Int,
        newIndex: Int,
        itemCount: Int,
        repeatModeAll: Boolean,
        explicitDirection: SeekDirection = SeekDirection.UNKNOWN,
    ): SeekDirection {
        if (explicitDirection != SeekDirection.UNKNOWN) return explicitDirection
        if (prevIndex < 0 || newIndex < 0 || newIndex == prevIndex) return SeekDirection.UNKNOWN
        if (repeatModeAll && itemCount > 2) {
            if (prevIndex == itemCount - 1 && newIndex == 0) return SeekDirection.FORWARD
            if (prevIndex == 0 && newIndex == itemCount - 1) return SeekDirection.BACKWARD
        }
        return if (newIndex > prevIndex) SeekDirection.FORWARD else SeekDirection.BACKWARD
    }

    fun matchesPendingForwardSkip(
        pending: PendingForwardSkip?,
        outgoingId: String?,
        altOutgoingId: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (pending == null) return false
        if (nowMs - pending.markedAtMs !in 0L..PENDING_SKIP_TTL_MS) return false
        val matchesPrimary = !outgoingId.isNullOrBlank() && pending.fromTrackId == outgoingId
        val matchesAlt = !altOutgoingId.isNullOrBlank() && pending.fromTrackId == altOutgoingId
        return matchesPrimary || matchesAlt
    }

    fun isUserForwardSkip(
        kind: TransitionKind,
        hasPendingForwardSkip: Boolean,
        seekDirection: SeekDirection = SeekDirection.UNKNOWN,
        isErrorRecoverySkip: Boolean = false,
    ): Boolean {
        if (isErrorRecoverySkip) return false
        return when (kind) {
            TransitionKind.AUTO_OR_REPEAT,
            TransitionKind.TEARDOWN,
            -> false

            TransitionKind.STOP_OR_IDLE,
            TransitionKind.PLAYLIST_CHANGED,
            -> hasPendingForwardSkip

            TransitionKind.SEEK ->
                hasPendingForwardSkip || seekDirection == SeekDirection.FORWARD
        }
    }

    fun shouldRecordSkip(
        isUserForwardSkip: Boolean,
        alreadyHistory: Boolean,
        playedMs: Long,
        durationMs: Long,
    ): Boolean =
        isUserForwardSkip &&
            !alreadyHistory &&
            playedMs >= MIN_SKIP_PLAYED_MS &&
            (durationMs <= 0L || playedMs < durationMs * MAX_SKIP_FRACTION)
}
