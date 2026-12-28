package com.example.data.remote

import com.example.data.repository.CamVideoDetector
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.model.UpNextItem
import com.example.model.VodTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class TraktWriteStatus {
    COMPLETE,
    RETRYABLE_FAILURE,
    PERMANENT_FAILURE,
    SKIPPED_INACTIVE
}

class TraktHubManager(
    private val authManager: TraktAuthManager,
    private val client: OkHttpClient = OkHttpClient(),
    private val apiBaseUrl: String = TraktAuthManager.DEFAULT_API_BASE,
    private val requestPacingMs: Long = DEFAULT_REQUEST_PACING_MS,
    private val initialRetryBackoffMs: Long = DEFAULT_RETRY_BACKOFF_MS,
    private val maxWriteRetries: Int = DEFAULT_MAX_WRITE_RETRIES
) {
    private val baseUrl = apiBaseUrl.trimEnd('/')
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val pacingMutex = Mutex()
    @Volatile
    private var lastRequestAtMs: Long = 0L
    @Volatile
    private var vipActive: Boolean = false
    @Volatile
    private var cachedVipCaps: Pair<Long, TraktVipCapabilities>? = null

    fun setVipActive(isVip: Boolean) {
        vipActive = isVip
        cachedVipCaps = null
    }

    fun isVipActive(): Boolean = vipActive

    suspend fun isTraktActive(): Boolean = authManager.isTraktActive()

    private data class TraktHttpResponse(
        val code: Int,
        val isSuccessful: Boolean,
        val body: String,
        val retryAfterMs: Long? = null
    )

    private data class TraktWriteOutcome(
        val status: TraktWriteStatus,
        val response: TraktHttpResponse? = null
    )

    private suspend fun paceTraktRequest(bypassForVip: Boolean = true) {
        if (bypassForVip && vipActive) return
        val spacing = requestPacingMs.coerceAtLeast(0L)
        if (spacing <= 0L) return
        pacingMutex.withLock {
            val now = System.currentTimeMillis()
            val elapsed = now - lastRequestAtMs
            if (lastRequestAtMs > 0L && elapsed in 0 until spacing) {
                delay(spacing - elapsed)
            }
            lastRequestAtMs = System.currentTimeMillis()
        }
    }

    private fun parseRetryAfterMs(header: String?): Long? {
        val sec = header?.trim()?.toLongOrNull() ?: return null
        return (sec.coerceIn(1L, 10L)) * 1000L
    }

    /**
     * Executes an authenticated Trakt API read ONLY when `isTraktActive` holds
     * (`traktSyncEnabled && !accessToken.isNullOrBlank()`). Automatically retries once on HTTP 401.
     */
    private suspend fun executeAuthenticated(
        buildRequest: (token: String) -> Request
    ): TraktHttpResponse? {
        if (!authManager.isTraktActive()) return null
        val token = authManager.getValidAccessToken(requireSyncEnabled = true) ?: return null
        paceTraktRequest()
        val first = runCatching {
            client.newCall(buildRequest(token)).execute().use { resp ->
                TraktHttpResponse(
                    code = resp.code,
                    isSuccessful = resp.isSuccessful,
                    body = resp.body?.string().orEmpty(),
                    retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))
                )
            }
        }.getOrNull() ?: return null

        if (first.code != 401) return first

        val refreshed = authManager.getValidAccessToken(forceRefresh = true, requireSyncEnabled = true)
            ?: return first
        if (refreshed == token) return first
        paceTraktRequest()
        return runCatching {
            client.newCall(buildRequest(refreshed)).execute().use { resp ->
                TraktHttpResponse(
                    code = resp.code,
                    isSuccessful = resp.isSuccessful,
                    body = resp.body?.string().orEmpty(),
                    retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))
                )
            }
        }.getOrNull() ?: first
    }

    /**
     * Executes an authenticated Trakt API write (POST/PUT/DELETE) gated strictly by `isTraktActive`.
     * - Paces requests at ~1,100ms unless VIP is explicitly active.
     * - Treats HTTP 200, 201, 204, and 409 as [TraktWriteStatus.COMPLETE].
     * - Retries HTTP 429, 5xx, and [java.io.IOException] with exponential backoff.
     */
    private suspend fun executeAuthenticatedWrite(
        buildRequest: (token: String) -> Request
    ): TraktWriteOutcome {
        if (!authManager.isTraktActive()) return TraktWriteOutcome(TraktWriteStatus.SKIPPED_INACTIVE)
        var token = authManager.getValidAccessToken(requireSyncEnabled = true)
            ?: return TraktWriteOutcome(TraktWriteStatus.SKIPPED_INACTIVE)

        val totalAttempts = maxWriteRetries.coerceAtLeast(1)
        var refreshedOn401 = false
        var lastResponse: TraktHttpResponse? = null

        for (attempt in 0 until totalAttempts) {
            paceTraktRequest(bypassForVip = true)
            val attemptResult = try {
                val httpResp = client.newCall(buildRequest(token)).execute().use { resp ->
                    TraktHttpResponse(
                        code = resp.code,
                        isSuccessful = resp.isSuccessful,
                        body = resp.body?.string().orEmpty(),
                        retryAfterMs = parseRetryAfterMs(resp.header("Retry-After"))
                    )
                }
                lastResponse = httpResp
                when {
                    httpResp.code in setOf(200, 201, 204, 409) || httpResp.isSuccessful ->
                        return TraktWriteOutcome(TraktWriteStatus.COMPLETE, httpResp)
                    httpResp.code == 401 && !refreshedOn401 -> {
                        refreshedOn401 = true
                        val refreshed = authManager.getValidAccessToken(forceRefresh = true, requireSyncEnabled = true)
                        if (refreshed != null && refreshed != token) {
                            token = refreshed
                            continue
                        }
                        return TraktWriteOutcome(TraktWriteStatus.PERMANENT_FAILURE, httpResp)
                    }
                    httpResp.code == 429 || httpResp.code in 500..599 -> true // retryable
                    else -> return TraktWriteOutcome(TraktWriteStatus.PERMANENT_FAILURE, httpResp)
                }
            } catch (_: java.io.IOException) {
                true // retryable
            } catch (_: Exception) {
                return TraktWriteOutcome(TraktWriteStatus.PERMANENT_FAILURE, lastResponse)
            }

            if (attemptResult && attempt < totalAttempts - 1) {
                val baseBackoff = (initialRetryBackoffMs.coerceAtLeast(0L)) shl attempt
                val delayMs = (lastResponse?.retryAfterMs ?: baseBackoff).coerceAtLeast(0L)
                if (delayMs > 0L) delay(delayMs)
            }
        }
        return TraktWriteOutcome(TraktWriteStatus.RETRYABLE_FAILURE, lastResponse)
    }

    suspend fun fetchUpNextEpisodes(limit: Int = 15): List<UpNextItem> = withContext(Dispatchers.IO) {
        val results = mutableListOf<UpNextItem>()
        try {
            val watchedResp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/watched/shows?extended=noseasons", token)
            } ?: return@withContext emptyList()
            if (!watchedResp.isSuccessful) return@withContext emptyList()
            val showsArray = JSONArray(watchedResp.body.ifBlank { "[]" })

            val count = minOf(showsArray.length(), limit)
            for (i in 0 until count) {
                val watchedEntry = showsArray.getJSONObject(i)
                val showObj = watchedEntry.getJSONObject("show")
                val entryLastWatched = watchedEntry.optString("last_watched_at").take(10)
                val showTitle = showObj.getString("title")
                val ids = showObj.getJSONObject("ids")
                val traktId = ids.getInt("trakt")
                val tmdbId = ids.optInt("tmdb", 0)
                val imdbId = ids.optString("imdb")

                val progResp = executeAuthenticated { token ->
                    buildGet("$baseUrl/shows/$traktId/progress/watched?extended=full", token)
                } ?: continue
                if (!progResp.isSuccessful) continue
                val progJson = JSONObject(progResp.body.ifBlank { "{}" })
                val nextEp = progJson.optJSONObject("next_episode") ?: continue
                val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val airDate = nextEp.optString("first_aired").take(10)
                if (!com.example.data.repository.WatchProgressRepository.isAiredAndAvailable(airDate, isAvailable = true, todayIso = todayIso)) {
                    continue
                }
                val aired = progJson.optInt("aired", 0)
                val completed = progJson.optInt("completed", 0)
                val unwatchedReleased = (aired - completed).coerceAtLeast(0)
                if (unwatchedReleased <= 0) continue
                val lastWatchedDate = progJson.optString("last_watched_at").take(10).ifBlank { entryLastWatched }
                val season = nextEp.getInt("season")
                val number = nextEp.getInt("number")
                val epTitle = nextEp.optString("title", "Episode $number")
                val epOverview = nextEp.optString("overview")
                val epRuntime = nextEp.optInt("runtime", 45).takeIf { it > 0 } ?: 45
                val key = if (tmdbId > 0) "tv_$tmdbId" else "trakt_tv_$traktId"
                results.add(
                    UpNextItem(
                        title = showTitle,
                        showMediaKey = key,
                        tmdbId = tmdbId,
                        traktId = traktId,
                        imdbId = imdbId,
                        seasonNumber = season,
                        episodeNumber = number,
                        episodeTitle = epTitle,
                        episodeOverview = epOverview,
                        airDate = airDate,
                        lastWatchedDate = lastWatchedDate,
                        runtimeMinutes = epRuntime,
                        unwatchedReleasedCount = unwatchedReleased,
                        fromTrakt = true
                    )
                )
            }
        } catch (_: Exception) {
            // Return whatever was fetched
        }
        results
    }

    /**
     * Fetches partially watched movies from Trakt (`GET /sync/playback/movies?extended=full`).
     */
    suspend fun fetchPlaybackMovies(): List<TraktPlaybackItem> = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/playback/movies?extended=full", token)
            } ?: return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            parsePlaybackProgressJson(resp.body.ifBlank { "[]" })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches partially watched episodes from Trakt (`GET /sync/playback/episodes?extended=full`).
     */
    suspend fun fetchPlaybackEpisodes(): List<TraktPlaybackItem> = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/playback/episodes?extended=full", token)
            } ?: return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            parsePlaybackProgressJson(resp.body.ifBlank { "[]" })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches partially watched movies and episodes from Trakt in parallel via
     * `GET /sync/playback/movies?extended=full` and `GET /sync/playback/episodes?extended=full`
     * (with fallback to `GET /sync/playback?extended=full`) to hydrate Continue Watching.
     */
    suspend fun fetchPlaybackProgress(): List<TraktPlaybackItem> = withContext(Dispatchers.IO) {
        try {
            val merged = coroutineScope {
                val moviesDef = async { fetchPlaybackMovies() }
                val episodesDef = async { fetchPlaybackEpisodes() }
                moviesDef.await() + episodesDef.await()
            }
            if (merged.isNotEmpty()) {
                return@withContext merged
                    .sortedByDescending { it.pausedAtMs }
                    .distinctBy {
                        if (it.isShow) "ep_${it.tmdbId}_${it.traktId}_${it.seasonNumber}_${it.episodeNumber}"
                        else "mv_${it.tmdbId}_${it.traktId}"
                    }
            }
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/playback?extended=full", token)
            } ?: return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            parsePlaybackProgressJson(resp.body.ifBlank { "[]" })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches the 21-day Trakt calendar window covering **-14 days (catch-up)** through
     * **+7 days (upcoming)** relative to [todayIso] (`yyyy-MM-dd`).
     *
     * Queries `/calendars/my/shows/{today-14}/21?extended=full` and optionally
     * `/calendars/my/movies/{today-14}/21?extended=full`, returning entries sorted chronologically
     * with `isReleased` accurately computed via `LocalDate` comparison.
     */
    suspend fun fetchCalendar21Days(
        todayIso: String = java.time.LocalDate.now().toString(),
        includeMovies: Boolean = true
    ): List<CalendarEntry> = withContext(Dispatchers.IO) {
        val todayDate = runCatching { java.time.LocalDate.parse(todayIso.take(10)) }
            .getOrElse { java.time.LocalDate.now() }
        val startDate = todayDate.minusDays(CALENDAR_LOOKBACK_DAYS)
        val endDate = todayDate.plusDays(CALENDAR_LOOKAHEAD_DAYS)
        val startIso = startDate.toString()

        val shows = fetchCalendarShows(startDateIso = startIso, days = CALENDAR_WINDOW_DAYS)
            .map { entry ->
                val air = runCatching { java.time.LocalDate.parse(entry.airDate.take(10)) }.getOrNull()
                entry.copy(isReleased = air != null && !air.isAfter(todayDate))
            }
        val movies = if (includeMovies) {
            fetchCalendarMovies(startDateIso = startIso, days = CALENDAR_WINDOW_DAYS, todayDate = todayDate)
        } else {
            emptyList()
        }

        (shows + movies)
            .filter { entry ->
                val air = runCatching { java.time.LocalDate.parse(entry.airDate.take(10)) }.getOrNull()
                air != null && !air.isBefore(startDate) && !air.isAfter(endDate)
            }
            .sortedWith(compareBy<CalendarEntry> { it.airDate }.thenBy { it.title.lowercase(Locale.US) })
    }

    /**
     * Fetches an exact 7-day Trakt calendar week (Monday through Sunday) starting at [weekStartIso]
     * (`yyyy-MM-dd`).
     *
     * Queries `/calendars/my/shows/{weekStartIso}/7?extended=full` and
     * `/calendars/my/movies/{weekStartIso}/7?extended=full`, returning merged entries sorted
     * chronologically by air date and air timestamp.
     */
    suspend fun fetchCalendarWeek(
        weekStartIso: String,
        includeMovies: Boolean = true,
        todayDate: java.time.LocalDate = java.time.LocalDate.now()
    ): List<CalendarEntry> = withContext(Dispatchers.IO) {
        val startDate = runCatching { java.time.LocalDate.parse(weekStartIso.take(10)) }
            .getOrElse { todayDate.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)) }
        val endDate = startDate.plusDays(6)
        val normalizedStart = startDate.toString()

        val shows = fetchCalendarShows(startDateIso = normalizedStart, days = WEEKLY_CALENDAR_DAYS, todayDate = todayDate)
        val movies = if (includeMovies) {
            fetchCalendarMovies(startDateIso = normalizedStart, days = WEEKLY_CALENDAR_DAYS, todayDate = todayDate)
        } else {
            emptyList()
        }

        (shows + movies)
            .filter { entry ->
                val air = runCatching { java.time.LocalDate.parse(entry.airDate.take(10)) }.getOrNull()
                air != null && !air.isBefore(startDate) && !air.isAfter(endDate)
            }
            .sortedWith(
                compareBy<CalendarEntry> { it.airDate }
                    .thenBy { it.firstAiredIso.ifBlank { "9999" } }
                    .thenBy { it.title.lowercase(Locale.US) }
            )
    }

    suspend fun fetchCalendarMovies(
        startDateIso: String,
        days: Int = CALENDAR_WINDOW_DAYS,
        todayDate: java.time.LocalDate = java.time.LocalDate.now()
    ): List<CalendarEntry> = withContext(Dispatchers.IO) {
        val results = mutableListOf<CalendarEntry>()
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/calendars/my/movies/$startDateIso/$days?extended=full", token)
            } ?: return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            val arr = JSONArray(resp.body.ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val releaseDate = obj.optString("released").take(10)
                if (releaseDate.isBlank()) continue
                val movieObj = obj.optJSONObject("movie") ?: continue
                val ids = movieObj.optJSONObject("ids") ?: JSONObject()
                val tmdbId = ids.optInt("tmdb", 0)
                val traktId = ids.optInt("trakt", 0)
                val imdbId = ids.optString("imdb")
                val slug = ids.optString("slug")
                val title = movieObj.optString("title")
                val mediaKey = if (tmdbId > 0) "movie_$tmdbId" else "trakt_movie_$traktId"
                val parsedDate = runCatching { java.time.LocalDate.parse(releaseDate) }.getOrNull()
                val cert = movieObj.optString("certification").trim()
                val status = movieObj.optString("status").trim()
                val rating = movieObj.optDouble("rating", 0.0).takeIf { !it.isNaN() } ?: 0.0
                val networkLabel = when {
                    cert.isNotBlank() -> "Theatrical • $cert"
                    status.equals("in theaters", ignoreCase = true) -> "In Theaters"
                    else -> "Theatrical"
                }
                val isCam = CamVideoDetector.isCam(title = title)
                results.add(
                    CalendarEntry(
                        id = "trakt_movie_${mediaKey}_$releaseDate",
                        mediaKey = mediaKey,
                        title = title,
                        mediaType = MediaType.MOVIE,
                        tmdbId = tmdbId,
                        traktId = traktId,
                        imdbId = imdbId,
                        slug = slug,
                        seasonNumber = null,
                        episodeNumber = null,
                        episodeTitle = movieObj.optString("tagline").trim(),
                        overview = movieObj.optString("overview"),
                        airDate = releaseDate,
                        firstAiredIso = "${releaseDate}T00:00:00Z",
                        airTimeLabel = "Release",
                        network = networkLabel,
                        runtimeMinutes = movieObj.optInt("runtime", 105).takeIf { it > 0 } ?: 105,
                        tmdbRating = rating,
                        isReleased = parsedDate != null && !parsedDate.isAfter(todayDate),
                        isTracked = true,
                        isCam = isCam
                    )
                )
            }
        } catch (_: Exception) {
            // Return partial/empty
        }
        results
    }

    suspend fun fetchCalendarShows(
        startDateIso: String,
        days: Int = CALENDAR_WINDOW_DAYS,
        todayDate: java.time.LocalDate = java.time.LocalDate.now()
    ): List<CalendarEntry> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<CalendarEntry>()
            try {
                val resp = executeAuthenticated { token ->
                    buildGet("$baseUrl/calendars/my/shows/$startDateIso/$days?extended=full", token)
                } ?: return@withContext emptyList()
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONArray(resp.body.ifBlank { "[]" })
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val firstAiredRaw = obj.optString("first_aired").trim()
                    val airDate = firstAiredRaw.take(10)
                    if (airDate.isBlank()) continue
                    val showObj = obj.optJSONObject("show") ?: continue
                    val epObj = obj.optJSONObject("episode") ?: continue
                    val ids = showObj.optJSONObject("ids") ?: JSONObject()
                    val tmdbId = ids.optInt("tmdb", 0)
                    val traktId = ids.optInt("trakt", 0)
                    val imdbId = ids.optString("imdb")
                    val slug = ids.optString("slug")
                    val title = showObj.optString("title")
                    val sNum = epObj.optInt("season", 1)
                    val eNum = epObj.optInt("number", 1)
                    val mediaKey = if (tmdbId > 0) "tv_$tmdbId" else "trakt_tv_$traktId"
                    val parsedDate = runCatching { java.time.LocalDate.parse(airDate) }.getOrNull()
                    val network = showObj.optString("network").trim()
                    val epTypeRaw = epObj.optString("episode_type").trim().lowercase(Locale.US)
                    val epType = when {
                        epTypeRaw.isNotBlank() -> epTypeRaw
                        sNum == 1 && eNum == 1 -> "series_premiere"
                        sNum > 1 && eNum == 1 -> "season_premiere"
                        else -> ""
                    }
                    val isPremiere = epType == "series_premiere" || epType == "season_premiere"
                    val isFinale = epType == "series_finale" || epType == "season_finale" || epType == "mid_season_finale"
                    val epRating = epObj.optDouble("rating", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                        ?: showObj.optDouble("rating", 0.0).takeIf { !it.isNaN() }
                        ?: 0.0
                    val epTitle = epObj.optString("title").ifBlank { "Episode $eNum" }
                    val isCam = CamVideoDetector.isCam(title = title) || CamVideoDetector.isCam(title = epTitle)
                    results.add(
                        CalendarEntry(
                            id = "trakt_${mediaKey}_s${sNum}_e${eNum}",
                            mediaKey = mediaKey,
                            title = title,
                            mediaType = MediaType.SHOW,
                            tmdbId = tmdbId,
                            traktId = traktId,
                            imdbId = imdbId,
                            slug = slug,
                            seasonNumber = sNum,
                            episodeNumber = eNum,
                            episodeTitle = epTitle,
                            overview = epObj.optString("overview").ifBlank { showObj.optString("overview") },
                            airDate = airDate,
                            firstAiredIso = firstAiredRaw,
                            airTimeLabel = formatTraktAirTime(firstAiredRaw),
                            network = network,
                            runtimeMinutes = epObj.optInt("runtime", showObj.optInt("runtime", 45)).takeIf { it > 0 } ?: 45,
                            tmdbRating = epRating,
                            isReleased = parsedDate != null && !parsedDate.isAfter(todayDate),
                            isTracked = true,
                            episodeType = epType,
                            isPremiere = isPremiere,
                            isFinale = isFinale,
                            isCam = isCam
                        )
                    )
                }
            } catch (_: Exception) {
                // Return partial/empty
            }
            results
        }

    suspend fun fetchRuntimeMinutes(item: VodTitle, season: Int? = null, episode: Int? = null): Int =
        withContext(Dispatchers.IO) {
            val fallback = item.runtimeMinutes.takeIf { it > 0 } ?: if (item.mediaType == MediaType.SHOW) 45 else 105
            val traktId = item.traktId.takeIf { it > 0 } ?: return@withContext fallback
            val url = if (item.mediaType == MediaType.SHOW) {
                "$baseUrl/shows/$traktId/seasons/${season ?: 1}/episodes/${episode ?: 1}?extended=full"
            } else {
                "$baseUrl/movies/$traktId?extended=full"
            }
            try {
                val resp = executeAuthenticated { token -> buildGet(url, token) } ?: return@withContext fallback
                if (!resp.isSuccessful) return@withContext fallback
                val json = JSONObject(resp.body.ifBlank { "{}" })
                json.optInt("runtime", fallback).takeIf { it > 0 } ?: fallback
            } catch (_: Exception) {
                fallback
            }
        }

    suspend fun sendScrobbleDetailed(
        action: String,
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        progress: Double
    ): TraktWriteStatus = withContext(Dispatchers.IO) {
        if (!authManager.isTraktActive()) return@withContext TraktWriteStatus.SKIPPED_INACTIVE
        if (traktId <= 0 && tmdbId <= 0) return@withContext TraktWriteStatus.PERMANENT_FAILURE

        val idsJson = JSONObject().apply {
            if (traktId > 0) put("trakt", traktId)
            if (tmdbId > 0) put("tmdb", tmdbId)
        }
        val payload = JSONObject().put("progress", progress)
        if (isTvShow) {
            payload.put("show", JSONObject().put("ids", idsJson))
            payload.put(
                "episode",
                JSONObject().put("season", season ?: 1).put("number", episode ?: 1)
            )
        } else {
            payload.put("movie", JSONObject().put("ids", idsJson))
        }
        val bodyStr = payload.toString()

        executeAuthenticatedWrite { token ->
            buildPost("$baseUrl/scrobble/$action", bodyStr, token)
        }.status
    }

    suspend fun sendScrobble(
        action: String,
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        progress: Double
    ): Boolean = sendScrobbleDetailed(
        action = action,
        isTvShow = isTvShow,
        traktId = traktId,
        tmdbId = tmdbId,
        season = season,
        episode = episode,
        progress = progress
    ) == TraktWriteStatus.COMPLETE

    suspend fun markAsWatchedDetailed(
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int? = null,
        episode: Int? = null,
        fullSeasonNumber: Int? = null
    ): TraktWriteStatus = withContext(Dispatchers.IO) {
        if (!authManager.isTraktActive()) return@withContext TraktWriteStatus.SKIPPED_INACTIVE
        if (traktId <= 0 && tmdbId <= 0) return@withContext TraktWriteStatus.PERMANENT_FAILURE

        val idsJson = JSONObject().apply {
            if (traktId > 0) put("trakt", traktId)
            if (tmdbId > 0) put("tmdb", tmdbId)
        }
        val payload = JSONObject()
        if (isTvShow) {
            val showObj = JSONObject().put("ids", idsJson)
            if (fullSeasonNumber != null) {
                showObj.put(
                    "seasons",
                    JSONArray().put(JSONObject().put("number", fullSeasonNumber))
                )
            } else if (season != null && episode != null) {
                showObj.put(
                    "seasons", JSONArray().put(
                        JSONObject()
                            .put("number", season)
                            .put("episodes", JSONArray().put(JSONObject().put("number", episode)))
                    )
                )
            }
            payload.put("shows", JSONArray().put(showObj))
        } else {
            payload.put("movies", JSONArray().put(JSONObject().put("ids", idsJson)))
        }
        val bodyStr = payload.toString()

        executeAuthenticatedWrite { token ->
            buildPost("$baseUrl/sync/history", bodyStr, token)
        }.status
    }

    suspend fun markAsWatched(
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int? = null,
        episode: Int? = null,
        fullSeasonNumber: Int? = null
    ): Boolean = markAsWatchedDetailed(
        isTvShow = isTvShow,
        traktId = traktId,
        tmdbId = tmdbId,
        season = season,
        episode = episode,
        fullSeasonNumber = fullSeasonNumber
    ) == TraktWriteStatus.COMPLETE

    suspend fun removeFromHistory(
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int? = null,
        episode: Int? = null,
        fullSeasonNumber: Int? = null
    ): Boolean = withContext(Dispatchers.IO) {
        if (traktId <= 0 && tmdbId <= 0) return@withContext false

        val idsJson = JSONObject().apply {
            if (traktId > 0) put("trakt", traktId)
            if (tmdbId > 0) put("tmdb", tmdbId)
        }
        val payload = JSONObject()
        if (isTvShow) {
            val showObj = JSONObject().put("ids", idsJson)
            if (fullSeasonNumber != null) {
                showObj.put(
                    "seasons",
                    JSONArray().put(JSONObject().put("number", fullSeasonNumber))
                )
            } else if (season != null && episode != null) {
                showObj.put(
                    "seasons",
                    JSONArray().put(
                        JSONObject()
                            .put("number", season)
                            .put("episodes", JSONArray().put(JSONObject().put("number", episode)))
                    )
                )
            }
            payload.put("shows", JSONArray().put(showObj))
        } else {
            payload.put("movies", JSONArray().put(JSONObject().put("ids", idsJson)))
        }
        val bodyStr = payload.toString()

        executeAuthenticatedWrite { token ->
            buildPost("$baseUrl/sync/history/remove", bodyStr, token)
        }.status == TraktWriteStatus.COMPLETE
    }

    suspend fun syncRating(isTvShow: Boolean, traktId: Int, tmdbId: Int, rating: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (rating !in 1..10 || (traktId <= 0 && tmdbId <= 0)) return@withContext false
            val idsJson = JSONObject().apply {
                if (traktId > 0) put("trakt", traktId)
                if (tmdbId > 0) put("tmdb", tmdbId)
            }
            val itemObj = JSONObject().put("rating", rating).put("ids", idsJson)
            val bodyStr = JSONObject().put(if (isTvShow) "shows" else "movies", JSONArray().put(itemObj)).toString()
            executeAuthenticatedWrite { token ->
                buildPost("$baseUrl/sync/ratings", bodyStr, token)
            }.status == TraktWriteStatus.COMPLETE
        }

    suspend fun fetchWatchlistAndCustomLists(): List<ImportedWatchlistBatch> =
        withContext(Dispatchers.IO) {
            val batches = mutableListOf<ImportedWatchlistBatch>()
            try {
                val wlResp = executeAuthenticated { token ->
                    buildGet("$baseUrl/sync/watchlist?extended=full", token)
                }
                if (wlResp != null && wlResp.isSuccessful) {
                    WatchlistImporter.parseTraktItemsArray(wlResp.body, "Trakt Watchlist")?.let {
                        batches.add(it)
                    }
                }

                val listsResp = executeAuthenticated { token ->
                    buildGet("$baseUrl/users/me/lists", token)
                }
                val customListMeta = if (listsResp != null && listsResp.isSuccessful) {
                    val arr = JSONArray(listsResp.body.ifBlank { "[]" })
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val name = obj.optString("name").trim()
                            val slug = obj.optJSONObject("ids")?.optString("slug").orEmpty()
                                .ifBlank { obj.optJSONObject("ids")?.optInt("trakt", 0)?.takeIf { it > 0 }?.toString().orEmpty() }
                            if (name.isNotBlank() && slug.isNotBlank()) {
                                add(slug to name)
                            }
                        }
                    }
                } else emptyList()

                for ((slug, listName) in customListMeta.take(50)) {
                    val itemsResp = executeAuthenticated { token ->
                        buildGet("$baseUrl/users/me/lists/$slug/items?extended=full", token)
                    }
                    if (itemsResp != null && itemsResp.isSuccessful) {
                        WatchlistImporter.parseTraktItemsArray(itemsResp.body, "Trakt: $listName")?.let {
                            batches.add(it)
                        }
                    }
                }
            } catch (_: Exception) {
                // Return whatever was fetched
            }
            batches
        }

    suspend fun fetchUserProfile(): TraktUserProfile? = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/users/settings", token)
            } ?: return@withContext null
            if (!resp.isSuccessful) return@withContext null
            val root = JSONObject(resp.body.ifBlank { "{}" })
            val user = root.optJSONObject("user") ?: return@withContext null
            val isVip = user.optBoolean("vip", false) || user.optBoolean("vip_ep", false)
            vipActive = isVip
            val limits = root.optJSONObject("limits") ?: JSONObject()
            val listLimits = limits.optJSONObject("list") ?: JSONObject()
            val maxLists = listLimits.optInt("count", if (isVip) 100 else 2).coerceAtLeast(2)
            val maxItems = listLimits.optInt("item_count", if (isVip) 10_000 else 100).coerceAtLeast(100)
            cachedVipCaps = System.currentTimeMillis() to TraktVipCapabilities(
                isVip = isVip,
                maxCustomLists = maxLists,
                maxItemsPerList = maxItems,
                supportsUnlimitedLists = isVip || maxLists > 2
            )
            TraktUserProfile(
                username = user.optString("username").trim(),
                name = user.optString("name").trim().ifBlank { user.optString("username").trim() },
                isVip = isVip
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveTraktIdFromTmdb(isTvShow: Boolean, tmdbId: Int): Int = withContext(Dispatchers.IO) {
        if (!authManager.isTraktActive()) return@withContext 0
        if (tmdbId <= 0 || !authManager.isClientConfigured()) return@withContext 0
        val type = if (isTvShow) "show" else "movie"
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/search/tmdb/$tmdbId?type=$type", token)
            } ?: return@withContext 0
            if (!resp.isSuccessful) return@withContext 0
            val arr = JSONArray(resp.body.ifBlank { "[]" })
            val first = arr.optJSONObject(0) ?: return@withContext 0
            val media = first.optJSONObject(type) ?: return@withContext 0
            media.optJSONObject("ids")?.optInt("trakt", 0) ?: 0
        } catch (_: Exception) {
            0
        }
    }

    suspend fun fetchWatchedShowEpisodes(traktId: Int, tmdbId: Int): Set<Pair<Int, Int>> = withContext(Dispatchers.IO) {
        val resolvedId = if (traktId > 0) traktId else resolveTraktIdFromTmdb(isTvShow = true, tmdbId = tmdbId)
        if (resolvedId <= 0) return@withContext emptySet()
        try {
            val resp = executeAuthenticated { token ->
                buildGet(
                    "$baseUrl/shows/$resolvedId/progress/watched?hidden=false&specials=true&count_specials=true",
                    token
                )
            } ?: return@withContext emptySet()
            if (!resp.isSuccessful) return@withContext emptySet()
            val json = JSONObject(resp.body.ifBlank { "{}" })
            val seasons = json.optJSONArray("seasons") ?: return@withContext emptySet()
            buildSet {
                for (i in 0 until seasons.length()) {
                    val sObj = seasons.optJSONObject(i) ?: continue
                    val sNum = sObj.optInt("number", -1)
                    if (sNum < 0) continue
                    val eps = sObj.optJSONArray("episodes") ?: continue
                    for (j in 0 until eps.length()) {
                        val epObj = eps.optJSONObject(j) ?: continue
                        if (epObj.optBoolean("completed", false)) {
                            val eNum = epObj.optInt("number", -1)
                            if (eNum > 0) add(sNum to eNum)
                        }
                    }
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    suspend fun fetchWatchedMovieTmdbIds(): Set<Int> = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/watched/movies", token)
            } ?: return@withContext emptySet()
            if (!resp.isSuccessful) return@withContext emptySet()
            val arr = JSONArray(resp.body.ifBlank { "[]" })
            buildSet {
                for (i in 0 until arr.length()) {
                    val tmdb = arr.optJSONObject(i)
                        ?.optJSONObject("movie")
                        ?.optJSONObject("ids")
                        ?.optInt("tmdb", 0) ?: 0
                    if (tmdb > 0) add(tmdb)
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    /**
     * Fetches TMDB IDs of all TV shows on Trakt where ALL currently aired main-season episodes
     * have been watched (`aired_episodes > 0 && watchedMainEpisodes >= aired_episodes`).
     */
    suspend fun fetchFullyWatchedShowTmdbIds(): Set<Int> = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/watched/shows?extended=full", token)
            } ?: return@withContext emptySet()
            if (!resp.isSuccessful) return@withContext emptySet()
            val arr = JSONArray(resp.body.ifBlank { "[]" })
            buildSet {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val showObj = entry.optJSONObject("show") ?: continue
                    val tmdbId = showObj.optJSONObject("ids")?.optInt("tmdb", 0) ?: 0
                    if (tmdbId <= 0) continue
                    val airedEpisodes = showObj.optInt("aired_episodes", 0)
                    val seasonsArr = entry.optJSONArray("seasons") ?: continue
                    var watchedMainEpisodes = 0
                    for (s in 0 until seasonsArr.length()) {
                        val seasonObj = seasonsArr.optJSONObject(s) ?: continue
                        val seasonNum = seasonObj.optInt("number", 0)
                        if (seasonNum <= 0) continue
                        val epsArr = seasonObj.optJSONArray("episodes") ?: continue
                        watchedMainEpisodes += epsArr.length()
                    }
                    if (airedEpisodes > 0 && watchedMainEpisodes >= airedEpisodes) {
                        add(tmdbId)
                    }
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
    }

    suspend fun fetchWatchlistMedia(): List<TraktMediaItem> = withContext(Dispatchers.IO) {
        try {
            val resp = executeAuthenticated { token ->
                buildGet("$baseUrl/sync/watchlist?extended=full", token)
            } ?: return@withContext emptyList()
            if (!resp.isSuccessful) return@withContext emptyList()
            parseTraktMediaItems(resp.body.ifBlank { "[]" })
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Fetches Trakt personal recommendations (`GET /recommendations/movies` and `/recommendations/shows`).
     * Requires authenticated Trakt OAuth session; returns empty list gracefully if disconnected.
     */
    suspend fun fetchPersonalRecommendations(
        mediaType: String? = null,
        limit: Int = 20
    ): List<TraktMediaItem> = withContext(Dispatchers.IO) {
        val capped = limit.coerceIn(1, 40)
        val includeMovies = mediaType == null || mediaType.equals("movie", true)
        val includeShows = mediaType == null || mediaType.equals("show", true) || mediaType.equals("tv", true)
        val perKind = if (includeMovies && includeShows) (capped + 1) / 2 else capped
        val collected = mutableListOf<TraktMediaItem>()

        if (includeShows) {
            runCatching {
                val resp = executeAuthenticated { token ->
                    buildGet("$baseUrl/recommendations/shows?extended=full&limit=$perKind&ignore_collected=false&ignore_watchlisted=false", token)
                }
                if (resp != null && resp.isSuccessful) {
                    collected += parseDirectTraktObjects(resp.body.ifBlank { "[]" }, MediaType.SHOW)
                }
            }
        }
        if (includeMovies) {
            runCatching {
                val resp = executeAuthenticated { token ->
                    buildGet("$baseUrl/recommendations/movies?extended=full&limit=$perKind&ignore_collected=false&ignore_watchlisted=false", token)
                }
                if (resp != null && resp.isSuccessful) {
                    collected += parseDirectTraktObjects(resp.body.ifBlank { "[]" }, MediaType.MOVIE)
                }
            }
        }
        collected.distinctBy { "${it.isShow}_${it.tmdbId}_${it.traktId}" }.take(capped)
    }

    /**
     * Fetches Trakt popular movies (`GET /movies/popular?extended=full`).
     * Works with Client-ID public headers or authenticated OAuth token.
     */
    suspend fun fetchPopularMovies(limit: Int = 20): List<TraktMediaItem> = withContext(Dispatchers.IO) {
        fetchPublicOrAuthList(
            url = "$baseUrl/movies/popular?extended=full&limit=${limit.coerceIn(1, 40)}",
            mediaType = MediaType.MOVIE
        )
    }

    /**
     * Fetches Trakt popular TV shows (`GET /shows/popular?extended=full`).
     * Works with Client-ID public headers or authenticated OAuth token.
     */
    suspend fun fetchPopularShows(limit: Int = 20): List<TraktMediaItem> = withContext(Dispatchers.IO) {
        fetchPublicOrAuthList(
            url = "$baseUrl/shows/popular?extended=full&limit=${limit.coerceIn(1, 40)}",
            mediaType = MediaType.SHOW
        )
    }

    private suspend fun fetchPublicOrAuthList(
        url: String,
        mediaType: MediaType
    ): List<TraktMediaItem> {
        if (!authManager.isTraktActive()) return emptyList()
        val authed = executeAuthenticated { token -> buildGet(url, token) } ?: return emptyList()
        if (!authed.isSuccessful || authed.body.isBlank()) return emptyList()
        return parseDirectTraktObjects(authed.body, mediaType)
    }

    private fun parseDirectTraktObjects(json: String, mediaType: MediaType): List<TraktMediaItem> {
        val results = mutableListOf<TraktMediaItem>()
        runCatching {
            val arr = JSONArray(json)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isBlank()) continue
                val ids = obj.optJSONObject("ids")
                val genres = buildList {
                    val gArr = obj.optJSONArray("genres")
                    if (gArr != null) {
                        for (g in 0 until gArr.length()) {
                            val name = gArr.optString(g).trim()
                            if (name.isNotBlank()) add(name.replaceFirstChar { it.uppercase(Locale.US) })
                        }
                    }
                }
                val parsedYear = obj.optInt("year", 0).takeIf { it > 1900 }
                val parsedRating = obj.optDouble("rating", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                results += TraktMediaItem(
                    title = title,
                    year = parsedYear,
                    isShow = mediaType == MediaType.SHOW,
                    traktId = ids?.optInt("trakt", 0) ?: 0,
                    tmdbId = ids?.optInt("tmdb", 0) ?: 0,
                    imdbId = ids?.optString("imdb", "")?.takeIf { it.isNotBlank() },
                    overview = obj.optString("overview", "").trim().takeIf { it.isNotBlank() },
                    isCam = false,
                    rating = parsedRating,
                    genres = genres
                )
            }
        }
        return results
    }

    suspend fun fetchVipCapabilities(): TraktVipCapabilities = withContext(Dispatchers.IO) {
        val cached = cachedVipCaps
        if (cached != null && (System.currentTimeMillis() - cached.first) < 60_000L) {
            return@withContext cached.second
        }
        val resp = executeAuthenticated { token ->
            buildGet("$baseUrl/users/settings", token)
        } ?: return@withContext TraktVipCapabilities()
        if (!resp.isSuccessful) return@withContext TraktVipCapabilities()
        runCatching {
            val root = JSONObject(resp.body.ifBlank { "{}" })
            val user = root.optJSONObject("user") ?: JSONObject()
            val limits = root.optJSONObject("limits") ?: JSONObject()
            val listLimits = limits.optJSONObject("list") ?: JSONObject()
            val isVip = user.optBoolean("vip", false) || user.optBoolean("vip_ep", false)
            vipActive = isVip
            val maxLists = listLimits.optInt("count", if (isVip) 100 else 2).coerceAtLeast(2)
            val maxItems = listLimits.optInt("item_count", if (isVip) 10_000 else 100).coerceAtLeast(100)
            TraktVipCapabilities(
                isVip = isVip,
                maxCustomLists = maxLists,
                maxItemsPerList = maxItems,
                supportsUnlimitedLists = isVip || maxLists > 2
            ).also { caps ->
                cachedVipCaps = System.currentTimeMillis() to caps
            }
        }.getOrDefault(TraktVipCapabilities())
    }

    /**
     * Fetches personal and Trakt VIP custom lists (`GET /users/me/lists` + each list's items).
     * Automatically detects VIP status so VIP users can sync up to 100+ custom lists while
     * preserving description, privacy, updated timestamp, and VIP tagging.
     */
    suspend fun fetchVipListsWithItems(maxLists: Int = 100): List<TraktCustomList> =
        fetchCustomListsWithItemsInternal(maxLists = maxLists.coerceIn(1, 250))

    suspend fun fetchCustomListsWithItems(): List<TraktCustomList> =
        fetchCustomListsWithItemsInternal(maxLists = 100)

    private suspend fun fetchCustomListsWithItemsInternal(maxLists: Int): List<TraktCustomList> =
        withContext(Dispatchers.IO) {
            val lists = mutableListOf<TraktCustomList>()
            try {
                val vipCaps = fetchVipCapabilities()
                val metaResp = executeAuthenticated { token ->
                    buildGet("$baseUrl/users/me/lists", token)
                }
                data class ListMeta(
                    val id: String,
                    val slug: String,
                    val name: String,
                    val description: String,
                    val privacy: String,
                    val updatedAt: String
                )
                val meta = if (metaResp != null && metaResp.isSuccessful) {
                    val arr = JSONArray(metaResp.body.ifBlank { "[]" })
                    buildList {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val name = obj.optString("name").trim()
                            val ids = obj.optJSONObject("ids")
                            val slug = ids?.optString("slug").orEmpty()
                            val traktId = ids?.optInt("trakt", 0)?.takeIf { it > 0 }?.toString().orEmpty()
                            val key = slug.ifBlank { traktId }
                            if (name.isNotBlank() && key.isNotBlank()) {
                                add(
                                    ListMeta(
                                        id = traktId.ifBlank { key },
                                        slug = key,
                                        name = name,
                                        description = obj.optString("description").trim(),
                                        privacy = obj.optString("privacy", "private").ifBlank { "private" },
                                        updatedAt = obj.optString("updated_at").trim()
                                    )
                                )
                            }
                        }
                    }
                } else emptyList()

                val limit = if (vipCaps.isVip) maxLists else minOf(maxLists, vipCaps.maxCustomLists.coerceAtLeast(50))
                meta.take(limit).forEachIndexed { index, m ->
                    val resp = executeAuthenticated { token ->
                        buildGet("$baseUrl/users/me/lists/${m.slug}/items?extended=full", token)
                    }
                    if (resp != null && resp.isSuccessful) {
                        val items = parseTraktMediaItems(resp.body.ifBlank { "[]" })
                        lists.add(
                            TraktCustomList(
                                id = m.id,
                                slug = m.slug,
                                name = m.name,
                                items = items,
                                description = m.description,
                                privacy = m.privacy,
                                isVipList = vipCaps.isVip || index >= 2,
                                updatedAt = m.updatedAt
                            )
                        )
                    }
                }
            } catch (_: Exception) {
                // Return whatever loaded
            }
            lists
        }

    suspend fun addToWatchlist(isTvShow: Boolean, traktId: Int, tmdbId: Int): Boolean =
        updateWatchlist("$baseUrl/sync/watchlist", isTvShow, traktId, tmdbId)

    suspend fun removeFromWatchlist(isTvShow: Boolean, traktId: Int, tmdbId: Int): Boolean =
        updateWatchlist("$baseUrl/sync/watchlist/remove", isTvShow, traktId, tmdbId)

    suspend fun addToCustomList(listSlug: String, isTvShow: Boolean, traktId: Int, tmdbId: Int): Boolean {
        val cleanSlug = listSlug.trim()
        if (cleanSlug.isBlank()) return false
        return updateWatchlist("$baseUrl/users/me/lists/$cleanSlug/items", isTvShow, traktId, tmdbId)
    }

    suspend fun removeFromCustomList(listSlug: String, isTvShow: Boolean, traktId: Int, tmdbId: Int): Boolean {
        val cleanSlug = listSlug.trim()
        if (cleanSlug.isBlank()) return false
        return updateWatchlist("$baseUrl/users/me/lists/$cleanSlug/items/remove", isTvShow, traktId, tmdbId)
    }

    /**
     * Batch adds multiple movies/shows to a Trakt custom/VIP list in a single API call.
     */
    suspend fun addItemsBatchToCustomList(
        listSlug: String,
        items: List<TraktMediaItem>
    ): Boolean = updateBatchListItems("$baseUrl/users/me/lists/${listSlug.trim()}/items", listSlug, items)

    /**
     * Batch removes multiple movies/shows from a Trakt custom/VIP list in a single API call.
     */
    suspend fun removeItemsBatchFromCustomList(
        listSlug: String,
        items: List<TraktMediaItem>
    ): Boolean = updateBatchListItems("$baseUrl/users/me/lists/${listSlug.trim()}/items/remove", listSlug, items)

    private suspend fun updateBatchListItems(
        url: String,
        listSlug: String,
        items: List<TraktMediaItem>
    ): Boolean = withContext(Dispatchers.IO) {
        if (listSlug.isBlank() || items.isEmpty()) return@withContext false
        val moviesArr = JSONArray()
        val showsArr = JSONArray()
        items.forEach { item ->
            val ids = JSONObject().apply {
                if (item.traktId > 0) put("trakt", item.traktId)
                if (item.tmdbId > 0) put("tmdb", item.tmdbId)
                if (!item.imdbId.isNullOrBlank()) put("imdb", item.imdbId)
            }
            if (ids.length() > 0) {
                val entry = JSONObject().put("ids", ids)
                if (item.isShow) showsArr.put(entry) else moviesArr.put(entry)
            }
        }
        if (moviesArr.length() == 0 && showsArr.length() == 0) return@withContext false
        val payload = JSONObject().apply {
            if (moviesArr.length() > 0) put("movies", moviesArr)
            if (showsArr.length() > 0) put("shows", showsArr)
        }.toString()
        executeAuthenticatedWrite { token ->
            buildPost(url, payload, token)
        }.status == TraktWriteStatus.COMPLETE
    }

    /**
     * Creates a new personal or VIP list on Trakt (`POST /users/me/lists`) and returns its Trakt id/slug.
     */
    suspend fun createCustomList(
        name: String,
        description: String = "Created in vSeeTrakr",
        privacy: String = "private"
    ): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@withContext null
            val safePrivacy = privacy.lowercase(Locale.US).takeIf { it in setOf("private", "friends", "public") } ?: "private"
            val bodyStr = JSONObject().apply {
                put("name", trimmed)
                put("description", description)
                put("privacy", safePrivacy)
                put("display_numbers", false)
                put("allow_comments", false)
            }.toString()
            try {
                val outcome = executeAuthenticatedWrite { token ->
                    buildPost("$baseUrl/users/me/lists", bodyStr, token)
                }
                val resp = outcome.response ?: return@withContext null
                if (outcome.status != TraktWriteStatus.COMPLETE) return@withContext null
                val obj = runCatching { JSONObject(resp.body) }.getOrNull() ?: return@withContext null
                val ids = obj.optJSONObject("ids") ?: JSONObject()
                val slug = ids.optString("slug").ifBlank { ids.optString("trakt") }
                val traktId = ids.optString("trakt").ifBlank { slug }
                if (slug.isNotBlank()) traktId to slug else null
            } catch (_: Exception) {
                null
            }
        }

    /**
     * Updates an existing personal/VIP list's name, description, or privacy (`PUT /users/me/lists/{id}`).
     */
    suspend fun updateCustomList(
        listSlugOrId: String,
        name: String,
        description: String? = null,
        privacy: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val clean = listSlugOrId.trim()
        val trimmedName = name.trim()
        if (clean.isBlank() || trimmedName.isBlank()) return@withContext false
        val bodyStr = JSONObject().apply {
            put("name", trimmedName)
            description?.let { put("description", it.trim()) }
            privacy?.lowercase(Locale.US)?.takeIf { it in setOf("private", "friends", "public") }?.let {
                put("privacy", it)
            }
        }.toString()
        executeAuthenticatedWrite { token ->
            Request.Builder()
                .url("$baseUrl/users/me/lists/$clean")
                .put(bodyStr.toRequestBody(jsonMediaType))
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", authManager.clientId)
                .header("Authorization", "Bearer $token")
                .build()
        }.status == TraktWriteStatus.COMPLETE
    }

    /**
     * Deletes a personal/VIP list from Trakt (`DELETE /users/me/lists/{id}`).
     */
    suspend fun deleteCustomList(listSlugOrId: String): Boolean = withContext(Dispatchers.IO) {
        val clean = listSlugOrId.trim()
        if (clean.isBlank()) return@withContext false
        val outcome = executeAuthenticatedWrite { token ->
            Request.Builder()
                .url("$baseUrl/users/me/lists/$clean")
                .delete()
                .header("Content-Type", "application/json")
                .header("trakt-api-version", "2")
                .header("trakt-api-key", authManager.clientId)
                .header("Authorization", "Bearer $token")
                .build()
        }
        outcome.status == TraktWriteStatus.COMPLETE || outcome.response?.code == 404
    }

    private suspend fun updateWatchlist(
        url: String,
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int
    ): Boolean = withContext(Dispatchers.IO) {
        if (traktId <= 0 && tmdbId <= 0) return@withContext false
        val idsJson = JSONObject().apply {
            if (traktId > 0) put("trakt", traktId)
            if (tmdbId > 0) put("tmdb", tmdbId)
        }
        val bodyStr = JSONObject().put(
            if (isTvShow) "shows" else "movies",
            JSONArray().put(JSONObject().put("ids", idsJson))
        ).toString()
        executeAuthenticatedWrite { token ->
            buildPost(url, bodyStr, token)
        }.status == TraktWriteStatus.COMPLETE
    }

    private fun parseTraktMediaItems(rawJson: String): List<TraktMediaItem> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                val type = entry.optString("type")
                val isShow = when {
                    type == "show" || entry.has("show") -> true
                    type == "movie" || entry.has("movie") -> false
                    else -> continue
                }
                val obj = if (isShow) entry.optJSONObject("show") else entry.optJSONObject("movie")
                obj ?: continue
                val ids = obj.optJSONObject("ids") ?: JSONObject()
                val title = obj.optString("title").trim()
                if (title.isBlank()) continue
                val qualityTag = entry.optString("quality").ifBlank { obj.optString("quality") }
                val isCam = com.example.data.repository.CamVideoDetector.isCam(
                    quality = qualityTag,
                    title = title,
                    explicitCamFlag = entry.optBoolean("is_cam", false) || obj.optBoolean("is_cam", false)
                )
                add(
                    TraktMediaItem(
                        title = title,
                        year = obj.optInt("year", 0).takeIf { it > 0 },
                        isShow = isShow,
                        traktId = ids.optInt("trakt", 0),
                        tmdbId = ids.optInt("tmdb", 0),
                        imdbId = ids.optString("imdb").takeIf { it.isNotBlank() },
                        overview = obj.optString("overview").takeIf { it.isNotBlank() },
                        isCam = isCam
                    )
                )
            }
        }
    }

    private fun buildGet(url: String, token: String): Request =
        Request.Builder()
            .url(url)
            .get()
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", authManager.clientId)
            .build()

    private fun buildPost(url: String, jsonBody: String, token: String): Request =
        Request.Builder()
            .url(url)
            .post(jsonBody.toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", authManager.clientId)
            .build()

    companion object {
        const val DEFAULT_REQUEST_PACING_MS = 1100L
        const val DEFAULT_RETRY_BACKOFF_MS = 350L
        const val DEFAULT_MAX_WRITE_RETRIES = 3
        const val CALENDAR_LOOKBACK_DAYS = 14L
        const val CALENDAR_LOOKAHEAD_DAYS = 7L
        const val CALENDAR_WINDOW_DAYS = 21
        const val WEEKLY_CALENDAR_DAYS = 7

        fun formatTraktAirTime(
            firstAiredIso: String,
            zoneId: java.time.ZoneId = java.time.ZoneId.systemDefault()
        ): String {
            val trimmed = firstAiredIso.trim()
            if (trimmed.length <= 10 || !trimmed.contains("T")) return ""
            return runCatching {
                val instant = java.time.Instant.parse(trimmed)
                val local = instant.atZone(zoneId)
                java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(local)
            }.getOrElse {
                runCatching {
                    val odt = java.time.OffsetDateTime.parse(trimmed)
                    val local = odt.atZoneSameInstant(zoneId)
                    java.time.format.DateTimeFormatter.ofPattern("h:mm a", Locale.US).format(local)
                }.getOrDefault("")
            }
        }

        fun parsePlaybackProgressJson(rawJson: String): List<TraktPlaybackItem> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val entry = arr.optJSONObject(i) ?: continue
                    val id = entry.optLong("id", 0L)
                    val progressPct = entry.optDouble("progress", 0.0)
                    if (progressPct.isNaN() || progressPct <= 0.0) continue
                    val progressFraction = (progressPct / 100.0).toFloat().coerceIn(0f, 1f)
                    val pausedAtRaw = entry.optString("paused_at").trim()
                    val pausedAtMs = runCatching {
                        if (pausedAtRaw.isNotBlank()) java.time.Instant.parse(pausedAtRaw).toEpochMilli() else 0L
                    }.getOrDefault(0L)
                    val type = entry.optString("type").trim().lowercase(Locale.US)
                    if (type == "episode" || entry.has("episode")) {
                        val showObj = entry.optJSONObject("show") ?: continue
                        val epObj = entry.optJSONObject("episode") ?: continue
                        val ids = showObj.optJSONObject("ids") ?: JSONObject()
                        val title = showObj.optString("title").trim()
                        if (title.isBlank()) continue
                        add(
                            TraktPlaybackItem(
                                id = id,
                                isShow = true,
                                progress = progressFraction,
                                pausedAtMs = pausedAtMs,
                                title = title,
                                year = showObj.optInt("year", 0).takeIf { it > 0 },
                                tmdbId = ids.optInt("tmdb", 0),
                                traktId = ids.optInt("trakt", 0),
                                imdbId = ids.optString("imdb").takeIf { it.isNotBlank() },
                                overview = showObj.optString("overview").takeIf { it.isNotBlank() },
                                runtimeMinutes = epObj.optInt("runtime", showObj.optInt("runtime", 45)).takeIf { it > 0 } ?: 45,
                                seasonNumber = epObj.optInt("season", 1),
                                episodeNumber = epObj.optInt("number", 1),
                                episodeTitle = epObj.optString("title").takeIf { it.isNotBlank() },
                                episodeOverview = epObj.optString("overview").takeIf { it.isNotBlank() },
                                episodeAirDate = epObj.optString("first_aired").take(10).takeIf { it.isNotBlank() }
                            )
                        )
                    } else if (type == "movie" || entry.has("movie")) {
                        val movieObj = entry.optJSONObject("movie") ?: continue
                        val ids = movieObj.optJSONObject("ids") ?: JSONObject()
                        val title = movieObj.optString("title").trim()
                        if (title.isBlank()) continue
                        add(
                            TraktPlaybackItem(
                                id = id,
                                isShow = false,
                                progress = progressFraction,
                                pausedAtMs = pausedAtMs,
                                title = title,
                                year = movieObj.optInt("year", 0).takeIf { it > 0 },
                                tmdbId = ids.optInt("tmdb", 0),
                                traktId = ids.optInt("trakt", 0),
                                imdbId = ids.optString("imdb").takeIf { it.isNotBlank() },
                                overview = movieObj.optString("overview").takeIf { it.isNotBlank() },
                                runtimeMinutes = movieObj.optInt("runtime", 100).takeIf { it > 0 } ?: 100
                            )
                        )
                    }
                }
            }
        }
    }
}

data class TraktPlaybackItem(
    val id: Long = 0L,
    val isShow: Boolean,
    val progress: Float,
    val pausedAtMs: Long = 0L,
    val title: String,
    val year: Int? = null,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String? = null,
    val overview: String? = null,
    val runtimeMinutes: Int = 0,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeTitle: String? = null,
    val episodeOverview: String? = null,
    val episodeAirDate: String? = null
)

data class TraktUserProfile(
    val username: String,
    val name: String,
    val isVip: Boolean = false
)

data class TraktVipCapabilities(
    val isVip: Boolean = false,
    val maxCustomLists: Int = 2,
    val maxItemsPerList: Int = 100,
    val supportsUnlimitedLists: Boolean = false
)

data class TraktMediaItem(
    val title: String,
    val year: Int?,
    val isShow: Boolean,
    val traktId: Int,
    val tmdbId: Int,
    val imdbId: String? = null,
    val overview: String? = null,
    val isCam: Boolean = false,
    val rating: Double? = null,
    val genres: List<String> = emptyList()
)

data class TraktCustomList(
    val id: String,
    val slug: String,
    val name: String,
    val items: List<TraktMediaItem>,
    val description: String = "",
    val privacy: String = "private",
    val isVipList: Boolean = false,
    val updatedAt: String = ""
)
