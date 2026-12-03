package com.example.data.repository

import android.content.Context
import android.os.Environment
import com.example.data.local.SyncedWatchlistDao
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.remote.TraktHubManager
import com.example.data.remote.UploadedWatchlistPayload
import com.example.ember.EmberCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class WatchlistImportSource(val label: String, val sourceKey: String) {
    TRAKT("Trakt.tv Lists & Watchlist", SyncedWatchlistEntity.SOURCE_TRAKT),
    IMDB_CSV("IMDb CSV Export", SyncedWatchlistEntity.SOURCE_IMDB),
    LETTERBOXD_CSV("Letterboxd CSV Export", SyncedWatchlistEntity.SOURCE_LETTERBOXD),
    VSEEBOX("Watch on vSeeBox Lists", SyncedWatchlistEntity.SOURCE_VSEEBOX),
    CUSTOM_JSON_CSV("Custom JSON / CSV", SyncedWatchlistEntity.SOURCE_CUSTOM)
}

data class ImportedWatchlistCandidate(
    val mediaKey: String,
    val mediaType: String, // "movie" or "show"
    val title: String,
    val year: Int = 0,
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: Double = 0.0,
    val season: Int? = null,
    val episode: Int? = null,
    val watched: Boolean = false
)

data class WatchlistImportPreview(
    val source: WatchlistImportSource,
    val suggestedListName: String,
    val totalParsed: Int,
    val uniqueItems: List<ImportedWatchlistCandidate>,
    val duplicateCount: Int,
    val watchedCount: Int,
    val resolvedCount: Int,
    val notes: String = ""
)

data class WatchlistImportCommitResult(
    val watchlistId: String,
    val watchlistName: String,
    val addedCount: Int,
    val skippedDuplicates: Int,
    val watchedAppliedCount: Int
)

/**
 * 5-source Watchlist Import Repository supporting:
 * 1. Trakt.tv personal/VIP lists & watchlist
 * 2. IMDb CSV exports (`Const`, `Title`, `Title Type`, `IMDb Rating`, `Release Date`, `Year`, etc.)
 * 3. Letterboxd CSV exports (`Date`, `Name`, `Year`, `Letterboxd URI`) resolved via TMDB search
 * 4. Watch on vSeeBox API (`https://watchonvseebox.com/api/v1/...`)
 * 5. Custom JSON / CSV (`title`, `year`, `imdbId`, `tmdbId`, `mediaType`, `season`, `episode`, `watched`)
 */
class WatchlistImportRepository(
    private val watchlistDao: SyncedWatchlistDao,
    private val watchProgressRepo: WatchProgressRepository,
    private val metadataRepo: MetadataRepository? = null,
    private val traktHub: TraktHubManager? = null,
    private val traktSyncRepo: TraktListSyncRepository? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
    private val vseeBoxApiBaseUrl: String = VSEEBOX_API_BASE_URL,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    companion object {
        const val VSEEBOX_API_BASE_URL = "https://watchonvseebox.com/api/v1"

        fun normalizeMediaKey(
            mediaType: String,
            tmdbId: Int,
            imdbId: String,
            traktId: Int,
            title: String,
            year: Int
        ): String {
            val prefix = if (mediaType.equals("show", true) || mediaType.equals("tv", true)) "tv" else "movie"
            return when {
                tmdbId > 0 -> "${prefix}_$tmdbId"
                imdbId.startsWith("tt", true) -> "${prefix}_${imdbId.lowercase(Locale.US)}"
                traktId > 0 -> "trakt_${prefix}_$traktId"
                else -> {
                    val slug = title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_').take(48)
                    if (year > 1900) "${prefix}_${slug}_$year" else "${prefix}_$slug"
                }
            }
        }

        /**
         * RFC-4180 compliant CSV parser handling quoted fields, embedded commas, and escaped quotes.
         */
        fun parseCsvTable(rawCsv: String): Pair<List<String>, List<List<String>>> {
            val cleaned = rawCsv.removePrefix("\uFEFF").trim()
            if (cleaned.isEmpty()) return emptyList<String>() to emptyList()
            val rows = mutableListOf<List<String>>()
            var currentRow = mutableListOf<String>()
            val field = StringBuilder()
            var inQuotes = false
            var i = 0
            while (i < cleaned.length) {
                val c = cleaned[i]
                when {
                    inQuotes && c == '"' -> {
                        if (i + 1 < cleaned.length && cleaned[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    }
                    !inQuotes && c == '"' -> inQuotes = true
                    !inQuotes && c == ',' -> {
                        currentRow.add(field.toString().trim())
                        field.setLength(0)
                    }
                    !inQuotes && (c == '\n' || c == '\r') -> {
                        if (c == '\r' && i + 1 < cleaned.length && cleaned[i + 1] == '\n') i++
                        currentRow.add(field.toString().trim())
                        field.setLength(0)
                        if (currentRow.any { it.isNotEmpty() }) {
                            rows.add(currentRow)
                        }
                        currentRow = mutableListOf()
                    }
                    else -> field.append(c)
                }
                i++
            }
            if (field.isNotEmpty() || currentRow.isNotEmpty()) {
                currentRow.add(field.toString().trim())
                if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
            }
            if (rows.isEmpty()) return emptyList<String>() to emptyList()
            val headers = rows.first().map { it.trim().lowercase(Locale.US) }
            return headers to rows.drop(1)
        }
    }

    /**
     * Source 1: Preview an import from Trakt.tv watchlist or a specific Trakt personal/VIP list.
     */
    suspend fun previewTraktImport(listSlug: String? = null): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val hub = traktHub ?: return@withContext emptyPreview(
            WatchlistImportSource.TRAKT,
            "Trakt Watchlist",
            "Connect Trakt.tv in Settings first."
        )
        val (name, rawItems) = if (listSlug.isNullOrBlank() || listSlug == "watchlist") {
            "Trakt Watchlist" to hub.fetchWatchlistMedia()
        } else {
            val found = hub.fetchCustomListsWithItems().firstOrNull { it.slug == listSlug || it.id == listSlug }
            (found?.name ?: "Trakt List") to found?.items.orEmpty()
        }

        val candidates = rawItems.map { item ->
            val mediaType = if (item.isShow) "show" else "movie"
            val imdb = item.imdbId.orEmpty()
            val cachedPoster = metadataRepo?.getCachedPosterUrl(
                tmdbId = item.tmdbId,
                mediaType = mediaType,
                imdbId = imdb
            )
            ImportedWatchlistCandidate(
                mediaKey = normalizeMediaKey(mediaType, item.tmdbId, imdb, item.traktId, item.title, item.year ?: 0),
                mediaType = mediaType,
                title = item.title,
                year = item.year ?: 0,
                tmdbId = item.tmdbId,
                traktId = item.traktId,
                imdbId = imdb,
                posterUrl = cachedPoster
            )
        }
        buildPreview(WatchlistImportSource.TRAKT, name, candidates)
    }

    /**
     * Source 2: Parse standard IMDb CSV export (Const, Title, Title Type, IMDb Rating, Release Date,
     * Year, Genres, Your Rating, Date Rated), matching directly via `Const` (`tt...`).
     */
    suspend fun previewImdbCsv(
        csvText: String,
        resolveViaTmdb: Boolean = true,
        suggestedName: String = "IMDb Import"
    ): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val (headers, rows) = parseCsvTable(csvText)
        if (headers.isEmpty()) return@withContext emptyPreview(WatchlistImportSource.IMDB_CSV, suggestedName, "Empty CSV.")

        val constIdx = headers.indexOfFirst { it == "const" || it == "imdbid" || it == "imdb_id" }
        val titleIdx = headers.indexOfFirst { it == "title" || it == "name" }
        val typeIdx = headers.indexOfFirst { it == "title type" || it == "type" || it == "mediatype" }
        val yearIdx = headers.indexOfFirst { it == "year" }
        val ratingIdx = headers.indexOfFirst { it == "imdb rating" || it == "rating" }
        val yourRatingIdx = headers.indexOfFirst { it == "your rating" }
        val dateRatedIdx = headers.indexOfFirst { it == "date rated" }

        val candidates = mutableListOf<ImportedWatchlistCandidate>()
        rows.forEach { row ->
            val constVal = row.getOrNull(constIdx)?.trim().orEmpty()
            val titleVal = row.getOrNull(titleIdx)?.trim().orEmpty()
            if (constVal.isBlank() && titleVal.isBlank()) return@forEach

            val rawType = row.getOrNull(typeIdx)?.lowercase(Locale.US).orEmpty()
            val isShow = rawType.contains("tv") || rawType.contains("series") || rawType.contains("show") || rawType.contains("mini")
            var mediaType = if (isShow) "show" else "movie"
            var year = row.getOrNull(yearIdx)?.take(4)?.toIntOrNull() ?: 0
            var title = titleVal.ifBlank { constVal }
            var tmdbId = 0
            var posterUrl: String? = null
            var backdropUrl: String? = null
            var rating = row.getOrNull(ratingIdx)?.toDoubleOrNull() ?: 0.0
            val watched = !row.getOrNull(yourRatingIdx).isNullOrBlank() || !row.getOrNull(dateRatedIdx).isNullOrBlank()

            if (resolveViaTmdb && metadataRepo != null && constVal.startsWith("tt", true)) {
                metadataRepo.findByImdbId(constVal)?.let { hit ->
                    tmdbId = hit.tmdbId
                    mediaType = hit.mediaType
                    if (hit.title.isNotBlank()) title = hit.title
                    if (hit.year > 1900) year = hit.year
                    posterUrl = hit.posterUrl
                    backdropUrl = hit.backdropUrl
                    if (rating <= 0.0) rating = hit.rating
                }
            }

            candidates.add(
                ImportedWatchlistCandidate(
                    mediaKey = normalizeMediaKey(mediaType, tmdbId, constVal, 0, title, year),
                    mediaType = mediaType,
                    title = title,
                    year = year,
                    tmdbId = tmdbId,
                    imdbId = constVal,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    rating = rating,
                    watched = watched
                )
            )
        }
        buildPreview(WatchlistImportSource.IMDB_CSV, suggestedName, candidates)
    }

    /**
     * Source 3: Parse Letterboxd `watchlist.csv` / `watched.csv` (Date, Name, Year, Letterboxd URI),
     * resolving each entry via TMDB search (title + year).
     */
    suspend fun previewLetterboxdCsv(
        csvText: String,
        isWatchedFile: Boolean = false,
        resolveViaTmdb: Boolean = true,
        suggestedName: String = if (isWatchedFile) "Letterboxd Watched" else "Letterboxd Watchlist"
    ): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val (headers, rows) = parseCsvTable(csvText)
        if (headers.isEmpty()) return@withContext emptyPreview(WatchlistImportSource.LETTERBOXD_CSV, suggestedName, "Empty CSV.")

        val nameIdx = headers.indexOfFirst { it == "name" || it == "title" }
        val yearIdx = headers.indexOfFirst { it == "year" }
        val ratingIdx = headers.indexOfFirst { it == "rating" }
        val watchedDateIdx = headers.indexOfFirst { it == "watched date" }

        val candidates = mutableListOf<ImportedWatchlistCandidate>()
        rows.forEach { row ->
            val nameVal = row.getOrNull(nameIdx)?.trim().orEmpty()
            if (nameVal.isBlank()) return@forEach
            val yearVal = row.getOrNull(yearIdx)?.take(4)?.toIntOrNull() ?: 0
            val watched = isWatchedFile || !row.getOrNull(watchedDateIdx).isNullOrBlank() || !row.getOrNull(ratingIdx).isNullOrBlank()

            var tmdbId = 0
            var mediaType = "movie"
            var resolvedTitle = nameVal
            var resolvedYear = yearVal
            var posterUrl: String? = null
            var backdropUrl: String? = null
            var rating = (row.getOrNull(ratingIdx)?.toDoubleOrNull() ?: 0.0) * 2.0 // Letterboxd 5-star -> 10

            if (resolveViaTmdb && metadataRepo != null) {
                metadataRepo.searchTmdbByTitleAndYear(
                    title = nameVal,
                    year = yearVal.takeIf { it > 1900 },
                    preferredMediaType = "movie"
                )?.let { hit ->
                    tmdbId = hit.tmdbId
                    mediaType = hit.mediaType
                    if (hit.title.isNotBlank()) resolvedTitle = hit.title
                    if (hit.year > 1900) resolvedYear = hit.year
                    posterUrl = hit.posterUrl
                    backdropUrl = hit.backdropUrl
                    if (rating <= 0.0) rating = hit.rating
                }
            }

            candidates.add(
                ImportedWatchlistCandidate(
                    mediaKey = normalizeMediaKey(mediaType, tmdbId, "", 0, resolvedTitle, resolvedYear),
                    mediaType = mediaType,
                    title = resolvedTitle,
                    year = resolvedYear,
                    tmdbId = tmdbId,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl,
                    rating = rating,
                    watched = watched
                )
            )
        }
        buildPreview(WatchlistImportSource.LETTERBOXD_CSV, suggestedName, candidates)
    }

    /**
     * Source 4: Fetch and parse watchlists/catalog lists from Watch on vSeeBox API
     * (`https://watchonvseebox.com/api/v1/...`), mapping items to TMDB/IMDb IDs.
     */
    suspend fun previewWatchOnVseeBox(
        bearerToken: String? = null,
        endpointPath: String = "/watchlists",
        suggestedName: String = "Watch on vSeeBox List"
    ): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val base = vseeBoxApiBaseUrl.trimEnd('/')
        val endpoints = listOf(
            "$base/${endpointPath.trimStart('/')}",
            "$base/lists",
            "https://watchonvseebox.com/api/user/lists"
        ).distinct()

        var rawBody: String? = null
        for (url in endpoints) {
            val reqBuilder = Request.Builder()
                .url(url)
                .get()
                .header("Accept", "application/json")
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer ${bearerToken.trim()}")
            }
            val body = runCatching {
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string() else null
                }
            }.getOrNull()
            if (!body.isNullOrBlank()) {
                rawBody = body
                break
            }
        }

        if (rawBody.isNullOrBlank()) {
            return@withContext emptyPreview(
                WatchlistImportSource.VSEEBOX,
                suggestedName,
                "Could not fetch Watch on vSeeBox lists. Sign in on Watch on vSeeBox or verify network access."
            )
        }
        parseWatchOnVseeBoxJson(rawBody, suggestedName)
    }

    fun parseWatchOnVseeBoxJson(
        rawJson: String,
        suggestedName: String = "Watch on vSeeBox List"
    ): WatchlistImportPreview {
        val items = mutableListOf<ImportedWatchlistCandidate>()
        var listName = suggestedName

        runCatching {
            val trimmed = rawJson.trim()
            val itemArrays = mutableListOf<JSONArray>()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                // Could be array of lists or array of items
                val first = arr.optJSONObject(0)
                if (first != null && (first.has("items") || first.has("entries"))) {
                    listName = first.optString("name").ifBlank { listName }
                    for (i in 0 until arr.length()) {
                        val listObj = arr.optJSONObject(i) ?: continue
                        listObj.optJSONArray("items")?.let { itemArrays.add(it) }
                        listObj.optJSONArray("entries")?.let { itemArrays.add(it) }
                    }
                } else {
                    itemArrays.add(arr)
                }
            } else {
                val root = JSONObject(trimmed)
                root.optString("name").takeIf { it.isNotBlank() }?.let { listName = it }
                root.optJSONArray("items")?.let { itemArrays.add(it) }
                root.optJSONArray("data")?.let { itemArrays.add(it) }
                root.optJSONArray("results")?.let { itemArrays.add(it) }
                root.optJSONArray("lists")?.let { listsArr ->
                    for (i in 0 until listsArr.length()) {
                        val listObj = listsArr.optJSONObject(i) ?: continue
                        if (i == 0) listObj.optString("name").takeIf { it.isNotBlank() }?.let { listName = it }
                        listObj.optJSONArray("items")?.let { itemArrays.add(it) }
                    }
                }
            }

            itemArrays.forEach { arr ->
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
                    if (title.isBlank()) continue
                    val rawType = obj.optString("mediaType").ifBlank { obj.optString("type") }.lowercase(Locale.US)
                    val mediaType = if (rawType.contains("show") || rawType.contains("tv") || rawType.contains("series")) "show" else "movie"
                    val tmdbId = obj.optInt("tmdbId", obj.optInt("tmdb_id", 0))
                    val imdbId = obj.optString("imdbId").ifBlank { obj.optString("imdb_id") }.trim()
                    val traktId = obj.optInt("traktId", obj.optInt("trakt_id", 0))
                    val year = obj.optInt("year", obj.optInt("releaseYear", 0))
                    val rawPoster = obj.optString("posterUrl")
                        .ifBlank { obj.optString("poster_path") }
                        .ifBlank { obj.optString("poster") }
                        .takeIf { it.isNotBlank() }
                    val posterUrl = EmberCard.resolvePosterUrl(rawPoster, width = 342)
                    val backdropUrl = obj.optString("backdropUrl")
                        .ifBlank { obj.optString("backdrop_path") }
                        .ifBlank { obj.optString("backdrop") }
                        .takeIf { it.isNotBlank() }
                    val rating = obj.optDouble("rating", obj.optDouble("imdbRating", 0.0)).takeIf { !it.isNaN() } ?: 0.0
                    items.add(
                        ImportedWatchlistCandidate(
                            mediaKey = normalizeMediaKey(mediaType, tmdbId, imdbId, traktId, title, year),
                            mediaType = mediaType,
                            title = title,
                            year = year,
                            tmdbId = tmdbId,
                            traktId = traktId,
                            imdbId = imdbId,
                            posterUrl = posterUrl,
                            backdropUrl = backdropUrl,
                            rating = rating
                        )
                    )
                }
            }
        }
        return buildPreview(WatchlistImportSource.VSEEBOX, listName, items)
    }

    /**
     * Source 5: Flexible Custom JSON / CSV parser accepting fields such as:
     * `title`, `year`, `imdbId`, `tmdbId`, `mediaType` (`movie`/`show`), `season`, `episode`, `watched`.
     */
    suspend fun previewCustomJsonOrCsv(
        rawContent: String,
        resolveViaTmdb: Boolean = false,
        suggestedName: String = "Custom Import"
    ): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        if (trimmed.isBlank()) {
            return@withContext emptyPreview(WatchlistImportSource.CUSTOM_JSON_CSV, suggestedName, "Empty payload.")
        }
        val candidates = if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            parseCustomJson(trimmed)
        } else {
            parseCustomCsv(trimmed)
        }

        val enriched = if (resolveViaTmdb && metadataRepo != null) {
            candidates.map { item ->
                if (item.tmdbId > 0) item
                else {
                    val match = if (item.imdbId.startsWith("tt", true)) {
                        metadataRepo.findByImdbId(item.imdbId)
                    } else {
                        metadataRepo.searchTmdbByTitleAndYear(item.title, item.year.takeIf { it > 1900 }, item.mediaType)
                    }
                    if (match != null) {
                        item.copy(
                            mediaKey = normalizeMediaKey(match.mediaType, match.tmdbId, item.imdbId, item.traktId, match.title, match.year),
                            mediaType = match.mediaType,
                            tmdbId = match.tmdbId,
                            year = if (item.year > 1900) item.year else match.year,
                            posterUrl = item.posterUrl ?: match.posterUrl,
                            backdropUrl = item.backdropUrl ?: match.backdropUrl,
                            rating = if (item.rating > 0.0) item.rating else match.rating
                        )
                    } else item
                }
            }
        } else candidates

        buildPreview(WatchlistImportSource.CUSTOM_JSON_CSV, suggestedName, enriched)
    }

    /**
     * Auto-detects format from an uploaded phone file (IMDb CSV, Letterboxd CSV, or Custom JSON/CSV).
     */
    suspend fun previewUploadedPayload(
        payload: UploadedWatchlistPayload,
        resolveViaTmdb: Boolean = true
    ): WatchlistImportPreview {
        val baseName = payload.fileName.substringBeforeLast('.').ifBlank { "Imported List" }
        val trimmed = payload.content.removePrefix("\uFEFF").trim()
        val hint = payload.sourceHint.lowercase(Locale.US)
        if (hint == "vseebox" || hint == "vseebox_json") {
            return parseWatchOnVseeBoxJson(trimmed, baseName)
        }
        if (hint == "imdb") return previewImdbCsv(trimmed, resolveViaTmdb, baseName)
        if (hint == "letterboxd") {
            val isWatched = payload.fileName.contains("watched", ignoreCase = true)
            return previewLetterboxdCsv(trimmed, isWatched, resolveViaTmdb, baseName)
        }
        if (hint == "custom") return previewCustomJsonOrCsv(trimmed, resolveViaTmdb, baseName)

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            if (trimmed.contains("\"watchonvseebox\"", ignoreCase = true) || trimmed.contains("\"contentId\"")) {
                return parseWatchOnVseeBoxJson(trimmed, baseName)
            }
            return previewCustomJsonOrCsv(trimmed, resolveViaTmdb, baseName)
        }
        val firstLine = trimmed.lineSequence().firstOrNull().orEmpty().lowercase(Locale.US)
        return when {
            firstLine.contains("const") && (firstLine.contains("title type") || firstLine.contains("imdb")) ->
                previewImdbCsv(trimmed, resolveViaTmdb, baseName)
            firstLine.contains("letterboxd uri") ->
                previewLetterboxdCsv(trimmed, payload.fileName.contains("watched", true), resolveViaTmdb, baseName)
            else ->
                previewCustomJsonOrCsv(trimmed, resolveViaTmdb, baseName)
        }
    }

    /**
     * Commits a previewed & deduplicated import batch to an existing or newly created list in Room,
     * applies any `watched` / `season` / `episode` flags to `WatchProgressRepository`, and triggers
     * Firestore + Trakt sync.
     */
    suspend fun commitImport(
        preview: WatchlistImportPreview,
        targetWatchlistId: String?,
        newListName: String?,
        showOnHome: Boolean = true
    ): WatchlistImportCommitResult = withContext(Dispatchers.IO) {
        val now = nowProvider()
        val resolvedListId: String
        val resolvedListName: String
        val existingList = targetWatchlistId?.takeIf { it.isNotBlank() }?.let { watchlistDao.getWatchlist(it) }

        if (existingList != null) {
            resolvedListId = existingList.watchlistId
            resolvedListName = existingList.name
        } else {
            val cleanName = newListName?.trim()?.take(80).orEmpty().ifBlank { preview.suggestedListName }
            resolvedListId = "wl_${preview.source.sourceKey}_${now}"
            resolvedListName = cleanName
            val allLists = watchlistDao.getAllWatchlists()
            watchlistDao.upsertWatchlist(
                SyncedWatchlistEntity(
                    watchlistId = resolvedListId,
                    name = resolvedListName,
                    description = "Imported from ${preview.source.label}",
                    source = preview.source.sourceKey,
                    showOnHome = showOnHome,
                    homeOrder = allLists.size,
                    itemCount = 0,
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
        }

        val existingItems = watchlistDao.getWatchlistItems(resolvedListId)
        val existingKeys = existingItems.map { it.mediaKey }.toHashSet()
        val existingImdbIds = existingItems.mapNotNull { it.imdbId.takeIf { id -> id.isNotBlank() }?.lowercase(Locale.US) }.toHashSet()

        val newEntities = mutableListOf<SyncedWatchlistItemEntity>()
        var skippedDuplicates = preview.duplicateCount
        var watchedApplied = 0
        var nextPos = existingItems.size

        preview.uniqueItems.forEach { candidate ->
            val dupByKey = candidate.mediaKey in existingKeys
            val dupByImdb = candidate.imdbId.isNotBlank() && candidate.imdbId.lowercase(Locale.US) in existingImdbIds
            if (dupByKey || dupByImdb) {
                skippedDuplicates++
            } else {
                existingKeys.add(candidate.mediaKey)
                if (candidate.imdbId.isNotBlank()) existingImdbIds.add(candidate.imdbId.lowercase(Locale.US))
                val normalizedPoster = EmberCard.resolvePosterUrl(candidate.posterUrl, width = 342)
                    ?: metadataRepo?.getCachedPosterUrl(candidate.tmdbId, candidate.mediaType, candidate.imdbId)
                if (!normalizedPoster.isNullOrBlank() && candidate.tmdbId > 0) {
                    metadataRepo?.cachePoster(
                        tmdbId = candidate.tmdbId,
                        mediaType = candidate.mediaType,
                        imdbId = candidate.imdbId,
                        posterUrl = normalizedPoster,
                        backdropUrl = candidate.backdropUrl
                    )
                }
                newEntities.add(
                    SyncedWatchlistItemEntity(
                        entryKey = SyncedWatchlistItemEntity.buildKey(resolvedListId, candidate.mediaKey),
                        watchlistId = resolvedListId,
                        mediaKey = candidate.mediaKey,
                        mediaType = candidate.mediaType,
                        title = candidate.title,
                        year = candidate.year,
                        tmdbId = candidate.tmdbId,
                        traktId = candidate.traktId,
                        imdbId = candidate.imdbId,
                        posterUrl = normalizedPoster,
                        backdropUrl = candidate.backdropUrl,
                        rating = candidate.rating,
                        position = nextPos++,
                        addedAtMs = now
                    )
                )
            }

            if (candidate.watched) {
                if (candidate.mediaType == "show" && candidate.season != null && candidate.episode != null) {
                    watchProgressRepo.toggleEpisodeWatched(
                        showMediaKey = candidate.mediaKey,
                        seasonNumber = candidate.season,
                        episodeNumber = candidate.episode,
                        watched = true,
                        showTmdbId = candidate.tmdbId,
                        showImdbId = candidate.imdbId,
                        title = candidate.title,
                        enqueueSync = false
                    )
                    watchedApplied++
                } else if (candidate.mediaType == "movie") {
                    watchProgressRepo.setMovieWatched(
                        mediaKey = candidate.mediaKey,
                        watched = true,
                        tmdbId = candidate.tmdbId,
                        traktId = candidate.traktId,
                        imdbId = candidate.imdbId,
                        title = candidate.title
                    )
                    watchedApplied++
                }
            }
        }

        if (newEntities.isNotEmpty()) {
            watchlistDao.upsertWatchlistItems(newEntities)
        }
        val finalItems = watchlistDao.getWatchlistItems(resolvedListId)
        val updatedWatchlist = (watchlistDao.getWatchlist(resolvedListId) ?: SyncedWatchlistEntity(
            watchlistId = resolvedListId,
            name = resolvedListName,
            source = preview.source.sourceKey,
            showOnHome = showOnHome
        )).copy(
            itemCount = finalItems.size,
            updatedAtMs = now
        )
        watchlistDao.upsertWatchlist(updatedWatchlist)
        traktSyncRepo?.pushWatchlistToFirestoreIfSignedIn(updatedWatchlist, finalItems)

        WatchlistImportCommitResult(
            watchlistId = resolvedListId,
            watchlistName = resolvedListName,
            addedCount = newEntities.size,
            skippedDuplicates = skippedDuplicates,
            watchedAppliedCount = watchedApplied
        )
    }

    private fun parseCustomJson(trimmed: String): List<ImportedWatchlistCandidate> {
        val arr = runCatching {
            if (trimmed.startsWith("[")) JSONArray(trimmed)
            else {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("items") ?: obj.optJSONArray("watchlist") ?: obj.optJSONArray("data") ?: JSONArray()
            }
        }.getOrDefault(JSONArray())

        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
                val imdbId = obj.optString("imdbId").ifBlank { obj.optString("imdb_id") }.ifBlank { obj.optString("const") }.trim()
                val tmdbId = obj.optInt("tmdbId", obj.optInt("tmdb_id", 0))
                if (title.isBlank() && imdbId.isBlank() && tmdbId <= 0) continue
                val rawType = obj.optString("mediaType").ifBlank { obj.optString("type") }.lowercase(Locale.US)
                val season = if (obj.has("season") && !obj.isNull("season")) obj.optInt("season", -1).takeIf { it >= 0 } else null
                val episode = if (obj.has("episode") && !obj.isNull("episode")) obj.optInt("episode", -1).takeIf { it > 0 } else null
                val mediaType = when {
                    rawType.contains("show") || rawType.contains("tv") || rawType.contains("series") -> "show"
                    season != null || episode != null -> "show"
                    else -> "movie"
                }
                val year = obj.optInt("year", 0)
                val watched = obj.optBoolean("watched", false)
                val safeTitle = title.ifBlank { imdbId.ifBlank { "TMDB #$tmdbId" } }
                add(
                    ImportedWatchlistCandidate(
                        mediaKey = normalizeMediaKey(mediaType, tmdbId, imdbId, obj.optInt("traktId", 0), safeTitle, year),
                        mediaType = mediaType,
                        title = safeTitle,
                        year = year,
                        tmdbId = tmdbId,
                        traktId = obj.optInt("traktId", 0),
                        imdbId = imdbId,
                        posterUrl = obj.optString("posterUrl").takeIf { it.isNotBlank() },
                        rating = obj.optDouble("rating", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                        season = season,
                        episode = episode,
                        watched = watched
                    )
                )
            }
        }
    }

    private fun parseCustomCsv(trimmed: String): List<ImportedWatchlistCandidate> {
        val (headers, rows) = parseCsvTable(trimmed)
        if (headers.isEmpty()) return emptyList()
        val titleIdx = headers.indexOfFirst { it in setOf("title", "name") }
        val yearIdx = headers.indexOfFirst { it == "year" }
        val imdbIdx = headers.indexOfFirst { it in setOf("imdbid", "imdb_id", "const", "imdb") }
        val tmdbIdx = headers.indexOfFirst { it in setOf("tmdbid", "tmdb_id", "tmdb") }
        val typeIdx = headers.indexOfFirst { it in setOf("mediatype", "media_type", "type") }
        val seasonIdx = headers.indexOfFirst { it == "season" }
        val episodeIdx = headers.indexOfFirst { it == "episode" }
        val watchedIdx = headers.indexOfFirst { it == "watched" }

        return buildList {
            rows.forEach { row ->
                val title = row.getOrNull(titleIdx)?.trim().orEmpty()
                val imdbId = row.getOrNull(imdbIdx)?.trim().orEmpty()
                val tmdbId = row.getOrNull(tmdbIdx)?.toIntOrNull() ?: 0
                if (title.isBlank() && imdbId.isBlank() && tmdbId <= 0) return@forEach
                val rawType = row.getOrNull(typeIdx)?.lowercase(Locale.US).orEmpty()
                val season = row.getOrNull(seasonIdx)?.toIntOrNull()
                val episode = row.getOrNull(episodeIdx)?.toIntOrNull()
                val mediaType = when {
                    rawType.contains("show") || rawType.contains("tv") || rawType.contains("series") -> "show"
                    season != null || episode != null -> "show"
                    else -> "movie"
                }
                val year = row.getOrNull(yearIdx)?.take(4)?.toIntOrNull() ?: 0
                val watchedRaw = row.getOrNull(watchedIdx)?.trim()?.lowercase(Locale.US).orEmpty()
                val watched = watchedRaw in setOf("true", "1", "yes", "y", "watched")
                val safeTitle = title.ifBlank { imdbId.ifBlank { "TMDB #$tmdbId" } }
                add(
                    ImportedWatchlistCandidate(
                        mediaKey = normalizeMediaKey(mediaType, tmdbId, imdbId, 0, safeTitle, year),
                        mediaType = mediaType,
                        title = safeTitle,
                        year = year,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        season = season,
                        episode = episode,
                        watched = watched
                    )
                )
            }
        }
    }

    private fun buildPreview(
        source: WatchlistImportSource,
        suggestedName: String,
        rawCandidates: List<ImportedWatchlistCandidate>
    ): WatchlistImportPreview {
        val seenKeys = linkedMapOf<String, ImportedWatchlistCandidate>()
        var dups = 0
        rawCandidates.forEach { c ->
            val dedupKey = when {
                c.imdbId.startsWith("tt", true) -> "imdb:${c.imdbId.lowercase(Locale.US)}"
                c.tmdbId > 0 -> "tmdb:${c.mediaType}:${c.tmdbId}"
                else -> "key:${c.mediaKey}"
            }
            if (dedupKey in seenKeys) {
                dups++
            } else {
                seenKeys[dedupKey] = c
            }
        }
        val unique = seenKeys.values.toList()
        return WatchlistImportPreview(
            source = source,
            suggestedListName = suggestedName,
            totalParsed = rawCandidates.size,
            uniqueItems = unique,
            duplicateCount = dups,
            watchedCount = unique.count { it.watched },
            resolvedCount = unique.count { it.tmdbId > 0 || it.imdbId.startsWith("tt", true) }
        )
    }

    private fun emptyPreview(
        source: WatchlistImportSource,
        suggestedName: String,
        notes: String
    ) = WatchlistImportPreview(
        source = source,
        suggestedListName = suggestedName,
        totalParsed = 0,
        uniqueItems = emptyList(),
        duplicateCount = 0,
        watchedCount = 0,
        resolvedCount = 0,
        notes = notes
    )

    data class WatchlistExportArtifact(
        val watchlistId: String,
        val watchlistName: String,
        val format: String, // "json" or "csv"
        val fileName: String,
        val contentType: String,
        val content: String,
        val itemCount: Int
    )

    fun buildExportArtifact(
        watchlistId: String,
        watchlistName: String,
        items: List<EmberCard>,
        format: String
    ): WatchlistExportArtifact {
        val cleanName = WatchlistNameSanitizer.clean(watchlistName, fallback = "Watchlist")
        val normalizedFormat = if (format.equals("csv", ignoreCase = true)) "csv" else "json"
        val slug = cleanName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "watchlist" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${slug}_${stamp}.$normalizedFormat"
        val content = if (normalizedFormat == "csv") {
            serializeCardsToCsv(items)
        } else {
            serializeCardsToJson(cleanName, items)
        }
        val contentType = if (normalizedFormat == "csv") {
            "text/csv; charset=utf-8"
        } else {
            "application/json; charset=utf-8"
        }
        return WatchlistExportArtifact(
            watchlistId = watchlistId,
            watchlistName = cleanName,
            format = normalizedFormat,
            fileName = fileName,
            contentType = contentType,
            content = content,
            itemCount = items.size
        )
    }

    fun serializeCardsToJson(watchlistName: String, items: List<EmberCard>): String {
        val arr = JSONArray()
        items.forEach { card ->
            arr.put(
                JSONObject().apply {
                    put("title", card.title)
                    put("type", if (card.isShow) "show" else "movie")
                    if (card.year != null && card.year > 0) put("year", card.year)
                    if (card.tmdbId > 0) put("tmdb_id", card.tmdbId)
                    if (!card.imdbId.isNullOrBlank()) put("imdb_id", card.imdbId)
                    if (card.imdb != null && card.imdb > 0.0) put("rating", card.imdb)
                    val posterUrl = card.posterAt(342)
                    if (!posterUrl.isNullOrBlank()) put("poster_url", posterUrl)
                }
            )
        }
        val root = JSONObject().apply {
            put("name", watchlistName)
            put("exported_at", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            put("count", items.size)
            put("items", arr)
        }
        return root.toString(2)
    }

    fun serializeCardsToCsv(items: List<EmberCard>): String = buildString {
        appendLine("Title,Type,Year,TMDB_ID,IMDb_ID,Rating,Poster_URL")
        items.forEach { card ->
            append(csvEscape(card.title)).append(',')
            append(if (card.isShow) "show" else "movie").append(',')
            append(card.year?.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(card.tmdbId.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(csvEscape(card.imdbId.orEmpty())).append(',')
            append(card.imdb?.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()).append(',')
            appendLine(csvEscape(card.posterAt(342).orEmpty()))
        }
    }

    /**
     * Saves the exported watchlist file into scoped app-specific Documents storage
     * (zero storage permissions required, fully compliant with Google Play scoped storage policy).
     */
    suspend fun saveExportToDeviceStorage(
        context: Context,
        artifact: WatchlistExportArtifact
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                ?: context.filesDir
            val exportDir = File(baseDir, "vSeeTrakrExports").apply { mkdirs() }
            val safeFileName = artifact.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val target = File(exportDir, safeFileName)
            target.writeText(artifact.content, Charsets.UTF_8)
            target
        }
    }

    private fun csvEscape(raw: String): String {
        return if (raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
    }
}
