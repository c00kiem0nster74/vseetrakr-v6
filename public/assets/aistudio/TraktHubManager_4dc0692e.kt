package com.example.vseetrakr.hub

import android.content.Context
import com.example.vseetrakr.auth.TraktAuthManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class HubMediaItem(
    val title: String,
    val subtitle: String,
    val isTvShow: Boolean,
    val traktId: Int,
    val tmdbId: Int,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null
)

class TraktHubManager(
    context: Context,
    private val clientId: String,
    clientSecret: String = ""
) {
    private val client = OkHttpClient()
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val authManager = TraktAuthManager(context, clientId, clientSecret)

    suspend fun fetchUpNextEpisodes(limit: Int = 15): List<HubMediaItem> = withContext(Dispatchers.IO) {
        val token = authManager.refreshAccessTokenIfNeeded() ?: return@withContext emptyList()
        val results = mutableListOf<HubMediaItem>()

        try {
            val watchedReq = buildGetRequest("https://api.trakt.tv/sync/watched/shows?extended=noseasons", token)
            val showsArray = client.newCall(watchedReq).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                JSONArray(resp.body?.string() ?: "[]")
            }

            val count = minOf(showsArray.length(), limit)
            for (i in 0 until count) {
                val showObj = showsArray.getJSONObject(i).getJSONObject("show")
                val showTitle = showObj.getString("title")
                val ids = showObj.getJSONObject("ids")
                val traktId = ids.getInt("trakt")
                val tmdbId = ids.optInt("tmdb", 0)

                val progReq = buildGetRequest("https://api.trakt.tv/shows/$traktId/progress/watched", token)
                client.newCall(progReq).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val progJson = JSONObject(resp.body?.string() ?: "{}")
                    val nextEp = progJson.optJSONObject("next_episode") ?: return@use

                    val season = nextEp.getInt("season")
                    val number = nextEp.getInt("number")
                    val epTitle = nextEp.optString("title", "Episode $number")

                    results.add(
                        HubMediaItem(
                            title = showTitle,
                            subtitle = "S%02dE%02d • %s".format(season, number, epTitle),
                            isTvShow = true,
                            traktId = traktId,
                            tmdbId = tmdbId,
                            season = season,
                            episode = number,
                            episodeTitle = epTitle
                        )
                    )
                }
            }
        } catch (e: Exception) {
            // Return whatever was collected
        }
        results
    }

    suspend fun fetchMovieWatchlist(): List<HubMediaItem> = withContext(Dispatchers.IO) {
        val token = authManager.refreshAccessTokenIfNeeded() ?: return@withContext emptyList()
        val req = buildGetRequest("https://api.trakt.tv/sync/watchlist/movies/added", token)

        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext emptyList()
                val arr = JSONArray(resp.body?.string() ?: "[]")
                val movies = mutableListOf<HubMediaItem>()

                for (i in 0 until arr.length()) {
                    val movieObj = arr.getJSONObject(i).getJSONObject("movie")
                    val title = movieObj.getString("title")
                    val year = movieObj.optInt("year", 0)
                    val ids = movieObj.getJSONObject("ids")

                    movies.add(
                        HubMediaItem(
                            title = title,
                            subtitle = if (year > 0) "Movie ($year)" else "Watchlist Movie",
                            isTvShow = false,
                            traktId = ids.getInt("trakt"),
                            tmdbId = ids.optInt("tmdb", 0)
                        )
                    )
                }
                movies
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun fetchRuntimeMinutes(item: HubMediaItem): Int = withContext(Dispatchers.IO) {
        val defaultMins = if (item.isTvShow) 45 else 100
        val token = authManager.refreshAccessTokenIfNeeded() ?: return@withContext defaultMins

        val url = if (item.isTvShow) {
            "https://api.trakt.tv/shows/${item.traktId}/seasons/${item.season ?: 1}/episodes/${item.episode ?: 1}?extended=full"
        } else {
            "https://api.trakt.tv/movies/${item.traktId}?extended=full"
        }

        val req = buildGetRequest(url, token)
        try {
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext defaultMins
                val json = JSONObject(resp.body?.string() ?: "{}")
                json.optInt("runtime", defaultMins).takeIf { it > 0 } ?: defaultMins
            }
        } catch (e: Exception) {
            defaultMins
        }
    }

    suspend fun sendScrobble(
        action: String, // "start", "pause", or "stop"
        item: HubMediaItem,
        progress: Double
    ): Boolean = withContext(Dispatchers.IO) {
        val token = authManager.refreshAccessTokenIfNeeded() ?: return@withContext false

        val payload = JSONObject().put("progress", progress)
        if (item.isTvShow) {
            payload.put("show", JSONObject().put("ids", JSONObject().put("trakt", item.traktId)))
            payload.put(
                "episode",
                JSONObject()
                    .put("season", item.season ?: 1)
                    .put("number", item.episode ?: 1)
            )
        } else {
            payload.put("movie", JSONObject().put("ids", JSONObject().put("trakt", item.traktId)))
        }

        val req = Request.Builder()
            .url("https://api.trakt.tv/scrobble/$action")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .build()

        try {
            client.newCall(req).execute().use { it.isSuccessful || it.code == 409 }
        } catch (e: Exception) {
            false
        }
    }

    suspend fun markAsWatched(item: HubMediaItem): Boolean = withContext(Dispatchers.IO) {
        val token = authManager.refreshAccessTokenIfNeeded() ?: return@withContext false

        val payload = JSONObject()
        if (item.isTvShow) {
            val showObj = JSONObject()
                .put("ids", JSONObject().put("trakt", item.traktId))
                .put(
                    "seasons", JSONArray().put(
                        JSONObject()
                            .put("number", item.season ?: 1)
                            .put("episodes", JSONArray().put(JSONObject().put("number", item.episode ?: 1)))
                    )
                )
            payload.put("shows", JSONArray().put(showObj))
        } else {
            val movieObj = JSONObject().put("ids", JSONObject().put("trakt", item.traktId))
            payload.put("movies", JSONArray().put(movieObj))
        }

        val req = Request.Builder()
            .url("https://api.trakt.tv/sync/history")
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .build()

        try {
            client.newCall(req).execute().use { it.isSuccessful }
        } catch (e: Exception) {
            false
        }
    }

    private fun buildGetRequest(url: String, token: String): Request {
        return Request.Builder()
            .url(url)
            .get()
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer $token")
            .header("trakt-api-version", "2")
            .header("trakt-api-key", clientId)
            .build()
    }
}
