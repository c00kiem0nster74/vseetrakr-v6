package com.example.data.remote

import com.example.model.MediaType
import org.json.JSONArray
import org.json.JSONObject

data class ImportedWatchlistCandidate(
    val title: String,
    val mediaType: MediaType,
    val releaseYear: Int = 0,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val overview: String = "",
    val posterUrl: String? = null
)

data class ImportedWatchlistBatch(
    val sourceName: String,
    val listName: String,
    val items: List<ImportedWatchlistCandidate>
)

object WatchlistImporter {

    fun parseNaboExport(rawText: String, fileName: String = "Nabo Export"): List<ImportedWatchlistBatch> {
        val trimmed = rawText.trim().removePrefix("\uFEFF")
        if (trimmed.isEmpty()) return emptyList()
        val fallbackList = fileName.substringBeforeLast(".").ifBlank { "Nabo Watchlist" }
        return if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
            parseJsonExport(trimmed, sourceName = "Nabo", defaultListName = fallbackList)
        } else {
            parseCsv(trimmed, sourceName = "Nabo", defaultListName = fallbackList)
        }
    }

    fun parseCsv(
        rawText: String,
        sourceName: String = "CSV",
        defaultListName: String = "Imported CSV Watchlist"
    ): List<ImportedWatchlistBatch> {
        val cleaned = rawText.trim().removePrefix("\uFEFF")
        if (cleaned.isEmpty()) return emptyList()
        val rows = parseCsvRows(cleaned)
        if (rows.isEmpty()) return emptyList()

        val firstRowLower = rows.first().map { it.trim().lowercase() }
        val hasHeader = firstRowLower.any { col ->
            col in setOf(
                "title", "name", "show", "movie",
                "imdb_id", "imdb id", "imdb", "const",
                "tmdb_id", "tmdb id", "tmdb",
                "type", "media_type", "media type"
            )
        }

        val headerIndex: Map<String, Int>
        val dataRows: List<List<String>>
        if (hasHeader) {
            headerIndex = firstRowLower.withIndex().associate { it.value to it.index }
            dataRows = rows.drop(1)
        } else {
            headerIndex = mapOf("title" to 0, "type" to 1, "year" to 2)
            dataRows = rows
        }

        fun List<String>.col(vararg keys: String): String {
            for (k in keys) {
                val idx = headerIndex[k]
                if (idx != null && idx in indices) {
                    val v = this[idx].trim()
                    if (v.isNotEmpty()) return v
                }
            }
            return ""
        }

        val grouped = LinkedHashMap<String, MutableList<ImportedWatchlistCandidate>>()
        for (row in dataRows) {
            if (row.all { it.isBlank() }) continue
            val title = row.col("title", "name", "movie", "show", "item", "original_title", "original title")
            val imdbId = normalizeImdbId(row.col("imdb_id", "imdb id", "imdb", "const", "imdbid"))
            val tmdbId = row.col("tmdb_id", "tmdb id", "tmdb", "tmdbid").toIntOrNull() ?: 0
            val traktId = row.col("trakt_id", "trakt id", "trakt", "traktid").toIntOrNull() ?: 0
            if (title.isBlank() && imdbId.isBlank() && tmdbId <= 0) continue

            val rawType = row.col("type", "media_type", "media type", "mediatype", "title type", "category", "kind")
            val mediaType = inferMediaType(rawType)
            val year = row.col("year", "release_year", "release year", "releaseyear", "released")
                .take(4)
                .toIntOrNull() ?: 0
            val listName = row.col("watchlist", "list", "list_name", "list name", "listname", "collection")
                .ifBlank { defaultListName }

            val candidate = ImportedWatchlistCandidate(
                title = title.ifBlank { imdbId.ifBlank { "TMDB #$tmdbId" } },
                mediaType = mediaType,
                releaseYear = year,
                tmdbId = tmdbId,
                traktId = traktId,
                imdbId = imdbId
            )
            grouped.getOrPut(listName) { mutableListOf() }.add(candidate)
        }

        return grouped.mapNotNull { (listName, items) ->
            val deduped = deduplicateCandidates(items)
            if (deduped.isEmpty()) null else ImportedWatchlistBatch(sourceName, listName, deduped)
        }
    }

    fun parseJsonExport(
        rawJson: String,
        sourceName: String = "Nabo",
        defaultListName: String = "Imported Watchlist"
    ): List<ImportedWatchlistBatch> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyList()
        val batches = mutableListOf<ImportedWatchlistBatch>()

        try {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                val items = extractCandidatesFromArray(arr, null)
                if (items.isNotEmpty()) {
                    batches.add(ImportedWatchlistBatch(sourceName, defaultListName, deduplicateCandidates(items)))
                }
            } else if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)

                // Named watchlists / lists array (e.g. Nabo export with multiple lists)
                val listsArr = root.optJSONArray("watchlists") ?: root.optJSONArray("lists")
                if (listsArr != null) {
                    for (i in 0 until listsArr.length()) {
                        val listObj = listsArr.optJSONObject(i) ?: continue
                        val listName = listObj.optString("name")
                            .ifBlank { listObj.optString("title") }
                            .ifBlank { "$defaultListName ${i + 1}" }
                        val itemsArr = listObj.optJSONArray("items")
                            ?: listObj.optJSONArray("entries")
                            ?: listObj.optJSONArray("titles")
                            ?: continue
                        val items = extractCandidatesFromArray(itemsArr, null)
                        if (items.isNotEmpty()) {
                            batches.add(ImportedWatchlistBatch(sourceName, listName, deduplicateCandidates(items)))
                        }
                    }
                }

                // Single watchlist / library / movies / shows arrays
                val flatItems = mutableListOf<ImportedWatchlistCandidate>()
                root.optJSONArray("watchlist")?.let { flatItems += extractCandidatesFromArray(it, null) }
                root.optJSONArray("library")?.let { flatItems += extractCandidatesFromArray(it, null) }
                root.optJSONArray("items")?.let { flatItems += extractCandidatesFromArray(it, null) }
                root.optJSONArray("movies")?.let { flatItems += extractCandidatesFromArray(it, MediaType.MOVIE) }
                root.optJSONArray("shows")?.let { flatItems += extractCandidatesFromArray(it, MediaType.SHOW) }
                root.optJSONArray("tv")?.let { flatItems += extractCandidatesFromArray(it, MediaType.SHOW) }
                root.optJSONArray("series")?.let { flatItems += extractCandidatesFromArray(it, MediaType.SHOW) }

                if (flatItems.isNotEmpty()) {
                    batches.add(ImportedWatchlistBatch(sourceName, defaultListName, deduplicateCandidates(flatItems)))
                }
            }
        } catch (_: Exception) {
            return emptyList()
        }
        return batches
    }

    fun parseTraktItemsArray(
        rawJson: String,
        listName: String
    ): ImportedWatchlistBatch? {
        return try {
            val arr = JSONArray(rawJson)
            val items = extractCandidatesFromArray(arr, null)
            val deduped = deduplicateCandidates(items)
            if (deduped.isEmpty()) null else ImportedWatchlistBatch("Trakt", listName, deduped)
        } catch (_: Exception) {
            null
        }
    }

    private fun extractCandidatesFromArray(
        arr: JSONArray,
        forcedType: MediaType?
    ): List<ImportedWatchlistCandidate> {
        val result = mutableListOf<ImportedWatchlistCandidate>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val nestedMovie = obj.optJSONObject("movie")
            val nestedShow = obj.optJSONObject("show")
            val core = nestedMovie ?: nestedShow ?: obj

            val type = forcedType ?: when {
                nestedShow != null -> MediaType.SHOW
                nestedMovie != null -> MediaType.MOVIE
                else -> inferMediaType(
                    obj.optString("type")
                        .ifBlank { obj.optString("media_type") }
                        .ifBlank { core.optString("type") }
                        .ifBlank { core.optString("media_type") }
                )
            }

            val ids = core.optJSONObject("ids")
            val tmdbId = ids?.optInt("tmdb", 0)?.takeIf { it > 0 }
                ?: core.optInt("tmdb_id", core.optInt("tmdbId", obj.optInt("tmdb_id", 0)))
            val traktId = ids?.optInt("trakt", 0)?.takeIf { it > 0 }
                ?: core.optInt("trakt_id", core.optInt("traktId", obj.optInt("trakt_id", 0)))
            val imdbId = normalizeImdbId(
                ids?.optString("imdb").orEmpty()
                    .ifBlank { core.optString("imdb_id") }
                    .ifBlank { core.optString("imdbId") }
                    .ifBlank { obj.optString("imdb_id") }
            )
            val title = core.optString("title")
                .ifBlank { core.optString("name") }
                .ifBlank { obj.optString("title") }
                .trim()
            val year = core.optInt("year", core.optInt("release_year", obj.optInt("year", 0)))
                .takeIf { it > 0 }
                ?: core.optString("release_date").take(4).toIntOrNull()
                ?: core.optString("first_air_date").take(4).toIntOrNull()
                ?: 0

            if (title.isBlank() && imdbId.isBlank() && tmdbId <= 0) continue

            result.add(
                ImportedWatchlistCandidate(
                    title = title.ifBlank { imdbId.ifBlank { "TMDB #$tmdbId" } },
                    mediaType = type,
                    releaseYear = year,
                    tmdbId = tmdbId,
                    traktId = traktId,
                    imdbId = imdbId,
                    overview = core.optString("overview"),
                    posterUrl = core.optString("poster_url").takeIf { it.startsWith("http") }
                )
            )
        }
        return result
    }

    private fun inferMediaType(raw: String): MediaType {
        val lower = raw.trim().lowercase()
        return if (
            lower.contains("show") ||
            lower.contains("tv") ||
            lower.contains("series") ||
            lower.contains("episode") ||
            lower.contains("miniseries")
        ) {
            MediaType.SHOW
        } else {
            MediaType.MOVIE
        }
    }

    private fun normalizeImdbId(raw: String): String {
        val cleaned = raw.trim()
        return if (cleaned.startsWith("tt", ignoreCase = true)) cleaned.lowercase() else ""
    }

    private fun deduplicateCandidates(items: List<ImportedWatchlistCandidate>): List<ImportedWatchlistCandidate> {
        val seen = HashSet<String>()
        return items.filter { item ->
            val key = when {
                item.tmdbId > 0 -> "${item.mediaType.apiValue}_tmdb_${item.tmdbId}"
                item.imdbId.isNotBlank() -> "${item.mediaType.apiValue}_imdb_${item.imdbId}"
                else -> "${item.mediaType.apiValue}_${item.title.lowercase()}_${item.releaseYear}"
            }
            seen.add(key)
        }
    }

    internal fun parseCsvRows(input: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < input.length) {
            val c = input[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < input.length && input[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == ',' -> {
                    currentRow.add(field.toString())
                    field.clear()
                }
                c == '\n' -> {
                    currentRow.add(field.toString())
                    field.clear()
                    rows.add(currentRow.toList())
                    currentRow.clear()
                }
                c == '\r' -> {
                    // ignore CR before LF
                }
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
