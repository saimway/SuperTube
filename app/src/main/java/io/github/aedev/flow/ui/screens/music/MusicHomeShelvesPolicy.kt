/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.music

import io.github.aedev.flow.data.music.model.MusicItemType
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.dedupeCanonicalSongs
import io.github.aedev.flow.data.music.model.isAudioMusicCandidate
import io.github.aedev.flow.data.music.model.isSameSongOrVariant
import io.github.aedev.flow.data.music.model.musicDetectLanguage
import io.github.aedev.flow.data.music.model.musicIsFanEditVariant
import io.github.aedev.flow.data.recommendation.music.isHiddenArtist
import io.github.aedev.flow.data.recommendation.music.primaryArtistKey

/**
 * Pure stabilization & merging rules for the top personal Music Home shelves ([Speed Dial],
 * [Song Mixes / Suggestions], and [Listen Again]) so active listening tracks never vanish and
 * existing tiles never teleport under the listener's thumb during playback.
 */
internal object MusicHomeShelvesPolicy {
    const val SPEED_DIAL_FIRST_PAGE_TRACKS = 9
    const val SPEED_DIAL_MIN_STABLE_SIZE = 9
    const val SPEED_DIAL_MAX = 27
    const val LISTEN_AGAIN_FRONT_COUNT = 5
    const val LISTEN_AGAIN_MAX = 20
    const val SUGGESTIONS_ANCHOR_SLOTS = 4
    const val SUGGESTIONS_PAGE_SIZE = 4
    const val SUGGESTIONS_MAX_DRIFT_RATIO = 0.25
    const val SUGGESTIONS_MAX_DRIFT_SLOTS = 4
    private const val SUGGESTIONS_MAX_PER_ARTIST = 2

    fun isEligibleForPersonalShelf(
        track: MusicTrack,
        activeTrackId: String? = null,
        favoriteIds: Set<String> = emptySet(),
        skippedIds: Set<String> = emptySet(),
        hiddenArtists: Set<String> = emptySet(),
        avoidedLanguages: Set<String> = emptySet(),
    ): Boolean {
        if (track.videoId.isBlank()) return false
        val isActive = track.videoId == activeTrackId
        if (isActive) {
            if (track.itemType != MusicItemType.SONG) return false
        } else {
            if (!track.isAudioMusicCandidate()) return false
        }
        if (track.videoId in skippedIds) return false
        if (track.isHiddenArtist(hiddenArtists)) return false
        if (avoidedLanguages.isNotEmpty() && musicDetectLanguage(track.title, track.artist) in avoidedLanguages) {
            return false
        }
        val explicitlyChosen = isActive || track.videoId in favoriteIds
        if (!explicitlyChosen && musicIsFanEditVariant(track.title)) return false
        return true
    }

    fun stabilizeSpeedDial(
        existingDial: List<MusicTrack>,
        rankedPool: List<MusicTrack>,
        activeTrack: MusicTrack?,
        forceRebuild: Boolean,
        favoriteIds: Set<String> = emptySet(),
        skippedIds: Set<String> = emptySet(),
        hiddenArtists: Set<String> = emptySet(),
        avoidedLanguages: Set<String> = emptySet(),
        firstPageCount: Int = SPEED_DIAL_FIRST_PAGE_TRACKS,
        limit: Int = SPEED_DIAL_MAX,
    ): List<MusicTrack> {
        val eligibleActive =
            activeTrack?.takeIf {
                isEligibleForPersonalShelf(
                    track = it,
                    activeTrackId = it.videoId,
                    favoriteIds = favoriteIds,
                    skippedIds = skippedIds,
                    hiddenArtists = hiddenArtists,
                    avoidedLanguages = avoidedLanguages,
                )
            }
        val activeId = eligibleActive?.videoId

        val cleanedExisting =
            existingDial
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        activeTrackId = activeId,
                        favoriteIds = favoriteIds,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        val cleanedRanked =
            rankedPool
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        activeTrackId = activeId,
                        favoriteIds = favoriteIds,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        val base =
            when {
                !forceRebuild && cleanedExisting.size >= SPEED_DIAL_MIN_STABLE_SIZE -> cleanedExisting
                cleanedRanked.isNotEmpty() -> cleanedRanked
                else -> cleanedExisting
            }

        if (base.isEmpty()) {
            return listOfNotNull(eligibleActive).take(limit)
        }
        if (eligibleActive == null) {
            return base.take(limit)
        }
        if (base.take(firstPageCount).any { it.videoId == eligibleActive.videoId }) {
            return base.take(limit)
        }

        val rest =
            base.filterNot {
                it.videoId == eligibleActive.videoId || it.isSameSongOrVariant(eligibleActive)
            }
        return (listOf(eligibleActive) + rest).take(limit)
    }

    /**
     * Slowly evolves Song Mixes / Suggestions so the shelf stays calm instead of reshuffling after
     * every play: skipped/disliked/hidden tracks are removed immediately, page 1 ([anchorSlots])
     * stays anchored unless pruned, and at most 25% of remaining slots (capped at [maxDriftSlots])
     * rotate per automatic cycle. Full replacement runs only on cold start or manual refresh.
     */
    fun evolveSuggestionsSlowly(
        existing: List<MusicTrack>,
        freshRanked: List<MusicTrack>,
        forceReplace: Boolean,
        limit: Int = 20,
        skippedIds: Set<String> = emptySet(),
        hiddenArtists: Set<String> = emptySet(),
        avoidedLanguages: Set<String> = emptySet(),
        anchorSlots: Int = SUGGESTIONS_ANCHOR_SLOTS,
        maxDriftSlots: Int = SUGGESTIONS_MAX_DRIFT_SLOTS,
    ): List<MusicTrack> {
        val cleanedExisting =
            existing
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        val cleanedFresh =
            freshRanked
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        if (cleanedFresh.isEmpty()) return cleanedExisting.take(limit)
        if (forceReplace || cleanedExisting.size < 8) return cleanedFresh.take(limit)

        val result = cleanedExisting.take(limit).toMutableList()
        val freshQueue =
            ArrayDeque(
                cleanedFresh.filterNot { cand ->
                    result.any { cur -> cur.videoId == cand.videoId || cur.isSameSongOrVariant(cand) }
                },
            )

        // Backfill any gaps left by pruned skipped/hidden tracks immediately.
        while (result.size < limit && freshQueue.isNotEmpty()) {
            result.add(freshQueue.removeFirst())
        }

        val tailCount = (result.size - anchorSlots).coerceAtLeast(0)
        if (tailCount > 0 && freshQueue.isNotEmpty()) {
            val driftBudget =
                minOf(
                    maxDriftSlots,
                    (tailCount * SUGGESTIONS_MAX_DRIFT_RATIO).toInt().coerceAtLeast(1),
                    freshQueue.size,
                )

            val candidateSlots = LinkedHashSet<Int>()
            var pageBottom = anchorSlots + SUGGESTIONS_PAGE_SIZE - 1
            while (pageBottom < result.size) {
                candidateSlots.add(pageBottom)
                pageBottom += SUGGESTIONS_PAGE_SIZE
            }
            for (idx in result.lastIndex downTo anchorSlots) {
                candidateSlots.add(idx)
            }

            fun pickReplacement(replacingIdx: Int): MusicTrack? {
                if (freshQueue.isEmpty()) return null
                val artistCounts = HashMap<String, Int>()
                for (i in result.indices) {
                    if (i == replacingIdx) continue
                    val key = result[i].primaryArtistKey()
                    if (key.isNotEmpty()) artistCounts[key] = (artistCounts[key] ?: 0) + 1
                }
                val matchIdx =
                    freshQueue.indexOfFirst { cand ->
                        val key = cand.primaryArtistKey()
                        key.isEmpty() || (artistCounts[key] ?: 0) < SUGGESTIONS_MAX_PER_ARTIST
                    }
                return if (matchIdx >= 0) {
                    val chosen = freshQueue[matchIdx]
                    freshQueue.removeAt(matchIdx)
                    chosen
                } else {
                    freshQueue.removeFirst()
                }
            }

            var replaced = 0
            for (slot in candidateSlots) {
                if (replaced >= driftBudget) break
                val replacement = pickReplacement(slot) ?: break
                result[slot] = replacement
                replaced++
            }
        }

        return result.take(limit)
    }

    fun mergeListenAgain(
        existingListenAgain: List<MusicTrack>,
        activeTrack: MusicTrack?,
        history: List<MusicTrack>,
        heavyRotation: List<MusicTrack>,
        ytListenAgain: List<MusicTrack>,
        favoriteIds: Set<String> = emptySet(),
        skippedIds: Set<String> = emptySet(),
        hiddenArtists: Set<String> = emptySet(),
        avoidedLanguages: Set<String> = emptySet(),
        frontCount: Int = LISTEN_AGAIN_FRONT_COUNT,
        limit: Int = LISTEN_AGAIN_MAX,
    ): List<MusicTrack> {
        val eligibleActive =
            activeTrack?.takeIf {
                isEligibleForPersonalShelf(
                    track = it,
                    activeTrackId = it.videoId,
                    favoriteIds = favoriteIds,
                    skippedIds = skippedIds,
                    hiddenArtists = hiddenArtists,
                    avoidedLanguages = avoidedLanguages,
                )
            }
        val activeId = eligibleActive?.videoId

        val combined =
            (listOfNotNull(eligibleActive) + history + heavyRotation + ytListenAgain)
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        activeTrackId = activeId,
                        favoriteIds = favoriteIds,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        if (eligibleActive == null) {
            return combined.take(limit)
        }

        val cleanedExisting =
            existingListenAgain
                .filter {
                    isEligibleForPersonalShelf(
                        track = it,
                        activeTrackId = activeId,
                        favoriteIds = favoriteIds,
                        skippedIds = skippedIds,
                        hiddenArtists = hiddenArtists,
                        avoidedLanguages = avoidedLanguages,
                    )
                }.distinctBy { it.videoId }
                .dedupeCanonicalSongs()

        val front = cleanedExisting.take(frontCount)
        if (front.any { it.videoId == eligibleActive.videoId }) {
            val tail =
                combined.filterNot { cand ->
                    front.any { existing -> existing.videoId == cand.videoId || existing.isSameSongOrVariant(cand) }
                }
            return (front + tail).take(limit)
        }

        return combined.take(limit)
    }
}
