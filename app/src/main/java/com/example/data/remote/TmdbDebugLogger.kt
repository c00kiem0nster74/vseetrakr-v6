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
 * empty-result detection, and [com.example.data.repository.ResilientCuratedFallbackCatalog]
 * fallback activations.
 *
 * Guarantees that query parameter values, API keys, and Bearer/JWT tokens are redacted
 * before emitting to Logcat (`TMDB_DEBUG`) or mirroring warnings/errors to [DebugLogBuffer].
 */
object TmdbDebugLogger {
    const val TAG = "TMDB_DEBUG"
    private const val MAX_ERROR_BODY_CHARS = 240
    private const val MAX_PEEK_BYTES = 4096L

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
        DebugLogBuffer.add(TAG, "ERROR: $safe$suffix")
    }

    /**
     * Logs a completed TMDB HTTP call.
     * - 200 OK -> `Log.d` + empty `results` inspection (`Log.w` + `DebugLogBuffer` if empty).
     * - Non-200 -> `Log.e` (for 401/403/5xx) or `Log.w` (other non-200) with truncated error body,
     *   mirrored into `DebugLogBuffer`.
     */
    fun logHttpResponse(
        method: String,
        redactedUrl: String,
        statusCode: Int,
        elapsedMs: Long,
        bodyPreview: String? = null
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

        logDebug("$method $redactedUrl -> HTTP $statusCode (${elapsedMs}ms)")

        val emptyReason = detectEmptyResultsReason(bodyPreview)
        if (emptyReason != null) {
            logWarn("Empty $emptyReason for $method $redactedUrl (HTTP $statusCode, ${elapsedMs}ms)")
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

    internal fun detectEmptyResultsReason(bodyPreview: String?): String? {
        val trimmed = bodyPreview?.trim().orEmpty()
        if (!trimmed.startsWith("{")) return null
        return runCatching {
            val obj = JSONObject(trimmed)
            when {
                obj.has("results") -> {
                    val arr = obj.optJSONArray("results")
                    if (arr != null && arr.length() == 0) "results" else null
                }
                obj.has("movie_results") && obj.has("tv_results") -> {
                    val mv = obj.optJSONArray("movie_results")
                    val tv = obj.optJSONArray("tv_results")
                    if ((mv == null || mv.length() == 0) && (tv == null || tv.length() == 0)) {
                        "movie_results/tv_results"
                    } else null
                }
                else -> null
            }
        }.getOrNull()
    }

    internal fun peekBodySafely(response: Response): String? = runCatching {
        response.peekBody(MAX_PEEK_BYTES).string()
    }.getOrNull()
}

/**
 * OkHttp interceptor attached to TMDB HTTP clients (`MetadataApiFactory.createTmdbService`,
 * `TmdbApi`) that logs method, redacted URL, HTTP status code, elapsed ms, truncated error body,
 * empty `results` payloads, and network exceptions under tag `"TMDB_DEBUG"`.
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
 * and mirrored into [DebugLogBuffer] before propagating to callers.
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
                inner.convert(body)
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
