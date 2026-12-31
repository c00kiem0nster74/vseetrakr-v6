package com.example.data.repository

import com.example.ember.EmberCard
import com.example.ember.EmberSearchResponse
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Snapshot returned by [CatalogPaginationManager] for a 40-item chunked Full Catalog feed.
 */
data class CatalogChunkSnapshot(
    val feedKey: String,
    val cards: List<EmberCard>,
    val nextPage: Int,
    val hasMore: Boolean,
    val servedFromCache: Boolean = false,
    val isStaleRevalidating: Boolean = false
)

/**
 * High-performance Android TV Full Catalog pagination & caching engine:
 * - **40-item chunked pagination**: fetches only enough pages to return 40 items initially and
 *   appends 40 items per subsequent bottom-of-grid trigger.
 * - **Stale-While-Revalidate (SWR) bounded LRU cache**: immediately returns fresh/stale cached
 *   chunks with 0ms UI latency and revalidates stale feeds in the background on `Dispatchers.IO`.
 * - **In-flight request deduplication**: concurrent requests for the same feed/page share a single
 *   coroutine `Deferred`, eliminating duplicate network traffic during rapid D-pad navigation.
 * - **Memory safety**: bounds total LRU feed entries ([maxCacheEntries]) and per-feed cards
 *   ([maxCardsPerFeed]) to keep Android TV box memory low.
 */
class CatalogPaginationManager(
    val chunkSize: Int = DEFAULT_CHUNK_SIZE,
    val maxPagesPerFeed: Int = DEFAULT_MAX_PAGES,
    val maxCacheEntries: Int = DEFAULT_MAX_CACHE_ENTRIES,
    val maxCardsPerFeed: Int = DEFAULT_MAX_CARDS_PER_FEED,
    val freshTtlMs: Long = DEFAULT_FRESH_TTL_MS,
    val staleTtlMs: Long = DEFAULT_STALE_TTL_MS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val computeDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    val initialSize: Int = if (chunkSize == DEFAULT_CHUNK_SIZE) DEFAULT_INITIAL_SIZE else chunkSize
) {
    private data class CachedFeedState(
        val allFetchedCards: List<EmberCard>,
        val visibleCount: Int,
        val nextPage: Int,
        val remoteExhausted: Boolean,
        val fetchedAtMs: Long
    ) {
        fun toSnapshot(
            feedKey: String,
            servedFromCache: Boolean,
            isStaleRevalidating: Boolean
        ): CatalogChunkSnapshot {
            val cappedVisible = visibleCount.coerceAtMost(allFetchedCards.size)
            val hasBufferedMore = allFetchedCards.size > cappedVisible
            return CatalogChunkSnapshot(
                feedKey = feedKey,
                cards = allFetchedCards.take(cappedVisible),
                nextPage = nextPage,
                hasMore = hasBufferedMore || !remoteExhausted,
                servedFromCache = servedFromCache,
                isStaleRevalidating = isStaleRevalidating
            )
        }
    }

    private val cacheLock = Any()
    private val lruCache = object : LinkedHashMap<String, CachedFeedState>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedFeedState>?): Boolean {
            return size > maxCacheEntries
        }
    }

    private val inFlightRequests = ConcurrentHashMap<String, Deferred<CatalogChunkSnapshot>>()

    fun buildFeedKey(mediaType: String, hideCam: Boolean): String {
        val normalizedType = if (mediaType.equals("movie", ignoreCase = true) ||
            mediaType.equals("movies", ignoreCase = true)
        ) "movie" else "show"
        return "$normalizedType|hideCam=$hideCam"
    }

    fun cacheSize(): Int = synchronized(cacheLock) { lruCache.size }

    fun clearCache() {
        synchronized(cacheLock) { lruCache.clear() }
    }

    fun currentSnapshot(feedKey: String): CatalogChunkSnapshot? = synchronized(cacheLock) {
        lruCache[feedKey]?.toSnapshot(
            feedKey = feedKey,
            servedFromCache = true,
            isStaleRevalidating = false
        )
    }

    /**
     * Loads the initial 40-item chunk with Stale-While-Revalidate caching and in-flight deduplication.
     */
    suspend fun loadInitialChunk(
        mediaType: String,
        hideCam: Boolean,
        cachedSeedCards: List<EmberCard> = emptyList(),
        forceRefresh: Boolean = false,
        revalidateScope: CoroutineScope? = null,
        onBackgroundRevalidated: ((CatalogChunkSnapshot) -> Unit)? = null,
        fetchPage: suspend (Int) -> EmberSearchResponse
    ): CatalogChunkSnapshot {
        val feedKey = buildFeedKey(mediaType, hideCam)
        val now = clockMs()

        if (!forceRefresh) {
            val existing = synchronized(cacheLock) { lruCache[feedKey] }
            if (existing != null && existing.allFetchedCards.isNotEmpty()) {
                val ageMs = (now - existing.fetchedAtMs).coerceAtLeast(0L)
                if (ageMs < freshTtlMs) {
                    return existing.toSnapshot(
                        feedKey = feedKey,
                        servedFromCache = true,
                        isStaleRevalidating = false
                    )
                }
                if (ageMs < staleTtlMs) {
                    // Stale-While-Revalidate: emit cached snapshot immediately and refresh in background
                    revalidateScope?.launch(ioDispatcher) {
                        runCatching {
                            fetchFreshChunkDeduplicated(
                                dedupKey = "revalidate|$feedKey",
                                feedKey = feedKey,
                                mediaType = mediaType,
                                hideCam = hideCam,
                                cachedSeedCards = cachedSeedCards,
                                targetVisibleCount = existing.visibleCount.coerceAtLeast(initialSize),
                                fetchPage = fetchPage
                            )
                        }.onSuccess { fresh ->
                            if (fresh.cards.isNotEmpty()) {
                                onBackgroundRevalidated?.invoke(fresh)
                            }
                        }
                    }
                    return existing.toSnapshot(
                        feedKey = feedKey,
                        servedFromCache = true,
                        isStaleRevalidating = true
                    )
                }
            }
        }

        return fetchFreshChunkDeduplicated(
            dedupKey = "initial|$feedKey|force=$forceRefresh",
            feedKey = feedKey,
            mediaType = mediaType,
            hideCam = hideCam,
            cachedSeedCards = cachedSeedCards,
            targetVisibleCount = initialSize,
            fetchPage = fetchPage
        )
    }

    /**
     * Appends the next [incrementCount] items to the feed, fetching additional API pages on
     * `Dispatchers.IO` only when the local buffer doesn't already cover the next window.
     */
    suspend fun loadNextChunk(
        mediaType: String,
        hideCam: Boolean,
        cachedSeedCards: List<EmberCard> = emptyList(),
        incrementCount: Int = chunkSize,
        fetchPage: suspend (Int) -> EmberSearchResponse
    ): CatalogChunkSnapshot {
        val feedKey = buildFeedKey(mediaType, hideCam)
        val existing = synchronized(cacheLock) { lruCache[feedKey] }
            ?: return loadInitialChunk(
                mediaType = mediaType,
                hideCam = hideCam,
                cachedSeedCards = cachedSeedCards,
                forceRefresh = false,
                fetchPage = fetchPage
            )

        val step = incrementCount.coerceAtLeast(1)
        val targetVisible = (existing.visibleCount + step).coerceAtMost(maxCardsPerFeed)
        // Fast path: if already buffered locally, expand visible slice immediately with 0 network calls
        if (existing.allFetchedCards.size >= targetVisible || existing.remoteExhausted) {
            val updated = existing.copy(
                visibleCount = targetVisible.coerceAtMost(existing.allFetchedCards.size)
            )
            synchronized(cacheLock) { lruCache[feedKey] = updated }
            return updated.toSnapshot(
                feedKey = feedKey,
                servedFromCache = true,
                isStaleRevalidating = false
            )
        }

        val dedupKey = "next|$feedKey|page=${existing.nextPage}|target=$targetVisible"
        return deduplicateInFlight(dedupKey) {
            val mergedMap = LinkedHashMap<String, EmberCard>(existing.allFetchedCards.size + step)
            existing.allFetchedCards.forEach { mergedMap.putIfAbsent(it.key, it) }

            var page = existing.nextPage.coerceAtLeast(1)
            var exhausted = existing.remoteExhausted
            val isMovie = mediaType.equals("movie", ignoreCase = true) ||
                mediaType.equals("movies", ignoreCase = true)

            withContext(ioDispatcher) {
                while (!exhausted && mergedMap.size < targetVisible && page <= maxPagesPerFeed) {
                    val response = runCatching { fetchPage(page) }.getOrNull()
                    if (response == null) {
                        exhausted = true
                        break
                    }
                    val filteredPage: List<EmberCard> = withContext(computeDispatcher) {
                        response.results.filter { card: EmberCard ->
                            val typeMatch = if (isMovie) !card.isShow else card.isShow
                            typeMatch && (!hideCam || !card.isCamRelease)
                        }
                    }
                    val beforeSize = mergedMap.size
                    filteredPage.forEach { card ->
                        if (mergedMap.size < maxCardsPerFeed) {
                            mergedMap.putIfAbsent(card.key, card)
                        }
                    }
                    val addedNew = mergedMap.size > beforeSize
                    val perPage = response.per.coerceAtLeast(1)
                    val totalPages = if (response.total > 0) {
                        ((response.total + perPage - 1) / perPage).coerceAtLeast(1)
                    } else {
                        maxPagesPerFeed
                    }
                    val responseHasMore = if (response.total > 0) {
                        page < totalPages
                    } else {
                        response.results.size >= perPage
                    }
                    if (!responseHasMore || response.results.isEmpty() || !addedNew || mergedMap.size >= maxCardsPerFeed) {
                        exhausted = true
                    } else {
                        page += 1
                    }
                }
                if (page > maxPagesPerFeed || mergedMap.size >= maxCardsPerFeed) {
                    exhausted = true
                }
            }

            val allCards = mergedMap.values.toList()
            val updated = CachedFeedState(
                allFetchedCards = allCards,
                visibleCount = targetVisible.coerceAtMost(allCards.size),
                nextPage = page,
                remoteExhausted = exhausted,
                fetchedAtMs = clockMs()
            )
            synchronized(cacheLock) { lruCache[feedKey] = updated }
            updated.toSnapshot(
                feedKey = feedKey,
                servedFromCache = false,
                isStaleRevalidating = false
            )
        }
    }

    private suspend fun fetchFreshChunkDeduplicated(
        dedupKey: String,
        feedKey: String,
        mediaType: String,
        hideCam: Boolean,
        cachedSeedCards: List<EmberCard>,
        targetVisibleCount: Int,
        fetchPage: suspend (Int) -> EmberSearchResponse
    ): CatalogChunkSnapshot = deduplicateInFlight(dedupKey) {
        val isMovie = mediaType.equals("movie", ignoreCase = true) ||
            mediaType.equals("movies", ignoreCase = true)
        val mergedMap = LinkedHashMap<String, EmberCard>(targetVisibleCount.coerceAtMost(500) + 20)
        var page = 1
        var exhausted = false

        withContext(ioDispatcher) {
            while (!exhausted && mergedMap.size < targetVisibleCount && page <= maxPagesPerFeed) {
                val response = runCatching { fetchPage(page) }.getOrNull()
                if (response == null) {
                    exhausted = true
                    break
                }
                val filteredPage: List<EmberCard> = withContext(computeDispatcher) {
                    response.results.filter { card: EmberCard ->
                        val typeMatch = if (isMovie) !card.isShow else card.isShow
                        typeMatch && (!hideCam || !card.isCamRelease)
                    }
                }
                val beforeSize = mergedMap.size
                filteredPage.forEach { card ->
                    if (mergedMap.size < maxCardsPerFeed) {
                        mergedMap.putIfAbsent(card.key, card)
                    }
                }
                val addedNew = mergedMap.size > beforeSize
                val perPage = response.per.coerceAtLeast(1)
                val totalPages = if (response.total > 0) {
                    ((response.total + perPage - 1) / perPage).coerceAtLeast(1)
                } else {
                    maxPagesPerFeed
                }
                val responseHasMore = if (response.total > 0) {
                    page < totalPages
                } else {
                    response.results.size >= perPage
                }
                if (!responseHasMore || response.results.isEmpty() || !addedNew) {
                    exhausted = true
                } else {
                    page += 1
                }
            }
            if (page > maxPagesPerFeed || mergedMap.size >= maxCardsPerFeed) {
                exhausted = true
            }
        }

        // Merge any matching cached/Room seed cards after API items so local catalog items never disappear
        if (cachedSeedCards.isNotEmpty() && mergedMap.size < maxCardsPerFeed) {
            withContext(computeDispatcher) {
                cachedSeedCards.forEach { card ->
                    val typeMatch = if (isMovie) !card.isShow else card.isShow
                    if (typeMatch && (!hideCam || !card.isCamRelease) && mergedMap.size < maxCardsPerFeed) {
                        mergedMap.putIfAbsent(card.key, card)
                    }
                }
            }
        }

        val allCards = mergedMap.values.toList()
        val state = CachedFeedState(
            allFetchedCards = allCards,
            visibleCount = targetVisibleCount.coerceAtMost(allCards.size),
            nextPage = page,
            remoteExhausted = exhausted,
            fetchedAtMs = clockMs()
        )
        synchronized(cacheLock) { lruCache[feedKey] = state }
        state.toSnapshot(
            feedKey = feedKey,
            servedFromCache = false,
            isStaleRevalidating = false
        )
    }

    private suspend fun deduplicateInFlight(
        key: String,
        block: suspend () -> CatalogChunkSnapshot
    ): CatalogChunkSnapshot = coroutineScope {
        inFlightRequests[key]?.let { existing ->
            if (!existing.isCancelled) {
                return@coroutineScope existing.await()
            }
        }
        val created = async(ioDispatcher) { block() }
        val raceWinner = inFlightRequests.putIfAbsent(key, created)
        if (raceWinner != null && !raceWinner.isCancelled) {
            created.cancel()
            return@coroutineScope raceWinner.await()
        }
        try {
            created.await()
        } finally {
            inFlightRequests.remove(key, created)
        }
    }

    companion object {
        const val DEFAULT_INITIAL_SIZE: Int = 50
        const val DEFAULT_CHUNK_SIZE: Int = 30
        const val DEFAULT_LOAD_MORE_ROWS: Int = 15
        const val DEFAULT_MAX_PAGES: Int = Int.MAX_VALUE
        const val DEFAULT_MAX_CACHE_ENTRIES: Int = 12
        const val DEFAULT_MAX_CARDS_PER_FEED: Int = Int.MAX_VALUE
        const val DEFAULT_FRESH_TTL_MS: Long = 5 * 60_000L
        const val DEFAULT_STALE_TTL_MS: Long = 30 * 60_000L

        /**
         * Computes the next target loaded item count after clicking "Load More" on a poster grid:
         * completes any trailing partial row and appends [rowsToAppend] (default 10) full rows so
         * the lower-right poster slot is filled whenever additional items remain.
         */
        fun computeNextRowAlignedCount(
            currentCount: Int,
            columns: Int,
            rowsToAppend: Int = DEFAULT_LOAD_MORE_ROWS
        ): Int {
            val safeCurrent = currentCount.coerceAtLeast(0)
            val safeCols = columns.coerceAtLeast(1)
            val safeRows = rowsToAppend.coerceAtLeast(1)
            val remainder = safeCurrent % safeCols
            val fillTrailingRow = if (remainder == 0) 0 else (safeCols - remainder)
            return safeCurrent + fillTrailingRow + (safeRows * safeCols)
        }

        /**
         * Returns the exact number of items to append so the resulting total aligns to full rows
         * (+[rowsToAppend] full rows).
         */
        fun computeLoadMoreIncrement(
            currentCount: Int,
            columns: Int,
            rowsToAppend: Int = DEFAULT_LOAD_MORE_ROWS
        ): Int = (computeNextRowAlignedCount(currentCount, columns, rowsToAppend) - currentCount.coerceAtLeast(0))
            .coerceAtLeast(columns.coerceAtLeast(1))
    }
}

/**
 * Outcome of a bounded single-flight Streaming Now background fill pass.
 */
data class StreamingNowAutoFillOutcome(
    val pagesFetched: Int,
    val totalSessionPagesUsed: Int,
    val stoppedOnZeroMatchPage: Boolean,
    val stoppedOnSessionBudget: Boolean,
    val remoteExhausted: Boolean
)

/**
 * Coordinates bounded, single-flight, cancellable background page fetches when the Full Catalog
 * "Streaming Now" filter is active:
 * - Single-flight: any new fill request or filter-off/media-switch immediately cancels the prior Job.
 * - Zero-match stop: if a newly fetched page yields 0 Streaming Now matches, auto-fetching halts
 *   immediately rather than paging endlessly through non-matching TMDB pages.
 * - Per-session budget: caps extra background pages fetched per session to [maxAutoPagesPerSession].
 * - Never clears already-loaded items when the filter is toggled off.
 */
class FullCatalogStreamingNowController(
    val maxAutoPagesPerSession: Int = MAX_AUTO_PAGES_PER_SESSION,
    val sparseResultsThreshold: Int = SPARSE_RESULTS_THRESHOLD
) {
    private var activeFillJob: kotlinx.coroutines.Job? = null
    private val sessionPagesUsed = java.util.concurrent.atomic.AtomicInteger(0)

    val pagesUsedThisSession: Int
        get() = sessionPagesUsed.get()

    val isBudgetExhausted: Boolean
        get() = sessionPagesUsed.get() >= maxAutoPagesPerSession

    fun cancelActiveFill() {
        activeFillJob?.cancel()
        activeFillJob = null
    }

    fun resetSessionBudget() {
        cancelActiveFill()
        sessionPagesUsed.set(0)
    }

    /**
     * Launches a single-flight bounded auto-fill loop on [scope]. Cancels any previous in-flight
     * fill job before starting.
     */
    fun launchSingleFlightFill(
        scope: kotlinx.coroutines.CoroutineScope,
        initialMatchingCount: Int,
        hasMoreProvider: () -> Boolean,
        fetchNextPageAndCountNewMatches: suspend () -> Pair<Int, Boolean>,
        onCompleted: (StreamingNowAutoFillOutcome) -> Unit
    ): kotlinx.coroutines.Job {
        cancelActiveFill()
        val job = scope.launch {
            val outcome = runBoundedAutoFill(
                initialMatchingCount = initialMatchingCount,
                hasMoreProvider = hasMoreProvider,
                fetchNextPageAndCountNewMatches = fetchNextPageAndCountNewMatches
            )
            onCompleted(outcome)
        }
        activeFillJob = job
        return job
    }

    /**
     * Deterministic suspend execution of the bounded auto-fill policy (directly testable).
     */
    suspend fun runBoundedAutoFill(
        initialMatchingCount: Int,
        hasMoreProvider: () -> Boolean,
        fetchNextPageAndCountNewMatches: suspend () -> Pair<Int, Boolean>
    ): StreamingNowAutoFillOutcome {
        var matchingCount = initialMatchingCount
        var pagesFetchedThisRun = 0
        var stoppedOnZeroMatch = false
        var stoppedOnBudget = false
        var remoteExhausted = !hasMoreProvider()

        while (matchingCount < sparseResultsThreshold && !remoteExhausted) {
            if (sessionPagesUsed.get() >= maxAutoPagesPerSession) {
                stoppedOnBudget = true
                break
            }
            val (newMatches, hasMoreAfterPage) = fetchNextPageAndCountNewMatches()
            pagesFetchedThisRun++
            val totalUsed = sessionPagesUsed.incrementAndGet()
            remoteExhausted = !hasMoreAfterPage
            if (newMatches <= 0) {
                stoppedOnZeroMatch = true
                break
            }
            matchingCount += newMatches
            if (totalUsed >= maxAutoPagesPerSession && matchingCount < sparseResultsThreshold) {
                stoppedOnBudget = true
                break
            }
        }

        return StreamingNowAutoFillOutcome(
            pagesFetched = pagesFetchedThisRun,
            totalSessionPagesUsed = sessionPagesUsed.get(),
            stoppedOnZeroMatchPage = stoppedOnZeroMatch,
            stoppedOnSessionBudget = stoppedOnBudget,
            remoteExhausted = remoteExhausted
        )
    }

    companion object {
        const val MAX_AUTO_PAGES_PER_SESSION: Int = 5
        const val SPARSE_RESULTS_THRESHOLD: Int = 8

        fun shouldShowManualRecoveryActions(
            streamingNowOnly: Boolean,
            visibleMatchCount: Int,
            autoStopped: Boolean,
            hasMore: Boolean
        ): Boolean {
            if (!streamingNowOnly) return false
            return visibleMatchCount == 0 ||
                visibleMatchCount < SPARSE_RESULTS_THRESHOLD ||
                (autoStopped && hasMore)
        }
    }
}
