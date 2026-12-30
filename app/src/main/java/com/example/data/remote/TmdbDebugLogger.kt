package com.example.data.remote

import android.util.Log
import com.example.diagnostics.DebugLogBuffer
import com.example.diagnostics.DiagnosticLogExporter
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.RequestBody
import okhttp3.Response
import okhttp3.ResponseBody
import org.json.JSONObject
import retrofit2.Converter
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import java.lang.reflect.Type

/**
 * Centralized diagnostic logger for all TMDB HTTP traffic, Moshi/JSON deserialization,
 * result-count inspection, empty-result detection, and
 * [com.example.data.repository.ResilientCuratedFallbackCatalog] fallback activations.
 *
 * Guarantees that query parameter values, API keys, and Bearer/JWT tokens are redacted
 * before emitting to Logcat (`TMDB_DEBUG`) or mirroring warnings/errors to [DebugLogBuffer].
 */
object TmdbDebugLogger {
    const val TAG = "TMDB_DEBUG"
    private const val MAX_ERROR_BODY_CHARS = 240
    private const val MAX_PEEK_BYTES = 65_536L

    private val JWT_REGEX = Regex("eyJ[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}\\.[A-Za-z0-9_\\-]{8,}")
    private val SENSITIVE_KV_REGEX = Regex(
        "(?i)(api_key|token|access_token|refresh_token|session_id|request_token|authorization)=([^&\\s]+)"
    )

    fun redactText(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        return DiagnosticLogExporter.redactSensitiveData(raw)
            .replace(JWT_REGEX, "[REDACTED_JWT]")
            .replace(SENSITIVE_KV_REGEX, "$1=[REDACTED]")
    }

    /**
     * Returns `scheme://host[:port]/path` with all query parameter values redacted
     * (`param=[REDACTED]`) and any token patterns scrubbed from path segments.
     */
    fun redactUrl(url: HttpUrl): String {
        val base = buildString {
            append(url.scheme)
            append("://")
            append(url.host)
            val defaultPort = (url.scheme == "https" && url.port == 443) || (url.scheme == "http" && url.port == 80)
            if (!defaultPort) {
                append(':')
                append(url.port)
            }
            append(url.encodedPath)
        }
        val redactedBase = redactText(base)
        if (url.querySize == 0) return redactedBase
        val redactedParams = (0 until url.querySize).joinToString("&") { idx ->
            "${url.queryParameterName(idx)}=[REDACTED]"
        }
        return "$redactedBase?$redactedParams"
    }

    fun redactUrlString(rawUrl: String): String {
        val parsed = rawUrl.toHttpUrlOrNull()
        if (parsed != null) return redactUrl(parsed)
        val withoutQuery = rawUrl.substringBefore('?')
        return if (rawUrl.contains('?')) {
            "${redactText(withoutQuery)}?[REDACTED]"
        } else {
            redactText(rawUrl)
        }
    }

    fun truncateAndRedactBody(raw: String?, maxChars: Int = MAX_ERROR_BODY_CHARS): String {
        if (raw.isNullOrBlank()) return "<empty>"
        val normalized = redactText(raw)
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
        return if (normalized.length <= maxChars) normalized else normalized.take(maxChars) + "…"
    }

    fun logDebug(message: String) {
        val safe = redactText(message)
        runCatching { Log.d(TAG, safe) }
    }

    fun logWarn(message: String) {
        val safe = redactText(message)
        runCatching { Log.w(TAG, safe) }
        DebugLogBuffer.add(TAG, "WARN: $safe")
    }

    fun logError(message: String, throwable: Throwable? = null) {
        val safe = redactText(message)
        runCatching {
            if (throwable != null) Log.e(TAG, safe, throwable) else Log.e(TAG, safe)
        }
        val suffix = throwable?.let {
            " (${it.javaClass.simpleName}: ${redactText(it.message).ifBlank { "no message" }})"
        }.orEmpty()
        DebugLogBuffer.add(TAG, "ERROR: $safe$suffix", bridgeToErrorLog = false)
        com.example.diagnostics.ErrorLogStore.recordError(
            category = TAG,
            message = safe,
            throwable = throwable
        )
    }

    /**
     * Logs a completed TMDB HTTP call including method, redacted URL, HTTP status code,
     * elapsed ms, and result count (when available from JSON body).
     * - 200 OK -> `Log.d` with `results=<N>` + empty `results` warning (`Log.w` + `DebugLogBuffer`).
     * - Non-200 -> `Log.e` (401/403/5xx) or `Log.w` (other non-200) with truncated error body,
     *   mirrored into `DebugLogBuffer`.
     */
    fun logHttpResponse(
        method: String,
        redactedUrl: String,
        statusCode: Int,
        elapsedMs: Long,
        bodyPreview: String? = null,
        explicitResultCount: Int? = null
    ) {
        if (statusCode != 200) {
            val truncatedBody = truncateAndRedactBody(bodyPreview)
            val msg = "$method $redactedUrl -> HTTP $statusCode (${elapsedMs}ms) body=$truncatedBody"
            if (statusCode >= 500 || statusCode == 401 || statusCode == 403) {
                logError(msg)
            } else {
                logWarn(msg)
            }
            return
        }

        val inspection = inspectResultCount(bodyPreview)
        val count = explicitResultCount ?: inspection?.count
        val countSuffix = if (count != null) " results=$count" else ""
        logDebug("$method $redactedUrl -> HTTP $statusCode (${elapsedMs}ms)$countSuffix")

        if (inspection != null && inspection.count == 0) {
            logWarn("Empty ${inspection.fieldName} for $method $redactedUrl (HTTP $statusCode, ${elapsedMs}ms)")
        } else if (explicitResultCount == 0) {
            logWarn("Empty results for $method $redactedUrl (HTTP $statusCode, ${elapsedMs}ms)")
        }
    }

    fun logHttpFailure(
        method: String,
        redactedUrl: String,
        elapsedMs: Long,
        throwable: Throwable
    ) {
        val detail = redactText(throwable.message).ifBlank { "no message" }
        logError(
            "$method $redactedUrl FAILED (${elapsedMs}ms): ${throwable.javaClass.simpleName}: $detail",
            throwable
        )
    }

    fun logParseException(contextLabel: String, throwable: Throwable) {
        val detail = redactText(throwable.message).ifBlank { "no message" }
        logError(
            "JSON/Moshi parse exception [$contextLabel]: ${throwable.javaClass.simpleName}: $detail",
            throwable
        )
    }

    fun logEmptyResults(contextLabel: String, detail: String = "") {
        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
        logWarn("Empty results [$contextLabel]$suffix")
    }

    fun logFallbackToCuratedCatalog(
        caller: String,
        reason: String,
        itemCount: Int = -1
    ) {
        val countSuffix = if (itemCount >= 0) ", returning $itemCount fallback items" else ""
        logWarn("Fallback to ResilientCuratedFallbackCatalog [$caller]: reason=$reason$countSuffix")
    }

    fun logComingSoonFilter(
        caller: String,
        rawCount: Int,
        filteredCount: Int,
        keptUnfiltered: Boolean,
        retainedCacheCount: Int = 0
    ) {
        val summary = "ComingSoon [$caller]: raw=$rawCount, postFilter=$filteredCount"
        when {
            keptUnfiltered -> logWarn("$summary -> filter emptied non-empty response; keeping $rawCount unfiltered upcoming items")
            retainedCacheCount > 0 -> logWarn("$summary -> empty response; retaining $retainedCacheCount cached items")
            rawCount == 0 -> logWarn("$summary -> upstream returned 0 upcoming items")
            rawCount > 0 && filteredCount == 0 -> logWarn("$summary -> strict filter excluded all $rawCount items")
            else -> logDebug(summary)
        }
    }

    fun logEnglishAudioFilter(
        caller: String,
        totalCount: Int,
        keptCount: Int,
        droppedCount: Int,
        retainedFallback: Boolean = false
    ) {
        val summary = "EnglishAudioFilter [$caller]: total=$totalCount, kept=$keptCount, dropped=$droppedCount"
        when {
            retainedFallback -> logWarn("$summary -> filter would empty non-empty list; retaining $totalCount fallback items")
            droppedCount > 0 -> logWarn(summary)
            else -> logDebug(summary)
        }
    }

    internal data class ResultInspection(val fieldName: String, val count: Int)

    internal fun inspectResultCount(bodyPreview: String?): ResultInspection? {
        val trimmed = bodyPreview?.trim().orEmpty()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = JSONObject(trimmed)
            when {
                obj.has("results") -> {
                    val arr = obj.optJSONArray("results")
                    if (arr != null) ResultInspection("results", arr.length()) else null
                }
                obj.has("movie_results") || obj.has("tv_results") -> {
                    val mv = obj.optJSONArray("movie_results")?.length() ?: 0
                    val tv = obj.optJSONArray("tv_results")?.length() ?: 0
                    ResultInspection("movie_results/tv_results", mv + tv)
                }
                obj.has("episodes") -> {
                    val eps = obj.optJSONArray("episodes")
                    if (eps != null) ResultInspection("episodes", eps.length()) else null
                }
                else -> null
            }
        }.getOrNull()
    }

    internal fun extractParsedResultCount(parsed: Any?): Int? = when (parsed) {
        is TmdbSearchResponseDto -> parsed.results.size
        is TmdbFindResponseDto -> parsed.movieResults.size + parsed.tvResults.size
        is TmdbReviewsResponseDto -> parsed.results.size
        is TmdbVideosResponseDto -> parsed.results.size
        is TmdbSeasonDetailDto -> parsed.episodes.size
        is TmdbPersonSearchResponseDto -> parsed.results.size
        else -> null
    }

    internal fun peekBodySafely(response: Response): String? = runCatching {
        response.peekBody(MAX_PEEK_BYTES).string()
    }.getOrNull()
}

/**
 * OkHttp interceptor attached to TMDB HTTP clients (`MetadataApiFactory.createTmdbService`,
 * `TmdbApi`) that logs method, redacted URL, HTTP status code, elapsed ms, result count,
 * truncated error body, empty `results` payloads, and network exceptions under tag `"TMDB_DEBUG"`.
 */
class TmdbDebugHttpInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val method = request.method
        val redactedUrl = TmdbDebugLogger.redactUrl(request.url)
        val startNs = System.nanoTime()

        return try {
            val response = chain.proceed(request)
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            val preview = TmdbDebugLogger.peekBodySafely(response)
            TmdbDebugLogger.logHttpResponse(
                method = method,
                redactedUrl = redactedUrl,
                statusCode = response.code,
                elapsedMs = elapsedMs,
                bodyPreview = preview
            )
            response
        } catch (t: Throwable) {
            val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)
            TmdbDebugLogger.logHttpFailure(
                method = method,
                redactedUrl = redactedUrl,
                elapsedMs = elapsedMs,
                throwable = t
            )
            throw t
        }
    }
}

/**
 * Wraps [MoshiConverterFactory] for TMDB Retrofit services so any Moshi `JsonDataException`,
 * `JsonEncodingException`, or unexpected deserialization failure is logged to `"TMDB_DEBUG"`
 * and mirrored into [DebugLogBuffer] before propagating to callers, while also logging exact
 * parsed result counts for large responses.
 */
class TmdbDebugMoshiConverterFactory(
    private val delegate: MoshiConverterFactory
) : Converter.Factory() {

    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit
    ): Converter<ResponseBody, *>? {
        val inner = delegate.responseBodyConverter(type, annotations, retrofit) ?: return null
        return Converter<ResponseBody, Any?> { body ->
            try {
                val parsed = inner.convert(body)
                val count = TmdbDebugLogger.extractParsedResultCount(parsed)
                if (count != null) {
                    TmdbDebugLogger.logDebug("Moshi decoded ${type.typeName.substringAfterLast('.')} -> results=$count")
                }
                parsed
            } catch (t: Throwable) {
                TmdbDebugLogger.logParseException(type.toString(), t)
                throw t
            }
        }
    }

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<out Annotation>,
        methodAnnotations: Array<out Annotation>,
        retrofit: Retrofit
    ): Converter<*, RequestBody>? =
        delegate.requestBodyConverter(type, parameterAnnotations, methodAnnotations, retrofit)
}
