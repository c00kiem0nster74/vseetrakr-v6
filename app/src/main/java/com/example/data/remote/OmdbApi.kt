package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class OmdbRatings(
    val imdbId: String = "",
    val imdbRating: Double = 0.0,
    val rtScore: Int = 0
)

class OmdbApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {
    private val cache = ConcurrentHashMap<String, OmdbRatings>()

    private val apiKey: String
        get() = BuildConfig.OMDB_API_KEY.trim()

    fun isConfigured(): Boolean =
        apiKey.isNotBlank() && apiKey != "MY_OMDB_API_KEY" && !apiKey.startsWith("MY_")

    suspend fun fetchRatings(
        imdbId: String,
        title: String,
        mediaType: MediaType,
        year: Int
    ): OmdbRatings? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        val cacheKey = imdbId.takeIf { it.startsWith("tt") }
            ?: "${mediaType.apiValue}_${title.lowercase()}_$year"
        cache[cacheKey]?.let { return@withContext it }

        try {
            val urlBuilder = "https://www.omdbapi.com/".toHttpUrl().newBuilder()
                .addQueryParameter("apikey", apiKey)
            if (imdbId.startsWith("tt", ignoreCase = true)) {
                urlBuilder.addQueryParameter("i", imdbId.trim())
            } else {
                if (title.isBlank()) return@withContext null
                urlBuilder.addQueryParameter("t", title.trim())
                urlBuilder.addQueryParameter("type", if (mediaType == MediaType.SHOW) "series" else "movie")
                if (year > 1900) {
                    urlBuilder.addQueryParameter("y", year.toString())
                }
            }

            val req = Request.Builder()
                .url(urlBuilder.build())
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@withContext null
                parseOmdbResponse(body)?.also { parsed ->
                    cache[cacheKey] = parsed
                }
            }
        } catch (e: Exception) {
            Log.w("OmdbApi", "OMDb fetch failed: ${e.message}")
            null
        }
    }

    companion object {
        fun parseOmdbResponse(jsonBody: String): OmdbRatings? {
            return try {
                val obj = JSONObject(jsonBody)
                if (obj.optString("Response").equals("False", ignoreCase = true)) return null
                val imdbId = obj.optString("imdbID").takeIf { it.startsWith("tt") }.orEmpty()
                val imdbRating = obj.optString("imdbRating")
                    .takeIf { it.isNotBlank() && !it.equals("N/A", ignoreCase = true) }
                    ?.toDoubleOrNull()
                    ?: 0.0
                var rtScore = 0
                val ratingsArr = obj.optJSONArray("Ratings")
                if (ratingsArr != null) {
                    for (i in 0 until ratingsArr.length()) {
                        val r = ratingsArr.optJSONObject(i) ?: continue
                        val source = r.optString("Source")
                        if (source.contains("Rotten Tomatoes", ignoreCase = true)) {
                            val rawVal = r.optString("Value").trim().removeSuffix("%")
                            rtScore = rawVal.toIntOrNull() ?: 0
                            break
                        }
                    }
                }
                if (imdbId.isBlank() && imdbRating <= 0.0 && rtScore <= 0) return null
                OmdbRatings(imdbId = imdbId, imdbRating = imdbRating, rtScore = rtScore)
            } catch (_: Exception) {
                null
            }
        }
    }
}
