package com.example.ember

import android.os.Build
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class EmberApiException(val status: Int, message: String) : IOException(message)

/**
 * Clean client for the watchonvseebox.com ("Ember") API, plus optional TMDB poster fallback
 * when a Trakt item is not yet in the vSeeBox catalog.
 */
class EmberApi(
    private val session: EmberSession,
    private val liveApps: () -> List<String> = { listOf("heatlive") },
    private val baseUrl: String = "https://watchonvseebox.com"
) {
    private val base = baseUrl.trimEnd('/')
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
        isLenient = true
    }
    private val jsonType = "application/json".toMediaType()
    private val http = OkHttpClient.Builder()
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .header("X-Ember-Store", "sideload")
                    .header("User-Agent", "vSeeTrakr/${BuildConfig.VERSION_NAME} (Android TV; ${Build.MODEL})")
                    .build()
            )
        }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val deviceName: String
        get() = "vSeeTrakr TV (${Build.MODEL})".take(60)

    // ---- Catalog & Title Details ----

    suspend fun search(query: String, filters: EmberFilters = EmberFilters(), page: Int = 1): EmberSearchResponse {
        val url = "$base/api/search".toHttpUrl().newBuilder()
            .apply { filters.params(query, page).forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        return call(Request.Builder().url(url).get())
    }

    suspend fun detail(card: EmberCard): EmberTitleDetail =
        get("/api/title/${card.kind}/${card.contentId}")

    suspend fun detailByKey(kind: String, contentId: String): EmberTitleDetail =
        get("/api/title/$kind/$contentId")

    suspend fun episodes(card: EmberCard): List<EmberSeason> =
        get<EmberEpisodesResponse>("/api/titles/${card.kind}/${card.contentId}/episodes").seasons

    suspend fun watched(card: EmberCard): List<EmberWatchedEpisode> =
        get<EmberWatchedResponse>("/api/watched/${card.kind}/${card.contentId}").episodes

    suspend fun markWatched(card: EmberCard, season: Int, episode: Int): List<EmberWatchedEpisode> =
        send<EmberWatchedResponse>("PUT", "/api/watched/${card.kind}/${card.contentId}/$season/$episode").episodes

    suspend fun unmarkWatched(card: EmberCard, season: Int, episode: Int): List<EmberWatchedEpisode> =
        send<EmberWatchedResponse>("DELETE", "/api/watched/${card.kind}/${card.contentId}/$season/$episode").episodes

    /**
     * Resolves a Trakt movie or show onto its exact watchonvseebox.com card (if present in
     * Heat VOD / VOD Ultra). First tries the direct TMDB contentId lookup, then title search.
     */
    suspend fun resolveTraktTitle(
        title: String,
        isShow: Boolean,
        tmdbId: Int,
        year: Int?
    ): EmberTitleDetail? {
        val kind = if (isShow) "show" else "movie"
        if (tmdbId > 0) {
            val direct = runCatching { detailByKey(kind, tmdbId.toString()) }.getOrNull()
            if (direct != null) return direct
        }
        val hits = runCatching {
            search(query = title, filters = EmberFilters(type = kind), page = 1).results
        }.getOrDefault(emptyList())
        val matched = hits.firstOrNull { tmdbId > 0 && it.contentId == tmdbId.toString() }
            ?: hits.firstOrNull {
                it.title.equals(title, ignoreCase = true) && (year == null || it.year == null || kotlin.math.abs(it.year - year) <= 1)
            }
            ?: hits.firstOrNull()
        return matched?.let { runCatching { detail(it) }.getOrNull() }
    }

    /**
     * Optional TMDB poster lookup (uses TMDB_API_KEY secret when configured) so Trakt items not yet
     * in vSeeBox still render with crisp poster art.
     */
    suspend fun fetchTmdbPoster(isShow: Boolean, tmdbId: Int): String? = withContext(Dispatchers.IO) {
        if (tmdbId <= 0) return@withContext null
        val key = BuildConfig.TMDB_API_KEY.trim()
        if (key.isBlank() || key.startsWith("MY_")) return@withContext null
        val path = if (isShow) "tv/$tmdbId" else "movie/$tmdbId"
        val isJwt = key.startsWith("eyJ")
        val url = if (isJwt) {
            "https://api.themoviedb.org/3/$path"
        } else {
            "https://api.themoviedb.org/3/$path?api_key=$key"
        }
        val req = Request.Builder().url(url).get().apply {
            if (isJwt) header("Authorization", "Bearer $key")
        }.build()
        runCatching {
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val posterPath = JSONObject(res.body?.string() ?: "{}").optString("poster_path")
                if (posterPath.isNotBlank() && posterPath != "null") {
                    "https://image.tmdb.org/t/p/w342$posterPath"
                } else null
            }
        }.getOrNull()
    }

    // ---- Optional watchonvseebox.com Account & Lists ----

    suspend fun startPairing(): EmberPairing = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/api/tv/pair")
            .post(body(buildJsonObject { put("name", deviceName) }.toString()))
            .build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw failure(res.code, text)
            json.decodeFromString<EmberPairing>(text)
        }
    }

    suspend fun checkPairing(pairing: EmberPairing): EmberPairStatus = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("$base/api/tv/pair/claim")
            .post(body(buildJsonObject { put("secret", pairing.secret) }.toString()))
            .build()
        http.newCall(req).execute().use { res ->
            val text = res.body?.string().orEmpty()
            when (res.code) {
                202 -> EmberPairStatus.Waiting
                410 -> EmberPairStatus.Expired
                200 -> {
                    val key = json.decodeFromString<EmberPairedKey>(text)
                    session.saveAccount(key.token, key.email)
                    EmberPairStatus.SignedIn(key.email)
                }
                else -> throw failure(res.code, text)
            }
        }
    }

    suspend fun signIn(email: String, password: String) = withContext(Dispatchers.IO) {
        val login = Request.Builder().url("$base/api/login")
            .post(body(buildJsonObject { put("email", email); put("password", password) }.toString()))
            .build()
        val cookie = http.newCall(login).execute().use { res ->
            if (!res.isSuccessful) throw failure(res.code, res.body?.string())
            res.headers("Set-Cookie").firstOrNull { it.startsWith("mc_session=") }
                ?.substringBefore(';')
                ?: throw EmberApiException(res.code, "The server did not start a session.")
        }
        val makeKey = Request.Builder().url("$base/api/keys")
            .header("Cookie", cookie)
            .post(body(buildJsonObject { put("name", deviceName) }.toString()))
            .build()
        val token = http.newCall(makeKey).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) throw failure(res.code, text)
            json.decodeFromString<EmberNewKeyResponse>(text).token
        }
        runCatching {
            http.newCall(
                Request.Builder().url("$base/api/logout").header("Cookie", cookie).post(body("{}")).build()
            ).execute().close()
        }
        session.saveAccount(token, email)
    }

    suspend fun me(): EmberMe? = get<EmberMe?>("/api/me")

    suspend fun lists(): List<EmberWatchList> = get<EmberListsResponse>("/api/lists").lists

    suspend fun listTitles(listId: Int): List<EmberCard> =
        get<EmberTitlesResponse>("/api/lists/$listId/titles").titles

    suspend fun createList(name: String): EmberWatchList =
        send("POST", "/api/lists", buildJsonObject { put("name", name) }.toString())

    suspend fun addToList(listId: Int, card: EmberCard): List<EmberWatchList> =
        send<EmberListsResponse>("PUT", "/api/lists/$listId/items/${card.kind}/${card.contentId}").lists

    suspend fun removeFromList(listId: Int, card: EmberCard): List<EmberWatchList> =
        send<EmberListsResponse>("DELETE", "/api/lists/$listId/items/${card.kind}/${card.contentId}").lists

    // ---- Live TV ----

    suspend fun liveNow(
        category: String? = null,
        channels: List<String>? = null,
        query: String? = null,
        page: Int = 1,
        perPage: Int = 100
    ): EmberLiveNowResponse {
        val url = "$base/api/v1/live/now".toHttpUrl().newBuilder()
            .apply {
                category?.let { addQueryParameter("category", it) }
                channels?.let { addQueryParameter("channels", it.joinToString(",")) }
                query?.trim()?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("q", it) }
                addQueryParameter("apps", liveApps().joinToString(","))
                addQueryParameter("page", page.toString())
                addQueryParameter("per_page", perPage.toString())
            }
            .build()
        return call(Request.Builder().url(url).get())
    }

    suspend fun favoriteChannels(): List<String> =
        get<EmberFavoriteChannels>("/api/favorites/channels").channels

    suspend fun starChannel(slug: String, on: Boolean): List<String> =
        send<EmberFavoriteChannels>(if (on) "PUT" else "DELETE", "/api/favorites/channels/$slug").channels

    // ---- HTTP helpers ----

    private suspend inline fun <reified T> get(path: String): T =
        call(Request.Builder().url(base + path).get())

    private suspend inline fun <reified T> send(method: String, path: String, payload: String? = null): T =
        call(
            Request.Builder().url(base + path).method(
                method,
                payload?.let(::body) ?: if (method == "DELETE") null else body("{}")
            )
        )

    private suspend inline fun <reified T> call(builder: Request.Builder): T = withContext(Dispatchers.IO) {
        session.token?.let { builder.header("Authorization", "Bearer $it") }
        http.newCall(builder.build()).execute().use { res ->
            val text = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw failure(res.code, text)
            }
            json.decodeFromString<T>(text)
        }
    }

    private fun body(text: String): RequestBody = text.toRequestBody(jsonType)

    private fun failure(status: Int, text: String?): EmberApiException {
        val message = text?.let { runCatching { json.decodeFromString<EmberApiError>(it).error }.getOrNull() }
        return EmberApiException(status, message ?: "Request failed ($status).")
    }
}
