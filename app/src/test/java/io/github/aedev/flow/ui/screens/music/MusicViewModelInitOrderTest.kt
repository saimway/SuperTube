package io.github.aedev.flow.ui.screens.music

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import com.google.common.truth.Truth.assertThat
import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.SubscriptionRepository
import io.github.aedev.flow.data.music.DownloadManager
import io.github.aedev.flow.data.music.DownloadedTrack
import io.github.aedev.flow.data.music.MusicCache
import io.github.aedev.flow.data.music.PlaylistRepository
import io.github.aedev.flow.data.music.YouTubeMusicService
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.newmusic.InnertubeMusicService
import io.github.aedev.flow.data.recommendation.MusicRecommendationAlgorithm
import io.github.aedev.flow.data.recommendation.music.DailyMixStore
import io.github.aedev.flow.data.recommendation.music.MusicBrainEngine
import io.github.aedev.flow.data.recommendation.music.graph.MusicGraphStore
import io.github.aedev.flow.innertube.YouTube
import io.github.aedev.flow.player.EnhancedMusicPlayerManager
import io.github.aedev.flow.utils.PerformanceDispatcher
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelInitOrderTest {
    private val mainDispatcher = UnconfinedTestDispatcher()
    private val uncaughtErrors = CopyOnWriteArrayList<Throwable>()
    private var previousExceptionHandler: Thread.UncaughtExceptionHandler? = null

    private val historyFlow = MutableStateFlow<List<MusicTrack>>(emptyList())
    private val favoritesFlow = MutableStateFlow<List<MusicTrack>>(emptyList())
    private val downloadedTracksFlow = MutableStateFlow<List<DownloadedTrack>>(emptyList())
    private val hiddenArtistsFlow = MutableStateFlow<Set<String>>(emptySet())
    private val tasteVersionFlow = MutableStateFlow(0L)
    private val negativeFeedbackVersionFlow = MutableStateFlow(0L)
    private val contentLanguageFlow = MutableStateFlow("en")
    private val trendingRegionFlow = MutableStateFlow("US")
    private val currentTrackFlow = MutableStateFlow<MusicTrack?>(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        previousExceptionHandler = Thread.getDefaultUncaughtExceptionHandler()
        uncaughtErrors.clear()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            uncaughtErrors.add(throwable)
            previousExceptionHandler?.uncaughtException(thread, throwable)
        }

        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i(any(), any()) } returns 0
        every { Log.w(any(), any<String>()) } returns 0
        every { Log.e(any(), any()) } returns 0
        every { Log.e(any(), any(), any()) } returns 0

        mockkObject(MusicCache, YouTubeMusicService, InnertubeMusicService, YouTube, EnhancedMusicPlayerManager)
        coEvery { MusicCache.getTrendingMusic(any()) } returns null
        coEvery { MusicCache.cacheTrendingMusic(any(), any()) } returns Unit
        coEvery { InnertubeMusicService.fetchCharts() } returns null
        coEvery { InnertubeMusicService.fetchNewReleases() } returns emptyList()
        coEvery { InnertubeMusicService.fetchMoodAndGenres() } returns emptyList()
        coEvery { YouTubeMusicService.fetchTrendingMusic(any()) } returns emptyList()
        coEvery { YouTubeMusicService.fetchNewReleases(any()) } returns emptyList()
        every { EnhancedMusicPlayerManager.currentTrack } returns currentTrackFlow
    }

    @After
    fun tearDown() {
        Thread.setDefaultUncaughtExceptionHandler(previousExceptionHandler)
        Dispatchers.resetMain()
        unmockkAll()
    }

    private fun createMusicViewModel(): MusicViewModel {
        val context = mockk<Context>(relaxed = true)
        val recommendationAlgorithm =
            mockk<MusicRecommendationAlgorithm>(relaxed = true) {
                coEvery { loadMusicHome() } returns (emptyList<io.github.aedev.flow.data.recommendation.MusicSection>() to null)
                coEvery { refreshMusicHome() } returns (emptyList<io.github.aedev.flow.data.recommendation.MusicSection>() to null)
                coEvery { refreshMusicHomeIfStale() } returns null
                coEvery { getHomeChips() } returns emptyList()
                coEvery { getRecommendations(any()) } returns emptyList()
            }
        val subscriptions = mockk<SubscriptionRepository>(relaxed = true)
        val playlists =
            mockk<PlaylistRepository>(relaxed = true) {
                every { history } returns historyFlow
                every { favorites } returns favoritesFlow
            }
        val downloadManager =
            mockk<DownloadManager>(relaxed = true) {
                every { downloadedTracks } returns downloadedTracksFlow
            }
        val musicBrain =
            mockk<MusicBrainEngine>(relaxed = true) {
                every { hiddenArtists } returns hiddenArtistsFlow
                every { tasteVersion } returns tasteVersionFlow
                every { negativeFeedbackVersion } returns negativeFeedbackVersionFlow
                every { avoidedLanguagesSnapshot() } returns emptySet()
                coEvery { genreAffinitySnapshot() } returns emptyMap()
                coEvery { avoidedLanguagesNow() } returns emptySet()
                coEvery { skippedTrackIdsNow() } returns emptySet()
                coEvery { heavyRotationTracks(any()) } returns emptyList()
                coEvery { timeOfDayTracks(any()) } returns emptyList()
                coEvery { rediscoverTracks(any()) } returns emptyList()
                coEvery { rankTracks(any(), any()) } returns emptyList()
                coEvery { dailyMixes(any()) } returns emptyList()
                coEvery { topArtistKeys(any()) } returns emptyList()
                coEvery { tasteProfile() } returns mockk(relaxed = true) { every { totalPlays } returns 0 }
            }
        val preferences =
            mockk<PlayerPreferences>(relaxed = true) {
                every { contentLanguage } returns contentLanguageFlow
                every { trendingRegion } returns trendingRegionFlow
            }
        val graphStore = mockk<MusicGraphStore>(relaxed = true)
        val dailyMixStore = mockk<DailyMixStore>(relaxed = true)

        return MusicViewModel(
            context = context,
            musicRecommendationAlgorithm = recommendationAlgorithm,
            subscriptionRepository = subscriptions,
            playlistRepository = playlists,
            downloadManager = downloadManager,
            musicBrain = musicBrain,
            playerPreferences = preferences,
            musicGraph = graphStore,
            dailyMixStore = dailyMixStore,
        )
    }

    private fun fieldValue(
        target: Any,
        name: String,
    ): Any? =
        target::class.java.getDeclaredField(name).run {
            isAccessible = true
            get(target)
        }

    private fun clearViewModel(viewModel: ViewModel) {
        val cleared =
            runCatching {
                val clearMethod =
                    ViewModel::class.java.declaredMethods.firstOrNull { method ->
                        method.parameterCount == 0 && method.name.startsWith("clear$")
                    }
                if (clearMethod != null) {
                    clearMethod.isAccessible = true
                    clearMethod.invoke(viewModel)
                    true
                } else {
                    false
                }
            }.getOrDefault(false)
        if (!cleared) {
            runCatching {
                val onCleared = ViewModel::class.java.getDeclaredMethod("onCleared")
                onCleared.isAccessible = true
                onCleared.invoke(viewModel)
            }
        }
    }

    @Test
    fun `MusicViewModel initializes all flows caches and jobs before init collectors execute`() {
        val created = mutableListOf<MusicViewModel>()
        try {
            repeat(5) {
                val viewModel = createMusicViewModel()
                created.add(viewModel)

                assertThat(fieldValue(viewModel, "ytListenAgainCache")).isNotNull()
                assertThat(fieldValue(viewModel, "artistDetailsCache")).isNotNull()
                assertThat(fieldValue(viewModel, "relatedCache")).isNotNull()
                assertThat(fieldValue(viewModel, "relatedFromGraph")).isNotNull()
                assertThat(fieldValue(viewModel, "relatedFromNetwork")).isNotNull()
                assertThat(fieldValue(viewModel, "lastSpeedDialFavoriteIds")).isNotNull()
                assertThat(fieldValue(viewModel, "contentLoadJob")).isNotNull()
                assertThat(fieldValue(viewModel, "chipSectionCache")).isNotNull()
                assertThat(fieldValue(viewModel, "shelfAutoRefreshCooldownMs") as Long).isGreaterThan(0L)
                assertThat(fieldValue(viewModel, "suggestionsAutoEvolveCooldownMs") as Long).isGreaterThan(0L)
            }

            Thread.sleep(150L)

            val details = uncaughtErrors.joinToString("\n---\n") { it.stackTraceToString() }
            com.google.common.truth.Truth
                .assertWithMessage("Unexpected uncaught errors:\n$details")
                .that(uncaughtErrors)
                .isEmpty()
        } finally {
            created.forEach(::clearViewModel)
        }
    }

    @Test
    fun `PerformanceDispatcher networkIO launches on FlowNetwork thread without NPE`() =
        runBlocking {
            val threadName =
                withContext(PerformanceDispatcher.networkIO) {
                    Thread.currentThread().name
                }

            assertThat(threadName).startsWith("FlowNetwork-")
        }
}
