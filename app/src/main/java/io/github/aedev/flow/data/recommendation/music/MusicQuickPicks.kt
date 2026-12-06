/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation.music

import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.PreparedCanonicalTrack
import io.github.aedev.flow.data.music.model.artistIdentityKeys
import io.github.aedev.flow.data.music.model.isSameSongOrVariantPrepared
import io.github.aedev.flow.data.music.model.musicDetectLanguage
import io.github.aedev.flow.data.music.model.musicIsFanEditVariant
import io.github.aedev.flow.data.music.model.prepareCanonical

/**
 * The Quick Picks lane model, ported from the desktop composer: several
 * personalized lanes plus a discovery lane, round-robin interleaved. The
 * diversity of the shelf comes from the LANE STRUCTURE — a single ranked pool
 * collapses into familiar content, which is exactly the failure this replaces.
 */
object MusicQuickPicks {
    const val SEED_LIMIT = 5
    const val LANE_SIZE = 20
    const val TARGET = 24

    /** Artist-graph lanes: how many top artists get a lane, and how many of their related artists join the similar lane. */
    const val ARTIST_LANE_COUNT = 3
    const val SIMILAR_ARTIST_COUNT = 3

    /**
     * Charts can smuggle regional content the taste model never chose, so the
     * discovery lane gets the smallest quota of the shelf.
     */
    const val DISCOVERY_MAX_PICKS = 2

    /**
     * Charts garnish personalized Quick Picks, capped at [DISCOVERY_MAX_PICKS] once personal/artist
     * lanes exist; on a cold start with empty or near-empty personal lanes, allow discovery to fill
     * Quick Picks so it never drops below the minimum shelf threshold.
     */
    fun discoveryCapFor(personalLanes: List<List<MusicTrack>>): Int {
        val personalCandidates = personalLanes.sumOf { it.size }
        return when {
            personalLanes.isEmpty() || personalCandidates == 0 -> TARGET
            personalCandidates < 4 -> maxOf(DISCOVERY_MAX_PICKS, TARGET / 2)
            else -> DISCOVERY_MAX_PICKS
        }
    }

    /**
     * Shelf-wide cap per artist. Lanes overlap on a loved artist (their own lane,
     * related lanes, fans-also-like), which floods the shelf without this.
     */
    const val MAX_PER_ARTIST = 3

    /**
     * Seed selection: the currently playing track leads when present, then history
     * newest-first with one seed per distinct artist (bridged across browseId and
     * display-name keys); topped up with repeats only when history is narrow.
     */
    fun selectSeeds(
        current: MusicTrack?,
        history: List<MusicTrack>,
        limit: Int = SEED_LIMIT,
        excludedSeedIds: Set<String> = emptySet(),
    ): List<MusicTrack> {
        val candidates =
            (listOfNotNull(current) + history)
                .filter { it.videoId.isNotBlank() && it.videoId !in excludedSeedIds }
                .distinctBy { it.videoId }
        val seeds = ArrayList<MusicTrack>(limit)
        val usedArtists = HashSet<String>()
        for (candidate in candidates) {
            if (seeds.size >= limit) break
            val keys = candidate.artistIdentityKeys()
            if (keys.isEmpty() || keys.none { it in usedArtists }) {
                usedArtists.addAll(keys)
                seeds.add(candidate)
            }
        }
        if (seeds.size < limit) {
            for (candidate in candidates) {
                if (seeds.size >= limit) break
                if (seeds.none { it.videoId == candidate.videoId }) seeds.add(candidate)
            }
        }
        return seeds
    }

    /**
     * Round-robin across lanes: one unseen item from each lane per pass, so no
     * single lane (or one dominant artist pool) can own the shelf. A lane with a
     * cap in [laneCaps] stops contributing at its cap (used to keep charts to a
     * minority quota), and no artist exceeds [maxPerArtist] picks shelf-wide.
     * Stops at the limit or when a full pass makes no progress.
     */
    fun interleave(
        lanes: List<List<MusicTrack>>,
        limit: Int,
        excludedIds: Set<String>,
        laneCaps: List<Int>? = null,
        maxPerArtist: Int = MAX_PER_ARTIST,
        excludedTracks: List<MusicTrack> = emptyList(),
        avoidedLanguages: Set<String> = emptySet(),
        allowFanEdits: Boolean = false,
    ): List<MusicTrack> {
        val cursors = IntArray(lanes.size)
        val picked = IntArray(lanes.size)
        val seen = HashSet(excludedIds)
        val artistCounts = HashMap<String, Int>()
        val excludedPrepared = excludedTracks.map { it.prepareCanonical() }
        val acceptedPrepared = ArrayList<PreparedCanonicalTrack>(limit)
        val result = ArrayList<MusicTrack>(limit)
        while (result.size < limit) {
            var progressed = false
            for (i in lanes.indices) {
                if (result.size >= limit) break
                val cap = laneCaps?.getOrNull(i) ?: Int.MAX_VALUE
                if (picked[i] >= cap) continue
                val lane = lanes[i]
                var cursor = cursors[i]
                var pick: MusicTrack? = null
                var pickPrepared: PreparedCanonicalTrack? = null
                while (cursor < lane.size) {
                    val candidate = lane[cursor]
                    cursor++
                    if (candidate.videoId in seen) continue
                    if (!allowFanEdits && musicIsFanEditVariant(candidate.title)) continue
                    if (avoidedLanguages.isNotEmpty() &&
                        musicDetectLanguage(candidate.title, candidate.artist) in avoidedLanguages
                    ) {
                        continue
                    }
                    val candPrepared = candidate.prepareCanonical()
                    if (excludedPrepared.any { isSameSongOrVariantPrepared(it, candPrepared) } ||
                        acceptedPrepared.any { isSameSongOrVariantPrepared(it, candPrepared) }
                    ) {
                        continue
                    }
                    val keys = candidate.artistIdentityKeys()
                    if (keys.any { (artistCounts[it] ?: 0) >= maxPerArtist }) continue
                    seen.add(candidate.videoId)
                    pick = candidate
                    pickPrepared = candPrepared
                    break
                }
                cursors[i] = cursor
                if (pick != null && pickPrepared != null) {
                    result.add(pick)
                    acceptedPrepared.add(pickPrepared)
                    picked[i]++
                    val keys = pick.artistIdentityKeys()
                    val nextCount = (keys.maxOfOrNull { artistCounts[it] ?: 0 } ?: 0) + 1
                    for (key in keys) {
                        artistCounts[key] = maxOf(artistCounts[key] ?: 0, nextCount)
                    }
                    progressed = true
                }
            }
            if (!progressed) break
        }
        return result
    }
}
