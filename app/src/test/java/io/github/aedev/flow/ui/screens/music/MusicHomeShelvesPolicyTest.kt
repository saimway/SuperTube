/*
 * Copyright (C) 2025-2026 Flow | A-EDev
 *
 * This file is part of Flow (https://github.com/Flow-Tube/Flow).
 */

package io.github.aedev.flow.ui.screens.music

import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.music.model.MusicArtist
import io.github.aedev.flow.data.music.model.MusicTrack
import org.junit.Test

class MusicHomeShelvesPolicyTest {
    private fun track(
        id: String,
        title: String = "Song $id",
        artist: String = "Artist $id",
        artistId: String = "UC_$id",
        duration: Int = 210,
        isVideoSong: Boolean = false,
    ) = MusicTrack(
        videoId = id,
        title = title,
        artist = artist,
        thumbnailUrl = "https://img.example/$id.jpg",
        duration = duration,
        channelId = artistId,
        isVideoSong = isVideoSong,
        artists = listOf(MusicArtist(artist, artistId)),
    )

    @Test
    fun `stabilizeSpeedDial keeps exact tile order when active track is already on first page`() {
        val existing = (0 until 12).map { track("t$it") }
        val active = existing[2]

        val result =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = existing,
                rankedPool = existing.reversed(),
                activeTrack = active,
                forceRebuild = false,
            )

        assertThat(result.map { it.videoId }).containsExactlyElementsIn(existing.map { it.videoId }).inOrder()
    }

    @Test
    fun `stabilizeSpeedDial surfaces newly played track at slot 0 without shuffling remaining tiles`() {
        val existing = (0 until 12).map { track("t$it") }
        val newActive = track("search_hit")

        val result =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = existing,
                rankedPool = emptyList(),
                activeTrack = newActive,
                forceRebuild = false,
            )

        assertThat(result.first().videoId).isEqualTo("search_hit")
        assertThat(result.drop(1).map { it.videoId }).containsExactlyElementsIn(existing.map { it.videoId }).inOrder()
    }

    @Test
    fun `stabilizeSpeedDial pulls late page track onto page 1 when index is 5 or greater`() {
        val existing = (0 until 12).map { track("t$it") }
        val lateActive = existing[6]

        val result =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = existing,
                rankedPool = emptyList(),
                activeTrack = lateActive,
                forceRebuild = false,
            )

        assertThat(result.first().videoId).isEqualTo("t6")
        assertThat(result.map { it.videoId }).hasSize(12)
        assertThat(result.drop(1).map { it.videoId }).doesNotContain("t6")
    }

    @Test
    fun `stabilizeSpeedDial preserves actively played or favorited fan edit while dropping ambient ones`() {
        val activeFanEdit = track("slow", title = "Midnight City (Slowed + Reverb)")
        val favFanEdit = track("fav8d", title = "Runaway (8D Audio)")
        val randomFanEdit = track("rand", title = "Skyfall (Sped Up)")
        val normal = track("norm")

        val result =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = emptyList(),
                rankedPool = listOf(randomFanEdit, normal, favFanEdit, activeFanEdit),
                activeTrack = activeFanEdit,
                forceRebuild = true,
                favoriteIds = setOf("fav8d"),
            )

        assertThat(result.map { it.videoId }).containsExactly("norm", "fav8d", "slow").inOrder()
    }

    @Test
    fun `mergeListenAgain keeps active track, history, and heavy rotation alive when YT Listen again is empty`() {
        val active = track("now")
        val hist = listOf(track("h1"), track("h2"))
        val heavy = listOf(track("r1"), track("h1"))

        val merged =
            MusicHomeShelvesPolicy.mergeListenAgain(
                existingListenAgain = emptyList(),
                activeTrack = active,
                history = hist,
                heavyRotation = heavy,
                ytListenAgain = emptyList(),
            )

        assertThat(merged.map { it.videoId }).containsExactly("now", "h1", "h2", "r1").inOrder()
    }

    @Test
    fun `mergeListenAgain keeps visible front tiles stable while tapping within Listen Again`() {
        val existing = (0 until 8).map { track("la$it") }
        val tappedInFront = existing[3]

        val merged =
            MusicHomeShelvesPolicy.mergeListenAgain(
                existingListenAgain = existing,
                activeTrack = tappedInFront,
                history = listOf(tappedInFront, track("fresh")),
                heavyRotation = emptyList(),
                ytListenAgain = listOf(track("yt1")),
            )

        assertThat(merged.take(5).map { it.videoId }).containsExactly("la0", "la1", "la2", "la3", "la4").inOrder()
        assertThat(merged.map { it.videoId }).containsAtLeast("fresh", "yt1")
    }

    @Test
    fun `active video-mode song stays visible on Speed Dial and Listen Again while ambient video-songs are excluded`() {
        val activeVideoSong = track("vid_active", isVideoSong = true)
        val ambientVideoSong = track("vid_ambient", isVideoSong = true)
        val regularSong = track("audio1")

        val dial =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = listOf(regularSong, ambientVideoSong),
                rankedPool = listOf(ambientVideoSong, regularSong),
                activeTrack = activeVideoSong,
                forceRebuild = false,
            )
        assertThat(dial.map { it.videoId }).containsExactly("vid_active", "audio1").inOrder()

        val listenAgain =
            MusicHomeShelvesPolicy.mergeListenAgain(
                existingListenAgain = emptyList(),
                activeTrack = activeVideoSong,
                history = listOf(ambientVideoSong, regularSong),
                heavyRotation = emptyList(),
                ytListenAgain = emptyList(),
            )
        assertThat(listenAgain.map { it.videoId }).containsExactly("vid_active", "audio1").inOrder()
    }

    @Test
    fun `stabilizeSpeedDial returns empty list when every track becomes skipped or hidden`() {
        val t1 = track("s1", artist = "Blocked One", artistId = "UC_B1")
        val t2 = track("s2", artist = "Keep Artist", artistId = "UC_K2")

        val cleared =
            MusicHomeShelvesPolicy.stabilizeSpeedDial(
                existingDial = listOf(t1, t2),
                rankedPool = listOf(t1, t2),
                activeTrack = null,
                forceRebuild = true,
                skippedIds = setOf("s2"),
                hiddenArtists = setOf("UC_B1"),
            )

        assertThat(cleared).isEmpty()
    }
}
