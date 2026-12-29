package io.github.aedev.flow.data.movie

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Serializable
enum class MediaType {
    MOVIE,
    TV,
}

@Serializable
data class SavedMediaItem(
    val mediaId: Long,
    val mediaType: MediaType,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val releaseYear: String = "",
    val voteAverage: Double = 0.0,
    val addedAt: Long = System.currentTimeMillis(),
) {
    val ratingFormatted: String
        get() = if (voteAverage > 0.0) String.format(Locale.US, "%.1f", voteAverage) else ""
}

data class MoviePlaybackRecord(
    val movieId: Long,
    val serverId: String,
    val positionSeconds: Long,
    val durationSeconds: Long,
    val timestamp: Long = System.currentTimeMillis(),
) {
    val formattedPosition: String
        get() {
            val m = positionSeconds / 60
            val s = positionSeconds % 60
            val h = m / 60
            return if (h > 0) "%d:%02d:%02d".format(h, m % 60, s) else "%02d:%02d".format(m, s)
        }

    val progressFraction: Float
        get() = if (durationSeconds > 0) (positionSeconds.toFloat() / durationSeconds.toFloat()).coerceIn(0f, 1f) else 0f
}

@Serializable
data class LastWatchedMedia(
    val mediaId: Long,
    val mediaType: MediaType,
    val title: String,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String = "",
    val serverId: String = MovieServer.DEFAULT_SERVER.id,
    val positionSeconds: Long = 0L,
    val durationSeconds: Long = 0L,
    val timestamp: Long = System.currentTimeMillis(),
) {
    val formattedPosition: String
        get() {
            val m = positionSeconds / 60
            val s = positionSeconds % 60
            val h = m / 60
            return if (h > 0) "%d:%02d:%02d".format(h, m % 60, s) else "%02d:%02d".format(m, s)
        }

    val progressFraction: Float
        get() = if (durationSeconds > 0) (positionSeconds.toFloat() / durationSeconds.toFloat()).coerceIn(0f, 1f) else 0f
}

object MoviePlaybackManager {
    private const val PREFS_NAME = "supertube_movie_playback"
    private const val KEY_PREFIX_POS = "pos_"
    private const val KEY_PREFIX_DUR = "dur_"
    private const val KEY_PREFIX_SRV = "srv_"
    private const val KEY_PREFIX_TIME = "time_"

    // TV Episode Keys
    private const val KEY_PREFIX_TV_POS = "tv_pos_"
    private const val KEY_PREFIX_TV_DUR = "tv_dur_"
    private const val KEY_PREFIX_TV_SRV = "tv_srv_"
    private const val KEY_PREFIX_TV_TIME = "tv_time_"

    // Global Last Watched Keys
    private const val KEY_LAST_MEDIA_ID = "last_media_id"
    private const val KEY_LAST_MEDIA_TYPE = "last_media_type"
    private const val KEY_LAST_TITLE = "last_media_title"
    private const val KEY_LAST_POSTER = "last_media_poster"
    private const val KEY_LAST_BACKDROP = "last_media_backdrop"
    private const val KEY_LAST_SEASON = "last_media_season"
    private const val KEY_LAST_EPISODE = "last_media_episode"
    private const val KEY_LAST_EPISODE_TITLE = "last_media_ep_title"
    private const val KEY_LAST_SERVER = "last_media_server"
    private const val KEY_LAST_POS = "last_media_pos"
    private const val KEY_LAST_DUR = "last_media_dur"
    private const val KEY_LAST_TIME = "last_media_time"

    // Recently Watched Shelves Keys
    private const val KEY_RECENT_MOVIES = "recent_movies_json"
    private const val KEY_RECENT_TV = "recent_tv_json"
    private const val MAX_RECENT_ITEMS = 20

    // Watchlist ("My List") Shelves Keys
    private const val KEY_WATCHLIST_MOVIES = "watchlist_movies_json"
    private const val KEY_WATCHLIST_TV = "watchlist_tv_json"
    internal const val MAX_WATCHLIST_ITEMS = 100

    private val json =
        Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

    private val movieCache = ConcurrentHashMap<Long, MoviePlaybackRecord>()
    private val tvCache = ConcurrentHashMap<String, MoviePlaybackRecord>()

    @Volatile
    private var lastWatchedCache: LastWatchedMedia? = null

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _lastWatchedFlow = MutableStateFlow<LastWatchedMedia?>(null)
    val lastWatchedFlow: StateFlow<LastWatchedMedia?> = _lastWatchedFlow.asStateFlow()

    private val _recentMoviesFlow = MutableStateFlow<List<LastWatchedMedia>>(emptyList())
    val recentMoviesFlow: StateFlow<List<LastWatchedMedia>> = _recentMoviesFlow.asStateFlow()

    private val _recentTvFlow = MutableStateFlow<List<LastWatchedMedia>>(emptyList())
    val recentTvFlow: StateFlow<List<LastWatchedMedia>> = _recentTvFlow.asStateFlow()

    private val _watchlistMoviesFlow = MutableStateFlow<List<SavedMediaItem>>(emptyList())
    val watchlistMoviesFlow: StateFlow<List<SavedMediaItem>> = _watchlistMoviesFlow.asStateFlow()

    private val _watchlistTvFlow = MutableStateFlow<List<SavedMediaItem>>(emptyList())
    val watchlistTvFlow: StateFlow<List<SavedMediaItem>> = _watchlistTvFlow.asStateFlow()

    private fun tvKey(
        tvId: Long,
        season: Int,
        episode: Int,
    ): String = "${tvId}_s${season}_e$episode"

    @Synchronized
    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _lastWatchedFlow.value = getLastWatched()
            _recentMoviesFlow.value = loadRecentMedia(KEY_RECENT_MOVIES)
            _recentTvFlow.value = loadRecentMedia(KEY_RECENT_TV)
            _watchlistMoviesFlow.value = loadWatchlist(KEY_WATCHLIST_MOVIES)
            _watchlistTvFlow.value = loadWatchlist(KEY_WATCHLIST_TV)
        }
    }

    private fun loadRecentMedia(key: String): List<LastWatchedMedia> {
        val p = prefs ?: return emptyList()
        val rawJson = p.getString(key, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<LastWatchedMedia>>(rawJson)
        }.getOrElse { emptyList() }
    }

    private fun saveRecentMediaList(
        key: String,
        list: List<LastWatchedMedia>,
    ) {
        val serialized = json.encodeToString(list)
        prefs?.edit {
            putString(key, serialized)
        }
    }

    private fun loadWatchlist(key: String): List<SavedMediaItem> {
        val p = prefs ?: return emptyList()
        val rawJson = p.getString(key, null) ?: return emptyList()
        return runCatching {
            json.decodeFromString<List<SavedMediaItem>>(rawJson)
        }.getOrElse { emptyList() }
    }

    private fun saveWatchlist(
        key: String,
        list: List<SavedMediaItem>,
    ) {
        val serialized = json.encodeToString(list)
        prefs?.edit {
            putString(key, serialized)
        }
    }

    // -------------------------------------------------------------------------
    // Watchlist ("My List")
    // -------------------------------------------------------------------------

    fun isInWatchlist(
        mediaId: Long,
        mediaType: MediaType,
    ): Boolean {
        if (mediaId <= 0L) return false
        val list = if (mediaType == MediaType.MOVIE) _watchlistMoviesFlow.value else _watchlistTvFlow.value
        return list.any { it.mediaId == mediaId }
    }

    /**
     * Toggles [item] in the user's watchlist and returns `true` if it is now saved, or `false` if removed.
     */
    @Synchronized
    fun toggleWatchlist(item: SavedMediaItem): Boolean {
        if (item.mediaId <= 0L) return false
        val flow = if (item.mediaType == MediaType.MOVIE) _watchlistMoviesFlow else _watchlistTvFlow
        val key = if (item.mediaType == MediaType.MOVIE) KEY_WATCHLIST_MOVIES else KEY_WATCHLIST_TV
        val (updated, saved) = toggleWatchlistItems(flow.value, item)
        flow.value = updated
        saveWatchlist(key, updated)
        return saved
    }

    @Synchronized
    fun removeFromWatchlist(
        mediaId: Long,
        mediaType: MediaType,
    ) {
        if (mediaId <= 0L) return
        val flow = if (mediaType == MediaType.MOVIE) _watchlistMoviesFlow else _watchlistTvFlow
        val key = if (mediaType == MediaType.MOVIE) KEY_WATCHLIST_MOVIES else KEY_WATCHLIST_TV
        val updated = flow.value.filterNot { it.mediaId == mediaId }
        if (updated.size != flow.value.size) {
            flow.value = updated
            saveWatchlist(key, updated)
        }
    }

    @Synchronized
    fun clearMovieWatchlist() {
        _watchlistMoviesFlow.value = emptyList()
        prefs?.edit { remove(KEY_WATCHLIST_MOVIES) }
    }

    @Synchronized
    fun clearTvWatchlist() {
        _watchlistTvFlow.value = emptyList()
        prefs?.edit { remove(KEY_WATCHLIST_TV) }
    }

    internal fun toggleWatchlistItems(
        current: List<SavedMediaItem>,
        item: SavedMediaItem,
        maxItems: Int = MAX_WATCHLIST_ITEMS,
    ): Pair<List<SavedMediaItem>, Boolean> {
        val exists = current.any { it.mediaId == item.mediaId }
        return if (exists) {
            current.filterNot { it.mediaId == item.mediaId } to false
        } else {
            val next =
                buildList(minOf(current.size + 1, maxItems)) {
                    add(item)
                    for (existing in current) {
                        if (size >= maxItems) break
                        if (existing.mediaId != item.mediaId) add(existing)
                    }
                }
            next to true
        }
    }

    @VisibleForTesting
    internal fun resetWatchlistForTest() {
        _watchlistMoviesFlow.value = emptyList()
        _watchlistTvFlow.value = emptyList()
    }

    // -------------------------------------------------------------------------
    // Global Last Watched
    // -------------------------------------------------------------------------

    fun saveLastWatched(record: LastWatchedMedia) {
        lastWatchedCache = record
        _lastWatchedFlow.value = record
        prefs?.edit {
            putLong(KEY_LAST_MEDIA_ID, record.mediaId)
            putString(KEY_LAST_MEDIA_TYPE, record.mediaType.name)
            putString(KEY_LAST_TITLE, record.title)
            putString(KEY_LAST_POSTER, record.posterUrl)
            putString(KEY_LAST_BACKDROP, record.backdropUrl)
            putInt(KEY_LAST_SEASON, record.seasonNumber)
            putInt(KEY_LAST_EPISODE, record.episodeNumber)
            putString(KEY_LAST_EPISODE_TITLE, record.episodeTitle)
            putString(KEY_LAST_SERVER, record.serverId)
            putLong(KEY_LAST_POS, record.positionSeconds)
            putLong(KEY_LAST_DUR, record.durationSeconds)
            putLong(KEY_LAST_TIME, record.timestamp)
        }
    }

    fun getLastWatched(): LastWatchedMedia? {
        lastWatchedCache?.let { return it }

        val p = prefs ?: return null
        if (!p.contains(KEY_LAST_MEDIA_ID)) return null

        val mediaId = p.getLong(KEY_LAST_MEDIA_ID, 0L)
        if (mediaId <= 0L) return null

        val typeStr = p.getString(KEY_LAST_MEDIA_TYPE, MediaType.MOVIE.name) ?: MediaType.MOVIE.name
        val mediaType =
            try {
                MediaType.valueOf(typeStr)
            } catch (_: Exception) {
                MediaType.MOVIE
            }

        val title = p.getString(KEY_LAST_TITLE, "") ?: ""
        val poster = p.getString(KEY_LAST_POSTER, null)
        val backdrop = p.getString(KEY_LAST_BACKDROP, null)
        val season = p.getInt(KEY_LAST_SEASON, 1)
        val episode = p.getInt(KEY_LAST_EPISODE, 1)
        val epTitle = p.getString(KEY_LAST_EPISODE_TITLE, "") ?: ""
        val server = p.getString(KEY_LAST_SERVER, MovieServer.DEFAULT_SERVER.id) ?: MovieServer.DEFAULT_SERVER.id
        val pos = p.getLong(KEY_LAST_POS, 0L)
        val dur = p.getLong(KEY_LAST_DUR, 0L)
        val time = p.getLong(KEY_LAST_TIME, 0L)

        val record =
            LastWatchedMedia(
                mediaId = mediaId,
                mediaType = mediaType,
                title = title,
                posterUrl = poster,
                backdropUrl = backdrop,
                seasonNumber = season,
                episodeNumber = episode,
                episodeTitle = epTitle,
                serverId = server,
                positionSeconds = pos,
                durationSeconds = dur,
                timestamp = time,
            )
        lastWatchedCache = record
        return record
    }

    fun clearLastWatched() {
        lastWatchedCache = null
        _lastWatchedFlow.value = null
        prefs?.edit {
            remove(KEY_LAST_MEDIA_ID)
            remove(KEY_LAST_MEDIA_TYPE)
            remove(KEY_LAST_TITLE)
            remove(KEY_LAST_POSTER)
            remove(KEY_LAST_BACKDROP)
            remove(KEY_LAST_SEASON)
            remove(KEY_LAST_EPISODE)
            remove(KEY_LAST_EPISODE_TITLE)
            remove(KEY_LAST_SERVER)
            remove(KEY_LAST_POS)
            remove(KEY_LAST_DUR)
            remove(KEY_LAST_TIME)
        }
    }

    // -------------------------------------------------------------------------
    // Movie Playback Progress
    // -------------------------------------------------------------------------

    fun saveProgress(
        movieId: Long,
        serverId: String,
        positionSeconds: Long,
        durationSeconds: Long,
        title: String = "",
        posterUrl: String? = null,
        backdropUrl: String? = null,
    ) {
        if (movieId <= 0L || positionSeconds < 0) return
        val record =
            MoviePlaybackRecord(
                movieId = movieId,
                serverId = serverId,
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds,
            )
        movieCache[movieId] = record

        prefs?.edit {
            putLong(KEY_PREFIX_POS + movieId, positionSeconds)
            putLong(KEY_PREFIX_DUR + movieId, durationSeconds)
            putString(KEY_PREFIX_SRV + movieId, serverId)
            putLong(KEY_PREFIX_TIME + movieId, record.timestamp)
        }

        // Update last watched record
        val existingLast = lastWatchedCache
        val effectiveTitle =
            if (title.isNotBlank()) {
                title
            } else if (existingLast?.mediaId == movieId && existingLast.mediaType == MediaType.MOVIE) {
                existingLast.title
            } else {
                ""
            }

        if (effectiveTitle.isNotBlank() || existingLast?.mediaId == movieId) {
            val recordItem =
                LastWatchedMedia(
                    mediaId = movieId,
                    mediaType = MediaType.MOVIE,
                    title = effectiveTitle,
                    posterUrl = posterUrl ?: existingLast?.posterUrl,
                    backdropUrl = backdropUrl ?: existingLast?.backdropUrl,
                    serverId = serverId,
                    positionSeconds = positionSeconds,
                    durationSeconds = durationSeconds,
                    timestamp = record.timestamp,
                )
            saveLastWatched(recordItem)

            val currentRecent = _recentMoviesFlow.value.toMutableList()
            currentRecent.removeAll { it.mediaId == movieId }
            currentRecent.add(0, recordItem)
            val trimmed = currentRecent.take(MAX_RECENT_ITEMS)
            _recentMoviesFlow.value = trimmed
            saveRecentMediaList(KEY_RECENT_MOVIES, trimmed)
        }
    }

    fun getProgress(movieId: Long): MoviePlaybackRecord? {
        if (movieId <= 0L) return null
        movieCache[movieId]?.let { return it }

        val p = prefs ?: return null
        val posKey = KEY_PREFIX_POS + movieId
        if (!p.contains(posKey)) return null

        val pos = p.getLong(posKey, 0L)
        val dur = p.getLong(KEY_PREFIX_DUR + movieId, 0L)
        val srv = p.getString(KEY_PREFIX_SRV + movieId, null) ?: MovieServer.DEFAULT_SERVER.id
        val time = p.getLong(KEY_PREFIX_TIME + movieId, 0L)

        val record = MoviePlaybackRecord(movieId, srv, pos, dur, time)
        movieCache[movieId] = record
        return record
    }

    fun getSavedServer(movieId: Long): MovieServer {
        val srvId = getProgress(movieId)?.serverId ?: prefs?.getString(KEY_PREFIX_SRV + movieId, null)
        return MovieServer.findById(srvId)
    }

    fun clearProgress(movieId: Long) {
        movieCache.remove(movieId)
        prefs?.edit {
            remove(KEY_PREFIX_POS + movieId)
            remove(KEY_PREFIX_DUR + movieId)
            remove(KEY_PREFIX_SRV + movieId)
            remove(KEY_PREFIX_TIME + movieId)
        }
        val currentRecent = _recentMoviesFlow.value.toMutableList()
        if (currentRecent.removeAll { it.mediaId == movieId }) {
            _recentMoviesFlow.value = currentRecent
            saveRecentMediaList(KEY_RECENT_MOVIES, currentRecent)
        }
        if (lastWatchedCache?.mediaId == movieId && lastWatchedCache?.mediaType == MediaType.MOVIE) {
            clearLastWatched()
        }
    }

    // -------------------------------------------------------------------------
    // TV Episode Playback Progress
    // -------------------------------------------------------------------------

    fun saveTvProgress(
        tvId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
        serverId: String,
        positionSeconds: Long,
        durationSeconds: Long,
        title: String = "",
        episodeTitle: String = "",
        posterUrl: String? = null,
        backdropUrl: String? = null,
    ) {
        if (tvId <= 0L || positionSeconds < 0) return
        val key = tvKey(tvId, seasonNumber, episodeNumber)
        val record =
            MoviePlaybackRecord(
                movieId = tvId,
                serverId = serverId,
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds,
            )
        tvCache[key] = record

        prefs?.edit {
            putLong(KEY_PREFIX_TV_POS + key, positionSeconds)
            putLong(KEY_PREFIX_TV_DUR + key, durationSeconds)
            putString(KEY_PREFIX_TV_SRV + key, serverId)
            putLong(KEY_PREFIX_TV_TIME + key, record.timestamp)
        }

        val existingLast = lastWatchedCache
        val effectiveTitle =
            if (title.isNotBlank()) {
                title
            } else if (existingLast?.mediaId == tvId && existingLast.mediaType == MediaType.TV) {
                existingLast.title
            } else {
                ""
            }

        val recordItem =
            LastWatchedMedia(
                mediaId = tvId,
                mediaType = MediaType.TV,
                title = effectiveTitle,
                posterUrl = posterUrl ?: existingLast?.posterUrl,
                backdropUrl = backdropUrl ?: existingLast?.backdropUrl,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                episodeTitle = episodeTitle,
                serverId = serverId,
                positionSeconds = positionSeconds,
                durationSeconds = durationSeconds,
                timestamp = record.timestamp,
            )
        saveLastWatched(recordItem)

        if (effectiveTitle.isNotBlank() || posterUrl != null) {
            val currentRecent = _recentTvFlow.value.toMutableList()
            currentRecent.removeAll { it.mediaId == tvId }
            currentRecent.add(0, recordItem)
            val trimmed = currentRecent.take(MAX_RECENT_ITEMS)
            _recentTvFlow.value = trimmed
            saveRecentMediaList(KEY_RECENT_TV, trimmed)
        }
    }

    fun getTvProgress(
        tvId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
    ): MoviePlaybackRecord? {
        if (tvId <= 0L) return null
        val key = tvKey(tvId, seasonNumber, episodeNumber)
        tvCache[key]?.let { return it }

        val p = prefs ?: return null
        val posKey = KEY_PREFIX_TV_POS + key
        if (!p.contains(posKey)) return null

        val pos = p.getLong(posKey, 0L)
        val dur = p.getLong(KEY_PREFIX_TV_DUR + key, 0L)
        val srv = p.getString(KEY_PREFIX_TV_SRV + key, null) ?: MovieServer.DEFAULT_SERVER.id
        val time = p.getLong(KEY_PREFIX_TV_TIME + key, 0L)

        val record = MoviePlaybackRecord(tvId, srv, pos, dur, time)
        tvCache[key] = record
        return record
    }

    fun getSavedTvServer(
        tvId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
    ): MovieServer {
        val srvId =
            getTvProgress(tvId, seasonNumber, episodeNumber)?.serverId
                ?: prefs?.getString(KEY_PREFIX_TV_SRV + tvKey(tvId, seasonNumber, episodeNumber), null)
        return MovieServer.findById(srvId)
    }

    fun clearTvProgress(
        tvId: Long,
        seasonNumber: Int,
        episodeNumber: Int,
    ) {
        val key = tvKey(tvId, seasonNumber, episodeNumber)
        tvCache.remove(key)
        prefs?.edit {
            remove(KEY_PREFIX_TV_POS + key)
            remove(KEY_PREFIX_TV_DUR + key)
            remove(KEY_PREFIX_TV_SRV + key)
            remove(KEY_PREFIX_TV_TIME + key)
        }
        val currentRecent = _recentTvFlow.value.toMutableList()
        if (currentRecent.removeAll { it.mediaId == tvId && it.seasonNumber == seasonNumber && it.episodeNumber == episodeNumber }) {
            _recentTvFlow.value = currentRecent
            saveRecentMediaList(KEY_RECENT_TV, currentRecent)
        }
        if (lastWatchedCache?.mediaId == tvId &&
            lastWatchedCache?.mediaType == MediaType.TV &&
            lastWatchedCache?.seasonNumber == seasonNumber &&
            lastWatchedCache?.episodeNumber == episodeNumber
        ) {
            clearLastWatched()
        }
    }

    fun removeRecentTv(tvId: Long) {
        val currentRecent = _recentTvFlow.value.toMutableList()
        val removed = currentRecent.filter { it.mediaId == tvId }
        if (removed.isNotEmpty()) {
            prefs?.edit {
                removed.forEach { item ->
                    val key = tvKey(item.mediaId, item.seasonNumber, item.episodeNumber)
                    tvCache.remove(key)
                    remove(KEY_PREFIX_TV_POS + key)
                    remove(KEY_PREFIX_TV_DUR + key)
                    remove(KEY_PREFIX_TV_SRV + key)
                    remove(KEY_PREFIX_TV_TIME + key)
                }
            }
            currentRecent.removeAll { it.mediaId == tvId }
            _recentTvFlow.value = currentRecent
            saveRecentMediaList(KEY_RECENT_TV, currentRecent)
            if (lastWatchedCache?.mediaId == tvId && lastWatchedCache?.mediaType == MediaType.TV) {
                clearLastWatched()
            }
        }
    }

    fun clearMovieHistory() {
        val currentRecent = _recentMoviesFlow.value
        movieCache.clear()
        prefs?.edit {
            currentRecent.forEach { item ->
                remove(KEY_PREFIX_POS + item.mediaId)
                remove(KEY_PREFIX_DUR + item.mediaId)
                remove(KEY_PREFIX_SRV + item.mediaId)
                remove(KEY_PREFIX_TIME + item.mediaId)
            }
            remove(KEY_RECENT_MOVIES)
        }
        _recentMoviesFlow.value = emptyList()
        if (lastWatchedCache?.mediaType == MediaType.MOVIE) {
            clearLastWatched()
        }
    }

    fun clearTvHistory() {
        val currentRecent = _recentTvFlow.value
        tvCache.clear()
        prefs?.edit {
            currentRecent.forEach { item ->
                val key = tvKey(item.mediaId, item.seasonNumber, item.episodeNumber)
                remove(KEY_PREFIX_TV_POS + key)
                remove(KEY_PREFIX_TV_DUR + key)
                remove(KEY_PREFIX_TV_SRV + key)
                remove(KEY_PREFIX_TV_TIME + key)
            }
            remove(KEY_RECENT_TV)
        }
        _recentTvFlow.value = emptyList()
        if (lastWatchedCache?.mediaType == MediaType.TV) {
            clearLastWatched()
        }
    }
}
