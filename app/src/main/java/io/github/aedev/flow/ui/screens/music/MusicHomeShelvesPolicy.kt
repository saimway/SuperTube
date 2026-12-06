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

/**
 * Pure stabilization & merging rules for the top personal Music Home shelves ([Speed Dial] and
 * [Listen Again]) so active listening tracks never vanish and existing tiles never teleport under
 * the listener's thumb during playback.
 */
internal object MusicHomeShelvesPolicy {
    const val SPEED_DIAL_FIRST_PAGE_TRACKS = 5
    const val SPEED_DIAL_MIN_STABLE_SIZE = 9
    const val SPEED_DIAL_MAX = 26
    const val LISTEN_AGAIN_FRONT_COUNT = 5
    const val LISTEN_AGAIN_MAX = 20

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
