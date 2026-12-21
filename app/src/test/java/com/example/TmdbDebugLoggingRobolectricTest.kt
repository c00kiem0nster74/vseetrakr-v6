package com.example

import com.example.data.remote.MetadataApiFactory
import com.example.data.remote.TmdbDebugHttpInterceptor
import com.example.data.remote.TmdbDebugLogger
import com.example.data.remote.TmdbDebugMoshiConverterFactory
import com.example.data.remote.TmdbV3Service
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.ResilientCuratedFallbackCatalog
import com.example.diagnostics.DebugLogBuffer
import com.example.ember.HomeRailConfigItem
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TmdbDebugLoggingRobolectricTest {

    @Before
    fun setUp() {
        DebugLogBuffer.clear()
    }

    @Test
    fun urlAndTokenRedaction_scrubsQueryParamValuesAndBearerTokens() {
        val rawUrl = "https://api.themoviedb.org/3/discover/tv?air_date.gte=2026-12-21&api_key=SECRET_API_KEY_999&query=Severance".toHttpUrl()
        val redacted = TmdbDebugLogger.redactUrl(rawUrl)

        assertTrue(redacted.startsWith("https://api.themoviedb.org/3/discover/tv?"))
        assertTrue(redacted.contains("air_date.gte=[REDACTED]"))
        assertTrue(redacted.contains("api_key=[REDACTED]"))
        assertTrue(redacted.contains("query=[REDACTED]"))
        assertFalse(redacted.contains("SECRET_API_KEY_999"))
        assertFalse(redacted.contains("Severance"))

        val redactedErr = TmdbDebugLogger.truncateAndRedactBody(
            "Unauthorized Bearer eyJhbGciOiJIUzI1NiJ9.payloadpayload.signaturesig api_key=abc123456"
        )
        assertFalse(redactedErr.contains("eyJhbGci"))
        assertFalse(redactedErr.contains("abc123456"))
        assertTrue(redactedErr.contains("[REDACTED]"))
    }

    @Test
    fun httpInterceptor_logsNon200WithTruncatedRedactedBody_toDebugLogBuffer() {
        val longErrorBody = """{"status_code":7,"status_message":"Invalid API key: Bearer eyJhbGciOiJIUzI1NiJ9.secretpayload.secretsignature ${"x".repeat(400)}"}"""
        val fakeResponder = Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(401)
                .message("Unauthorized")
                .body(longErrorBody.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(TmdbDebugHttpInterceptor())
            .addInterceptor(fakeResponder)
            .build()

        val req = Request.Builder()
            .url("https://api.themoviedb.org/3/movie/popular?api_key=SUPER_SECRET_KEY&region=US")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            assertEquals(401, resp.code)
        }

        val logs = DebugLogBuffer.snapshotEntries(TmdbDebugLogger.TAG)
        assertTrue("Expected TMDB_DEBUG error entry in DebugLogBuffer", logs.isNotEmpty())
        val entry = logs.last().message
        assertTrue(entry.contains("GET https://api.themoviedb.org/3/movie/popular?api_key=[REDACTED]&region=[REDACTED]"))
        assertTrue(entry.contains("HTTP 401"))
        assertTrue(entry.contains("ms)"))
        assertTrue(entry.contains("body="))
        assertTrue(entry.contains("…"))
        assertFalse(entry.contains("SUPER_SECRET_KEY"))
        assertFalse(entry.contains("secretpayload"))
    }

    @Test
    fun httpInterceptor_logsEmptyResultsWarning_toDebugLogBuffer() {
        val emptyPayload = """{"page":1,"results":[],"total_pages":0,"total_results":0}"""
        val fakeResponder = Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(emptyPayload.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val client = OkHttpClient.Builder()
            .addInterceptor(TmdbDebugHttpInterceptor())
            .addInterceptor(fakeResponder)
            .build()

        val req = Request.Builder()
            .url("https://api.themoviedb.org/3/discover/tv?air_date.gte=2026-12-21&api_key=KEY123")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            assertEquals(200, resp.code)
            // Verify response body is still fully readable after peekBody
            assertEquals(emptyPayload, resp.body?.string())
        }

        val logs = DebugLogBuffer.snapshotEntries(TmdbDebugLogger.TAG)
        assertTrue("Expected empty results warning in DebugLogBuffer", logs.any {
            it.message.contains("Empty results") &&
                it.message.contains("GET https://api.themoviedb.org/3/discover/tv?air_date.gte=[REDACTED]&api_key=[REDACTED]") &&
                !it.message.contains("KEY123")
        })
    }

    @Test
    fun moshiConverterWrapper_logsParseException_toDebugLogBuffer() {
        val malformedJson = """{"page":1,"results":"not-an-array"}"""
        val fakeResponder = Interceptor { chain ->
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .body(malformedJson.toResponseBody("application/json".toMediaType()))
                .build()
        }
        val okHttp = OkHttpClient.Builder()
            .addInterceptor(TmdbDebugHttpInterceptor())
            .addInterceptor(fakeResponder)
            .build()
        val service = Retrofit.Builder()
            .baseUrl(MetadataApiFactory.TMDB_BASE_URL)
            .client(okHttp)
            .addConverterFactory(
                TmdbDebugMoshiConverterFactory(MoshiConverterFactory.create(MetadataApiFactory.createMoshi()))
            )
            .build()
            .create(TmdbV3Service::class.java)

        val result = runCatching { runBlocking { service.searchMovie(query = "Inception") } }
        assertTrue("Malformed JSON should propagate Moshi exception", result.isFailure)

        val logs = DebugLogBuffer.snapshotEntries(TmdbDebugLogger.TAG)
        assertTrue("Expected Moshi parse exception logged to DebugLogBuffer", logs.any {
            it.message.contains("JSON/Moshi parse exception")
        })
    }

    @Test
    fun resilientCuratedFallbackCatalog_logsFallbackBeforeReturningData() {
        val railItems = ResilientCuratedFallbackCatalog.forRail(
            railId = HomeRailConfigItem.BUILTIN_POPULAR_TV,
            mediaType = "show"
        )
        assertTrue(railItems.isNotEmpty())

        val discoverItems = ResilientCuratedFallbackCatalog.forDiscoverCategory(
            category = DiscoverCategory.COMING_SOON,
            mediaType = "movie"
        )
        assertTrue(discoverItems.isNotEmpty())

        val calendarEntries = ResilientCuratedFallbackCatalog.calendarWeekFallback(
            weekStartIso = "2026-12-21",
            includeMovies = true,
            todayIso = "2026-12-21",
            fallbackReason = "tmdb_api_key_unconfigured"
        )
        assertTrue(calendarEntries.isNotEmpty())

        val logs = DebugLogBuffer.snapshotEntries(TmdbDebugLogger.TAG)
        assertTrue(logs.any { it.message.contains("Fallback to ResilientCuratedFallbackCatalog") && it.message.contains("forRail") })
        assertTrue(logs.any { it.message.contains("Fallback to ResilientCuratedFallbackCatalog") && it.message.contains("forDiscoverCategory") })
        assertTrue(logs.any { it.message.contains("Fallback to ResilientCuratedFallbackCatalog") && it.message.contains("calendarWeekFallback") && it.message.contains("tmdb_api_key_unconfigured") })
    }
}
