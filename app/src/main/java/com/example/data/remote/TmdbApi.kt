package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.model.EpisodeSummary
import com.example.model.MediaType
import com.example.model.SeasonSummary
import com.example.model.VodTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class TmdbApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .addInterceptor(TmdbDebugHttpInterceptor())
        .build()
) {
    companion object {
        private const val BASE_URL = "https://api.themoviedb.org/3"
        const val IMG_W342 = "https://image.tmdb.org/t/p/w342"
        const val IMG_W780 = "https://image.tmdb.org/t/p/w780"
        private const val TAG = "TmdbApi"

        private val TMDB_SIZE_REGEX = Regex("""(https?://image\.tmdb\.org/t/p/)([^/]+)(/.+)""", RegexOption.IGNORE_CASE)

        private fun normalizeTmdbImage(rawPath: String?, targetWidth: String): String? {
            val trimmed = rawPath?.trim().orEmpty()
            if (trimmed.isBlank() || trimmed.equals("null", ignoreCase = true)) return null
            val base = "https://image.tmdb.org/t/p/$targetWidth"
            return when {
                trimmed.startsWith("//") -> normalizeTmdbImage("https:$trimmed", targetWidth)
                trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> {
                    val match = TMDB_SIZE_REGEX.matchEntire(trimmed)
                    if (match != null) {
                        "https://image.tmdb.org/t/p/$targetWidth${match.groupValues[3]}"
                    } else {
                        trimmed
                    }
                }
                trimmed.startsWith("/") -> "$base$trimmed"
                else -> "$base/$trimmed"
            }
        }

        /**
         * Resolves a standard TMDB poster URL at `w342`, automatically falling back to
         * [backdropFallbackPath] when [posterPath] is missing or null.
         */
        fun resolvePosterUrl(posterPath: String?, backdropFallbackPath: String? = null): String? =
            normalizeTmdbImage(posterPath, "w342")
                ?: normalizeTmdbImage(backdropFallbackPath, "w342")

        /**
         * Resolves a TMDB backdrop / still URL at `w780`, automatically falling back to
         * [posterFallbackPath] when [backdropPath] is missing or null.
         */
        fun resolveBackdropUrl(backdropPath: String?, posterFallbackPath: String? = null): String? =
            normalizeTmdbImage(backdropPath, "w780")
                ?: normalizeTmdbImage(posterFallbackPath, "w780")

        private val MOVIE_GENRES = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            14 to "Fantasy", 36 to "History", 27 to "Horror", 10402 to "Music",
            9648 to "Mystery", 10749 to "Romance", 878 to "Science Fiction",
            10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western"
        )

        private val TV_GENRES = mapOf(
            10759 to "Action & Adventure", 16 to "Animation", 35 to "Comedy",
            80 to "Crime", 99 to "Documentary", 18 to "Drama", 10751 to "Family",
            10762 to "Kids", 9648 to "Mystery", 10763 to "News", 10764 to "Reality",
            10765 to "Sci-Fi & Fantasy", 10766 to "Soap", 10767 to "Talk",
            10768 to "War & Politics", 37 to "Western"
        )
    }

    private val tmdbCredential: String
        get() = BuildConfig.TMDB_API_KEY.trim()

    private val isBearerToken: Boolean
        get() = tmdbCredential.contains(".") || tmdbCredential.startsWith("eyJ") || tmdbCredential.length > 48

    fun isConfigured(): Boolean =
        tmdbCredential.isNotBlank() && tmdbCredential != "MY_TMDB_API_KEY" && !tmdbCredential.startsWith("MY_")

    private fun buildRequest(urlBuilder: okhttp3.HttpUrl.Builder): Request {
        val reqBuilder = Request.Builder().get().header("accept", "application/json")
        if (isBearerToken) {
            reqBuilder.url(urlBuilder.build())
                .header("Authorization", "Bearer $tmdbCredential")
        } else {
            reqBuilder.url(urlBuilder.addQueryParameter("api_key", tmdbCredential).build())
        }
        return reqBuilder.build()
    }

    suspend fun searchMulti(query: String, page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured() || query.isBlank()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/search/multi".toHttpUrl().newBuilder()
                .addQueryParameter("query", query.trim())
                .addQueryParameter("page", page.toString())
                .addQueryParameter("include_adult", "false")
            executeList(builder)
        } catch (e: Exception) {
            Log.w(TAG, "TMDB search failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun fetchTrending(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/trending/all/week".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
            executeList(builder)
        } catch (e: Exception) {
            Log.w(TAG, "TMDB trending failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun fetchTvOnTheAir(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/tv/on_the_air".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
            executeList(builder, forcedType = MediaType.SHOW)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchMovieUpcoming(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/movie/upcoming".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
            executeList(builder, forcedType = MediaType.MOVIE)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun fetchMovieNowPlaying(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/movie/now_playing".toHttpUrl().newBuilder()
                .addQueryParameter("page", page.toString())
            executeList(builder, forcedType = MediaType.MOVIE)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun findTmdbIdByTitle(title: String, mediaType: MediaType, year: Int): Int =
        withContext(Dispatchers.IO) {
            if (!isConfigured() || title.isBlank()) return@withContext 0
            try {
                val path = if (mediaType == MediaType.SHOW) "search/tv" else "search/movie"
                val builder = "$BASE_URL/$path".toHttpUrl().newBuilder()
                    .addQueryParameter("query", title)
                if (year > 1900) {
                    val param = if (mediaType == MediaType.SHOW) "first_air_date_year" else "year"
                    builder.addQueryParameter(param, year.toString())
                }
                client.newCall(buildRequest(builder)).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext 0
                    val root = parseJsonObject(resp.body?.string(), "TmdbApi.findTmdbIdByTitle($path)")
                        ?: return@withContext 0
                    val results = root.optJSONArray("results") ?: return@withContext 0
                    if (results.length() == 0) return@withContext 0
                    results.getJSONObject(0).optInt("id", 0)
                }
            } catch (e: org.json.JSONException) {
                TmdbDebugLogger.logParseException("TmdbApi.findTmdbIdByTitle", e)
                0
            } catch (e: Exception) {
                Log.w(TAG, "TMDB findTmdbIdByTitle failed: ${e.message}")
                0
            }
        }

    suspend fun fetchMovieDetails(tmdbId: Int): VodTitle? = withContext(Dispatchers.IO) {
        if (!isConfigured() || tmdbId <= 0) return@withContext null
        try {
            val builder = "$BASE_URL/movie/$tmdbId".toHttpUrl().newBuilder()
                .addQueryParameter("append_to_response", "release_dates,external_ids")
            client.newCall(buildRequest(builder)).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val obj = parseJsonObject(resp.body?.string(), "TmdbApi.fetchMovieDetails($tmdbId)")
                    ?: return@withContext null
                val title = obj.optString("title").ifBlank { return@withContext null }
                val releaseDate = obj.optString("release_date")
                val year = releaseDate.take(4).toIntOrNull() ?: 0
                val releaseDatesObj = obj.optJSONObject("release_dates")
                val cert = extractUsMovieCert(releaseDatesObj)
                val (releaseTypes, releaseNotes) = extractMovieReleaseTypesAndNotes(releaseDatesObj)
                val genres = extractGenreNames(obj.optJSONArray("genres"))
                val imdbId = obj.optJSONObject("external_ids")?.optString("imdb_id").orEmpty()
                    .ifBlank { obj.optString("imdb_id") }
                val rawPoster = obj.optString("poster_path")
                val rawBackdrop = obj.optString("backdrop_path")
                val isCam = com.example.data.repository.CamVideoDetector.isCam(
                    title = title,
                    tmdbReleaseTypes = releaseTypes,
                    tmdbReleaseNotes = releaseNotes
                )

                VodTitle(
                    mediaKey = "movie_$tmdbId",
                    title = title,
                    mediaType = MediaType.MOVIE,
                    tmdbId = tmdbId,
                    imdbId = imdbId,
                    overview = obj.optString("overview"),
                    posterUrl = resolvePosterUrl(rawPoster, backdropFallbackPath = rawBackdrop),
                    backdropUrl = resolveBackdropUrl(rawBackdrop, posterFallbackPath = rawPoster),
                    releaseYear = year,
                    releaseDate = releaseDate,
                    genres = genres,
                    contentRating = cert,
                    tmdbRating = obj.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                    runtimeMinutes = obj.optInt("runtime", 0),
                    vodApps = emptyList(),
                    isCam = isCam
                )
            }
        } catch (e: org.json.JSONException) {
            TmdbDebugLogger.logParseException("TmdbApi.fetchMovieDetails($tmdbId)", e)
            null
        } catch (e: Exception) {
            Log.w(TAG, "TMDB movie detail failed: ${e.message}")
            null
        }
    }

    suspend fun fetchTvDetails(tmdbId: Int): Pair<VodTitle, List<SeasonSummary>>? =
        withContext(Dispatchers.IO) {
            if (!isConfigured() || tmdbId <= 0) return@withContext null
            try {
                val builder = "$BASE_URL/tv/$tmdbId".toHttpUrl().newBuilder()
                    .addQueryParameter("append_to_response", "content_ratings,external_ids")
                client.newCall(buildRequest(builder)).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val obj = parseJsonObject(resp.body?.string(), "TmdbApi.fetchTvDetails($tmdbId)")
                        ?: return@withContext null
                    val name = listOf(
                        obj.optString("name"),
                        obj.optString("title"),
                        obj.optString("original_name")
                    ).map { it.trim() }.firstOrNull { it.isNotBlank() && !it.equals("null", true) }
                        ?: return@withContext null
                    val firstAir = obj.optString("first_air_date")
                    val year = firstAir.take(4).toIntOrNull() ?: 0
                    val cert = extractUsTvRating(obj.optJSONObject("content_ratings"))
                    val genres = extractGenreNames(obj.optJSONArray("genres"))
                    val imdbId = obj.optJSONObject("external_ids")?.optString("imdb_id").orEmpty()
                    val runtimes = obj.optJSONArray("episode_run_time")
                    val runtime = if (runtimes != null && runtimes.length() > 0) runtimes.optInt(0, 45) else 45

                    val nextEp = obj.optJSONObject("next_episode_to_air")
                    val lastEp = obj.optJSONObject("last_episode_to_air")
                    val nextLabel = nextEp?.let {
                        "S%02dE%02d • %s".format(
                            it.optInt("season_number", 1),
                            it.optInt("episode_number", 1),
                            it.optString("name", "Upcoming")
                        )
                    } ?: lastEp?.let {
                        "Latest S%02dE%02d".format(
                            it.optInt("season_number", 1),
                            it.optInt("episode_number", 1)
                        )
                    }
                    val nextDate = nextEp?.optString("air_date")?.takeIf { it.isNotBlank() }
                        ?: lastEp?.optString("air_date")?.takeIf { it.isNotBlank() }

                    val networks = mutableListOf<String>()
                    val netArr = obj.optJSONArray("networks")
                    if (netArr != null) {
                        for (i in 0 until netArr.length()) {
                            netArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let {
                                networks.add(it)
                            }
                        }
                    }

                    val rawShowPoster = obj.optString("poster_path")
                    val rawShowBackdrop = obj.optString("backdrop_path")
                    val seasons = mutableListOf<SeasonSummary>()
                    val seasonsArr = obj.optJSONArray("seasons")
                    if (seasonsArr != null) {
                        for (i in 0 until seasonsArr.length()) {
                            val sObj = seasonsArr.optJSONObject(i) ?: continue
                            val sNum = sObj.optInt("season_number", -1)
                            if (sNum <= 0) continue // skip specials unless needed
                            seasons.add(
                                SeasonSummary(
                                    seasonNumber = sNum,
                                    name = sObj.optString("name").ifBlank { "Season $sNum" },
                                    episodeCount = sObj.optInt("episode_count", 0),
                                    posterUrl = resolvePosterUrl(sObj.optString("poster_path"), backdropFallbackPath = rawShowPoster),
                                    airDate = sObj.optString("air_date")
                                )
                            )
                        }
                    }

                    val vodTitle = VodTitle(
                        mediaKey = "tv_$tmdbId",
                        title = name,
                        mediaType = MediaType.SHOW,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        overview = obj.optString("overview"),
                        posterUrl = resolvePosterUrl(rawShowPoster, backdropFallbackPath = rawShowBackdrop),
                        backdropUrl = resolveBackdropUrl(rawShowBackdrop, posterFallbackPath = rawShowPoster),
                        releaseYear = year,
                        releaseDate = firstAir,
                        genres = genres,
                        contentRating = cert,
                        tmdbRating = obj.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        runtimeMinutes = runtime,
                        totalSeasons = obj.optInt("number_of_seasons", seasons.size),
                        totalEpisodes = obj.optInt("number_of_episodes", 0),
                        vodApps = emptyList(),
                        networks = networks,
                        nextAirDate = nextDate,
                        nextEpisodeLabel = nextLabel
                    )
                    vodTitle to seasons
                }
            } catch (e: org.json.JSONException) {
                TmdbDebugLogger.logParseException("TmdbApi.fetchTvDetails($tmdbId)", e)
                null
            } catch (e: Exception) {
                Log.w(TAG, "TMDB tv detail failed: ${e.message}")
                null
            }
        }

    suspend fun fetchTvSeason(
        tmdbId: Int,
        seasonNumber: Int,
        showStatus: String? = null,
        lastMainSeasonNumber: Int = 0
    ): List<EpisodeSummary> =
        withContext(Dispatchers.IO) {
            if (!isConfigured() || tmdbId <= 0 || seasonNumber < 0) return@withContext emptyList()
            try {
                val builder = "$BASE_URL/tv/$tmdbId/season/$seasonNumber".toHttpUrl().newBuilder()
                client.newCall(buildRequest(builder)).execute().use { resp ->
                    if (!resp.isSuccessful) return@withContext emptyList()
                    val obj = parseJsonObject(resp.body?.string(), "TmdbApi.fetchTvSeason($tmdbId,S$seasonNumber)")
                        ?: return@withContext emptyList()
                    val epsArr = obj.optJSONArray("episodes") ?: return@withContext emptyList()
                    val seasonPoster = obj.optString("poster_path")
                    var maxEpNum = epsArr.length()
                    for (i in 0 until epsArr.length()) {
                        val epNum = epsArr.optJSONObject(i)?.optInt("episode_number", i + 1) ?: (i + 1)
                        if (epNum > maxEpNum) maxEpNum = epNum
                    }
                    val result = mutableListOf<EpisodeSummary>()
                    for (i in 0 until epsArr.length()) {
                        val ep = epsArr.optJSONObject(i) ?: continue
                        val epNumber = ep.optInt("episode_number", i + 1)
                        val milestones = com.example.data.repository.EpisodeMilestoneTagger.computeFlags(
                            seasonNumber = seasonNumber,
                            episodeNumber = epNumber,
                            totalEpisodesInSeason = maxEpNum,
                            showStatus = showStatus,
                            lastMainSeasonNumber = lastMainSeasonNumber
                        )
                        result.add(
                            EpisodeSummary(
                                seasonNumber = seasonNumber,
                                episodeNumber = epNumber,
                                title = ep.optString("name").ifBlank { "Episode $epNumber" },
                                overview = ep.optString("overview"),
                                airDate = ep.optString("air_date").takeIf { !it.equals("null", ignoreCase = true) }.orEmpty(),
                                runtimeMinutes = ep.optInt("runtime", 0).takeIf { it > 0 } ?: 45,
                                stillUrl = resolveBackdropUrl(ep.optString("still_path"), posterFallbackPath = seasonPoster),
                                voteAverage = ep.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                                isSeasonPremiere = milestones.isSeasonPremiere,
                                isSeriesPremiere = milestones.isSeriesPremiere,
                                isSeasonFinale = milestones.isSeasonFinale,
                                isSeriesFinale = milestones.isSeriesFinale
                            )
                        )
                    }
                    result
                }
            } catch (e: org.json.JSONException) {
                TmdbDebugLogger.logParseException("TmdbApi.fetchTvSeason($tmdbId,S$seasonNumber)", e)
                emptyList()
            } catch (e: Exception) {
                Log.w(TAG, "TMDB season failed: ${e.message}")
                emptyList()
            }
        }

    suspend fun fetchRecommendations(tmdbId: Int, mediaType: MediaType): List<VodTitle> =
        withContext(Dispatchers.IO) {
            if (!isConfigured() || tmdbId <= 0) return@withContext emptyList()
            try {
                val path = if (mediaType == MediaType.SHOW) "tv/$tmdbId/recommendations" else "movie/$tmdbId/recommendations"
                val builder = "$BASE_URL/$path".toHttpUrl().newBuilder()
                    .addQueryParameter("page", "1")
                executeList(builder, forcedType = mediaType)
            } catch (_: Exception) {
                emptyList()
            }
        }

    private val keywordIdCache = java.util.concurrent.ConcurrentHashMap<String, Int>()

    suspend fun discoverMovies(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/discover/movie".toHttpUrl().newBuilder()
                .addQueryParameter("sort_by", "popularity.desc")
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("page", page.toString())
            executeList(builder, forcedType = MediaType.MOVIE)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun discoverTv(page: Int = 1): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val builder = "$BASE_URL/discover/tv".toHttpUrl().newBuilder()
                .addQueryParameter("sort_by", "popularity.desc")
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("page", page.toString())
            executeList(builder, forcedType = MediaType.SHOW)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun resolveKeywordId(query: String): Int? = withContext(Dispatchers.IO) {
        val cleaned = query.trim().lowercase()
        if (!isConfigured() || cleaned.isEmpty()) return@withContext null
        keywordIdCache[cleaned]?.let { cached -> return@withContext cached.takeIf { it > 0 } }
        try {
            val builder = "$BASE_URL/search/keyword".toHttpUrl().newBuilder()
                .addQueryParameter("query", cleaned)
            client.newCall(buildRequest(builder)).execute().use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val root = parseJsonObject(resp.body?.string(), "TmdbApi.resolveKeywordId")
                    ?: return@withContext null
                val arr = root.optJSONArray("results")
                    ?: return@withContext null
                var exactId: Int? = null
                var firstId: Int? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optInt("id", 0)
                    val name = obj.optString("name").trim().lowercase()
                    if (id <= 0) continue
                    if (firstId == null) firstId = id
                    if (name == cleaned) {
                        exactId = id
                        break
                    }
                }
                val resolved = exactId ?: firstId
                keywordIdCache[cleaned] = resolved ?: -1
                resolved
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun discoverMoviesByTaxonomy(
        selectedGenres: Set<String>,
        selectedSubGenres: Set<String>,
        yearFrom: Int? = null,
        yearTo: Int? = null,
        page: Int = 1
    ): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val genreIds = com.example.model.MovieGenreCatalog.tmdbGenreIdsFor(selectedGenres, selectedSubGenres)
            val keywordQueries = com.example.model.MovieGenreCatalog.keywordQueriesFor(selectedSubGenres)
            val keywordIds = keywordQueries.take(4).mapNotNull { resolveKeywordId(it) }.distinct()

            val builder = "$BASE_URL/discover/movie".toHttpUrl().newBuilder()
                .addQueryParameter("sort_by", "popularity.desc")
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("vote_count.gte", if (keywordIds.isNotEmpty()) "20" else "80")
                .addQueryParameter("page", page.toString())

            if (genreIds.isNotEmpty()) {
                val joinSep = if (selectedGenres.size > 1 && selectedSubGenres.isEmpty()) "|" else ","
                builder.addQueryParameter("with_genres", genreIds.take(3).joinToString(joinSep))
            }
            if (keywordIds.isNotEmpty()) {
                builder.addQueryParameter("with_keywords", keywordIds.joinToString("|"))
            }
            if (yearFrom != null && yearFrom > 1900) {
                builder.addQueryParameter("primary_release_date.gte", "$yearFrom-01-01")
            }
            if (yearTo != null && yearTo > 1900) {
                builder.addQueryParameter("primary_release_date.lte", "$yearTo-12-31")
            }

            val primary = executeList(builder, forcedType = MediaType.MOVIE)
            if (primary.isNotEmpty() || keywordIds.isEmpty()) {
                return@withContext primary
            }
            // Fallback without strict genre+keyword intersection if too narrow
            val relaxed = "$BASE_URL/discover/movie".toHttpUrl().newBuilder()
                .addQueryParameter("sort_by", "popularity.desc")
                .addQueryParameter("include_adult", "false")
                .addQueryParameter("with_keywords", keywordIds.joinToString("|"))
                .addQueryParameter("page", page.toString())
            executeList(relaxed, forcedType = MediaType.MOVIE)
        } catch (e: Exception) {
            Log.w(TAG, "TMDB taxonomy discover failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun searchByTitleOrImdb(
        title: String,
        mediaType: MediaType,
        year: Int = 0,
        imdbId: String = ""
    ): VodTitle? = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext null
        try {
            if (imdbId.startsWith("tt", ignoreCase = true)) {
                val findBuilder = "$BASE_URL/find/${imdbId.trim()}".toHttpUrl().newBuilder()
                    .addQueryParameter("external_source", "imdb_id")
                client.newCall(buildRequest(findBuilder)).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val root = parseJsonObject(resp.body?.string(), "TmdbApi.findByImdb")
                            ?: return@use
                        val tvResults = root.optJSONArray("tv_results")
                        val movieResults = root.optJSONArray("movie_results")
                        val chosenObj = if (mediaType == MediaType.SHOW) {
                            tvResults?.optJSONObject(0) ?: movieResults?.optJSONObject(0)
                        } else {
                            movieResults?.optJSONObject(0) ?: tvResults?.optJSONObject(0)
                        }
                        if (chosenObj != null) {
                            val isShow = chosenObj.has("first_air_date") || chosenObj.has("name")
                            val resolvedType = if (isShow) MediaType.SHOW else MediaType.MOVIE
                            val id = chosenObj.optInt("id", 0)
                            if (id > 0) {
                                return@withContext if (resolvedType == MediaType.SHOW) {
                                    fetchTvDetails(id)?.first?.copy(imdbId = imdbId)
                                } else {
                                    fetchMovieDetails(id)?.copy(imdbId = imdbId)
                                }
                            }
                        }
                    }
                }
            }
            if (title.isBlank()) return@withContext null
            val path = if (mediaType == MediaType.SHOW) "search/tv" else "search/movie"
            val builder = "$BASE_URL/$path".toHttpUrl().newBuilder()
                .addQueryParameter("query", title.trim())
                .addQueryParameter("include_adult", "false")
            if (year > 1900) {
                builder.addQueryParameter(if (mediaType == MediaType.SHOW) "first_air_date_year" else "year", year.toString())
            }
            executeList(builder, forcedType = mediaType).firstOrNull()?.copy(imdbId = imdbId)
        } catch (_: Exception) {
            null
        }
    }

    fun buildDiscoverFilterUrl(
        filters: com.example.ember.EmberFilters,
        isShow: Boolean,
        page: Int = 1
    ): okhttp3.HttpUrl {
        val path = if (isShow) "discover/tv" else "discover/movie"
        val builder = "$BASE_URL/$path".toHttpUrl().newBuilder()
            .addQueryParameter("sort_by", "popularity.desc")
            .addQueryParameter("include_adult", "false")
            .addQueryParameter("page", page.toString())

        filters.toTmdbDiscoverQueryParams(isShow = isShow).forEach { (key, value) ->
            builder.addQueryParameter(key, value)
        }
        val (effYearMin, effYearMax) = filters.effectiveYearBounds()
        if (effYearMin != null && effYearMin > 1900) {
            builder.addQueryParameter(
                if (isShow) "first_air_date.gte" else "primary_release_date.gte",
                "$effYearMin-01-01"
            )
        }
        if (effYearMax != null && effYearMax > 1900) {
            builder.addQueryParameter(
                if (isShow) "first_air_date.lte" else "primary_release_date.lte",
                "$effYearMax-12-31"
            )
        }
        filters.effectiveTmdbRatingMin?.takeIf { it > 0.0 }?.let { minRating ->
            builder.addQueryParameter("vote_average.gte", minRating.toString())
        }
        return builder.build()
    }

    suspend fun discoverWithFilters(
        filters: com.example.ember.EmberFilters,
        isShow: Boolean,
        page: Int = 1
    ): List<VodTitle> = withContext(Dispatchers.IO) {
        if (!isConfigured()) return@withContext emptyList()
        try {
            val url = buildDiscoverFilterUrl(filters = filters, isShow = isShow, page = page)
            executeList(url.newBuilder(), forcedType = if (isShow) MediaType.SHOW else MediaType.MOVIE)
        } catch (e: Exception) {
            Log.w(TAG, "TMDB filtered discover failed: ${e.message}")
            emptyList()
        }
    }

    suspend fun discoverByGenres(genreNames: List<String>, mediaType: MediaType): List<VodTitle> =
        withContext(Dispatchers.IO) {
            if (!isConfigured()) return@withContext emptyList()
            try {
                val isShow = mediaType == MediaType.SHOW
                val unifiedIds = com.example.ember.TraktGenreGridSpec.toTmdbGenreIdsParam(
                    selectedGenres = genreNames,
                    isShow = isShow
                )
                val path = if (isShow) "discover/tv" else "discover/movie"
                val builder = "$BASE_URL/$path".toHttpUrl().newBuilder()
                    .addQueryParameter("sort_by", "popularity.desc")
                    .addQueryParameter("vote_count.gte", "150")
                if (!unifiedIds.isNullOrBlank()) {
                    builder.addQueryParameter("with_genres", unifiedIds)
                } else {
                    val map = if (isShow) TV_GENRES else MOVIE_GENRES
                    val genreIds = genreNames.mapNotNull { gName ->
                        map.entries.firstOrNull { it.value.equals(gName, ignoreCase = true) || it.value.contains(gName, true) }?.key
                    }
                    if (genreIds.isNotEmpty()) {
                        builder.addQueryParameter("with_genres", genreIds.take(3).joinToString("|"))
                    }
                }
                executeList(builder, forcedType = mediaType)
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun parseJsonObject(rawBody: String?, contextLabel: String): JSONObject? =
        try {
            JSONObject(rawBody ?: "{}")
        } catch (e: org.json.JSONException) {
            TmdbDebugLogger.logParseException(contextLabel, e)
            null
        }

    private fun executeList(urlBuilder: okhttp3.HttpUrl.Builder, forcedType: MediaType? = null): List<VodTitle> {
        val request = buildRequest(urlBuilder)
        val contextLabel = "TmdbApi.executeList(${TmdbDebugLogger.redactUrl(request.url)})"
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val root = parseJsonObject(resp.body?.string(), contextLabel) ?: return emptyList()
            val arr = root.optJSONArray("results") ?: return emptyList()
            val list = mutableListOf<VodTitle>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mediaTypeStr = obj.optString("media_type")
                if (mediaTypeStr == "person") continue
                val type = forcedType ?: if (mediaTypeStr == "tv" || obj.has("first_air_date")) MediaType.SHOW else MediaType.MOVIE
                val tmdbId = obj.optInt("id", 0)
                if (tmdbId <= 0) continue
                val title = if (type == MediaType.SHOW) {
                    listOf(
                        obj.optString("name"),
                        obj.optString("title"),
                        obj.optString("original_name")
                    ).map { it.trim() }.firstOrNull { it.isNotBlank() && !it.equals("null", true) }.orEmpty()
                } else {
                    listOf(
                        obj.optString("title"),
                        obj.optString("original_title"),
                        obj.optString("name")
                    ).map { it.trim() }.firstOrNull { it.isNotBlank() && !it.equals("null", true) }.orEmpty()
                }
                if (title.isBlank()) continue
                val date = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
                val year = date.take(4).toIntOrNull() ?: 0
                val genreIdsArr = obj.optJSONArray("genre_ids")
                val genres = mutableListOf<String>()
                if (genreIdsArr != null) {
                    val lookup = if (type == MediaType.SHOW) TV_GENRES else MOVIE_GENRES
                    for (g in 0 until genreIdsArr.length()) {
                        lookup[genreIdsArr.optInt(g)]?.let { genres.add(it) }
                    }
                }
                val rawPoster = obj.optString("poster_path")
                val rawBackdrop = obj.optString("backdrop_path")
                list.add(
                    VodTitle(
                        mediaKey = "${if (type == MediaType.SHOW) "tv" else "movie"}_$tmdbId",
                        title = title,
                        mediaType = type,
                        tmdbId = tmdbId,
                        overview = obj.optString("overview"),
                        posterUrl = resolvePosterUrl(rawPoster, backdropFallbackPath = rawBackdrop),
                        backdropUrl = resolveBackdropUrl(rawBackdrop, posterFallbackPath = rawPoster),
                        releaseYear = year,
                        releaseDate = date,
                        genres = genres,
                        tmdbRating = obj.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        vodApps = emptyList(),
                        isCam = com.example.data.repository.CamVideoDetector.isCam(title = title)
                    )
                )
            }
            return list
        }
    }

    private fun extractGenreNames(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { list.add(it) }
        }
        return list
    }

    private fun extractMovieReleaseTypesAndNotes(releaseDates: JSONObject?): Pair<List<Int>, List<String>> {
        val results = releaseDates?.optJSONArray("results") ?: return emptyList<Int>() to emptyList()
        val types = mutableListOf<Int>()
        val notes = mutableListOf<String>()
        for (i in 0 until results.length()) {
            val countryObj = results.optJSONObject(i) ?: continue
            val relArr = countryObj.optJSONArray("release_dates") ?: continue
            for (j in 0 until relArr.length()) {
                val entry = relArr.optJSONObject(j) ?: continue
                val type = entry.optInt("type", 0)
                if (type > 0) types.add(type)
                val note = entry.optString("note").trim()
                if (note.isNotBlank()) notes.add(note)
            }
        }
        return types to notes
    }

    private fun extractUsMovieCert(releaseDates: JSONObject?): String {
        val results = releaseDates?.optJSONArray("results") ?: return ""
        for (i in 0 until results.length()) {
            val countryObj = results.optJSONObject(i) ?: continue
            if (countryObj.optString("iso_3166_1") == "US") {
                val relArr = countryObj.optJSONArray("release_dates") ?: continue
                for (j in 0 until relArr.length()) {
                    val cert = relArr.optJSONObject(j)?.optString("certification")?.trim().orEmpty()
                    if (cert.isNotBlank()) return cert
                }
            }
        }
        return ""
    }

    private fun extractUsTvRating(contentRatings: JSONObject?): String {
        val results = contentRatings?.optJSONArray("results") ?: return ""
        for (i in 0 until results.length()) {
            val countryObj = results.optJSONObject(i) ?: continue
            if (countryObj.optString("iso_3166_1") == "US") {
                val rating = countryObj.optString("rating").trim()
                if (rating.isNotBlank()) return rating
            }
        }
        return ""
    }
}
