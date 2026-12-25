package io.github.aedev.flow.ui.screens.home

import io.github.aedev.flow.data.model.Video
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Home's discovery searches. A page is fetched once per half hour however often load-more asks for
 * its query again, and the next page of a search that already filled Home with several cards is kept
 * at hand, so load-more digs deeper into a subject that works instead of padding with weaker ones (#907).
 * Only pages that came back with videos are kept: a failed or empty search is asked again next time
 * instead of answering empty for half an hour (#1317).
 *
 * Cache keys and continuation tokens are partitioned by `(query, params)` so freshness-filtered
 * searches (e.g. `UploadDate.THIS_MONTH` / `THIS_WEEK`) never collide with unfiltered searches.
 */
internal class HomeSearchPages(
    private val search: suspend (query: String, continuation: String?) -> Result<Pair<List<Video>, String?>> = { _, _ ->
        Result.success(emptyList<Video>() to null)
    },
    private val clock: () -> Long = System::currentTimeMillis,
    private val searchWithParams: suspend (
        query: String,
        continuation: String?,
        params: String?,
    ) -> Result<Pair<List<Video>, String?>> = { q, c, _ ->
        search(q, c)
    },
) {
    private companion object {
        const val CACHE_TTL_MS = 15L * 60L * 1000L
        const val CACHE_MAX = 40

        // A search proves itself with this many cards on Home before load-more asks for its next page.
        const val PRODUCTIVE_CARDS = 3
    }

    private data class TokenKey(
        val query: String,
        val params: String?,
    )

    private class Page(
        val videos: List<Video>,
        val next: String?,
        val at: Long,
    )

    private val mutex = Mutex()
    private val pages =
        object : LinkedHashMap<String, Page>(CACHE_MAX, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Page>?) = size > CACHE_MAX
        }

    // The continuation of the last page fetched for each (query, params); spent when that page is fetched.
    private val nextPage = LinkedHashMap<TokenKey, String>()

    /** The first page of [query] with optional InnerTube [params]; throws when the request failed. */
    suspend fun firstPage(
        query: String,
        params: String? = null,
    ): List<Video> = fetch(query, null, params)

    suspend fun refreshPage(
        query: String,
        params: String? = null,
    ): List<Video> {
        val next = nextPageForQuery(query, params)
        if (!next.isNullOrEmpty()) return next
        if (params == null) {
            val alt =
                mutex.withLock {
                    val altKey = nextPage.keys.firstOrNull { it.query == query } ?: return@withLock null
                    nextPage.remove(altKey)?.let { altKey to it }
                }
            if (alt != null) {
                val videos = fetch(alt.first.query, alt.second, alt.first.params)
                if (videos.isNotEmpty()) return videos
            }
        }
        mutex.withLock { pages.remove(cacheKey(query, params, null)) }
        return fetch(query, null, params)
    }

    suspend fun nextPageForQuery(
        query: String,
        params: String? = null,
    ): List<Video>? {
        val key = TokenKey(query, params)
        val token = mutex.withLock { nextPage.remove(key) } ?: return null
        return fetch(query, token, params).takeIf { it.isNotEmpty() }
    }

    /** The next page of whichever search put the most cards in [origins], or null when none has proved itself or has one. */
    suspend fun nextPageOfProductive(origins: Map<String, HomeCardOrigin>): Pair<String, List<Video>>? {
        val (key, token) =
            mutex.withLock {
                val query = productiveQuery(origins) ?: return@withLock null
                val matchingKey = nextPage.keys.firstOrNull { it.query == query } ?: return@withLock null
                nextPage.remove(matchingKey)?.let { matchingKey to it }
            } ?: return null
        return key.query to fetch(key.query, token, key.params)
    }

    /** The next page of the search whose next page was kept longest, or null when none is left. */
    suspend fun nextPageOfAny(): Pair<String, List<Video>>? {
        val (key, token) =
            mutex.withLock {
                val oldestKey = nextPage.keys.firstOrNull() ?: return@withLock null
                nextPage.remove(oldestKey)?.let { oldestKey to it }
            } ?: return null
        return key.query to fetch(key.query, token, key.params)
    }

    // Callers hold the mutex: it reads the kept next pages.
    private fun productiveQuery(origins: Map<String, HomeCardOrigin>): String? =
        origins.values
            .filter { it.kind == HomeCardOrigin.Kind.SEARCH && it.detail != null }
            .groupingBy { it.detail!! }
            .eachCount()
            .filter { (query, cards) -> cards >= PRODUCTIVE_CARDS && nextPage.keys.any { it.query == query } }
            .maxByOrNull { it.value }
            ?.key

    /** The search a cached page returned [videoId] in, or null once that page left the cache. */
    suspend fun queryOf(videoId: String): String? =
        mutex.withLock {
            pages.entries
                .firstOrNull { (_, page) -> page.videos.any { it.id == videoId } }
                ?.key
                ?.substringBefore('\u0000')
        }

    /** A refresh starts the searches over: it asks again, and the next pages it had kept belong to the old feed. */
    suspend fun reset() =
        mutex.withLock {
            pages.clear()
            nextPage.clear()
        }

    private fun cacheKey(
        query: String,
        params: String?,
        continuation: String?,
    ): String = "$query\u0000${params.orEmpty()}\u0000${continuation.orEmpty()}"

    private suspend fun fetch(
        query: String,
        continuation: String?,
        params: String?,
    ): List<Video> {
        val key = cacheKey(query, params, continuation)
        val now = clock()
        mutex.withLock { pages[key]?.takeIf { now - it.at < CACHE_TTL_MS } }?.let { cached ->
            remember(TokenKey(query, params), cached.next)
            return cached.videos
        }
        val (videos, next) =
            searchWithParams(query, continuation, params).getOrElse { error ->
                // The next page was spent on this request; keep it for another try.
                if (continuation != null) remember(TokenKey(query, params), continuation)
                throw error
            }
        if (videos.isNotEmpty()) mutex.withLock { pages[key] = Page(videos, next, now) }
        remember(TokenKey(query, params), next)
        return videos
    }

    private suspend fun remember(
        key: TokenKey,
        next: String?,
    ) = mutex.withLock {
        if (next.isNullOrBlank()) nextPage.remove(key) else nextPage[key] = next
    }
}
