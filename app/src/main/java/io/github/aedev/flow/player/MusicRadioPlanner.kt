package io.github.aedev.flow.player

import io.github.aedev.flow.data.localmedia.LocalMediaIds
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.music.model.artistIdentityKeys
import io.github.aedev.flow.data.music.model.dedupeCanonicalSongs
import io.github.aedev.flow.data.music.model.isSameSongOrVariantPrepared
import io.github.aedev.flow.data.music.model.musicDetectLanguage
import io.github.aedev.flow.data.music.model.musicIsFanEditVariant
import io.github.aedev.flow.data.music.model.prepareCanonical
import io.github.aedev.flow.data.recommendation.music.primaryArtistKey

/**
 * Decides whether a playlist change opens a new radio session or continues the current one.
 *
 * The queue alone cannot tell the two apart: an in-queue skip and an explicit "Start radio" both
 * arrive as PLAYLIST_CHANGED, and a radio seeded from the playing track always looks like the
 * session it is meant to replace. An explicit request therefore carries its own seed.
 */
internal object MusicRadioPlanner {
    data class QueueContext(
        val reseed: Boolean,
        val explicit: Boolean,
        val knownIds: List<String>,
    )

    fun resolveQueueContext(
        currentId: String,
        queueIds: List<String>,
        previousIds: List<String>?,
        explicitSeedId: String?,
    ): QueueContext {
        if (explicitSeedId == currentId) {
            return QueueContext(reseed = true, explicit = true, knownIds = queueIds)
        }

        val previous =
            previousIds
                ?: return QueueContext(reseed = true, explicit = false, knownIds = queueIds)

        // Same session when the track was already part of the previous queue: skips and queue
        // jumps rebuild the playlist (sometimes with a pruned list), but the user never left
        // their queue — only a track from OUTSIDE it reseeds.
        val sameContext = previous == queueIds || currentId in previous
        if (!sameContext) {
            return QueueContext(reseed = true, explicit = false, knownIds = queueIds)
        }

        // A pruned rebuild (stale mirror) must not shrink the known context.
        val knownIds = if (queueIds.size < previous.size) (previous + queueIds).distinct() else queueIds
        return QueueContext(reseed = false, explicit = false, knownIds = knownIds)
    }

    /**
     * The list under the toggle is the up-next buffer, so it is ordered once here and consumed
     * from the head. Ordering it for display and re-ordering it again at append time is what made
     * the queue fill with tracks other than the ones on screen.
     */
    const val MAX_POOL_SIZE = 100

    /**
     * Songs one artist may hold in the station at a time.
     *
     * US webcasting's sound recording performance complement allows four songs per artist in any
     * three hours — roughly fifty tracks — and that is the loosest any licensed radio product
     * runs. Artist variety is also the dimension listeners actually register as diversity, so two
     * across a hundred-track pool sits deliberately well inside the legal floor.
     */
    const val MAX_TRACKS_PER_ARTIST = 2

    /** The pool a fresh station starts with. */
    fun seedPool(
        candidates: List<MusicTrack>,
        currentId: String?,
        queueIds: Set<String>,
        seedTrack: MusicTrack? = null,
        queueTracks: List<MusicTrack> = emptyList(),
        avoidedLanguages: Set<String> = emptySet(),
    ): List<MusicTrack> {
        val heldTracks =
            buildList {
                if (seedTrack != null) add(seedTrack)
                addAll(queueTracks)
            }.distinctBy { it.videoId }
        return capArtists(
            filterCandidates(
                candidates = candidates,
                currentId = currentId,
                blockedIds = queueIds,
                excludedTracks = heldTracks,
                allowFanEdits = seedTrack?.let { musicIsFanEditVariant(it.title) } == true,
                avoidedLanguages = avoidedLanguages,
            ),
            expandedArtistCounts(heldTracks),
        ).take(MAX_POOL_SIZE)
    }

    private fun filterCandidates(
        candidates: List<MusicTrack>,
        currentId: String?,
        blockedIds: Set<String>,
        excludedTracks: List<MusicTrack>,
        allowFanEdits: Boolean,
        avoidedLanguages: Set<String>,
    ): List<MusicTrack> {
        val excludedPrepared =
            if (excludedTracks.isEmpty()) emptyList() else excludedTracks.map { it.prepareCanonical() }
        val unique =
            candidates
                .distinctBy { it.videoId }
                .filterNot { cand ->
                    cand.videoId == currentId ||
                        cand.videoId in blockedIds ||
                        (avoidedLanguages.isNotEmpty() && musicDetectLanguage(cand.title, cand.artist) in avoidedLanguages) ||
                        (
                            excludedPrepared.isNotEmpty() &&
                                cand.prepareCanonical().let { prepared ->
                                    excludedPrepared.any { isSameSongOrVariantPrepared(it, prepared) }
                                }
                        )
                }
        val clean =
            if (allowFanEdits) {
                unique
            } else {
                unique.filterNot { musicIsFanEditVariant(it.title) }.ifEmpty { unique }
            }
        return clean.dedupeCanonicalSongs()
    }

    /**
     * Drops an artist's surplus tracks, keeping the order it was handed. Ranking and artist spread
     * run first, so the survivors are that artist's best-placed entries rather than an arbitrary
     * two. Matches across both browseId and normalized artist names so missing IDs never slip past.
     */
    private fun capArtists(
        tracks: List<MusicTrack>,
        alreadyHeld: Map<String, Int>,
    ): List<MusicTrack> {
        val counts = HashMap(alreadyHeld)
        return tracks.filter { track ->
            val keys = track.artistIdentityKeys()
            val held = keys.maxOfOrNull { counts[it] ?: 0 } ?: 0
            if (held >= MAX_TRACKS_PER_ARTIST) {
                false
            } else {
                val next = held + 1
                for (key in keys) {
                    counts[key] = maxOf(counts[key] ?: 0, next)
                }
                true
            }
        }
    }

    private fun expandedArtistCounts(tracks: List<MusicTrack>): Map<String, Int> {
        if (tracks.isEmpty()) return emptyMap()
        val counts = HashMap<String, Int>()
        for (track in tracks) {
            val keys = track.artistIdentityKeys()
            val next = (keys.maxOfOrNull { counts[it] ?: 0 } ?: 0) + 1
            for (key in keys) {
                counts[key] = maxOf(counts[key] ?: 0, next)
            }
        }
        return counts
    }

    fun artistCounts(tracks: List<MusicTrack>): Map<String, Int> = tracks.groupingBy { it.primaryArtistKey() }.eachCount()

    /** Grows the pool without disturbing what is already in it, and without letting it run away. */
    fun growPool(
        existing: List<MusicTrack>,
        incoming: List<MusicTrack>,
        currentId: String?,
        queueIds: Set<String>,
        seedTrack: MusicTrack? = null,
        queueTracks: List<MusicTrack> = emptyList(),
        avoidedLanguages: Set<String> = emptySet(),
    ): List<MusicTrack> {
        val room = MAX_POOL_SIZE - existing.size
        if (room <= 0) return existing
        val existingIds = existing.mapTo(HashSet()) { it.videoId }
        val heldTracks =
            buildList {
                if (seedTrack != null) add(seedTrack)
                addAll(queueTracks)
                addAll(existing)
            }.distinctBy { it.videoId }
        val fresh =
            capArtists(
                filterCandidates(
                    candidates = incoming,
                    currentId = currentId,
                    blockedIds = queueIds + existingIds,
                    excludedTracks = heldTracks,
                    allowFanEdits = seedTrack?.let { musicIsFanEditVariant(it.title) } == true,
                    avoidedLanguages = avoidedLanguages,
                ),
                expandedArtistCounts(heldTracks),
            ).take(room)
        return if (fresh.isEmpty()) existing else existing + fresh
    }

    const val MAX_RADIO_ANCHORS = 8

    /**
     * The tracks a station refills from once YouTube's continuation runs out: the seed and the
     * songs YouTube placed closest to it. Refilling from the newest tail instead chains each mix
     * off the last one, and a few hops later the station has wandered off the seed's genre.
     */
    fun radioAnchors(
        seedId: String,
        firstPage: List<MusicTrack>,
    ): List<String> =
        (listOf(seedId) + firstPage.map { it.videoId })
            .filterNot(LocalMediaIds::isLocal)
            .distinct()
            .take(MAX_RADIO_ANCHORS)

    fun nextAnchor(
        anchors: List<String>,
        used: Set<String>,
    ): String? = anchors.firstOrNull { it !in used }

    /** What the queue takes next: the head of the list the user is looking at, in that order. */
    fun nextBatch(
        pool: List<MusicTrack>,
        queueIds: Set<String>,
        limit: Int,
    ): List<MusicTrack> = pool.filterNot { it.videoId in queueIds }.take(limit)
}
