/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.home

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HomeDiscoveryParamsPolicyTest {
    @Test
    fun `wave1Params and wave2Params mix unfiltered and recent upload filters across refresh epochs`() {
        val epoch0Params = (0 until 5).map { HomeDiscoveryParamsPolicy.wave1Params(it, forceRefresh = true, refreshEpoch = 0) }
        val epoch1Params = (0 until 5).map { HomeDiscoveryParamsPolicy.wave1Params(it, forceRefresh = true, refreshEpoch = 1) }

        assertThat(epoch0Params).contains(HomeDiscoveryParamsPolicy.THIS_MONTH_PARAMS)
        assertThat(epoch0Params).contains(null)
        assertThat(epoch1Params).contains(HomeDiscoveryParamsPolicy.THIS_WEEK_PARAMS)
        assertThat(epoch1Params).isNotEqualTo(epoch0Params)
    }

    @Test
    fun `exploreDestinationsFor rotates cleanly across epochs`() {
        val first = HomeDiscoveryParamsPolicy.exploreDestinationsFor(epoch = 0, count = 2)
        val second = HomeDiscoveryParamsPolicy.exploreDestinationsFor(epoch = 1, count = 2)

        assertThat(first).hasSize(2)
        assertThat(second).hasSize(2)
        assertThat(first).isNotEqualTo(second)
    }

    @Test
    fun `shouldNotifyRefreshFailure stays silent on cold boot and after fallback recovery`() {
        assertThat(
            HomeDiscoveryParamsPolicy.shouldNotifyRefreshFailure(
                isUserRefresh = false,
                keptFeed = true,
                recoveredAfterFallback = false,
            ),
        ).isFalse()

        assertThat(
            HomeDiscoveryParamsPolicy.shouldNotifyRefreshFailure(
                isUserRefresh = true,
                keptFeed = true,
                recoveredAfterFallback = true,
            ),
        ).isFalse()

        assertThat(
            HomeDiscoveryParamsPolicy.shouldNotifyRefreshFailure(
                isUserRefresh = true,
                keptFeed = false,
                recoveredAfterFallback = false,
            ),
        ).isFalse()

        assertThat(
            HomeDiscoveryParamsPolicy.shouldNotifyRefreshFailure(
                isUserRefresh = true,
                keptFeed = true,
                recoveredAfterFallback = false,
            ),
        ).isTrue()
    }

    @Test
    fun `wave1Params rotates across four distinct freshness and sort slices`() {
        val epochs =
            (0 until 4).map { epoch ->
                (0 until 6).map { HomeDiscoveryParamsPolicy.wave1Params(it, forceRefresh = true, refreshEpoch = epoch) }
            }

        assertThat(epochs.toSet()).hasSize(4)
        assertThat(epochs.flatten()).containsAtLeast(
            null,
            HomeDiscoveryParamsPolicy.THIS_MONTH_PARAMS,
            HomeDiscoveryParamsPolicy.THIS_WEEK_PARAMS,
            HomeDiscoveryParamsPolicy.RECENT_VIEW_COUNT_PARAMS,
            HomeDiscoveryParamsPolicy.TODAY_PARAMS,
        )
    }

    @Test
    fun `loadMoreParams rotates fresh upload and sort filters with null across slots and refresh epochs`() {
        val epoch0 = (0 until 4).map { HomeDiscoveryParamsPolicy.loadMoreParams(slot = it, refreshEpoch = 0) }
        val epoch1 = (0 until 4).map { HomeDiscoveryParamsPolicy.loadMoreParams(slot = it, refreshEpoch = 1) }

        assertThat(epoch0)
            .containsExactly(
                HomeDiscoveryParamsPolicy.THIS_MONTH_PARAMS,
                null,
                HomeDiscoveryParamsPolicy.THIS_WEEK_PARAMS,
                null,
            ).inOrder()
        assertThat(epoch1)
            .containsExactly(
                HomeDiscoveryParamsPolicy.THIS_WEEK_PARAMS,
                null,
                HomeDiscoveryParamsPolicy.RECENT_VIEW_COUNT_PARAMS,
                null,
            ).inOrder()
    }
}
