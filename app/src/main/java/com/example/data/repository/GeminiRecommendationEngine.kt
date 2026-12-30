package com.example.data.repository

import com.example.diagnostics.DebugLogBuffer
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Firebase AI Logic (Gemini) recommendation engine implementing [GeminiRecommendationProvider].
 *
 * Combines three user taste signals:
 *  1. Positively rated titles (3/4 "Liked it" and 4/4 "Loved it" on the 0–4 personal rating scale)
 *  2. Active profile Watchlist titles
 *  3. Previously watched titles (used as taste seeds only; strictly excluded from returned picks)
 *
 * Uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) with automatic failover to
 * `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, 35s timeout), streaming structured JSON via
 * `Schema.obj(...)` and `generateContentStream()`.
 */
class GeminiRecommendationEngine : GeminiRecommendationProvider {

    private data class CacheEntry(
        val expiresAtMs: Long,
        val suggestions: List<Triple<String, Int?, Boolean>>
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()

    override suspend fun suggestTitles(
        history: List<WatchHistorySeed>,
        mediaTypeFilter: String?,
        limit: Int
    ): List<Triple<String, Int?, Boolean>> {
        if (history.isEmpty() || limit <= 0) return emptyList()
        val safeLimit = limit.coerceIn(6, 36)
        val normalizedMedia = normalizeMediaFilter(mediaTypeFilter)
        val cacheKey = buildCacheKey(history, normalizedMedia, safeLimit)
        val now = System.currentTimeMillis()
        cache[cacheKey]?.takeIf { it.expiresAtMs > now }?.let { cached ->
            DebugLogBuffer.add(
                "GEMINI_REC",
                "Cache hit (${cached.suggestions.size} picks, media=${normalizedMedia ?: "all"})"
            )
            return cached.suggestions.take(safeLimit)
        }

        val prompt = buildRecommendationPrompt(
            history = history,
            mediaTypeFilter = normalizedMedia,
            limit = safeLimit
        )

        val rawJson = requestStructuredRecommendations(prompt)
        if (rawJson.isNullOrBlank()) {
            DebugLogBuffer.add(
                "CURATED_AUDIT",
                "GeminiRecommended returned empty payload (seeds=${history.size}, media=${normalizedMedia ?: "all"})"
            )
            return emptyList()
        }

        val excludedTitles = history
            .map { it.title.trim().lowercase(Locale.US) }
            .filter { it.isNotBlank() }
            .toSet()

        val parsed = parseGeminiRecommendationsJson(
            rawJson = rawJson,
            mediaTypeFilter = normalizedMedia,
            limit = safeLimit,
            excludedTitlesLower = excludedTitles
        )
        if (parsed.isNotEmpty()) {
            cache[cacheKey] = CacheEntry(
                expiresAtMs = now + CACHE_TTL_MS,
                suggestions = parsed
            )
        }
        DebugLogBuffer.add(
            "GEMINI_REC",
            "Parsed ${parsed.size} Gemini recommendations (seeds=${history.size}, media=${normalizedMedia ?: "all"})"
        )
        return parsed
    }

    private suspend fun requestStructuredRecommendations(prompt: String): String? {
        val jsonSchema = buildResponseSchema()
        val attempts = listOf(
            Triple(PRIMARY_MODEL, ThinkingLevel.LOW, PRIMARY_TIMEOUT_MS),
            Triple(FALLBACK_MODEL, ThinkingLevel.MINIMAL, FALLBACK_TIMEOUT_MS)
        )

        for ((modelName, level, timeoutMs) in attempts) {
            try {
                val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                    modelName = modelName,
                    generationConfig = generationConfig {
                        responseMimeType = "application/json"
                        responseSchema = jsonSchema
                        temperature = 0.6f
                        thinkingConfig = thinkingConfig {
                            thinkingLevel = level
                        }
                    }
                )
                val fullText = withTimeout(timeoutMs) {
                    val sb = StringBuilder()
                    model.generateContentStream(prompt).collect { chunk ->
                        chunk.text?.let { sb.append(it) }
                    }
                    sb.toString().trim()
                }
                if (fullText.isNotBlank()) {
                    DebugLogBuffer.add(
                        "GEMINI_REC",
                        "Model $modelName succeeded (${fullText.length} chars)"
                    )
                    return fullText
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                DebugLogBuffer.add(
                    "GEMINI_REC",
                    "Model $modelName failed: ${t.javaClass.simpleName}: ${t.message?.take(120).orEmpty()}"
                )
            }
        }
        return null
    }

    private fun buildResponseSchema(): Schema = Schema.obj(
        properties = mapOf(
            "recommendations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Official English title of the TV show or movie"),
                        "year" to Schema.integer(description = "Release or premiere 4-digit year"),
                        "mediaType" to Schema.enumeration(
                            values = listOf("show", "movie"),
                            description = "Whether the title is a TV show or movie"
                        )
                    ),
                    optionalProperties = listOf("year")
                ),
                description = "Personalized list of recommended English-language titles"
            )
        )
    )

    companion object {
        const val PRIMARY_MODEL = "gemini-4-hydrogen"
        const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val CACHE_TTL_MS = 15L * 60L * 1000L

        internal fun normalizeMediaFilter(mediaTypeFilter: String?): String? = when (mediaTypeFilter?.trim()?.lowercase(Locale.US)) {
            "show", "shows", "tv" -> "show"
            "movie", "movies" -> "movie"
            else -> null
        }

        private fun buildCacheKey(
            history: List<WatchHistorySeed>,
            mediaTypeFilter: String?,
            limit: Int
        ): String {
            val topSig = history.take(24).joinToString(",") {
                "${if (it.isShow) "s" else "m"}:${it.tmdbId}:${it.sourceCategory}:${it.personalRating ?: 0}"
            }
            return "${mediaTypeFilter ?: "all"}|$limit|${topSig.hashCode()}"
        }

        /**
         * Builds the structured Gemini prompt combining rated (3/4 & 4/4), watchlist, and watched seeds.
         * Pure function for deterministic JVM verification.
         */
        fun buildRecommendationPrompt(
            history: List<WatchHistorySeed>,
            mediaTypeFilter: String?,
            limit: Int
        ): String {
            val normalizedMedia = normalizeMediaFilter(mediaTypeFilter)
            val ratedSeeds = history
                .filter { (it.personalRating ?: 0) >= 3 || it.sourceCategory.equals("rated", ignoreCase = true) }
                .take(15)
            val watchlistSeeds = history
                .filter { it.sourceCategory.equals("watchlist", ignoreCase = true) }
                .take(15)
            val watchedSeeds = history
                .filter {
                    it.sourceCategory.equals("watched", ignoreCase = true) &&
                        (it.personalRating ?: 0) < 3
                }
                .take(15)

            val mediaInstruction = when (normalizedMedia) {
                "show" -> "Recommend ONLY TV shows (mediaType = \"show\")."
                "movie" -> "Recommend ONLY movies (mediaType = \"movie\")."
                else -> "Recommend a balanced mix of TV shows (\"show\") and movies (\"movie\")."
            }

            fun formatSeedLine(seed: WatchHistorySeed): String {
                val typeLabel = if (seed.isShow) "TV Show" else "Movie"
                val ratingTag = seed.personalRating?.takeIf { it >= 3 }?.let { " [Rated $it/4]" }.orEmpty()
                val genreTag = seed.genres.take(2).takeIf { it.isNotEmpty() }
                    ?.joinToString(", ")?.let { " ($it)" }.orEmpty()
                return "- ${seed.title} ($typeLabel)$ratingTag$genreTag"
            }

            return buildString {
                appendLine("You are an expert TV and movie curator for an English-language streaming catalog.")
                appendLine(mediaInstruction)
                appendLine("Return up to $limit high-quality, widely recognized English-language recommendations in JSON.")
                appendLine("NEVER recommend any title already listed in the user's Rated, Watchlist, or Previously Watched seeds below.")
                appendLine()
                if (ratedSeeds.isNotEmpty()) {
                    appendLine("HIGHLY RATED BY USER (3/4 Liked or 4/4 Loved — highest taste priority):")
                    ratedSeeds.forEach { appendLine(formatSeedLine(it)) }
                    appendLine()
                }
                if (watchlistSeeds.isNotEmpty()) {
                    appendLine("ON USER'S WATCHLIST (strong current interest):")
                    watchlistSeeds.forEach { appendLine(formatSeedLine(it)) }
                    appendLine()
                }
                if (watchedSeeds.isNotEmpty()) {
                    appendLine("PREVIOUSLY WATCHED (taste context only — do NOT recommend these again):")
                    watchedSeeds.forEach { appendLine(formatSeedLine(it)) }
                    appendLine()
                }
                appendLine("Prioritize critically acclaimed and audience-favorite matches that share tone, themes, creators, or storytelling quality.")
            }
        }

        /**
         * Parses Gemini structured JSON output into deduplicated `(title, year, isShow)` triples.
         * Handles fenced markdown blocks and gracefully skips malformed entries.
         */
        fun parseGeminiRecommendationsJson(
            rawJson: String,
            mediaTypeFilter: String? = null,
            limit: Int = 24,
            excludedTitlesLower: Set<String> = emptySet()
        ): List<Triple<String, Int?, Boolean>> {
            val cleaned = rawJson.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            if (cleaned.isBlank()) return emptyList()

            val normalizedMedia = normalizeMediaFilter(mediaTypeFilter)
            val array: JSONArray = runCatching {
                when {
                    cleaned.startsWith("{") -> JSONObject(cleaned).optJSONArray("recommendations") ?: JSONArray()
                    cleaned.startsWith("[") -> JSONArray(cleaned)
                    else -> {
                        val firstBrace = cleaned.indexOf('{')
                        val lastBrace = cleaned.lastIndexOf('}')
                        if (firstBrace in 0 until lastBrace) {
                            JSONObject(cleaned.substring(firstBrace, lastBrace + 1))
                                .optJSONArray("recommendations") ?: JSONArray()
                        } else {
                            JSONArray()
                        }
                    }
                }
            }.getOrDefault(JSONArray())

            val seen = HashSet<String>()
            val results = ArrayList<Triple<String, Int?, Boolean>>()
            for (i in 0 until array.length()) {
                if (results.size >= limit) break
                val obj = array.optJSONObject(i) ?: continue
                val title = obj.optString("title", "").trim()
                if (title.isBlank()) continue
                val lowerTitle = title.lowercase(Locale.US)
                if (lowerTitle in excludedTitlesLower) continue

                val rawType = obj.optString("mediaType", obj.optString("type", "")).trim().lowercase(Locale.US)
                val isShow = when (rawType) {
                    "show", "tv", "series" -> true
                    "movie", "film" -> false
                    else -> normalizedMedia == "show"
                }
                if (normalizedMedia == "show" && !isShow) continue
                if (normalizedMedia == "movie" && isShow) continue

                val year = obj.optInt("year", 0).takeIf { it in 1920..2035 }
                val dedupeKey = "${if (isShow) "show" else "movie"}:$lowerTitle"
                if (seen.add(dedupeKey)) {
                    results.add(Triple(title, year, isShow))
                }
            }
            return results
        }
    }
}
