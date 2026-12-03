package com.example.data.repository

import android.content.Context
import android.os.Environment
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistDao
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.local.WatchProgressDao
import com.example.data.remote.ExportedWatchlistPayload
import com.example.data.remote.UploadedWatchlistPayload
import com.example.ember.EmberCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class DataTransferFormat(
    val key: String,
    val label: String,
    val extension: String,
    val contentType: String,
    val source: WatchlistImportSource
) {
    TRAKT_JSON("trakt_json", "Trakt JSON", "json", "application/json; charset=utf-8", WatchlistImportSource.TRAKT),
    TRAKT_CSV("trakt_csv", "Trakt CSV", "csv", "text/csv; charset=utf-8", WatchlistImportSource.TRAKT),
    IMDB_CSV("imdb_csv", "IMDb CSV", "csv", "text/csv; charset=utf-8", WatchlistImportSource.IMDB_CSV),
    LETTERBOXD_CSV("letterboxd_csv", "Letterboxd CSV", "csv", "text/csv; charset=utf-8", WatchlistImportSource.LETTERBOXD_CSV),
    VSEEBOX_JSON("vseebox_json", "Watch on vSeeBox JSON", "json", "application/json; charset=utf-8", WatchlistImportSource.VSEEBOX),
    CUSTOM_JSON("custom_json", "Custom JSON", "json", "application/json; charset=utf-8", WatchlistImportSource.CUSTOM_JSON_CSV),
    CUSTOM_CSV("custom_csv", "Custom CSV", "csv", "text/csv; charset=utf-8", WatchlistImportSource.CUSTOM_JSON_CSV);

    companion object {
        fun fromKey(raw: String?): DataTransferFormat? {
            val norm = raw?.trim()?.lowercase(Locale.US) ?: return null
            return entries.firstOrNull { it.key == norm }
                ?: when (norm) {
                    "trakt" -> TRAKT_JSON
                    "imdb" -> IMDB_CSV
                    "letterboxd" -> LETTERBOXD_CSV
                    "vseebox", "watchonvseebox", "ember" -> VSEEBOX_JSON
                    "json" -> CUSTOM_JSON
                    "csv" -> CUSTOM_CSV
                    else -> null
                }
        }
    }
}

data class ExportedDataArtifact(
    val format: DataTransferFormat,
    val watchlistId: String,
    val watchlistName: String,
    val fileName: String,
    val contentType: String,
    val content: String,
    val itemCount: Int
) {
    fun toServerPayload(): ExportedWatchlistPayload = ExportedWatchlistPayload(
        watchlistId = watchlistId,
        watchlistName = watchlistName,
        fileName = fileName,
        contentType = contentType,
        content = content,
        format = format.key
    )
}

data class AutoBackupResult(
    val success: Boolean,
    val backupFile: File? = null,
    val watchlistCount: Int = 0,
    val itemCount: Int = 0,
    val movieProgressCount: Int = 0,
    val episodeProgressCount: Int = 0,
    val errorMessage: String? = null
)

data class MassClearExecutionResult(
    val cleared: Boolean,
    val backup: AutoBackupResult,
    val errorMessage: String? = null
)

/**
 * Unified Multi-Source Importer & Exporter Engine for vSeeTrakr.
 *
 * Supports full import & export round-trips across all 5 sources:
 * 1. Trakt JSON & CSV
 * 2. IMDb CSV
 * 3. Letterboxd CSV
 * 4. Watch on vSeeBox JSON
 * 5. Custom JSON & CSV
 *
 * Also enforces an **auto-export-before-delete safety hook** before any mass data clearance
 * or Room database reset, writing a full backup snapshot to scoped app storage.
 */
class DataImportExportManager(
    private val watchlistDao: SyncedWatchlistDao,
    private val watchProgressDao: WatchProgressDao,
    private val importRepo: WatchlistImportRepository,
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    constructor(
        db: VSeeTrakrDatabase,
        importRepo: WatchlistImportRepository,
        nowProvider: () -> Long = { System.currentTimeMillis() }
    ) : this(
        watchlistDao = db.syncedWatchlistDao(),
        watchProgressDao = db.watchProgressDao(),
        importRepo = importRepo,
        nowProvider = nowProvider
    )

    // ── FORMAT DETECTION ────────────────────────────────────────────────────

    fun detectFormat(
        rawContent: String,
        fileName: String = "",
        sourceHint: String = "auto"
    ): DataTransferFormat {
        val hint = sourceHint.trim().lowercase(Locale.US)
        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        val isJson = trimmed.startsWith("{") || trimmed.startsWith("[")

        when (hint) {
            "trakt_json" -> return DataTransferFormat.TRAKT_JSON
            "trakt_csv" -> return DataTransferFormat.TRAKT_CSV
            "trakt" -> return if (isJson) DataTransferFormat.TRAKT_JSON else DataTransferFormat.TRAKT_CSV
            "imdb", "imdb_csv" -> return DataTransferFormat.IMDB_CSV
            "letterboxd", "letterboxd_csv" -> return DataTransferFormat.LETTERBOXD_CSV
            "vseebox", "vseebox_json", "watchonvseebox" -> return DataTransferFormat.VSEEBOX_JSON
            "custom_json" -> return DataTransferFormat.CUSTOM_JSON
            "custom_csv" -> return DataTransferFormat.CUSTOM_CSV
            "custom" -> return if (isJson) DataTransferFormat.CUSTOM_JSON else DataTransferFormat.CUSTOM_CSV
        }

        if (isJson) {
            if (trimmed.contains("\"format\": \"custom_json\"") || trimmed.contains("\"format\":\"custom_json\"")) {
                return DataTransferFormat.CUSTOM_JSON
            }
            if (trimmed.contains("\"format\": \"trakt_json\"") || trimmed.contains("\"format\":\"trakt_json\"")) {
                return DataTransferFormat.TRAKT_JSON
            }
            if (trimmed.contains("\"watchonvseebox\"", ignoreCase = true) ||
                trimmed.contains("\"contentId\"") ||
                trimmed.contains("\"kind\"")
            ) {
                return DataTransferFormat.VSEEBOX_JSON
            }
            if (trimmed.contains("\"trakt\"") &&
                (trimmed.contains("\"movie\"") || trimmed.contains("\"show\"") || trimmed.contains("\"ids\""))
            ) {
                return DataTransferFormat.TRAKT_JSON
            }
            return DataTransferFormat.CUSTOM_JSON
        }

        val firstLine = trimmed.lineSequence().firstOrNull().orEmpty().lowercase(Locale.US)
        return when {
            firstLine.contains("const") && (firstLine.contains("title type") || firstLine.contains("imdb")) ->
                DataTransferFormat.IMDB_CSV
            firstLine.contains("letterboxd uri") || fileName.contains("letterboxd", ignoreCase = true) ->
                DataTransferFormat.LETTERBOXD_CSV
            firstLine.contains("mediatype") || firstLine.contains("iscam") || fileName.contains("custom_csv", ignoreCase = true) ->
                DataTransferFormat.CUSTOM_CSV
            firstLine.contains("trakt_id") || fileName.contains("trakt", ignoreCase = true) ->
                DataTransferFormat.TRAKT_CSV
            else -> DataTransferFormat.CUSTOM_CSV
        }
    }

    // ── MULTI-SOURCE IMPORT ─────────────────────────────────────────────────

    suspend fun previewImport(
        rawContent: String,
        format: DataTransferFormat? = null,
        fileName: String = "import",
        sourceHint: String = "auto",
        resolveViaTmdb: Boolean = false
    ): WatchlistImportPreview = withContext(Dispatchers.IO) {
        val resolvedFormat = format ?: detectFormat(rawContent, fileName, sourceHint)
        val suggestedName = fileName.substringBeforeLast('.').ifBlank { resolvedFormat.label }
        when (resolvedFormat) {
            DataTransferFormat.TRAKT_JSON -> previewTraktJson(rawContent, suggestedName)
            DataTransferFormat.TRAKT_CSV -> previewTraktCsv(rawContent, suggestedName)
            DataTransferFormat.IMDB_CSV -> importRepo.previewImdbCsv(rawContent, resolveViaTmdb, suggestedName)
            DataTransferFormat.LETTERBOXD_CSV -> {
                val isWatched = fileName.contains("watched", ignoreCase = true)
                importRepo.previewLetterboxdCsv(rawContent, isWatched, resolveViaTmdb, suggestedName)
            }
            DataTransferFormat.VSEEBOX_JSON -> importRepo.parseWatchOnVseeBoxJson(rawContent, suggestedName)
            DataTransferFormat.CUSTOM_JSON,
            DataTransferFormat.CUSTOM_CSV -> importRepo.previewCustomJsonOrCsv(rawContent, resolveViaTmdb, suggestedName)
        }
    }

    suspend fun previewUploadedPayload(
        payload: UploadedWatchlistPayload,
        resolveViaTmdb: Boolean = false
    ): WatchlistImportPreview = previewImport(
        rawContent = payload.content,
        format = null,
        fileName = payload.fileName,
        sourceHint = payload.sourceHint,
        resolveViaTmdb = resolveViaTmdb
    )

    suspend fun importAndCommit(
        rawContent: String,
        format: DataTransferFormat? = null,
        fileName: String = "import",
        sourceHint: String = "auto",
        targetWatchlistId: String? = null,
        newListName: String? = null,
        showOnHome: Boolean = true,
        resolveViaTmdb: Boolean = false
    ): WatchlistImportCommitResult {
        val preview = previewImport(
            rawContent = rawContent,
            format = format,
            fileName = fileName,
            sourceHint = sourceHint,
            resolveViaTmdb = resolveViaTmdb
        )
        return importRepo.commitImport(
            preview = preview,
            targetWatchlistId = targetWatchlistId,
            newListName = newListName,
            showOnHome = showOnHome
        )
    }

    /**
     * Parses Trakt JSON exports (supports both Trakt API array format
     * `[{"type":"movie","movie":{"title":...,"ids":{"trakt":...,"tmdb":...,"imdb":...}}}]`
     * and wrapped `{ "name": ..., "items": [...] }` or `{ "movies": [...], "shows": [...] }`).
     */
    fun previewTraktJson(
        rawJson: String,
        suggestedName: String = "Trakt Import"
    ): WatchlistImportPreview {
        val trimmed = rawJson.removePrefix("\uFEFF").trim()
        if (trimmed.isBlank()) {
            return WatchlistImportPreview(
                source = WatchlistImportSource.TRAKT,
                suggestedListName = suggestedName,
                totalParsed = 0,
                uniqueItems = emptyList(),
                duplicateCount = 0,
                watchedCount = 0,
                resolvedCount = 0,
                notes = "Empty Trakt JSON."
            )
        }
        var listName = suggestedName
        val rawCandidates = mutableListOf<ImportedWatchlistCandidate>()

        fun addTraktObject(entry: JSONObject, forcedShow: Boolean? = null) {
            val typeRaw = entry.optString("type").lowercase(Locale.US)
            val isShow = forcedShow ?: when {
                typeRaw == "show" || typeRaw == "tv" || entry.has("show") -> true
                typeRaw == "movie" || entry.has("movie") -> false
                else -> false
            }
            val obj = when {
                isShow && entry.has("show") -> entry.optJSONObject("show") ?: entry
                !isShow && entry.has("movie") -> entry.optJSONObject("movie") ?: entry
                else -> entry
            }
            val ids = obj.optJSONObject("ids") ?: JSONObject()
            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            val traktId = ids.optInt("trakt", obj.optInt("trakt_id", obj.optInt("traktId", 0)))
            val tmdbId = ids.optInt("tmdb", obj.optInt("tmdb_id", obj.optInt("tmdbId", 0)))
            val imdbId = ids.optString("imdb")
                .ifBlank { obj.optString("imdb_id") }
                .ifBlank { obj.optString("imdbId") }
                .trim()
            if (title.isBlank() && traktId <= 0 && tmdbId <= 0 && imdbId.isBlank()) return
            val year = obj.optInt("year", 0)
            val mediaType = if (isShow) "show" else "movie"
            val watched = entry.optBoolean("watched", false) ||
                entry.optString("watched_at").isNotBlank() ||
                entry.optInt("plays", 0) > 0
            val rating = entry.optDouble("rating", obj.optDouble("rating", 0.0)).takeIf { !it.isNaN() } ?: 0.0
            val safeTitle = title.ifBlank { imdbId.ifBlank { "Trakt #$traktId" } }
            rawCandidates.add(
                ImportedWatchlistCandidate(
                    mediaKey = WatchlistImportRepository.normalizeMediaKey(
                        mediaType = mediaType,
                        tmdbId = tmdbId,
                        imdbId = imdbId,
                        traktId = traktId,
                        title = safeTitle,
                        year = year
                    ),
                    mediaType = mediaType,
                    title = safeTitle,
                    year = year,
                    tmdbId = tmdbId,
                    traktId = traktId,
                    imdbId = imdbId,
                    rating = rating,
                    watched = watched
                )
            )
        }

        runCatching {
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { addTraktObject(it) }
                }
            } else {
                val root = JSONObject(trimmed)
                root.optString("name").takeIf { it.isNotBlank() }?.let { listName = it }
                root.optJSONArray("items")?.let { arr ->
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { addTraktObject(it) }
                }
                root.optJSONArray("movies")?.let { arr ->
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { addTraktObject(it, forcedShow = false) }
                }
                root.optJSONArray("shows")?.let { arr ->
                    for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { addTraktObject(it, forcedShow = true) }
                }
            }
        }
        return deduplicatePreview(WatchlistImportSource.TRAKT, listName, rawCandidates)
    }

    /**
     * Parses Trakt CSV exports (`type,title,year,trakt_id,imdb_id,tmdb_id,rating,watched`).
     */
    fun previewTraktCsv(
        rawCsv: String,
        suggestedName: String = "Trakt CSV Import"
    ): WatchlistImportPreview {
        val (headers, rows) = WatchlistImportRepository.parseCsvTable(rawCsv)
        if (headers.isEmpty()) {
            return WatchlistImportPreview(
                source = WatchlistImportSource.TRAKT,
                suggestedListName = suggestedName,
                totalParsed = 0,
                uniqueItems = emptyList(),
                duplicateCount = 0,
                watchedCount = 0,
                resolvedCount = 0,
                notes = "Empty Trakt CSV."
            )
        }
        val typeIdx = headers.indexOfFirst { it in setOf("type", "mediatype", "media_type") }
        val titleIdx = headers.indexOfFirst { it in setOf("title", "name") }
        val yearIdx = headers.indexOfFirst { it == "year" }
        val traktIdx = headers.indexOfFirst { it in setOf("trakt_id", "traktid", "trakt") }
        val imdbIdx = headers.indexOfFirst { it in setOf("imdb_id", "imdbid", "imdb", "const") }
        val tmdbIdx = headers.indexOfFirst { it in setOf("tmdb_id", "tmdbid", "tmdb") }
        val ratingIdx = headers.indexOfFirst { it in setOf("rating", "imdb_rating") }
        val watchedIdx = headers.indexOfFirst { it in setOf("watched", "watched_at") }

        val rawCandidates = buildList {
            rows.forEach { row ->
                val title = row.getOrNull(titleIdx)?.trim().orEmpty()
                val traktId = row.getOrNull(traktIdx)?.toIntOrNull() ?: 0
                val tmdbId = row.getOrNull(tmdbIdx)?.toIntOrNull() ?: 0
                val imdbId = row.getOrNull(imdbIdx)?.trim().orEmpty()
                if (title.isBlank() && traktId <= 0 && tmdbId <= 0 && imdbId.isBlank()) return@forEach
                val rawType = row.getOrNull(typeIdx)?.lowercase(Locale.US).orEmpty()
                val mediaType = if (rawType.contains("show") || rawType.contains("tv") || rawType.contains("series")) "show" else "movie"
                val year = row.getOrNull(yearIdx)?.take(4)?.toIntOrNull() ?: 0
                val rating = row.getOrNull(ratingIdx)?.toDoubleOrNull() ?: 0.0
                val watchedRaw = row.getOrNull(watchedIdx)?.trim()?.lowercase(Locale.US).orEmpty()
                val watched = watchedRaw in setOf("true", "1", "yes", "watched") || watchedRaw.matches(Regex("\\d{4}-\\d{2}-\\d{2}.*"))
                val safeTitle = title.ifBlank { imdbId.ifBlank { "Trakt #$traktId" } }
                add(
                    ImportedWatchlistCandidate(
                        mediaKey = WatchlistImportRepository.normalizeMediaKey(mediaType, tmdbId, imdbId, traktId, safeTitle, year),
                        mediaType = mediaType,
                        title = safeTitle,
                        year = year,
                        tmdbId = tmdbId,
                        traktId = traktId,
                        imdbId = imdbId,
                        rating = rating,
                        watched = watched
                    )
                )
            }
        }
        return deduplicatePreview(WatchlistImportSource.TRAKT, suggestedName, rawCandidates)
    }

    // ── MULTI-SOURCE EXPORT ─────────────────────────────────────────────────

    fun exportWatchlistItems(
        watchlistId: String,
        watchlistName: String,
        items: List<SyncedWatchlistItemEntity>,
        format: DataTransferFormat
    ): ExportedDataArtifact {
        val cleanName = WatchlistNameSanitizer.clean(watchlistName, fallback = "Watchlist")
        val slug = cleanName.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "watchlist" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowProvider()))
        val fileName = "${slug}_${format.key}_$stamp.${format.extension}"
        val content = when (format) {
            DataTransferFormat.TRAKT_JSON -> serializeTraktJson(cleanName, items)
            DataTransferFormat.TRAKT_CSV -> serializeTraktCsv(items)
            DataTransferFormat.IMDB_CSV -> serializeImdbCsv(items)
            DataTransferFormat.LETTERBOXD_CSV -> serializeLetterboxdCsv(items)
            DataTransferFormat.VSEEBOX_JSON -> serializeVseeBoxJson(cleanName, items)
            DataTransferFormat.CUSTOM_JSON -> serializeCustomJson(cleanName, items)
            DataTransferFormat.CUSTOM_CSV -> serializeCustomCsv(items)
        }
        return ExportedDataArtifact(
            format = format,
            watchlistId = watchlistId,
            watchlistName = cleanName,
            fileName = fileName,
            contentType = format.contentType,
            content = content,
            itemCount = items.size
        )
    }

    suspend fun exportWatchlistFromDb(
        watchlistId: String,
        format: DataTransferFormat
    ): ExportedDataArtifact? = withContext(Dispatchers.IO) {
        val wl = watchlistDao.getWatchlist(watchlistId) ?: return@withContext null
        val items = watchlistDao.getWatchlistItems(watchlistId)
        exportWatchlistItems(wl.watchlistId, wl.name, items, format)
    }

    suspend fun exportAllWatchlistsFromDb(
        format: DataTransferFormat
    ): ExportedDataArtifact = withContext(Dispatchers.IO) {
        val allLists = watchlistDao.getAllWatchlists()
        val allItems = allLists.flatMap { watchlistDao.getWatchlistItems(it.watchlistId) }
            .distinctBy { it.mediaKey }
        exportWatchlistItems(
            watchlistId = "all_watchlists",
            watchlistName = "vSeeTrakr All Watchlists",
            items = allItems,
            format = format
        )
    }

    fun exportCards(
        watchlistId: String,
        watchlistName: String,
        cards: List<EmberCard>,
        format: DataTransferFormat
    ): ExportedDataArtifact {
        val entities = cards.mapIndexed { idx, card ->
            SyncedWatchlistItemEntity(
                entryKey = SyncedWatchlistItemEntity.buildKey(watchlistId, card.key),
                watchlistId = watchlistId,
                mediaKey = card.key,
                mediaType = if (card.isShow) "show" else "movie",
                title = card.title,
                year = card.year ?: 0,
                tmdbId = card.tmdbId,
                traktId = 0,
                imdbId = card.imdbId.orEmpty(),
                posterUrl = card.posterAt(342),
                rating = card.imdb ?: 0.0,
                position = idx,
                isCam = card.isCamRelease
            )
        }
        return exportWatchlistItems(watchlistId, watchlistName, entities, format)
    }

    suspend fun saveArtifactToScopedStorage(
        context: Context,
        artifact: ExportedDataArtifact,
        subDirectory: String = "vSeeTrakrExports"
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val exportDir = resolveConfinedDirectory(context, subDirectory)
            val safeName = sanitizeFileName(artifact.fileName)
            val target = File(exportDir, safeName)
            require(target.canonicalPath.startsWith(exportDir.canonicalPath)) {
                "Refused unsafe export path outside app storage."
            }
            target.writeText(artifact.content, Charsets.UTF_8)
            target
        }
    }

    // ── AUTO-EXPORT-BEFORE-DELETE SAFETY HOOK ───────────────────────────────

    /**
     * Captures a full JSON backup of all local watchlists, watchlist items, movie progress,
     * and episode progress to scoped app storage (`Documents/vSeeTrakrExports/backups/`).
     * Zero storage permissions required.
     */
    suspend fun exportFullSafetyBackup(
        context: Context,
        reason: String = "mass_delete"
    ): AutoBackupResult = withContext(Dispatchers.IO) {
        try {
            val watchlists = watchlistDao.getAllWatchlists()
            val allItemsByList = watchlists.associate { wl ->
                wl.watchlistId to watchlistDao.getWatchlistItems(wl.watchlistId)
            }
            val movieProgress = watchProgressDao.getAllMovieProgress()
            val episodeProgress = watchProgressDao.getAllEpisodes()

            val payload = buildFullBackupJson(
                reason = reason,
                watchlists = watchlists,
                itemsByList = allItemsByList,
                movies = movieProgress,
                episodes = episodeProgress
            )

            val backupDir = resolveConfinedDirectory(context, "vSeeTrakrExports/backups")
            val safeReason = reason.lowercase(Locale.US)
                .replace(Regex("[^a-z0-9_\\-]"), "_")
                .take(32)
                .ifBlank { "reset" }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date(nowProvider()))
            val file = File(backupDir, "auto_backup_before_delete_${safeReason}_$stamp.json")
            require(file.canonicalPath.startsWith(backupDir.canonicalPath)) {
                "Refused unsafe backup path."
            }
            file.writeText(payload, Charsets.UTF_8)
            if (!file.exists() || file.length() <= 0L) {
                return@withContext AutoBackupResult(
                    success = false,
                    errorMessage = "Backup file was empty after write."
                )
            }
            AutoBackupResult(
                success = true,
                backupFile = file,
                watchlistCount = watchlists.size,
                itemCount = allItemsByList.values.sumOf { it.size },
                movieProgressCount = movieProgress.size,
                episodeProgressCount = episodeProgress.size
            )
        } catch (e: Exception) {
            AutoBackupResult(
                success = false,
                errorMessage = e.message ?: "Failed to create auto-backup before deletion."
            )
        }
    }

    /**
     * Auto-export-before-delete hook: ALWAYS writes a full safety backup BEFORE executing
     * [onClearAction]. If [requireBackupSuccess] is `true` and the backup fails, [onClearAction]
     * is NOT executed so user data is never lost unrecoverably.
     */
    suspend fun executeMassClearWithAutoBackup(
        context: Context,
        reason: String,
        requireBackupSuccess: Boolean = true,
        onClearAction: suspend () -> Unit
    ): MassClearExecutionResult {
        val backup = exportFullSafetyBackup(context, reason)
        if (requireBackupSuccess && !backup.success) {
            return MassClearExecutionResult(
                cleared = false,
                backup = backup,
                errorMessage = backup.errorMessage ?: "Aborted delete because auto-backup failed."
            )
        }
        return try {
            onClearAction()
            MassClearExecutionResult(cleared = true, backup = backup)
        } catch (e: Exception) {
            MassClearExecutionResult(
                cleared = false,
                backup = backup,
                errorMessage = e.message ?: "Mass clearance failed after backup."
            )
        }
    }

    /**
     * Convenience wrapper for full local Room database reset / mass watchlist clearance,
     * guaranteed to create a timestamped auto-backup first.
     */
    suspend fun clearAllLocalDataWithAutoBackup(
        context: Context,
        db: VSeeTrakrDatabase,
        reason: String = "database_reset"
    ): MassClearExecutionResult = executeMassClearWithAutoBackup(
        context = context,
        reason = reason,
        requireBackupSuccess = true
    ) {
        withContext(Dispatchers.IO) {
            db.clearAllTables()
        }
    }

    // ── FORMAT SERIALIZERS ──────────────────────────────────────────────────

    private fun serializeTraktJson(listName: String, items: List<SyncedWatchlistItemEntity>): String {
        val arr = JSONArray()
        items.forEach { item ->
            val isShow = item.mediaType.equals("show", true) || item.mediaType.equals("tv", true)
            val ids = JSONObject().apply {
                if (item.traktId > 0) put("trakt", item.traktId)
                if (item.tmdbId > 0) put("tmdb", item.tmdbId)
                if (item.imdbId.isNotBlank()) put("imdb", item.imdbId)
            }
            val mediaObj = JSONObject().apply {
                put("title", item.title)
                if (item.year > 0) put("year", item.year)
                put("ids", ids)
            }
            arr.put(
                JSONObject().apply {
                    put("rank", item.position + 1)
                    put("type", if (isShow) "show" else "movie")
                    put(if (isShow) "show" else "movie", mediaObj)
                }
            )
        }
        return JSONObject().apply {
            put("name", listName)
            put("format", "trakt_json")
            put("exported_at", isoNow())
            put("items", arr)
        }.toString(2)
    }

    private fun serializeTraktCsv(items: List<SyncedWatchlistItemEntity>): String = buildString {
        appendLine("type,title,year,trakt_id,imdb_id,tmdb_id,rating")
        items.forEach { item ->
            val type = if (item.mediaType.equals("show", true) || item.mediaType.equals("tv", true)) "show" else "movie"
            append(type).append(',')
            append(csvEscape(item.title)).append(',')
            append(item.year.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(item.traktId.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(csvEscape(item.imdbId)).append(',')
            append(item.tmdbId.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            appendLine(item.rating.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty())
        }
    }

    private fun serializeImdbCsv(items: List<SyncedWatchlistItemEntity>): String = buildString {
        appendLine("Const,Title,Title Type,IMDb Rating,Year")
        items.forEach { item ->
            val titleType = if (item.mediaType.equals("show", true) || item.mediaType.equals("tv", true)) "tvSeries" else "movie"
            append(csvEscape(item.imdbId)).append(',')
            append(csvEscape(item.title)).append(',')
            append(titleType).append(',')
            append(item.rating.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()).append(',')
            appendLine(item.year.takeIf { it > 0 }?.toString().orEmpty())
        }
    }

    private fun serializeLetterboxdCsv(items: List<SyncedWatchlistItemEntity>): String = buildString {
        val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowProvider()))
        appendLine("Date,Name,Year,Letterboxd URI,Rating")
        items.forEach { item ->
            val slug = item.title.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "-").trim('-')
            val uri = "https://letterboxd.com/film/$slug/"
            val fiveStar = if (item.rating > 0.0) String.format(Locale.US, "%.1f", (item.rating / 2.0).coerceIn(0.5, 5.0)) else ""
            append(dateStr).append(',')
            append(csvEscape(item.title)).append(',')
            append(item.year.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(csvEscape(uri)).append(',')
            appendLine(fiveStar)
        }
    }

    private fun serializeVseeBoxJson(listName: String, items: List<SyncedWatchlistItemEntity>): String {
        val arr = JSONArray()
        items.forEach { item ->
            val isShow = item.mediaType.equals("show", true) || item.mediaType.equals("tv", true)
            arr.put(
                JSONObject().apply {
                    put("kind", if (isShow) "show" else "movie")
                    put("contentId", if (item.tmdbId > 0) item.tmdbId.toString() else item.mediaKey)
                    put("tmdbId", item.tmdbId)
                    if (item.imdbId.isNotBlank()) put("imdbId", item.imdbId)
                    put("title", item.title)
                    if (item.year > 0) put("year", item.year)
                    if (!item.posterUrl.isNullOrBlank()) put("posterUrl", item.posterUrl)
                    if (item.rating > 0.0) put("imdbRating", item.rating)
                    put("isCam", item.isCam)
                }
            )
        }
        return JSONObject().apply {
            put("source", "watchonvseebox")
            put("name", listName)
            put("exported_at", isoNow())
            put("items", arr)
        }.toString(2)
    }

    private fun serializeCustomJson(listName: String, items: List<SyncedWatchlistItemEntity>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("mediaKey", item.mediaKey)
                    put("mediaType", item.mediaType)
                    put("title", item.title)
                    if (item.year > 0) put("year", item.year)
                    if (item.tmdbId > 0) put("tmdbId", item.tmdbId)
                    if (item.traktId > 0) put("traktId", item.traktId)
                    if (item.imdbId.isNotBlank()) put("imdbId", item.imdbId)
                    if (!item.posterUrl.isNullOrBlank()) put("posterUrl", item.posterUrl)
                    if (item.rating > 0.0) put("rating", item.rating)
                    put("isCam", item.isCam)
                }
            )
        }
        return JSONObject().apply {
            put("name", listName)
            put("format", "custom_json")
            put("exported_at", isoNow())
            put("count", items.size)
            put("items", arr)
        }.toString(2)
    }

    private fun serializeCustomCsv(items: List<SyncedWatchlistItemEntity>): String = buildString {
        appendLine("title,mediaType,year,tmdbId,traktId,imdbId,rating,isCam")
        items.forEach { item ->
            append(csvEscape(item.title)).append(',')
            append(item.mediaType).append(',')
            append(item.year.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(item.tmdbId.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(item.traktId.takeIf { it > 0 }?.toString().orEmpty()).append(',')
            append(csvEscape(item.imdbId)).append(',')
            append(item.rating.takeIf { it > 0.0 }?.let { String.format(Locale.US, "%.1f", it) }.orEmpty()).append(',')
            appendLine(item.isCam)
        }
    }

    private fun buildFullBackupJson(
        reason: String,
        watchlists: List<SyncedWatchlistEntity>,
        itemsByList: Map<String, List<SyncedWatchlistItemEntity>>,
        movies: List<MovieWatchProgressEntity>,
        episodes: List<EpisodeWatchProgressEntity>
    ): String {
        val listsArr = JSONArray()
        watchlists.forEach { wl ->
            val itemsArr = JSONArray()
            itemsByList[wl.watchlistId].orEmpty().forEach { item ->
                itemsArr.put(
                    JSONObject().apply {
                        put("mediaKey", item.mediaKey)
                        put("mediaType", item.mediaType)
                        put("title", item.title)
                        put("year", item.year)
                        put("tmdbId", item.tmdbId)
                        put("traktId", item.traktId)
                        put("imdbId", item.imdbId)
                        put("posterUrl", item.posterUrl.orEmpty())
                        put("rating", item.rating)
                        put("position", item.position)
                        put("isCam", item.isCam)
                    }
                )
            }
            listsArr.put(
                JSONObject().apply {
                    put("watchlistId", wl.watchlistId)
                    put("name", wl.name)
                    put("description", wl.description)
                    put("source", wl.source)
                    put("traktSlug", wl.traktSlug)
                    put("isVipList", wl.isVipList)
                    put("showOnHome", wl.showOnHome)
                    put("homeOrder", wl.homeOrder)
                    put("updatedAtMs", wl.updatedAtMs)
                    put("items", itemsArr)
                }
            )
        }

        val moviesArr = JSONArray()
        movies.forEach { m ->
            moviesArr.put(
                JSONObject().apply {
                    put("mediaKey", m.mediaKey)
                    put("tmdbId", m.tmdbId)
                    put("traktId", m.traktId)
                    put("imdbId", m.imdbId)
                    put("title", m.title)
                    put("progress", m.progress.toDouble())
                    put("isWatched", m.isWatched)
                    m.lastWatchedAtMs?.let { put("lastWatchedAtMs", it) }
                    put("updatedAtMs", m.updatedAtMs)
                }
            )
        }

        val episodesArr = JSONArray()
        episodes.forEach { ep ->
            episodesArr.put(
                JSONObject().apply {
                    put("episodeKey", ep.episodeKey)
                    put("showMediaKey", ep.showMediaKey)
                    put("seasonNumber", ep.seasonNumber)
                    put("episodeNumber", ep.episodeNumber)
                    put("title", ep.title)
                    ep.airDate?.let { put("airDate", it) }
                    put("isAvailable", ep.isAvailable)
                    put("progress", ep.progress.toDouble())
                    put("isWatched", ep.isWatched)
                    ep.lastWatchedAtMs?.let { put("lastWatchedAtMs", it) }
                    put("updatedAtMs", ep.updatedAtMs)
                }
            )
        }

        return JSONObject().apply {
            put("schemaVersion", 1)
            put("backupType", "auto_export_before_delete")
            put("reason", reason)
            put("exportedAt", isoNow())
            put("exportedAtMs", nowProvider())
            put("watchlists", listsArr)
            put("movieProgress", moviesArr)
            put("episodeProgress", episodesArr)
        }.toString(2)
    }

    private fun deduplicatePreview(
        source: WatchlistImportSource,
        listName: String,
        rawCandidates: List<ImportedWatchlistCandidate>
    ): WatchlistImportPreview {
        val seen = linkedMapOf<String, ImportedWatchlistCandidate>()
        var dups = 0
        rawCandidates.forEach { c ->
            val key = when {
                c.imdbId.startsWith("tt", true) -> "imdb:${c.imdbId.lowercase(Locale.US)}"
                c.tmdbId > 0 -> "tmdb:${c.mediaType}:${c.tmdbId}"
                c.traktId > 0 -> "trakt:${c.mediaType}:${c.traktId}"
                else -> "key:${c.mediaKey}"
            }
            if (key in seen) dups++ else seen[key] = c
        }
        val unique = seen.values.toList()
        return WatchlistImportPreview(
            source = source,
            suggestedListName = listName,
            totalParsed = rawCandidates.size,
            uniqueItems = unique,
            duplicateCount = dups,
            watchedCount = unique.count { it.watched },
            resolvedCount = unique.count { it.tmdbId > 0 || it.imdbId.startsWith("tt", true) || it.traktId > 0 }
        )
    }

    private fun resolveConfinedDirectory(context: Context, subDirectory: String): File {
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val dir = File(baseDir, subDirectory)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sanitizeFileName(raw: String): String =
        raw.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .take(120)
            .ifBlank { "export.json" }

    private fun isoNow(): String =
        SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date(nowProvider()))

    private fun csvEscape(raw: String): String =
        if (raw.contains(',') || raw.contains('"') || raw.contains('\n') || raw.contains('\r')) {
            "\"${raw.replace("\"", "\"\"")}\""
        } else {
            raw
        }
}
