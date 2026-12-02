package com.example.data.remote

import android.util.Log
import com.example.model.EmberEpisodeData
import com.example.model.EmberSeasonData
import com.example.model.LiveChannel
import com.example.model.LiveNowResult
import com.example.model.LiveProgram
import com.example.model.LiveSlot
import com.example.model.MediaType
import com.example.model.SearchFilter
import com.example.model.VodAvailabilityHelper
import com.example.model.VodTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class Error(val message: String, val isRateLimited: Boolean = false) : ApiResult<Nothing>()
}

class WatchOnVseeBoxApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("X-Ember-Store", "sideload")
                    .header("Accept", "application/json")
                    .header("User-Agent", "vSeeTrakr-Android/3.0")
                    .build()
            )
        }
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {
    companion object {
        private const val SITE_BASE = "https://watchonvseebox.com"
        private const val BASE_URL = "$SITE_BASE/api/v1"
        private const val TAG = "WatchOnVseeBoxApi"
    }

    suspend fun searchTitles(filter: SearchFilter, page: Int = 1): ApiResult<List<VodTitle>> =
        withContext(Dispatchers.IO) {
            try {
                // 1. Try Ember's internal /api/search endpoint first (returns exact Card keys like movie/123)
                val emberBuilder = "$SITE_BASE/api/search".toHttpUrl().newBuilder()
                    .addQueryParameter("page", page.toString())
                if (filter.query.isNotBlank()) {
                    emberBuilder.addQueryParameter("q", filter.query.trim())
                }
                when (filter.mediaType) {
                    MediaType.MOVIE -> emberBuilder.addQueryParameter("type", "movie")
                    MediaType.SHOW -> emberBuilder.addQueryParameter("type", "show")
                    null -> Unit
                }
                if (filter.selectedGenres.isNotEmpty()) {
                    emberBuilder.addQueryParameter("genre", filter.selectedGenres.joinToString(","))
                }
                if (filter.only4k) {
                    emberBuilder.addQueryParameter("quality", "4k")
                }
                val sortParam = if (filter.query.isNotBlank() && filter.sortOption.apiValue == "trending") {
                    "relevance"
                } else {
                    filter.sortOption.apiValue
                }
                emberBuilder.addQueryParameter("sort", sortParam)

                val emberReq = Request.Builder().url(emberBuilder.build()).get().build()
                val emberRes = executeWithRetry(emberReq) { body -> parseTitlesResponse(body) }
                if (emberRes is ApiResult.Success && emberRes.data.isNotEmpty()) {
                    return@withContext emberRes
                }

                // 2. Fallback to public /api/v1/titles endpoint
                val urlBuilder = "$BASE_URL/titles".toHttpUrl().newBuilder()
                    .addQueryParameter("page", page.toString())
                if (filter.query.isNotBlank()) {
                    urlBuilder.addQueryParameter("q", filter.query.trim())
                }
                when (filter.mediaType) {
                    MediaType.MOVIE -> urlBuilder.addQueryParameter("type", "movie")
                    MediaType.SHOW -> urlBuilder.addQueryParameter("type", "show")
                    null -> Unit
                }
                if (filter.selectedGenres.isNotEmpty()) {
                    urlBuilder.addQueryParameter("genre", filter.selectedGenres.joinToString(","))
                    urlBuilder.addQueryParameter("genre_mode", "any")
                }
                if (filter.only4k) {
                    urlBuilder.addQueryParameter("quality", "4k")
                }
                urlBuilder.addQueryParameter("sort", sortParam)

                val request = Request.Builder().url(urlBuilder.build()).get().build()
                executeWithRetry(request) { body -> parseTitlesResponse(body) }
            } catch (e: Exception) {
                Log.w(TAG, "WatchOnVseeBox query failed: ${e.message}")
                ApiResult.Error(e.localizedMessage ?: "Unable to reach WatchOnVseeBox catalog")
            }
        }

    /**
     * Fetches exact Ember title details (`GET /api/title/{kind}/{contentId}`), returning verified
     * Heat VOD / VOD Ultra app availability, trailer YouTube ID, ratings, and overview.
     */
    suspend fun fetchEmberTitleDetail(mediaType: MediaType, contentId: String): VodTitle? =
        withContext(Dispatchers.IO) {
            val cleanId = contentId.trim()
            if (cleanId.isBlank()) return@withContext null
            val kind = if (mediaType == MediaType.SHOW) "show" else "movie"
            try {
                val req = Request.Builder()
                    .url("$SITE_BASE/api/title/$kind/$cleanId")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val raw = resp.body?.string().orEmpty().trim()
                    if (!raw.startsWith("{")) return@withContext null
                    val root = JSONObject(raw)
                    val cardObj = root.optJSONObject("card") ?: root
                    val parsedCard = parseTitleObject(cardObj) ?: return@withContext null

                    val emberApps = parseEmberAppAvailability(root.optJSONArray("apps"))
                    val normalizedApps = VodAvailabilityHelper.normalizeApps(emberApps)
                    val qualities = parsedCard.qualityBadges.toMutableList()
                    val appsArr = root.optJSONArray("apps")
                    if (appsArr != null) {
                        for (i in 0 until appsArr.length()) {
                            val q = appsArr.optJSONObject(i)?.optString("quality").orEmpty().trim().uppercase()
                            if (q.isNotBlank() && q !in qualities) qualities.add(q)
                        }
                    }

                    val networks = parseStringList(root, "networks").ifEmpty { parsedCard.networks }
                    val overview = root.optString("overview")
                        .ifBlank { root.optString("blurb") }
                        .ifBlank { parsedCard.overview }
                    val rated = root.optString("rated").ifBlank { parsedCard.contentRating }
                    val trailer = root.optString("trailer").takeIf { it.isNotBlank() && it != "null" }

                    val detectedCam = com.example.data.repository.CamVideoDetector.isCam(
                        qualityBadges = qualities,
                        title = parsedCard.title,
                        explicitCamFlag = parsedCard.isCam || root.optBoolean("is_cam", false) || root.optBoolean("cam", false)
                    )

                    parsedCard.copy(
                        overview = overview,
                        contentRating = rated,
                        vodApps = normalizedApps,
                        qualityBadges = qualities,
                        networks = networks,
                        trailerYoutubeId = trailer,
                        vseeContentId = parsedCard.vseeContentId.ifBlank { cleanId },
                        watchOnVseeBoxUrl = parsedCard.watchOnVseeBoxUrl
                            ?: "$SITE_BASE/$kind/${parsedCard.slug.ifBlank { cleanId }}",
                        isCam = detectedCam
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "Ember title detail failed for $kind/$cleanId: ${e.message}")
                null
            }
        }

    /**
     * Fetches exact per-season sources and per-episode Heat VOD `heat_id`s
     * (`GET /api/titles/show/{contentId}/episodes`).
     */
    suspend fun fetchEmberEpisodes(contentId: String): List<EmberSeasonData> =
        withContext(Dispatchers.IO) {
            val cleanId = contentId.trim()
            if (cleanId.isBlank()) return@withContext emptyList()
            try {
                val req = Request.Builder()
                    .url("$SITE_BASE/api/titles/show/$cleanId/episodes")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val raw = resp.body?.string().orEmpty().trim()
                    if (!raw.startsWith("{")) return@withContext emptyList()
                    val root = JSONObject(raw)
                    val seasonsArr = root.optJSONArray("seasons") ?: return@withContext emptyList()
                    val result = mutableListOf<EmberSeasonData>()
                    for (i in 0 until seasonsArr.length()) {
                        val sObj = seasonsArr.optJSONObject(i) ?: continue
                        val sNum = sObj.optInt("season", sObj.optInt("number", 0))
                        if (sNum <= 0) continue
                        val sources = parseStringList(sObj, "sources")
                        val epsArr = sObj.optJSONArray("episodes") ?: JSONArray()
                        val episodes = mutableListOf<EmberEpisodeData>()
                        for (j in 0 until epsArr.length()) {
                            val epObj = epsArr.optJSONObject(j) ?: continue
                            val epNum = epObj.optInt("episode", 0)
                            if (epNum <= 0) continue
                            episodes.add(
                                EmberEpisodeData(
                                    episode = epNum,
                                    title = epObj.optString("title").ifBlank { "Episode $epNum" },
                                    airDate = epObj.optString("air_date"),
                                    image = epObj.optString("image"),
                                    minutes = epObj.optInt("minutes", 45).takeIf { it > 0 } ?: 45,
                                    heatVodId = epObj.optString("heat_id").trim()
                                )
                            )
                        }
                        result.add(
                            EmberSeasonData(
                                seasonNumber = sNum,
                                sources = sources,
                                episodes = episodes
                            )
                        )
                    }
                    result
                }
            } catch (e: Exception) {
                Log.w(TAG, "Ember episodes fetch failed for show/$cleanId: ${e.message}")
                emptyList()
            }
        }

    /**
     * Fetches the live TV guide (`GET /api/v1/live/now`) filtered by installed Live apps,
     * optional category slug, starred channel slugs, and search query.
     */
    suspend fun fetchLiveNow(
        apps: List<String> = listOf("heatlive"),
        category: String? = null,
        channels: List<String>? = null,
        query: String? = null,
        page: Int = 1,
        perPage: Int = 100
    ): ApiResult<LiveNowResult> = withContext(Dispatchers.IO) {
        try {
            val urlBuilder = "$BASE_URL/live/now".toHttpUrl().newBuilder()
                .addQueryParameter("apps", apps.ifEmpty { listOf("heatlive") }.joinToString(","))
                .addQueryParameter("page", page.toString())
                .addQueryParameter("per_page", perPage.toString())
            category?.trim()?.takeIf { it.isNotEmpty() }?.let {
                urlBuilder.addQueryParameter("category", it)
            }
            channels?.takeIf { it.isNotEmpty() }?.let {
                urlBuilder.addQueryParameter("channels", it.joinToString(","))
            }
            query?.trim()?.takeIf { it.isNotEmpty() }?.let {
                urlBuilder.addQueryParameter("q", it)
            }

            val req = Request.Builder().url(urlBuilder.build()).get().build()
            executeWithRetry(req) { body -> parseLiveNowResponse(body) }
        } catch (e: Exception) {
            Log.w(TAG, "Live TV guide fetch failed: ${e.message}")
            ApiResult.Error(e.localizedMessage ?: "Unable to load Live TV guide")
        }
    }

    suspend fun fetchGenres(): List<String> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL/genres")
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext defaultGenres()
                val raw = resp.body?.string().orEmpty()
                val parsed = mutableListOf<String>()
                if (raw.trim().startsWith("[")) {
                    val arr = JSONArray(raw)
                    for (i in 0 until arr.length()) {
                        val item = arr.opt(i)
                        val name = when (item) {
                            is String -> item
                            is JSONObject -> item.optString("name").ifBlank { item.optString("genre") }
                            else -> ""
                        }
                        if (name.isNotBlank()) parsed.add(name)
                    }
                } else if (raw.trim().startsWith("{")) {
                    val obj = JSONObject(raw)
                    val arr = obj.optJSONArray("genres") ?: obj.optJSONArray("data") ?: obj.optJSONArray("items")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.opt(i)
                            val name = when (item) {
                                is String -> item
                                is JSONObject -> item.optString("name").ifBlank { item.optString("genre") }
                                else -> ""
                            }
                            if (name.isNotBlank()) parsed.add(name)
                        }
                    }
                }
                parsed.ifEmpty { defaultGenres() }
            }
        } catch (_: Exception) {
            defaultGenres()
        }
    }

    suspend fun fetchNewReleases(): List<VodTitle> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url("$BASE_URL/new")
                .get()
                .build()
            val res = executeWithRetry(request) { body -> parseTitlesResponse(body) }
            (res as? ApiResult.Success)?.data ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchTitleDetailByApiUrl(apiUrlOrSlug: String): VodTitle? = withContext(Dispatchers.IO) {
        try {
            val targetUrl = if (apiUrlOrSlug.startsWith("http")) {
                apiUrlOrSlug
            } else {
                "$BASE_URL/titles/${apiUrlOrSlug.trimStart('/')}"
            }
            val request = Request.Builder()
                .url(targetUrl)
                .get()
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val raw = resp.body?.string().orEmpty()
                if (!raw.trim().startsWith("{")) return@withContext null
                val json = JSONObject(raw)
                val obj = json.optJSONObject("data") ?: json.optJSONObject("title") ?: json
                parseTitleObject(obj)
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun <T> executeWithRetry(
        request: Request,
        parser: (String) -> T
    ): ApiResult<T> {
        client.newCall(request).execute().use { resp ->
            if (resp.code == 429) {
                val retryAfterSec = resp.header("Retry-After")?.toLongOrNull()?.coerceIn(1L, 5L) ?: 2L
                delay(retryAfterSec * 1000L)
                client.newCall(request).execute().use { retryResp ->
                    if (!retryResp.isSuccessful) {
                        return ApiResult.Error(
                            "WatchOnVseeBox rate limit reached (HTTP ${retryResp.code})",
                            isRateLimited = true
                        )
                    }
                    return ApiResult.Success(parser(retryResp.body?.string().orEmpty()))
                }
            }
            if (!resp.isSuccessful) {
                return ApiResult.Error("WatchOnVseeBox HTTP ${resp.code}")
            }
            return ApiResult.Success(parser(resp.body?.string().orEmpty()))
        }
    }

    private fun parseLiveNowResponse(raw: String): LiveNowResult {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return LiveNowResult()
        val root = JSONObject(trimmed)
        val arr = root.optJSONArray("results") ?: JSONArray()
        val slots = mutableListOf<LiveSlot>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val chObj = item.optJSONObject("channel") ?: continue
            val name = chObj.optString("name").trim()
            val slug = chObj.optString("slug").trim()
            if (name.isEmpty() || slug.isEmpty()) continue
            val channel = LiveChannel(
                number = if (chObj.has("number") && !chObj.isNull("number")) chObj.optInt("number") else null,
                app = chObj.optString("app").ifBlank { "heatlive" },
                name = name,
                slug = slug,
                category = chObj.optString("category"),
                network = chObj.optString("network").takeIf { it.isNotBlank() && it != "null" },
                market = chObj.optString("market").takeIf { it.isNotBlank() && it != "null" },
                callSign = chObj.optString("call_sign").takeIf { it.isNotBlank() && it != "null" }
            )
            slots.add(
                LiveSlot(
                    channel = channel,
                    onNow = item.optJSONObject("on_now")?.let { parseLiveProgram(it) },
                    next = item.optJSONObject("next")?.let { parseLiveProgram(it) }
                )
            )
        }
        return LiveNowResult(
            total = root.optInt("total", slots.size),
            page = root.optInt("page", 1),
            perPage = root.optInt("per_page", 100),
            results = slots
        )
    }

    private fun parseLiveProgram(obj: JSONObject): LiveProgram? {
        val title = obj.optString("title").trim()
        if (title.isEmpty()) return null
        return LiveProgram(
            title = title,
            start = obj.optString("start"),
            end = obj.optString("end"),
            description = obj.optString("description").takeIf { it.isNotBlank() && it != "null" },
            sports = obj.optBoolean("sports", false),
            match = obj.optBoolean("match", false)
        )
    }

    private fun parseEmberAppAvailability(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val labels = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> if (item.isNotBlank()) labels.add(item)
                is JSONObject -> {
                    val key = item.optString("key").trim().lowercase()
                    val name = item.optString("name").trim()
                    when {
                        key.contains("ultra") -> labels.add("VOD Ultra")
                        key.contains("heat") -> labels.add("Heat VOD")
                        name.isNotBlank() -> labels.add(name)
                    }
                }
            }
        }
        return labels
    }

    private fun parseTitlesResponse(raw: String): List<VodTitle> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val array = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val root = JSONObject(trimmed)
                root.optJSONArray("titles")
                    ?: root.optJSONArray("results")
                    ?: root.optJSONArray("items")
                    ?: root.optJSONArray("data")
                    ?: JSONArray()
            }
            else -> JSONArray()
        }
        val list = mutableListOf<VodTitle>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            parseTitleObject(obj)?.let { list.add(it) }
        }
        return list
    }

    private fun parseTitleObject(obj: JSONObject): VodTitle? {
        val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
        if (title.isEmpty()) return null

        val emberKey = obj.optString("key").trim() // e.g. "movie/550" or "show/1399"
        val emberKind = if (emberKey.contains('/')) emberKey.substringBefore('/') else ""
        val emberContentId = if (emberKey.contains('/')) emberKey.substringAfter('/') else ""

        val rawType = emberKind.ifBlank { obj.optString("type").ifBlank { obj.optString("media_type") } }
        val mediaType = if (rawType.contains("show", true) || rawType.contains("tv", true) || rawType.contains("series", true)) {
            MediaType.SHOW
        } else {
            MediaType.MOVIE
        }

        val tmdbId = obj.optInt("tmdb_id", obj.optInt("tmdbId", 0))
            .takeIf { it > 0 } ?: emberContentId.toIntOrNull() ?: 0
        val traktId = obj.optInt("trakt_id", obj.optInt("traktId", 0))
        val imdbId = obj.optString("imdb_id").ifBlank { obj.optString("imdbId") }
        val slug = obj.optString("slug")
        val year = obj.optInt("year", obj.optInt("release_year", 0))
        val releaseDate = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }

        val rawPoster = obj.optString("poster_url")
            .ifBlank { obj.optString("poster") }
            .ifBlank { obj.optString("poster_path") }
        val posterUrl = normalizeTmdbImage(rawPoster, "w500")

        val rawBackdrop = obj.optString("backdrop_url")
            .ifBlank { obj.optString("backdrop") }
            .ifBlank { obj.optString("backdrop_path") }
        val backdropUrl = normalizeTmdbImage(rawBackdrop, "w780")

        val genres = parseStringList(obj, "genres")
        val networks = parseStringList(obj, "networks")
        val linksObj = obj.optJSONObject("links")
        val heatVodLink = linksObj?.optString("heatvod")?.takeIf { it.isNotBlank() }
            ?: linksObj?.optString("heat_vod")?.takeIf { it.isNotBlank() }
            ?: obj.optString("heatvod_url").takeIf { it.isNotBlank() }
            ?: obj.optString("heat_vod_url").takeIf { it.isNotBlank() }
        val vodUltraLink = linksObj?.optString("vod_ultra")?.takeIf { it.isNotBlank() }
            ?: linksObj?.optString("vodultra")?.takeIf { it.isNotBlank() }
            ?: obj.optString("vod_ultra_url").takeIf { it.isNotBlank() }
            ?: obj.optString("vodultra_url").takeIf { it.isNotBlank() }

        val rawApps = extractVodAppLabels(obj)
        val apps = VodAvailabilityHelper.normalizeApps(
            rawApps = rawApps,
            hasHeatLink = !heatVodLink.isNullOrBlank(),
            hasUltraLink = !vodUltraLink.isNullOrBlank()
        )
        val episodeVodApps = parseEpisodeVodAvailability(obj, apps)

        val qualities = mutableListOf<String>()
        val qualityStr = obj.optString("quality")
        if (qualityStr.isNotBlank()) qualities.add(qualityStr.uppercase())
        if (obj.optBoolean("is_4k", false) || obj.optBoolean("has_4k", false)) {
            if (!qualities.contains("4K")) qualities.add("4K")
        }
        parseStringList(obj, "qualities").forEach { q ->
            if (!qualities.contains(q.uppercase())) qualities.add(q.uppercase())
        }

        val vseeContentId = emberContentId
            .ifBlank { obj.optString("vod_id") }
            .ifBlank { obj.optString("content_id") }
            .ifBlank { obj.optString("heatvod_id") }
            .ifBlank { obj.optString("id") }
            .trim()
        val watchOnVseeBoxUrl = linksObj?.optString("page")?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: linksObj?.optString("web")?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: linksObj?.optString("canonical")?.takeIf { it.startsWith("http", ignoreCase = true) }
            ?: obj.optString("page_url").takeIf { it.startsWith("http", ignoreCase = true) }
            ?: obj.optString("web_url").takeIf { it.startsWith("http", ignoreCase = true) }
            ?: obj.optString("url").takeIf { it.startsWith("http", ignoreCase = true) }
        val pageLink = heatVodLink
            ?: vodUltraLink
            ?: linksObj?.optString("deep_link")?.takeIf { it.isNotBlank() }
            ?: linksObj?.optString("android")?.takeIf { it.isNotBlank() }
            ?: linksObj?.optString("intent")?.takeIf { it.isNotBlank() }
            ?: obj.optString("deep_link").takeIf { it.isNotBlank() }
            ?: obj.optString("play_url").takeIf { it.isNotBlank() }
            ?: watchOnVseeBoxUrl

        val ratingsObj = obj.optJSONObject("ratings")
        val imdbRating = firstPositiveDouble(
            ratingsObj?.optDouble("imdb", 0.0),
            ratingsObj?.optDouble("imdb_rating", 0.0),
            ratingsObj?.optDouble("imdb_score", 0.0),
            obj.optDouble("imdb_rating", 0.0),
            obj.optDouble("imdb_score", 0.0),
            obj.optDouble("imdb", 0.0)
        )
        val rtScore = firstPositiveInt(
            ratingsObj?.optInt("rt", 0),
            ratingsObj?.optInt("rotten_tomatoes", 0),
            ratingsObj?.optInt("tomato_meter", 0),
            ratingsObj?.optInt("tomatometer", 0),
            obj.optInt("rt", 0),
            obj.optInt("rt_score", 0),
            obj.optInt("rotten_tomatoes", 0),
            obj.optInt("tomato_meter", 0),
            obj.optInt("tomatometer", 0)
        )
        val tmdbRating = firstPositiveDouble(
            ratingsObj?.optDouble("tmdb", 0.0),
            ratingsObj?.optDouble("tmdb_rating", 0.0),
            obj.optDouble("tmdb_rating", 0.0),
            obj.optDouble("vote_average", 0.0)
        )

        val contentRating = obj.optString("content_rating")
            .ifBlank { obj.optString("certification") }
            .ifBlank { obj.optString("mpaa_rating") }
            .ifBlank { obj.optString("rated") }

        val mediaKey = when {
            tmdbId > 0 -> "${if (mediaType == MediaType.SHOW) "tv" else "movie"}_$tmdbId"
            imdbId.isNotBlank() -> "imdb_$imdbId"
            slug.isNotBlank() -> "vsee_${slug.replace("/", "_")}"
            else -> "vsee_${title.lowercase().replace(Regex("[^a-z0-9]"), "_")}_$year"
        }

        val imdbUrl = linksObj?.optString("imdb")?.takeIf { it.startsWith("https://", true) }
            ?: linksObj?.optString("imdb_url")?.takeIf { it.startsWith("https://", true) }
            ?: obj.optString("imdb_url").takeIf { it.startsWith("https://", true) }
        val rtUrl = linksObj?.optString("rotten_tomatoes")?.takeIf { it.startsWith("https://", true) }
            ?: linksObj?.optString("rt")?.takeIf { it.startsWith("https://", true) }
            ?: linksObj?.optString("rt_url")?.takeIf { it.startsWith("https://", true) }
            ?: obj.optString("rt_url").takeIf { it.startsWith("https://", true) }
            ?: obj.optString("rotten_tomatoes_url").takeIf { it.startsWith("https://", true) }

        val detectedCam = com.example.data.repository.CamVideoDetector.isCam(
            quality = qualityStr,
            qualityBadges = qualities,
            title = title,
            explicitCamFlag = obj.optBoolean("is_cam", false) || obj.optBoolean("cam", false)
        )

        return VodTitle(
            mediaKey = mediaKey,
            title = title,
            mediaType = mediaType,
            tmdbId = tmdbId,
            traktId = traktId,
            imdbId = imdbId,
            slug = slug,
            overview = obj.optString("overview").ifBlank { obj.optString("synopsis") },
            posterUrl = posterUrl,
            backdropUrl = backdropUrl,
            releaseYear = year.takeIf { it > 0 } ?: releaseDate.take(4).toIntOrNull() ?: 0,
            releaseDate = releaseDate,
            genres = genres,
            contentRating = contentRating,
            tmdbRating = tmdbRating,
            imdbRating = imdbRating,
            rtScore = rtScore,
            imdbUrl = imdbUrl,
            rtUrl = rtUrl,
            runtimeMinutes = obj.optInt("runtime", 0),
            totalSeasons = obj.optInt("seasons_count", obj.optInt("seasons", obj.optInt("number_of_seasons", 0))),
            totalEpisodes = obj.optInt("episodes_count", obj.optInt("number_of_episodes", 0)),
            vodApps = apps,
            episodeVodApps = episodeVodApps,
            qualityBadges = qualities,
            networks = networks,
            deepLinkUrl = pageLink,
            watchOnVseeBoxUrl = watchOnVseeBoxUrl,
            heatVodLink = heatVodLink,
            vodUltraLink = vodUltraLink,
            vseeContentId = vseeContentId,
            isCam = detectedCam
        )
    }

    private fun extractVodAppLabels(obj: JSONObject): List<String> {
        val collected = mutableListOf<String>()
        if (obj.optBoolean("heat_vod", false) || obj.optBoolean("has_heat_vod", false) || obj.optBoolean("on_heat_vod", false)) {
            collected.add("Heat VOD")
        }
        if (obj.optBoolean("vod_ultra", false) || obj.optBoolean("has_vod_ultra", false) || obj.optBoolean("on_vod_ultra", false)) {
            collected.add("VOD Ultra")
        }
        obj.optJSONArray("apps")?.let { collected.addAll(parseEmberAppAvailability(it)) }
        listOf("sources", "vod_apps", "streams", "available_on", "platforms").forEach { key ->
            collected.addAll(parseStringList(obj, key))
        }
        val availObj = obj.optJSONObject("availability") ?: obj.optJSONObject("apps_availability")
        if (availObj != null) {
            if (availObj.optBoolean("heat_vod", false) || availObj.optBoolean("heatvod", false) || availObj.optJSONObject("heat_vod") != null) {
                collected.add("Heat VOD")
            }
            if (availObj.optBoolean("vod_ultra", false) || availObj.optBoolean("vodultra", false) || availObj.optJSONObject("vod_ultra") != null) {
                collected.add("VOD Ultra")
            }
            val keys = availObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = availObj.opt(k)
                val truthy = (v is Boolean && v) || v is JSONObject || (v is JSONArray && v.length() > 0) || (v is String && v.isNotBlank() && !v.equals("false", true))
                if (truthy) collected.add(k)
            }
        }
        val singleApp = obj.optString("app").ifBlank { obj.optString("source") }
        if (singleApp.isNotBlank()) collected.add(singleApp)
        return collected
    }

    private fun parseEpisodeVodAvailability(obj: JSONObject, titleApps: List<String>): Map<String, List<String>> {
        val map = LinkedHashMap<String, MutableSet<String>>()
        fun record(season: Int, episode: Int, apps: List<String>) {
            if (season <= 0 || episode <= 0) return
            val normalized = VodAvailabilityHelper.normalizeApps(apps)
            if (normalized.isEmpty()) return
            val key = VodAvailabilityHelper.episodeKey(season, episode)
            map.getOrPut(key) { LinkedHashSet() }.addAll(normalized)
        }

        val seasonsArr = obj.optJSONArray("seasons") ?: obj.optJSONArray("season_availability")
        if (seasonsArr != null) {
            for (i in 0 until seasonsArr.length()) {
                val sObj = seasonsArr.optJSONObject(i) ?: continue
                val sNum = sObj.optInt("season_number", sObj.optInt("season", sObj.optInt("number", 0)))
                if (sNum <= 0) continue
                val seasonApps = VodAvailabilityHelper.normalizeApps(extractVodAppLabels(sObj)).ifEmpty { titleApps }
                val epsArr = sObj.optJSONArray("episodes")
                if (epsArr != null) {
                    for (j in 0 until epsArr.length()) {
                        when (val epItem = epsArr.opt(j)) {
                            is Int -> record(sNum, epItem, seasonApps)
                            is JSONObject -> {
                                val eNum = epItem.optInt("episode_number", epItem.optInt("episode", epItem.optInt("number", 0)))
                                val epApps = VodAvailabilityHelper.normalizeApps(extractVodAppLabels(epItem)).ifEmpty { seasonApps }
                                record(sNum, eNum, epApps)
                            }
                        }
                    }
                } else {
                    val maxEp = sObj.optInt("episode_count", sObj.optInt("episodes_count", 0))
                    if (maxEp > 0 && seasonApps.isNotEmpty()) {
                        for (e in 1..maxEp) record(sNum, e, seasonApps)
                    }
                }
            }
        }

        val flatEps = obj.optJSONArray("episodes")
        if (flatEps != null) {
            for (i in 0 until flatEps.length()) {
                val epObj = flatEps.optJSONObject(i) ?: continue
                val sNum = epObj.optInt("season_number", epObj.optInt("season", 0))
                val eNum = epObj.optInt("episode_number", epObj.optInt("episode", epObj.optInt("number", 0)))
                val epApps = VodAvailabilityHelper.normalizeApps(extractVodAppLabels(epObj)).ifEmpty { titleApps }
                record(sNum, eNum, epApps)
            }
        }

        return map.mapValues { it.value.toList() }
    }

    private fun normalizeTmdbImage(raw: String, size: String): String? {
        if (raw.isBlank() || raw == "null") return null
        return when {
            raw.startsWith("http") -> raw
            raw.startsWith("/") -> "https://image.tmdb.org/t/p/$size$raw"
            else -> "https://image.tmdb.org/t/p/$size/$raw"
        }
    }

    private fun parseStringList(obj: JSONObject, key: String): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            when (val item = arr.opt(i)) {
                is String -> if (item.isNotBlank()) result.add(item.trim())
                is JSONObject -> {
                    val name = item.optString("name")
                        .ifBlank { item.optString("key") }
                        .ifBlank { item.optString("title") }
                    if (name.isNotBlank()) result.add(name.trim())
                }
            }
        }
        return result
    }

    private fun firstPositiveDouble(vararg values: Double?): Double =
        values.firstOrNull { it != null && !it.isNaN() && it > 0.0 } ?: 0.0

    private fun firstPositiveInt(vararg values: Int?): Int =
        values.firstOrNull { it != null && it > 0 } ?: 0

    private fun defaultGenres(): List<String> = listOf(
        "Action", "Adventure", "Animation", "Comedy", "Crime",
        "Documentary", "Drama", "Family", "Fantasy", "Horror",
        "Mystery", "Romance", "Science Fiction", "Thriller"
    )
}
