/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.innertube.YouTubeSearchParams
import io.github.aedev.flow.innertube.pages.explore.ExploreDestination

/**
 * Pure policy for YouTube-like freshness rotation on SuperTube Home searches, Explore destination
 * rotation, and user-facing refresh failure snackbar gating.
 */
internal object HomeDiscoveryParamsPolicy {
    val THIS_MONTH_PARAMS: String? =
        YouTubeSearchParams.build(
            contentType = YouTubeSearchParams.ContentType.VIDEO,
            uploadDate = YouTubeSearchParams.UploadDate.THIS_MONTH,
        )

    val THIS_WEEK_PARAMS: String? =
        YouTubeSearchParams.build(
            contentType = YouTubeSearchParams.ContentType.VIDEO,
            uploadDate = YouTubeSearchParams.UploadDate.THIS_WEEK,
        )

    private val EXPLORE_FALLBACK_DESTINATIONS =
        listOf(
            ExploreDestination.LEARNING,
            ExploreDestination.GAMING,
            ExploreDestination.NEWS,
            ExploreDestination.SPORTS,
        )

    /**
     * Mixes unfiltered high-relevance searches (`null`) with recency-filtered (`THIS_MONTH` /
     * `THIS_WEEK`) searches so Home always brings fresh recent uploads on initial load and across
     * pull-to-refresh cycles.
     */
    fun wave1Params(
        queryIndex: Int,
        forceRefresh: Boolean,
        refreshEpoch: Int,
    ): String? =
        if (forceRefresh) {
            if ((queryIndex + refreshEpoch) % 2 == 1) {
                if (refreshEpoch % 2 == 0) THIS_MONTH_PARAMS else THIS_WEEK_PARAMS
            } else {
                null
            }
        } else {
            if (queryIndex % 3 == 1) THIS_MONTH_PARAMS else null
        }

    fun wave2Params(
        queryIndex: Int,
        forceRefresh: Boolean,
        refreshEpoch: Int,
    ): String? =
        if (forceRefresh || queryIndex % 2 == 0) {
            if ((queryIndex + refreshEpoch) % 2 == 0) THIS_MONTH_PARAMS else THIS_WEEK_PARAMS
        } else {
            null
        }

    fun fallbackFreshParams(slot: Int): String? =
        if (Math.floorMod(slot, 2) == 0) THIS_MONTH_PARAMS else THIS_WEEK_PARAMS

    fun loadMoreParams(
        slot: Int,
        refreshEpoch: Int,
    ): String? =
        if (Math.floorMod(slot, 2) == 0) {
            fallbackFreshParams(Math.floorDiv(slot, 2) + refreshEpoch)
        } else {
            null
        }

    fun exploreDestinationsFor(
        epoch: Int,
        count: Int = 2,
    ): List<ExploreDestination> {
        val total = EXPLORE_FALLBACK_DESTINATIONS.size
        val start = ((epoch % total) + total) % total
        return (0 until count.coerceIn(1, total)).map { offset ->
            EXPLORE_FALLBACK_DESTINATIONS[(start + offset) % total]
        }
    }

    /**
     * Only alert the user with "Couldn't refresh your feed" when they explicitly pulled to refresh
     * (or clicked retry) AND an existing feed stayed on screen AND fallback recovery found nothing.
     * Automatic startup background refreshes stay silent when cached cards are already visible.
     */
    fun shouldNotifyRefreshFailure(
        isUserRefresh: Boolean,
        keptFeed: Boolean,
        recoveredAfterFallback: Boolean,
    ): Boolean = isUserRefresh && keptFeed && !recoveredAfterFallback
}
