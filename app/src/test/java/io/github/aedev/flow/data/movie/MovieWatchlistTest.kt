package io.github.aedev.flow.data.movie

import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test

class MovieWatchlistTest {
    @Before
    fun setUp() {
        MoviePlaybackManager.resetWatchlistForTest()
    }

    @After
    fun tearDown() {
        MoviePlaybackManager.resetWatchlistForTest()
    }

    @Test
    fun `toggleWatchlist adds and removes movies independently of TV shows`() {
        val inception =
            SavedMediaItem(
                mediaId = 27205L,
                mediaType = MediaType.MOVIE,
                title = "Inception",
                releaseYear = "2010",
                voteAverage = 8.4,
            )
        val severance =
            SavedMediaItem(
                mediaId = 95396L,
                mediaType = MediaType.TV,
                title = "Severance",
                releaseYear = "2022",
                voteAverage = 8.7,
            )

        assertThat(MoviePlaybackManager.toggleWatchlist(inception)).isTrue()
        assertThat(MoviePlaybackManager.toggleWatchlist(severance)).isTrue()

        assertThat(MoviePlaybackManager.isInWatchlist(27205L, MediaType.MOVIE)).isTrue()
        assertThat(MoviePlaybackManager.isInWatchlist(27205L, MediaType.TV)).isFalse()
        assertThat(MoviePlaybackManager.isInWatchlist(95396L, MediaType.TV)).isTrue()
        assertThat(MoviePlaybackManager.watchlistMoviesFlow.value).containsExactly(inception)
        assertThat(MoviePlaybackManager.watchlistTvFlow.value).containsExactly(severance)

        assertThat(MoviePlaybackManager.toggleWatchlist(inception)).isFalse()
        assertThat(MoviePlaybackManager.isInWatchlist(27205L, MediaType.MOVIE)).isFalse()
        assertThat(MoviePlaybackManager.watchlistMoviesFlow.value).isEmpty()
        assertThat(MoviePlaybackManager.watchlistTvFlow.value).containsExactly(severance)
    }

    @Test
    fun `newest saved items appear first and invalid ids are ignored`() {
        val first = SavedMediaItem(mediaId = 10L, mediaType = MediaType.MOVIE, title = "First")
        val second = SavedMediaItem(mediaId = 20L, mediaType = MediaType.MOVIE, title = "Second")
        val invalid = SavedMediaItem(mediaId = 0L, mediaType = MediaType.MOVIE, title = "Invalid")

        assertThat(MoviePlaybackManager.toggleWatchlist(invalid)).isFalse()
        MoviePlaybackManager.toggleWatchlist(first)
        MoviePlaybackManager.toggleWatchlist(second)

        assertThat(MoviePlaybackManager.watchlistMoviesFlow.value.map { it.mediaId })
            .containsExactly(20L, 10L)
            .inOrder()

        MoviePlaybackManager.removeFromWatchlist(20L, MediaType.MOVIE)
        assertThat(MoviePlaybackManager.watchlistMoviesFlow.value.map { it.mediaId })
            .containsExactly(10L)

        MoviePlaybackManager.clearMovieWatchlist()
        assertThat(MoviePlaybackManager.watchlistMoviesFlow.value).isEmpty()
    }

    @Test
    fun `toggleWatchlistItems enforces maxItems cap and ratingFormatted formats cleanly`() {
        val existing =
            listOf(
                SavedMediaItem(mediaId = 1L, mediaType = MediaType.MOVIE, title = "A"),
                SavedMediaItem(mediaId = 2L, mediaType = MediaType.MOVIE, title = "B"),
            )
        val added = SavedMediaItem(mediaId = 3L, mediaType = MediaType.MOVIE, title = "C", voteAverage = 7.85)

        val (updated, saved) = MoviePlaybackManager.toggleWatchlistItems(existing, added, maxItems = 2)
        assertThat(saved).isTrue()
        assertThat(updated.map { it.mediaId }).containsExactly(3L, 1L).inOrder()

        assertThat(added.ratingFormatted).isEqualTo("7.9")
        assertThat(SavedMediaItem(mediaId = 4L, mediaType = MediaType.TV, title = "Unrated", voteAverage = 0.0).ratingFormatted)
            .isEmpty()
    }
}
