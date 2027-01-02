package com.example.data.remote

import com.example.BuildConfig
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

// ── TMDB v3 Moshi DTOs ──────────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class TmdbExternalIdsDto(
    @param:Json(name = "imdb_id") val imdbId: String? = null,
    @param:Json(name = "tvdb_id") val tvdbId: Int? = null
)

@JsonClass(generateAdapter = true)
data class TmdbReviewAuthorDto(
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "username") val username: String? = null,
    @param:Json(name = "avatar_path") val avatarPath: String? = null,
    @param:Json(name = "rating") val rating: Double? = null
)

@JsonClass(generateAdapter = true)
data class TmdbReviewItemDto(
    @param:Json(name = "id") val id: String = "",
    @param:Json(name = "author") val author: String = "",
    @param:Json(name = "content") val content: String = "",
    @param:Json(name = "created_at") val createdAt: String? = null,
    @param:Json(name = "author_details") val authorDetails: TmdbReviewAuthorDto? = null
)

@JsonClass(generateAdapter = true)
data class TmdbReviewsResponseDto(
    @param:Json(name = "results") val results: List<TmdbReviewItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbReleaseDateEntryDto(
    @param:Json(name = "certification") val certification: String? = null,
    @param:Json(name = "type") val type: Int = 0,
    @param:Json(name = "note") val note: String? = null,
    @param:Json(name = "release_date") val releaseDate: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbReleaseDateCountryDto(
    @param:Json(name = "iso_3166_1") val iso31661: String = "",
    @param:Json(name = "release_dates") val releaseDates: List<TmdbReleaseDateEntryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbReleaseDatesWrapperDto(
    @param:Json(name = "results") val results: List<TmdbReleaseDateCountryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbContentRatingCountryDto(
    @param:Json(name = "iso_3166_1") val iso31661: String = "",
    @param:Json(name = "rating") val rating: String? = null,
    @param:Json(name = "descriptors") val descriptors: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbContentRatingsWrapperDto(
    @param:Json(name = "results") val results: List<TmdbContentRatingCountryDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbSeasonBriefDto(
    @param:Json(name = "season_number") val seasonNumber: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "episode_count") val episodeCount: Int = 0,
    @param:Json(name = "air_date") val airDate: String? = null,
    @param:Json(name = "poster_path") val posterPath: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbVideoDto(
    @param:Json(name = "key") val key: String = "",
    @param:Json(name = "site") val site: String = "",
    @param:Json(name = "type") val type: String = "",
    @param:Json(name = "official") val official: Boolean = false
)

@JsonClass(generateAdapter = true)
data class TmdbVideosResponseDto(
    @param:Json(name = "results") val results: List<TmdbVideoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbNetworkDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = ""
)

@JsonClass(generateAdapter = true)
data class TmdbWatchProviderItemDto(
    @param:Json(name = "provider_id") val providerId: Int = 0,
    @param:Json(name = "provider_name") val providerName: String = "",
    @param:Json(name = "display_priority") val displayPriority: Int = 999
)

@JsonClass(generateAdapter = true)
data class TmdbWatchProviderRegionDto(
    @param:Json(name = "flatrate") val flatrate: List<TmdbWatchProviderItemDto> = emptyList(),
    @param:Json(name = "free") val free: List<TmdbWatchProviderItemDto> = emptyList(),
    @param:Json(name = "ads") val ads: List<TmdbWatchProviderItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbWatchProvidersWrapperDto(
    @param:Json(name = "results") val results: Map<String, TmdbWatchProviderRegionDto> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class TmdbGenreDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = ""
)

@JsonClass(generateAdapter = true)
data class TmdbSpokenLanguageDto(
    @param:Json(name = "iso_639_1") val iso6391: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbMovieDetailDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "title") val title: String = "",
    @param:Json(name = "original_title") val originalTitle: String? = null,
    @param:Json(name = "overview") val overview: String = "",
    @param:Json(name = "release_date") val releaseDate: String? = null,
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "runtime") val runtime: Int? = null,
    @param:Json(name = "vote_average") val voteAverage: Double? = null,
    @param:Json(name = "vote_count") val voteCount: Int? = null,
    @param:Json(name = "imdb_id") val imdbId: String? = null,
    @param:Json(name = "poster_path") val posterPath: String? = null,
    @param:Json(name = "backdrop_path") val backdropPath: String? = null,
    @param:Json(name = "genres") val genres: List<TmdbGenreDto> = emptyList(),
    @param:Json(name = "production_companies") val productionCompanies: List<TmdbNetworkDto> = emptyList(),
    @param:Json(name = "spoken_languages") val spokenLanguages: List<TmdbSpokenLanguageDto> = emptyList(),
    @param:Json(name = "external_ids") val externalIds: TmdbExternalIdsDto? = null,
    @param:Json(name = "release_dates") val releaseDates: TmdbReleaseDatesWrapperDto? = null,
    @param:Json(name = "reviews") val reviews: TmdbReviewsResponseDto? = null,
    @param:Json(name = "videos") val videos: TmdbVideosResponseDto? = null,
    @param:Json(name = "credits") val credits: TmdbEpisodeCreditsDto? = null,
    @param:Json(name = "watch/providers") val watchProviders: TmdbWatchProvidersWrapperDto? = null
)

@JsonClass(generateAdapter = true)
data class TmdbTvDetailDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "original_name") val originalName: String? = null,
    @param:Json(name = "overview") val overview: String = "",
    @param:Json(name = "first_air_date") val firstAirDate: String? = null,
    @param:Json(name = "last_air_date") val lastAirDate: String? = null,
    @param:Json(name = "status") val status: String? = null,
    @param:Json(name = "number_of_episodes") val numberOfEpisodes: Int? = 0,
    @param:Json(name = "episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @param:Json(name = "languages") val languages: List<String> = emptyList(),
    @param:Json(name = "vote_average") val voteAverage: Double? = null,
    @param:Json(name = "vote_count") val voteCount: Int? = null,
    @param:Json(name = "poster_path") val posterPath: String? = null,
    @param:Json(name = "backdrop_path") val backdropPath: String? = null,
    @param:Json(name = "genres") val genres: List<TmdbGenreDto> = emptyList(),
    @param:Json(name = "last_episode_to_air") val lastEpisodeToAir: TmdbEpisodeDto? = null,
    @param:Json(name = "next_episode_to_air") val nextEpisodeToAir: TmdbEpisodeDto? = null,
    @param:Json(name = "seasons") val seasons: List<TmdbSeasonBriefDto> = emptyList(),
    @param:Json(name = "networks") val networks: List<TmdbNetworkDto> = emptyList(),
    @param:Json(name = "external_ids") val externalIds: TmdbExternalIdsDto? = null,
    @param:Json(name = "content_ratings") val contentRatings: TmdbContentRatingsWrapperDto? = null,
    @param:Json(name = "reviews") val reviews: TmdbReviewsResponseDto? = null,
    @param:Json(name = "videos") val videos: TmdbVideosResponseDto? = null,
    @param:Json(name = "credits") val credits: TmdbEpisodeCreditsDto? = null,
    @param:Json(name = "watch/providers") val watchProviders: TmdbWatchProvidersWrapperDto? = null
)

@JsonClass(generateAdapter = true)
data class TmdbPersonCreditDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "character") val character: String? = null,
    @param:Json(name = "job") val job: String? = null,
    @param:Json(name = "department") val department: String? = null,
    @param:Json(name = "profile_path") val profilePath: String? = null,
    @param:Json(name = "order") val order: Int? = null
)

@JsonClass(generateAdapter = true)
data class TmdbEpisodeCreditsDto(
    @param:Json(name = "cast") val cast: List<TmdbPersonCreditDto> = emptyList(),
    @param:Json(name = "guest_stars") val guestStars: List<TmdbPersonCreditDto> = emptyList(),
    @param:Json(name = "crew") val crew: List<TmdbPersonCreditDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbEpisodeDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "season_number") val seasonNumber: Int = 0,
    @param:Json(name = "episode_number") val episodeNumber: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "overview") val overview: String = "",
    @param:Json(name = "air_date") val airDate: String? = null,
    @param:Json(name = "runtime") val runtime: Int? = null,
    @param:Json(name = "still_path") val stillPath: String? = null,
    @param:Json(name = "vote_average") val voteAverage: Double? = null,
    @param:Json(name = "guest_stars") val guestStars: List<TmdbPersonCreditDto> = emptyList(),
    @param:Json(name = "credits") val credits: TmdbEpisodeCreditsDto? = null,
    @param:Json(name = "external_ids") val externalIds: TmdbExternalIdsDto? = null
)

@JsonClass(generateAdapter = true)
data class TmdbSeasonDetailDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "season_number") val seasonNumber: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "episodes") val episodes: List<TmdbEpisodeDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbSearchItemDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "original_title") val originalTitle: String? = null,
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "original_name") val originalName: String? = null,
    @param:Json(name = "overview") val overview: String? = null,
    @param:Json(name = "release_date") val releaseDate: String? = null,
    @param:Json(name = "first_air_date") val firstAirDate: String? = null,
    @param:Json(name = "poster_path") val posterPath: String? = null,
    @param:Json(name = "backdrop_path") val backdropPath: String? = null,
    @param:Json(name = "vote_average") val voteAverage: Double? = null,
    @param:Json(name = "vote_count") val voteCount: Int? = null,
    @param:Json(name = "popularity") val popularity: Double? = null,
    @param:Json(name = "genre_ids") val genreIds: List<Int> = emptyList(),
    @param:Json(name = "original_language") val originalLanguage: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbSearchResponseDto(
    @param:Json(name = "results") val results: List<TmdbSearchItemDto> = emptyList(),
    @param:Json(name = "total_pages") val totalPages: Int = 0,
    @param:Json(name = "total_results") val totalResults: Int = 0
)

@JsonClass(generateAdapter = true)
data class TmdbFindResponseDto(
    @param:Json(name = "movie_results") val movieResults: List<TmdbSearchItemDto> = emptyList(),
    @param:Json(name = "tv_results") val tvResults: List<TmdbSearchItemDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbPersonCreditWorkDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "media_type") val mediaType: String? = null,
    @param:Json(name = "title") val title: String? = null,
    @param:Json(name = "original_title") val originalTitle: String? = null,
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "original_name") val originalName: String? = null,
    @param:Json(name = "character") val character: String? = null,
    @param:Json(name = "job") val job: String? = null,
    @param:Json(name = "department") val department: String? = null,
    @param:Json(name = "release_date") val releaseDate: String? = null,
    @param:Json(name = "first_air_date") val firstAirDate: String? = null,
    @param:Json(name = "poster_path") val posterPath: String? = null,
    @param:Json(name = "vote_average") val voteAverage: Double? = null,
    @param:Json(name = "vote_count") val voteCount: Int? = null,
    @param:Json(name = "popularity") val popularity: Double? = null,
    @param:Json(name = "overview") val overview: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbPersonCombinedCreditsDto(
    @param:Json(name = "cast") val cast: List<TmdbPersonCreditWorkDto> = emptyList(),
    @param:Json(name = "crew") val crew: List<TmdbPersonCreditWorkDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class TmdbPersonDetailDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "biography") val biography: String? = null,
    @param:Json(name = "birthday") val birthday: String? = null,
    @param:Json(name = "deathday") val deathday: String? = null,
    @param:Json(name = "place_of_birth") val placeOfBirth: String? = null,
    @param:Json(name = "known_for_department") val knownForDepartment: String? = null,
    @param:Json(name = "profile_path") val profilePath: String? = null,
    @param:Json(name = "imdb_id") val imdbId: String? = null,
    @param:Json(name = "external_ids") val externalIds: TmdbExternalIdsDto? = null,
    @param:Json(name = "combined_credits") val combinedCredits: TmdbPersonCombinedCreditsDto? = null
)

@JsonClass(generateAdapter = true)
data class TmdbPersonSearchItemDto(
    @param:Json(name = "id") val id: Int = 0,
    @param:Json(name = "name") val name: String = "",
    @param:Json(name = "known_for_department") val knownForDepartment: String? = null,
    @param:Json(name = "profile_path") val profilePath: String? = null
)

@JsonClass(generateAdapter = true)
data class TmdbPersonSearchResponseDto(
    @param:Json(name = "results") val results: List<TmdbPersonSearchItemDto> = emptyList()
)

// ── OMDb Moshi DTOs ─────────────────────────────────────────────────────────

@JsonClass(generateAdapter = true)
data class OmdbRatingItemDto(
    @param:Json(name = "Source") val source: String = "",
    @param:Json(name = "Value") val value: String = ""
)

@JsonClass(generateAdapter = true)
data class OmdbResponseDto(
    @param:Json(name = "Response") val response: String = "False",
    @param:Json(name = "imdbID") val imdbId: String? = null,
    @param:Json(name = "Title") val title: String? = null,
    @param:Json(name = "Year") val year: String? = null,
    @param:Json(name = "Rated") val rated: String? = null,
    @param:Json(name = "Runtime") val runtime: String? = null,
    @param:Json(name = "Plot") val plot: String? = null,
    @param:Json(name = "Director") val director: String? = null,
    @param:Json(name = "Writer") val writer: String? = null,
    @param:Json(name = "Actors") val actors: String? = null,
    @param:Json(name = "Awards") val awards: String? = null,
    @param:Json(name = "tomatoConsensus") val tomatoConsensus: String? = null,
    @param:Json(name = "imdbRating") val imdbRating: String? = null,
    @param:Json(name = "imdbVotes") val imdbVotes: String? = null,
    @param:Json(name = "Metascore") val metascore: String? = null,
    @param:Json(name = "Ratings") val ratings: List<OmdbRatingItemDto> = emptyList()
)

// ── Retrofit Service Interfaces ─────────────────────────────────────────────

interface TmdbV3Service {
    @GET("movie/{movie_id}")
    suspend fun getMovieDetails(
        @Path("movie_id") movieId: Int,
        @Query("append_to_response") appendToResponse: String = "external_ids,release_dates,reviews,credits,videos,watch/providers"
    ): TmdbMovieDetailDto

    @GET("tv/{tv_id}")
    suspend fun getTvDetails(
        @Path("tv_id") tvId: Int,
        @Query("append_to_response") appendToResponse: String = "external_ids,content_ratings,reviews,credits,videos,watch/providers"
    ): TmdbTvDetailDto

    @GET("tv/{tv_id}/season/{season_number}")
    suspend fun getSeasonDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int
    ): TmdbSeasonDetailDto

    @GET("tv/{tv_id}/season/{season_number}/episode/{episode_number}")
    suspend fun getEpisodeDetails(
        @Path("tv_id") tvId: Int,
        @Path("season_number") seasonNumber: Int,
        @Path("episode_number") episodeNumber: Int,
        @Query("append_to_response") appendToResponse: String = "credits,external_ids"
    ): TmdbEpisodeDto

    @GET("tv/{tv_id}/reviews")
    suspend fun getTvReviews(
        @Path("tv_id") tvId: Int,
        @Query("page") page: Int = 1
    ): TmdbReviewsResponseDto

    @GET("movie/{movie_id}/reviews")
    suspend fun getMovieReviews(
        @Path("movie_id") movieId: Int,
        @Query("page") page: Int = 1
    ): TmdbReviewsResponseDto

    @GET("find/{external_id}")
    suspend fun findByExternalId(
        @Path("external_id") externalId: String,
        @Query("external_source") externalSource: String = "imdb_id"
    ): TmdbFindResponseDto

    @GET("search/movie")
    suspend fun searchMovie(
        @Query("query") query: String,
        @Query("year") year: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbSearchResponseDto

    @GET("search/tv")
    suspend fun searchTv(
        @Query("query") query: String,
        @Query("first_air_date_year") firstAirDateYear: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbSearchResponseDto

    @GET("discover/movie")
    suspend fun discoverMovies(
        @Query("with_genres") withGenres: String? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("with_companies") withCompanies: String? = null,
        @Query("primary_release_date.gte") primaryReleaseDateGte: String? = null,
        @Query("primary_release_date.lte") primaryReleaseDateLte: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("region") region: String? = "US",
        @Query("watch_region") watchRegion: String? = null,
        @Query("with_watch_monetization_types") withWatchMonetizationTypes: String? = null,
        @Query("with_release_type") withReleaseType: String? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("discover/movie")
    suspend fun discoverMoviesFiltered(
        @Query("with_genres") withGenres: String? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("with_watch_providers") withWatchProviders: String? = null,
        @Query("watch_region") watchRegion: String? = "US",
        @Query("certification_country") certificationCountry: String? = null,
        @Query("certification") certification: String? = null,
        @Query("primary_release_date.gte") primaryReleaseDateGte: String? = null,
        @Query("primary_release_date.lte") primaryReleaseDateLte: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("discover/tv")
    suspend fun discoverTv(
        @Query("with_genres") withGenres: String? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("with_networks") withNetworks: String? = null,
        @Query("with_companies") withCompanies: String? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("first_air_date.lte") firstAirDateLte: String? = null,
        @Query("air_date.gte") airDateGte: String? = null,
        @Query("air_date.lte") airDateLte: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("vote_count.gte") voteCountGte: Int? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("watch_region") watchRegion: String? = null,
        @Query("with_watch_monetization_types") withWatchMonetizationTypes: String? = null,
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("with_status") withStatus: String? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("discover/tv")
    suspend fun discoverTvFiltered(
        @Query("with_genres") withGenres: String? = null,
        @Query("with_keywords") withKeywords: String? = null,
        @Query("with_networks") withNetworks: String? = null,
        @Query("with_watch_providers") withWatchProviders: String? = null,
        @Query("watch_region") watchRegion: String? = "US",
        @Query("certification_country") certificationCountry: String? = null,
        @Query("certification") certification: String? = null,
        @Query("first_air_date.gte") firstAirDateGte: String? = null,
        @Query("first_air_date.lte") firstAirDateLte: String? = null,
        @Query("vote_average.gte") voteAverageGte: Double? = null,
        @Query("sort_by") sortBy: String = "popularity.desc",
        @Query("with_original_language") withOriginalLanguage: String? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/now_playing")
    suspend fun getNowPlayingMovies(
        @Query("region") region: String = "US",
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/upcoming")
    suspend fun getUpcomingMovies(
        @Query("region") region: String = "US",
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/popular")
    suspend fun getPopularMovies(
        @Query("region") region: String = "US",
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("tv/popular")
    suspend fun getPopularTv(
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/top_rated")
    suspend fun getTopRatedMovies(
        @Query("region") region: String = "US",
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("tv/top_rated")
    suspend fun getTopRatedTv(
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("tv/on_the_air")
    suspend fun getOnTheAirTv(
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/{movie_id}/recommendations")
    suspend fun getMovieRecommendations(
        @Path("movie_id") movieId: Int,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("tv/{tv_id}/recommendations")
    suspend fun getTvRecommendations(
        @Path("tv_id") tvId: Int,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("movie/{movie_id}/videos")
    suspend fun getMovieVideos(
        @Path("movie_id") movieId: Int
    ): TmdbVideosResponseDto

    @GET("tv/{tv_id}/videos")
    suspend fun getTvVideos(
        @Path("tv_id") tvId: Int
    ): TmdbVideosResponseDto

    @GET("person/{person_id}")
    suspend fun getPersonDetails(
        @Path("person_id") personId: Int,
        @Query("append_to_response") appendToResponse: String = "combined_credits,external_ids"
    ): TmdbPersonDetailDto

    @GET("search/person")
    suspend fun searchPerson(
        @Query("query") query: String,
        @Query("include_adult") includeAdult: Boolean = false
    ): TmdbPersonSearchResponseDto
}

interface TmdbV3PagedSearchService {
    @GET("search/movie")
    suspend fun searchMoviePaged(
        @Query("query") query: String,
        @Query("year") year: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto

    @GET("search/tv")
    suspend fun searchTvPaged(
        @Query("query") query: String,
        @Query("first_air_date_year") firstAirDateYear: Int? = null,
        @Query("include_adult") includeAdult: Boolean = false,
        @Query("page") page: Int = 1
    ): TmdbSearchResponseDto
}

interface OmdbRetrofitService {
    @GET(".")
    suspend fun getByImdbId(
        @Query("i") imdbId: String,
        @Query("apikey") apiKey: String,
        @Query("plot") plot: String = "short"
    ): OmdbResponseDto

    @GET(".")
    suspend fun getEpisodeBySeriesImdbId(
        @Query("i") seriesImdbId: String,
        @Query("Season") season: Int,
        @Query("Episode") episode: Int,
        @Query("apikey") apiKey: String,
        @Query("plot") plot: String = "short"
    ): OmdbResponseDto
}

// ── Factory ─────────────────────────────────────────────────────────────────

object MetadataApiFactory {
    const val TMDB_BASE_URL = "https://api.themoviedb.org/3/"
    const val OMDB_BASE_URL = "https://www.omdbapi.com/"
    const val TMDB_IMG_W342 = "https://image.tmdb.org/t/p/w342"
    const val TMDB_IMG_W500 = "https://image.tmdb.org/t/p/w500"
    const val TMDB_IMG_W780 = "https://image.tmdb.org/t/p/w780"

    fun isTmdbBearerToken(key: String): Boolean {
        val trimmed = key.trim()
        return trimmed.contains(".") || trimmed.startsWith("eyJ") || trimmed.length > 48
    }

    fun isKeyConfigured(key: String): Boolean {
        val trimmed = key.trim()
        return trimmed.isNotBlank() && !trimmed.startsWith("MY_") && !trimmed.startsWith("YOUR_")
    }

    fun createMoshi(): Moshi = Moshi.Builder().build()

    fun createTmdbService(
        apiKeyProvider: () -> String = { BuildConfig.TMDB_API_KEY },
        baseUrl: String = TMDB_BASE_URL
    ): TmdbV3Service {
        return buildTmdbRetrofit(apiKeyProvider, baseUrl).create(TmdbV3Service::class.java)
    }

    fun createTmdbPagedSearchService(
        apiKeyProvider: () -> String = { BuildConfig.TMDB_API_KEY },
        baseUrl: String = TMDB_BASE_URL
    ): TmdbV3PagedSearchService =
        buildTmdbRetrofit(apiKeyProvider, baseUrl).create(TmdbV3PagedSearchService::class.java)

    private fun buildTmdbRetrofit(
        apiKeyProvider: () -> String,
        baseUrl: String
    ): Retrofit {
        val authInterceptor = Interceptor { chain ->
            val original = chain.request()
            val key = apiKeyProvider().trim()
            val builder = original.newBuilder().header("Accept", "application/json")
            if (isKeyConfigured(key)) {
                if (isTmdbBearerToken(key)) {
                    builder.header("Authorization", "Bearer $key")
                } else {
                    val newUrl = original.url.newBuilder()
                        .addQueryParameter("api_key", key)
                        .build()
                    builder.url(newUrl)
                }
            } else {
                TmdbDebugLogger.logWarn(
                    "TMDB API key not configured for ${original.method} ${TmdbDebugLogger.redactUrl(original.url)}"
                )
            }
            chain.proceed(builder.build())
        }
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .addInterceptor(authInterceptor)
            .addInterceptor(TmdbDebugHttpInterceptor())
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttp)
            .addConverterFactory(TmdbDebugMoshiConverterFactory(MoshiConverterFactory.create(createMoshi())))
            .build()
    }

    fun createOmdbService(baseUrl: String = OMDB_BASE_URL): OmdbRetrofitService {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(okHttp)
            .addConverterFactory(MoshiConverterFactory.create(createMoshi()))
            .build()
            .create(OmdbRetrofitService::class.java)
    }
}
