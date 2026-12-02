package com.example.data.remote

import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.model.UpNextItem
import com.example.model.VodTitle
import kotlinx.coroutines.Dispatchers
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

class TraktHubManager(
    private val authManager: TraktAuthManager,
    private val client: OkHttpClient = OkHttpClient(),
    private val apiBaseUrl: String = TraktAuthManager.DEFAULT_API_BASE
) {
    private val baseUrl = apiBaseUrl.trimEnd('/')
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private data class TraktHttpResponse(
        val code: Int,
        val isSuccessful: Boolean,
        val body: String
    )

    /**
     * Executes an authenticated Trakt API request and automatically forces a single OAuth token
     * refresh + retry on HTTP 401 across every read and write endpoint.
     */
    private suspend fun executeAuthenticated(
        buildRequest: (token: String) -> Request
    ): TraktHttpResponse? {
        val token = authManager.getValidAccessToken() ?: return null
        val first = runCatching {
            client.newCall(buildRequest(token)).execute().use { resp ->
                TraktHttpResponse(resp.code, resp.isSuccessful, resp.body?.string().orEmpty())
            }
        }.getOrNull() ?: return null

        if (first.code != 401) return first

        val refreshed = authManager.getValidAccessToken(forceRefresh = true) ?: return first
        if (refreshed == token) return first
        return runCatching {
            client.newCall(buildRequest(refreshed)).execute().use { resp ->
                TraktHttpResponse(resp.code, resp.isSuccessful, resp.body?.string().orEmpty())
            }
        }.getOrNull() ?: first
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

    suspend fun fetchCalendarShows(startDateIso: String, days: Int = 43): List<CalendarEntry> =
        withContext(Dispatchers.IO) {
            val todayIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val results = mutableListOf<CalendarEntry>()
            try {
                val resp = executeAuthenticated { token ->
                    buildGet("$baseUrl/calendars/my/shows/$startDateIso/$days?extended=full", token)
                } ?: return@withContext emptyList()
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONArray(resp.body.ifBlank { "[]" })
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val airDate = obj.optString("first_aired").take(10)
                    if (airDate.isBlank()) continue
                    val showObj = obj.optJSONObject("show") ?: continue
                    val epObj = obj.optJSONObject("episode") ?: continue
                    val ids = showObj.optJSONObject("ids") ?: JSONObject()
                    val tmdbId = ids.optInt("tmdb", 0)
                    val traktId = ids.optInt("trakt", 0)
                    val imdbId = ids.optString("imdb")
                    val sNum = epObj.optInt("season", 1)
                    val eNum = epObj.optInt("number", 1)
                    val mediaKey = if (tmdbId > 0) "tv_$tmdbId" else "trakt_tv_$traktId"
                    results.add(
                        CalendarEntry(
                            id = "trakt_${mediaKey}_s${sNum}_e${eNum}",
                            mediaKey = mediaKey,
                            title = showObj.optString("title"),
                            mediaType = MediaType.SHOW,
                            tmdbId = tmdbId,
                            traktId = traktId,
                            imdbId = imdbId,
                            seasonNumber = sNum,
                            episodeNumber = eNum,
                            episodeTitle = epObj.optString("title", "Episode $eNum"),
                            overview = epObj.optString("overview"),
                            airDate = airDate,
                            runtimeMinutes = epObj.optInt("runtime", showObj.optInt("runtime", 45)),
                            isReleased = airDate <= todayIso,
                            isTracked = true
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

    suspend fun sendScrobble(
        action: String,
        isTvShow: Boolean,
        traktId: Int,
        tmdbId: Int,
        season: Int?,
        episode: Int?,
        progress: Double
    ): Boolean = withContext(Dispatchers.IO) {
        if (traktId <= 0 && tmdbId <= 0) return@withContext false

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

        try {
            val resp = executeAuthenticated { token ->
                buildPost("$baseUrl/scrobble/$action", bodyStr, token)
            }
            resp != null && (resp.isSuccessful || resp.code == 409)
        } catch (_: Exception) {
            false
        }
    }

    suspend fun markAsWatched(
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

        try {
            executeAuthenticated { token ->
                buildPost("$baseUrl/sync/history", bodyStr, token)
            }?.isSuccessful == true
        } catch (_: Exception) {
            false
        }
    }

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

        try {
            executeAuthenticated { token ->
                buildPost("$baseUrl/sync/history/remove", bodyStr, token)
            }?.isSuccessful == true
        } catch (_: Exception) {
            false
        }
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
            try {
                executeAuthenticated { token ->
                    buildPost("$baseUrl/sync/ratings", bodyStr, token)
                }?.isSuccessful == true
            } catch (_: Exception) {
                false
            }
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
            val user = JSONObject(resp.body.ifBlank { "{}" }).optJSONObject("user") ?: return@withContext null
            TraktUserProfile(
                username = user.optString("username").trim(),
                name = user.optString("name").trim().ifBlank { user.optString("username").trim() },
                isVip = user.optBoolean("vip", false) || user.optBoolean("vip_ep", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun resolveTraktIdFromTmdb(isTvShow: Boolean, tmdbId: Int): Int = withContext(Dispatchers.IO) {
        if (tmdbId <= 0 || !authManager.isClientConfigured()) return@withContext 0
        val type = if (isTvShow) "show" else "movie"
        val req = Request.Builder()
            .url("$baseUrl/search/tmdb/$tmdbId?type=$type")
            .get()
            .header("Content-Type", "application/json")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", authManager.clientId)
            .build()
        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext 0
                val arr = JSONArray(resp.body?.string() ?: "[]")
                val first = arr.optJSONObject(0) ?: return@withContext 0
                val media = first.optJSONObject(type) ?: return@withContext 0
                media.optJSONObject("ids")?.optInt("trakt", 0) ?: 0
            }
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

    suspend fun fetchCustomListsWithItems(): List<TraktCustomList> = withContext(Dispatchers.IO) {
        val lists = mutableListOf<TraktCustomList>()
        try {
            val metaResp = executeAuthenticated { token ->
                buildGet("$baseUrl/users/me/lists", token)
            }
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
                            add(Triple(traktId.ifBlank { key }, key, name))
                        }
                    }
                }
            } else emptyList()

            for ((id, slug, name) in meta.take(50)) {
                val resp = executeAuthenticated { token ->
                    buildGet("$baseUrl/users/me/lists/$slug/items?extended=full", token)
                }
                if (resp != null && resp.isSuccessful) {
                    val items = parseTraktMediaItems(resp.body.ifBlank { "[]" })
                    lists.add(TraktCustomList(id = id, slug = slug, name = name, items = items))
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
     * Creates a new personal list on Trakt (`POST /users/me/lists`) and returns its Trakt slug/id if successful.
     */
    suspend fun createCustomList(name: String, description: String = "Created in vSeeTrakr"): Pair<String, String>? =
        withContext(Dispatchers.IO) {
            val trimmed = name.trim()
            if (trimmed.isBlank()) return@withContext null
            val bodyStr = JSONObject().apply {
                put("name", trimmed)
                put("description", description)
                put("privacy", "private")
                put("display_numbers", false)
                put("allow_comments", false)
            }.toString()
            try {
                val resp = executeAuthenticated { token ->
                    buildPost("$baseUrl/users/me/lists", bodyStr, token)
                } ?: return@withContext null
                if (!resp.isSuccessful) return@withContext null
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
     * Deletes a personal list from Trakt (`DELETE /users/me/lists/{id}`).
     */
    suspend fun deleteCustomList(listSlugOrId: String): Boolean = withContext(Dispatchers.IO) {
        val clean = listSlugOrId.trim()
        if (clean.isBlank()) return@withContext false
        try {
            val resp = executeAuthenticated { token ->
                Request.Builder()
                    .url("$baseUrl/users/me/lists/$clean")
                    .delete()
                    .header("Content-Type", "application/json")
                    .header("trakt-api-version", "2")
                    .header("trakt-api-key", authManager.clientId)
                    .header("Authorization", "Bearer $token")
                    .build()
            } ?: return@withContext false
            resp.isSuccessful || resp.code == 404
        } catch (_: Exception) {
            false
        }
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
        try {
            executeAuthenticated { token ->
                buildPost(url, bodyStr, token)
            }?.isSuccessful == true
        } catch (_: Exception) {
            false
        }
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
}

data class TraktUserProfile(
    val username: String,
    val name: String,
    val isVip: Boolean = false
)

data class TraktMediaItem(
    val title: String,
    val year: Int?,
    val isShow: Boolean,
    val traktId: Int,
    val tmdbId: Int,
    val imdbId: String? = null,
    val overview: String? = null,
    val isCam: Boolean = false
)

data class TraktCustomList(
    val id: String,
    val slug: String,
    val name: String,
    val items: List<TraktMediaItem>
)
