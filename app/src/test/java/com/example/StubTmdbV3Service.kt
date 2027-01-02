package com.example

import com.example.data.remote.TmdbEpisodeDto
import com.example.data.remote.TmdbFindResponseDto
import com.example.data.remote.TmdbMovieDetailDto
import com.example.data.remote.TmdbPersonDetailDto
import com.example.data.remote.TmdbPersonSearchResponseDto
import com.example.data.remote.TmdbReviewsResponseDto
import com.example.data.remote.TmdbSearchResponseDto
import com.example.data.remote.TmdbSeasonDetailDto
import com.example.data.remote.TmdbTvDetailDto
import com.example.data.remote.TmdbV3Service
import com.example.data.remote.TmdbVideosResponseDto

/**
 * Reusable test-only base implementation of [TmdbV3Service] providing empty default responses
 * so [TmdbV3Service] itself remains free of Kotlin interface default bodies (which Retrofit 2
 * would otherwise invoke instead of executing live HTTP calls).
 */
open class StubTmdbV3Service : TmdbV3Service {
    override suspend fun getMovieDetails(movieId: Int, appendToResponse: String): TmdbMovieDetailDto =
        TmdbMovieDetailDto(id = movieId)

    override suspend fun getTvDetails(tvId: Int, appendToResponse: String): TmdbTvDetailDto =
        TmdbTvDetailDto(id = tvId)

    override suspend fun getSeasonDetails(tvId: Int, seasonNumber: Int): TmdbSeasonDetailDto =
        TmdbSeasonDetailDto(seasonNumber = seasonNumber)

    override suspend fun getEpisodeDetails(
        tvId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        appendToResponse: String
    ): TmdbEpisodeDto = TmdbEpisodeDto(seasonNumber = seasonNumber, episodeNumber = episodeNumber)

    override suspend fun getTvReviews(tvId: Int, page: Int): TmdbReviewsResponseDto =
        TmdbReviewsResponseDto()

    override suspend fun getMovieReviews(movieId: Int, page: Int): TmdbReviewsResponseDto =
        TmdbReviewsResponseDto()

    override suspend fun findByExternalId(externalId: String, externalSource: String): TmdbFindResponseDto =
        TmdbFindResponseDto()

    override suspend fun searchMovie(query: String, year: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun searchTv(query: String, firstAirDateYear: Int?, includeAdult: Boolean): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun discoverMovies(
        withGenres: String?,
        withKeywords: String?,
        withCompanies: String?,
        primaryReleaseDateGte: String?,
        primaryReleaseDateLte: String?,
        voteAverageGte: Double?,
        voteCountGte: Int?,
        sortBy: String,
        region: String?,
        watchRegion: String?,
        withWatchMonetizationTypes: String?,
        withReleaseType: String?,
        withOriginalLanguage: String?,
        includeAdult: Boolean,
        page: Int
    ): TmdbSearchResponseDto = TmdbSearchResponseDto()

    override suspend fun discoverMoviesFiltered(
        withGenres: String?,
        withKeywords: String?,
        withWatchProviders: String?,
        watchRegion: String?,
        certificationCountry: String?,
        certification: String?,
        primaryReleaseDateGte: String?,
        primaryReleaseDateLte: String?,
        voteAverageGte: Double?,
        sortBy: String,
        withOriginalLanguage: String?,
        includeAdult: Boolean,
        page: Int
    ): TmdbSearchResponseDto = TmdbSearchResponseDto()

    override suspend fun discoverTv(
        withGenres: String?,
        withKeywords: String?,
        withNetworks: String?,
        withCompanies: String?,
        firstAirDateGte: String?,
        firstAirDateLte: String?,
        airDateGte: String?,
        airDateLte: String?,
        voteAverageGte: Double?,
        voteCountGte: Int?,
        sortBy: String,
        watchRegion: String?,
        withWatchMonetizationTypes: String?,
        withOriginalLanguage: String?,
        withStatus: String?,
        includeAdult: Boolean,
        page: Int
    ): TmdbSearchResponseDto = TmdbSearchResponseDto()

    override suspend fun discoverTvFiltered(
        withGenres: String?,
        withKeywords: String?,
        withNetworks: String?,
        withWatchProviders: String?,
        watchRegion: String?,
        certificationCountry: String?,
        certification: String?,
        firstAirDateGte: String?,
        firstAirDateLte: String?,
        voteAverageGte: Double?,
        sortBy: String,
        withOriginalLanguage: String?,
        includeAdult: Boolean,
        page: Int
    ): TmdbSearchResponseDto = TmdbSearchResponseDto()

    override suspend fun getNowPlayingMovies(region: String, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getUpcomingMovies(region: String, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getPopularMovies(region: String, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getPopularTv(page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getTopRatedMovies(region: String, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getTopRatedTv(page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getOnTheAirTv(page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getMovieRecommendations(movieId: Int, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getTvRecommendations(tvId: Int, page: Int): TmdbSearchResponseDto =
        TmdbSearchResponseDto()

    override suspend fun getMovieVideos(movieId: Int): TmdbVideosResponseDto =
        TmdbVideosResponseDto()

    override suspend fun getTvVideos(tvId: Int): TmdbVideosResponseDto =
        TmdbVideosResponseDto()

    override suspend fun getPersonDetails(personId: Int, appendToResponse: String): TmdbPersonDetailDto =
        TmdbPersonDetailDto(id = personId)

    override suspend fun searchPerson(query: String, includeAdult: Boolean): TmdbPersonSearchResponseDto =
        TmdbPersonSearchResponseDto()
}
