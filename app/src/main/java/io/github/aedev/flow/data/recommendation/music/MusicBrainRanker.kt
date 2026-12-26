/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.data.recommendation.music

import io.github.aedev.flow.data.music.model.musicCanonicalTitleKey
import java.time.ZoneId
import kotlin.math.ln
import kotlin.math.pow

/** Minimal projection of a candidate for ranking. */
data class MusicRankInput(
    val trackId: String,
    val artistKey: String,
    val genre: String? = null,
    val canonicalKey: String = "",
    val language: String? = null,
    val isFanEdit: Boolean = false,
    val artistAliases: Set<String> = emptySet(),
) {
    internal fun identityKeys(): Set<String> =
        when {
            artistAliases.isNotEmpty() -> {
                if (artistKey.isNotEmpty() && artistKey !in artistAliases) artistAliases + artistKey else artistAliases
            }

            artistKey.isNotEmpty() -> setOf(artistKey)

            else -> emptySet()
        }
}

/** Per-surface term weights. Surfaces not listed fall through to the balanced default. */
internal data class MusicSurfaceWeights(
    val fam: Double,
    val act: Double,
    val rot: Double,
    val prox: Double,
    val cooc: Double,
    val ctx: Double,
    val discovery: Double,
)

/**
 * Pure read-side scoring and sequencing. Takes a [MusicBrain] and a candidate
 * list, returns a permutation of indices. A cold brain is a stable pass-through.
 */
internal object MusicBrainRanker {
    const val SURFACE_QUICK_PICKS = "quick_picks"
    const val SURFACE_HEAVY_ROTATION = "heavy_rotation"
    const val SURFACE_RADIO = "radio"
    const val SURFACE_SIMILAR = "similar"
    const val SURFACE_DISCOVER = "discover"
    const val SURFACE_DAILY_DISCOVER = "daily_discover"

    fun squash(x: Double): Double = x / (1 + x)

    /**
     * ACT-R base-level activation: ln(Σ dtᵢ^-d) over the play-timestamp ring,
     * clamped at 0 so one stale play never reads as heavy rotation.
     */
    fun baseLevelActivation(
        brain: MusicBrain,
        trackId: String,
        nowMs: Long,
    ): Double {
        val stamps = brain.trackPlays[trackId] ?: return 0.0
        var sum = 0.0
        for (ts in stamps) {
            val dtHours = ((nowMs - ts) / 3_600_000.0).coerceAtLeast(MusicBrainParams.ACT_DT_FLOOR_HOURS)
            sum += dtHours.pow(-MusicBrainParams.ACT_DECAY)
        }
        if (sum <= 0.0) return 0.0
        return maxOf(ln(sum), 0.0)
    }

    internal fun surfaceWeights(surface: String): MusicSurfaceWeights =
        when (surface) {
            SURFACE_QUICK_PICKS, SURFACE_HEAVY_ROTATION -> {
                MusicSurfaceWeights(fam = 0.50, act = 0.35, rot = 0.25, prox = 0.10, cooc = 0.15, ctx = 0.15, discovery = 0.05)
            }

            SURFACE_RADIO -> {
                MusicSurfaceWeights(fam = 0.22, act = 0.08, rot = 0.15, prox = 0.18, cooc = 0.28, ctx = 0.16, discovery = 0.42)
            }

            SURFACE_SIMILAR, SURFACE_DISCOVER, SURFACE_DAILY_DISCOVER -> {
                MusicSurfaceWeights(fam = 0.15, act = 0.05, rot = 0.10, prox = 0.20, cooc = 0.20, ctx = 0.08, discovery = 0.60)
            }

            else -> {
                MusicSurfaceWeights(fam = 0.35, act = 0.20, rot = 0.20, prox = 0.15, cooc = 0.15, ctx = 0.12, discovery = 0.20)
            }
        }

    fun coocScore(
        brain: MusicBrain,
        artistKey: String,
        anchors: List<String>,
    ): Double {
        if (artistKey.isEmpty() || brain.artistCooc.isEmpty()) return 0.0
        var best = 0.0
        for (anchor in anchors) {
            if (anchor == artistKey) continue
            val w = brain.artistCooc[musicPairKey(artistKey, anchor)] ?: continue
            best = maxOf(best, squash(w))
        }
        return best
    }

    fun relatedGraphScore(
        brain: MusicBrain,
        artistKey: String,
        anchors: List<String>,
    ): Double {
        if (artistKey.isEmpty() || brain.artistRelated.isEmpty() || anchors.isEmpty()) return 0.0
        var best = 0.0
        for (anchor in anchors) {
            if (anchor == artistKey) continue
            val fwdIdx = brain.artistRelated[anchor]?.indexOf(artistKey) ?: -1
            if (fwdIdx >= 0) {
                val factor =
                    (1.0 - fwdIdx * MusicBrainParams.RELATED_GRAPH_RANK_DECAY)
                        .coerceAtLeast(MusicBrainParams.RELATED_GRAPH_MIN_FACTOR)
                best = maxOf(best, MusicBrainParams.RELATED_GRAPH_BASE_WEIGHT * factor)
            }
            val revIdx = brain.artistRelated[artistKey]?.indexOf(anchor) ?: -1
            if (revIdx >= 0) {
                val factor =
                    (1.0 - revIdx * MusicBrainParams.RELATED_GRAPH_RANK_DECAY)
                        .coerceAtLeast(MusicBrainParams.RELATED_GRAPH_MIN_FACTOR)
                best = maxOf(best, MusicBrainParams.RELATED_GRAPH_REVERSE_WEIGHT * factor)
            }
        }
        return best
    }

    fun adjacencyScore(
        brain: MusicBrain,
        artistKey: String,
        anchors: List<String>,
    ): Double = maxOf(coocScore(brain, artistKey, anchors), relatedGraphScore(brain, artistKey, anchors))

    /** Time-of-day fit: purely additive, never a filter, damped when the bucket is thin. */
    fun contextScore(
        brain: MusicBrain,
        bucket: MusicTimeBucket,
        genre: String?,
    ): Double {
        if (genre.isNullOrBlank()) return 0.0
        val hist = brain.timeBuckets[bucket] ?: return 0.0
        val total = hist.values.sum()
        if (total <= 0.0) return 0.0
        val share = (hist[genre] ?: 0.0) / total
        val confidence = total / (total + MusicBrainParams.CONTEXT_CONFIDENCE_K)
        return share * confidence
    }

    fun isInDislikeCooldown(
        brain: MusicBrain,
        artistKey: String,
        nowMs: Long,
    ): Boolean {
        val ts = brain.dislikedArtists[artistKey] ?: return false
        return nowMs - ts < MusicBrainParams.DISLIKE_COOLDOWN_MS
    }

    private fun isFreshnessSurface(surface: String): Boolean =
        surface == SURFACE_RADIO ||
            surface == SURFACE_SIMILAR ||
            surface == SURFACE_DISCOVER ||
            surface == SURFACE_DAILY_DISCOVER

    private fun scoreCandidate(
        brain: MusicBrain,
        input: MusicRankInput,
        w: MusicSurfaceWeights,
        anchors: List<String>,
        bucket: MusicTimeBucket,
        surface: String,
        nowMs: Long,
    ): Double {
        val keys = input.identityKeys()
        val fam = keys.mapNotNull { brain.artistAffinity[it]?.score }.maxOrNull() ?: 0.0
        val act = squash(baseLevelActivation(brain, input.trackId, nowMs))
        val rot = keys.mapNotNull { brain.recentRotation[it] }.maxOrNull()?.coerceIn(0.0, 1.0) ?: 0.0
        val prox = (input.genre?.let { brain.genreAffinity[it] } ?: 0.0).coerceIn(0.0, 1.0)
        val cooc = keys.maxOfOrNull { adjacencyScore(brain, it, anchors) } ?: 0.0
        val ctx = contextScore(brain, bucket, input.genre)
        val isSeen = keys.any { it in brain.seenArtists }
        val novel = if (keys.isEmpty() || isSeen) 0.0 else 1.0
        val discovery = w.discovery * novel * brain.discoveryAppetite

        val lastPlayTs = brain.trackPlays[input.trackId]?.maxOrNull() ?: 0L
        val activeSessionBoost =
            if (surface == SURFACE_HEAVY_ROTATION && lastPlayTs > 0L) {
                val hoursSince = ((nowMs - lastPlayTs).coerceAtLeast(0L)).toDouble() / 3_600_000.0
                if (hoursSince <= 12.0) 0.25 * kotlin.math.exp(-hoursSince / 6.0) else 0.0
            } else {
                0.0
            }

        val base = w.fam * fam + w.act * act + w.rot * rot + w.prox * prox + w.cooc * cooc + w.ctx * ctx + discovery + activeSessionBoost
        val cooldown =
            if (keys.any { isInDislikeCooldown(brain, it, nowMs) }) MusicBrainParams.DISLIKE_COOLDOWN_MULTIPLIER else 1.0
        val skipCooldown =
            if (MusicBrainLearn.isTrackInSkipCooldown(brain, input.trackId, input.canonicalKey, nowMs)) {
                MusicBrainParams.SKIP_TRACK_COOLDOWN_MULTIPLIER
            } else {
                1.0
            }
        val recentPlayPenalty =
            if (isFreshnessSurface(surface)) {
                if (lastPlayTs > 0L && nowMs - lastPlayTs < MusicBrainParams.RECENT_RADIO_TRACK_SUPPRESS_MS) {
                    MusicBrainParams.RECENT_RADIO_TRACK_MULTIPLIER
                } else {
                    1.0
                }
            } else {
                1.0
            }
        val quickPicksSatiety =
            if (surface == SURFACE_QUICK_PICKS &&
                brain.totalPlays >= MusicBrainParams.QUICK_PICKS_SATIETY_MIN_PLAYS &&
                lastPlayTs > 0L &&
                nowMs - lastPlayTs in 0L until MusicBrainParams.QUICK_PICKS_SATIETY_WINDOW_MS
            ) {
                MusicBrainParams.QUICK_PICKS_SATIETY_MULTIPLIER
            } else {
                1.0
            }
        val fanEditPenalty = if (input.isFanEdit) MusicBrainParams.FAN_EDIT_MULTIPLIER else 1.0
        val langPenalty = MusicBrainLearn.languagePenaltyMultiplier(brain, input.language, nowMs)
        return base * cooldown * skipCooldown * recentPlayPenalty * quickPicksSatiety * fanEditPenalty * langPenalty
    }

    fun surfaceTargetNovelty(
        surface: String,
        appetite: Double,
    ): Double {
        val base =
            when (surface) {
                SURFACE_QUICK_PICKS, SURFACE_HEAVY_ROTATION -> 0.15
                SURFACE_RADIO -> 0.35
                SURFACE_SIMILAR -> 0.55
                SURFACE_DISCOVER, SURFACE_DAILY_DISCOVER -> 0.75
                else -> 0.30
            }
        val flex =
            when (surface) {
                SURFACE_RADIO, SURFACE_SIMILAR, SURFACE_DISCOVER, SURFACE_DAILY_DISCOVER -> {
                    (appetite - MusicBrainParams.DISCOVERY_NEUTRAL) * 0.5
                }

                else -> {
                    0.0
                }
            }
        return (base + flex).coerceIn(MusicBrainParams.NOVELTY_MIN, MusicBrainParams.NOVELTY_MAX)
    }

    /** A novel artist only counts as discovery (not noise) when adjacent to existing taste. */
    fun isTasteAdjacent(
        brain: MusicBrain,
        input: MusicRankInput,
        anchors: List<String>,
    ): Boolean =
        input.identityKeys().any { adjacencyScore(brain, it, anchors) > 0.0 } ||
            (input.genre?.let { brain.genreAffinity[it] } ?: 0.0) > MusicBrainParams.ADJACENT_GENRE_THRESHOLD

    /**
     * The full pipeline: score → hard-drop blocked → sink dislike-cooldowns to the
     * end → compose to the surface's novelty target → spread long same-artist runs.
     */
    fun rank(
        brain: MusicBrain,
        inputs: List<MusicRankInput>,
        surface: String,
        nowMs: Long,
    ): List<Int> {
        if (inputs.size <= 1) return inputs.indices.toList()

        val w = surfaceWeights(surface)
        val bucket = MusicTimeBucket.fromTimestamp(nowMs)
        val anchors = brain.topArtists(MusicBrainParams.COOC_ANCHOR_ARTISTS).map { it.first }

        val scores = inputs.map { scoreCandidate(brain, it, w, anchors, bucket, surface, nowMs) }
        val order =
            inputs.indices
                .sortedWith(
                    compareByDescending<Int> { scores[it] }
                        .thenBy { inputs[it].isFanEdit }
                        .thenBy { it },
                )
                .filterNot { idx -> inputs[idx].identityKeys().any { brain.isArtistBlocked(it) } }

        val (suppressed, primary) =
            order.partition { idx ->
                val inp = inputs[idx]
                val keys = inp.identityKeys()
                keys.any { isInDislikeCooldown(brain, it, nowMs) } ||
                    MusicBrainLearn.isTrackInSkipCooldown(brain, inp.trackId, inp.canonicalKey, nowMs) ||
                    MusicBrainLearn.languagePenaltyMultiplier(brain, inp.language, nowMs) <= 0.15
            }

        val target = surfaceTargetNovelty(surface, brain.discoveryAppetite)
        val novel =
            primary
                .filter { idx ->
                    val keys = inputs[idx].identityKeys()
                    keys.isNotEmpty() && keys.none { it in brain.seenArtists }
                }.toSet()
        val adjacent = primary.filter { it in novel && isTasteAdjacent(brain, inputs[it], anchors) }.toSet()
        val composed = composeToRatio(primary, novel, adjacent, target)

        val surfaceOrdered =
            if (surface == SURFACE_HEAVY_ROTATION) {
                prioritizeOnePerArtist(composed, inputs)
            } else {
                composed
            }

        val maxRun =
            if (surface == SURFACE_RADIO || surface == SURFACE_HEAVY_ROTATION) {
                MusicBrainParams.RADIO_MAX_CONSECUTIVE_ARTIST
            } else {
                MusicBrainParams.MAX_CONSECUTIVE_ARTIST
            }
        return spreadArtists(surfaceOrdered + suppressed, inputs, maxRun)
    }

    /** Places each distinct artist's highest-ranked track before secondary repeats on Speed Dial. */
    private fun prioritizeOnePerArtist(
        order: List<Int>,
        inputs: List<MusicRankInput>,
    ): List<Int> {
        if (order.size <= 1) return order
        val seenArtists = HashSet<String>()
        val firstWave = ArrayList<Int>(order.size)
        val overflow = ArrayList<Int>()
        for (idx in order) {
            val keys = inputs[idx].identityKeys()
            if (keys.isEmpty() || keys.none { it in seenArtists }) {
                seenArtists.addAll(keys)
                firstWave.add(idx)
            } else {
                overflow.add(idx)
            }
        }
        if (overflow.isEmpty()) return firstWave
        firstWave.addAll(overflow)
        return firstWave
    }

    /** Interleave familiar and novel picks toward the target ratio, adjacent novelty first. */
    internal fun composeToRatio(
        order: List<Int>,
        novel: Set<Int>,
        adjacent: Set<Int>,
        target: Double,
    ): List<Int> {
        val novelQueue = ArrayDeque(order.filter { it in novel && it in adjacent } + order.filter { it in novel && it !in adjacent })
        val familiarQueue = ArrayDeque(order.filter { it !in novel })
        val result = ArrayList<Int>(order.size)
        var novelCount = 0.0
        repeat(order.size) {
            val wantNovel =
                when {
                    novelQueue.isEmpty() -> false
                    familiarQueue.isEmpty() -> true
                    else -> (novelCount + 0.5) / (result.size + 1.0) < target
                }
            if (wantNovel) {
                result.add(novelQueue.removeFirst())
                novelCount += 1.0
            } else {
                result.add(familiarQueue.removeFirst())
            }
        }
        return result
    }

    /**
     * Break same-artist runs longer than [maxRun]. Short runs are GOOD for music
     * shelves (album blocks) — only long ones get broken, and only when a
     * different-artist candidate actually exists further down. [previousArtist]
     * seeds the run so a batch appended after an existing queue also avoids a
     * same-artist seam at the boundary. Unknown artists (empty key) never count
     * as a run — two unattributed tracks are not evidence of repetition.
     */
    internal fun spreadArtists(
        order: List<Int>,
        inputs: List<MusicRankInput>,
        maxRun: Int = MusicBrainParams.MAX_CONSECUTIVE_ARTIST,
        previousArtist: String? = null,
        previousArtists: Set<String> = emptySet(),
        leadCooldownArtists: Set<String> = emptySet(),
        leadCooldownSlots: Int = 0,
    ): List<Int> {
        val identityKeys = Array(inputs.size) { inputs[it].identityKeys() }
        val used = BooleanArray(order.size)
        val result = ArrayList<Int>(order.size)
        var firstUnused = 0
        var lastArtistKeys: Set<String> =
            buildSet {
                previousArtist?.takeIf { it.isNotEmpty() }?.let(::add)
                addAll(previousArtists)
            }
        var run = if (lastArtistKeys.isNotEmpty()) maxRun else 0

        fun overlaps(
            keys: Set<String>,
            other: Set<String>,
        ): Boolean = keys.isNotEmpty() && other.isNotEmpty() && keys.any { it in other }

        while (result.size < order.size) {
            while (firstUnused < order.size && used[firstUnused]) firstUnused++
            if (firstUnused >= order.size) break
            val slot = result.size
            val avoidLead = slot < leadCooldownSlots && leadCooldownArtists.isNotEmpty()
            val avoidLast = run >= maxRun && lastArtistKeys.isNotEmpty()
            var pickPos = -1
            if (avoidLead || avoidLast) {
                var fallbackLastAlt = -1
                for (p in firstUnused until order.size) {
                    if (used[p]) continue
                    val keys = identityKeys[order[p]]
                    val notLast = !avoidLast || !overlaps(keys, lastArtistKeys)
                    val notLead = !avoidLead || !overlaps(keys, leadCooldownArtists)
                    if (notLast && notLead) {
                        pickPos = p
                        break
                    }
                    if (avoidLast && fallbackLastAlt < 0 && notLast) {
                        fallbackLastAlt = p
                    }
                }
                if (pickPos < 0 && fallbackLastAlt >= 0) {
                    pickPos = fallbackLastAlt
                }
            }
            if (pickPos < 0) pickPos = firstUnused
            used[pickPos] = true
            val idx = order[pickPos]
            val keys = identityKeys[idx]
            if (overlaps(keys, lastArtistKeys)) {
                run += 1
            } else {
                run = 1
                lastArtistKeys = keys
            }
            result.add(idx)
        }
        return result
    }

    /**
     * On Repeat: tracks ordered by raw ACT-R activation. Zero network — the caller
     * resolves display data from [MusicBrain.trackMeta]. Blocked artists are skipped;
     * a track with no meta is kept (it just cannot be attributed).
     */
    fun heavyRotation(
        brain: MusicBrain,
        nowMs: Long,
        limit: Int,
    ): List<String> =
        brain.trackPlays.keys
            .asSequence()
            .filter { trackId ->
                val meta = brain.trackMeta[trackId]
                val blockedOrDisliked =
                    meta != null &&
                        (
                            brain.isArtistBlocked(meta.artistKey) ||
                                isInDislikeCooldown(brain, meta.artistKey, nowMs)
                        )
                if (blockedOrDisliked) return@filter false
                val canonical =
                    meta?.let { m ->
                        val titleKey = musicCanonicalTitleKey(m.title, listOfNotNull(m.artist.takeIf(String::isNotBlank)))
                        MusicBrainLearn.canonicalSkipKey(titleKey, m.artistKey)
                    }.orEmpty()
                !MusicBrainLearn.isTrackInSkipCooldown(brain, trackId, canonical, nowMs)
            }.map { it to baseLevelActivation(brain, it, nowMs) }
            .filter { it.second > 0.0 }
            .sortedByDescending { it.second }
            .take(limit)
            .map { it.first }
            .toList()

    /**
     * Rediscover: one best track per loved-but-quiet artist — strong affinity,
     * enough counted plays, and nothing played for [MusicBrainParams.REDISCOVER_STALE_MS].
     * Ordered by affinity so the most-missed artist leads. Zero network.
     */
    fun rediscover(
        brain: MusicBrain,
        nowMs: Long,
        limit: Int,
    ): List<String> {
        val staleBefore = nowMs - MusicBrainParams.REDISCOVER_STALE_MS

        // One pass over the track library: the best-remembered track per artist
        // (most ring entries, newest play breaks ties).
        data class Best(
            val trackId: String,
            val plays: Int,
            val newest: Long,
        )
        val bestByArtist = HashMap<String, Best>()
        for ((trackId, meta) in brain.trackMeta) {
            val stamps = brain.trackPlays[trackId] ?: continue
            if (stamps.isEmpty()) continue
            val candidate = Best(trackId, stamps.size, stamps.max())
            val current = bestByArtist[meta.artistKey]
            if (current == null ||
                candidate.plays > current.plays ||
                (candidate.plays == current.plays && candidate.newest > current.newest)
            ) {
                bestByArtist[meta.artistKey] = candidate
            }
        }

        return brain.artistAffinity.entries
            .asSequence()
            .filter { (key, aff) ->
                aff.plays >= MusicBrainParams.REDISCOVER_MIN_PLAYS &&
                    aff.score >= MusicBrainParams.REDISCOVER_MIN_SCORE &&
                    aff.lastPlayed in 1 until staleBefore &&
                    !brain.isArtistBlocked(key) &&
                    !isInDislikeCooldown(brain, key, nowMs)
            }.sortedByDescending { it.value.score }
            .mapNotNull { (key, _) -> bestByArtist[key]?.trackId }
            .take(limit)
            .toList()
    }

    /**
     * Time-of-day rotation: tracks the user actually plays in the CURRENT time
     * bucket, ranked by in-bucket play count with activation as the tie-break.
     * Bucket-conditional, so it complements (not duplicates) On Repeat. Zero network.
     */
    fun timeOfDayRotation(
        brain: MusicBrain,
        nowMs: Long,
        limit: Int,
    ): List<String> {
        val zone = ZoneId.systemDefault()
        val bucket = MusicTimeBucket.fromTimestamp(nowMs, zone)
        return brain.trackPlays.entries
            .asSequence()
            .filter { (trackId, _) ->
                val meta = brain.trackMeta[trackId]
                meta == null ||
                    (!brain.isArtistBlocked(meta.artistKey) && !isInDislikeCooldown(brain, meta.artistKey, nowMs))
            }.map { (trackId, stamps) ->
                Triple(trackId, stamps.count { MusicTimeBucket.fromTimestamp(it, zone) == bucket }, stamps)
            }.filter { it.second >= MusicBrainParams.TIME_BUCKET_MIN_PLAYS }
            .map { (trackId, inBucketCount, _) ->
                Triple(trackId, inBucketCount, baseLevelActivation(brain, trackId, nowMs))
            }.sortedWith(
                compareByDescending<Triple<String, Int, Double>> { it.second }
                    .thenByDescending { it.third },
            ).take(limit)
            .map { it.first }
            .toList()
    }
}
