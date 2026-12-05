package com.example.data.local

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Persists a complete JSON snapshot of vSeeTrakr's user state into public shared Downloads
 * (`Downloads/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json`) before an in-app update or
 * conflict-driven clean reinstall, and automatically restores it once on first startup of the
 * newly installed build.
 *
 * Snapshot contents:
 * - All `UserPreferencesDataStore` keys (global + per-profile poster/font scales, watched threshold,
 *   default filters, Smart Lists, Home Rails order/visibility, Trakt tokens & credentials)
 * - All `UserProfileEntity` household profiles
 * - All local/synced Room watchlists (`SyncedWatchlistEntity` + `SyncedWatchlistItemEntity`)
 * - All local Room movie & episode watch history (`MovieWatchProgressEntity` + `EpisodeWatchProgressEntity`)
 */
object UpdateBackupManager {
    private const val TAG = "UpdateBackupManager"

    const val BACKUP_SCHEMA_VERSION = 1
    const val BACKUP_SUBDIR = "vSeeTrakr_Backup"
    const val BACKUP_FILENAME = "vseetrakr_upgrade_backup.json"
    const val ARCHIVED_BACKUP_FILENAME = "vseetrakr_upgrade_backup.restored.json"
    const val FALLBACK_APK_FILENAME = "app-vseetrakr-latest.apk"

    fun resolvePublicBackupDir(overrideDir: File? = null): File {
        if (overrideDir != null) {
            if (!overrideDir.exists()) overrideDir.mkdirs()
            return overrideDir
        }
        val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val dir = File(downloads, BACKUP_SUBDIR)
        runCatching { if (!dir.exists()) dir.mkdirs() }
        return dir
    }

    fun resolveBackupFile(overrideDir: File? = null): File =
        File(resolvePublicBackupDir(overrideDir), BACKUP_FILENAME)

    fun resolveFallbackApkFile(overrideDir: File? = null): File =
        File(resolvePublicBackupDir(overrideDir), FALLBACK_APK_FILENAME)

    /**
     * Exports a complete JSON snapshot of DataStore preferences, Trakt tokens, household profiles,
     * watchlists, and watch history into `Downloads/vSeeTrakr_Backup/vseetrakr_upgrade_backup.json`
     * so it survives uninstalling an older/conflicting APK build.
     */
    suspend fun exportBackupBeforeUninstall(
        context: Context,
        dbOverride: VSeeTrakrDatabase? = null,
        prefsOverride: UserPreferencesDataStore? = null,
        backupDirOverride: File? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val prefs = prefsOverride ?: UserPreferencesDataStore(appCtx)
            val db = dbOverride ?: VSeeTrakrDatabase.getInstance(appCtx)

            val payload = buildBackupJson(prefs = prefs, db = db)
            val jsonBytes = payload.toString(2).toByteArray(Charsets.UTF_8)
            check(jsonBytes.isNotEmpty()) { "Generated backup payload is empty" }

            val targetFile = resolveBackupFile(backupDirOverride)
            var wroteDirectFile = false

            // Always attempt direct File write into Downloads/vSeeTrakr_Backup/ (works on Android TV
            // shared Downloads and Robolectric) and also mirror via MediaStore.Downloads on API 29+
            // when no explicit override directory is provided.
            runCatching {
                targetFile.parentFile?.mkdirs()
                val tmp = File(targetFile.parentFile, "$BACKUP_FILENAME.tmp")
                tmp.writeBytes(jsonBytes)
                if (!tmp.renameTo(targetFile)) {
                    targetFile.writeBytes(jsonBytes)
                    tmp.delete()
                }
                wroteDirectFile = targetFile.exists() && targetFile.length() > 0L
            }

            var wroteMediaStore = false
            if (backupDirOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                wroteMediaStore = writeToMediaStoreDownloads(
                    context = appCtx,
                    displayName = BACKUP_FILENAME,
                    mimeType = "application/json",
                    bytes = jsonBytes
                )
            }

            check(wroteDirectFile || wroteMediaStore) {
                "Could not write backup file to Downloads/$BACKUP_SUBDIR/$BACKUP_FILENAME"
            }
            if (wroteDirectFile) {
                check(targetFile.exists() && targetFile.length() > 0L) {
                    "Backup verification failed: file is empty"
                }
            }
            targetFile
        }.onFailure { err ->
            Log.e(TAG, "exportBackupBeforeUninstall failed: ${err.message}", err)
        }
    }

    /**
     * Copies a verified update APK into `Downloads/vSeeTrakr_Backup/app-vseetrakr-latest.apk`
     * so clean reinstall after `ACTION_DELETE` can launch the new APK directly from shared storage.
     */
    suspend fun copyApkToBackupDownloads(
        context: Context,
        sourceApk: File,
        backupDirOverride: File? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(sourceApk.exists() && sourceApk.length() > 0L) {
                "Source APK does not exist or is empty"
            }
            val appCtx = context.applicationContext
            val targetApk = resolveFallbackApkFile(backupDirOverride)
            var wroteDirectFile = false

            runCatching {
                targetApk.parentFile?.mkdirs()
                val tmp = File(targetApk.parentFile, "$FALLBACK_APK_FILENAME.tmp")
                sourceApk.inputStream().use { input ->
                    tmp.outputStream().use { output -> input.copyTo(output) }
                }
                if (!tmp.renameTo(targetApk)) {
                    sourceApk.copyTo(targetApk, overwrite = true)
                    tmp.delete()
                }
                wroteDirectFile = targetApk.exists() && targetApk.length() == sourceApk.length()
            }

            var wroteMediaStore = false
            if (backupDirOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !wroteDirectFile) {
                wroteMediaStore = copyFileToMediaStoreDownloads(
                    context = appCtx,
                    sourceFile = sourceApk,
                    displayName = FALLBACK_APK_FILENAME,
                    mimeType = "application/vnd.android.package-archive"
                )
            }

            check(wroteDirectFile || wroteMediaStore) {
                "Could not save fallback APK to Downloads/$BACKUP_SUBDIR/$FALLBACK_APK_FILENAME"
            }
            targetApk
        }.onFailure { err ->
            Log.w(TAG, "copyApkToBackupDownloads failed: ${err.message}")
        }
    }

    /**
     * Fast pre-check for whether a pending backup file is present before kicking off startup restore.
     */
    fun hasPendingBackup(context: Context, backupDirOverride: File? = null): Boolean {
        val file = resolveBackupFile(backupDirOverride)
        if (file.exists() && file.length() > 0L) return true
        if (backupDirOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return findMediaStoreDownloadUri(context.applicationContext, BACKUP_FILENAME) != null
        }
        return false
    }

    /**
     * Runs on app startup before UI state loads. If `vseetrakr_upgrade_backup.json` exists in
     * `Downloads/vSeeTrakr_Backup/`, imports all settings, profiles, Trakt tokens, watchlists,
     * and watch history into DataStore + Room, then deletes/archives the pending backup file
     * so it restores strictly once.
     *
     * @return `true` if a backup was found and restored successfully, `false` otherwise.
     */
    suspend fun restoreBackupIfPresentOnStartup(
        context: Context,
        dbOverride: VSeeTrakrDatabase? = null,
        prefsOverride: UserPreferencesDataStore? = null,
        backupDirOverride: File? = null
    ): Boolean = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val rawJson = readPendingBackupText(appCtx, backupDirOverride) ?: return@withContext false
        if (rawJson.isBlank()) return@withContext false

        val restored = runCatching {
            val root = JSONObject(rawJson)
            val prefs = prefsOverride ?: UserPreferencesDataStore(appCtx)
            val db = dbOverride ?: VSeeTrakrDatabase.getInstance(appCtx)

            applyBackupJson(root = root, prefs = prefs, db = db)
            archiveAndConsumeBackup(appCtx, rawJson, backupDirOverride)
            true
        }.onFailure { err ->
            Log.e(TAG, "restoreBackupIfPresentOnStartup failed: ${err.message}", err)
        }.getOrDefault(false)

        restored
    }

    internal suspend fun buildBackupJson(
        prefs: UserPreferencesDataStore,
        db: VSeeTrakrDatabase
    ): JSONObject {
        val profiles = db.userProfileDao().getAllProfiles()
        val watchlists = db.syncedWatchlistDao().getAllWatchlists()
        val allWatchlistItems = watchlists.flatMap { wl ->
            db.syncedWatchlistDao().getWatchlistItems(wl.watchlistId)
        }
        val movieProgress = db.watchProgressDao().getAllMovieProgress()
        val episodeProgress = db.watchProgressDao().getAllEpisodes()

        return JSONObject().apply {
            put("schemaVersion", BACKUP_SCHEMA_VERSION)
            put("exportedAtMs", System.currentTimeMillis())
            put("appVersionName", BuildConfig.VERSION_NAME)
            put("appVersionCode", BuildConfig.VERSION_CODE)
            put("preferences", prefs.exportAllPreferencesJson())
            put("profiles", encodeProfiles(profiles))
            put("watchlists", encodeWatchlists(watchlists))
            put("watchlistItems", encodeWatchlistItems(allWatchlistItems))
            put("movieWatchProgress", encodeMovieProgress(movieProgress))
            put("episodeWatchProgress", encodeEpisodeProgress(episodeProgress))
        }
    }

    internal suspend fun applyBackupJson(
        root: JSONObject,
        prefs: UserPreferencesDataStore,
        db: VSeeTrakrDatabase
    ) {
        root.optJSONObject("preferences")?.let { prefsObj ->
            prefs.importAllPreferencesJson(prefsObj)
        }
        val profiles = decodeProfiles(root.optJSONArray("profiles"))
        profiles.forEach { profile ->
            db.userProfileDao().upsertProfile(profile)
        }
        val watchlists = decodeWatchlists(root.optJSONArray("watchlists"))
        if (watchlists.isNotEmpty()) {
            db.syncedWatchlistDao().upsertWatchlists(watchlists)
        }
        val watchlistItems = decodeWatchlistItems(root.optJSONArray("watchlistItems"))
        if (watchlistItems.isNotEmpty()) {
            db.syncedWatchlistDao().upsertWatchlistItems(watchlistItems)
        }
        val movies = decodeMovieProgress(root.optJSONArray("movieWatchProgress"))
        if (movies.isNotEmpty()) {
            db.watchProgressDao().upsertMoviesProgress(movies)
        }
        val episodes = decodeEpisodeProgress(root.optJSONArray("episodeWatchProgress"))
        if (episodes.isNotEmpty()) {
            db.watchProgressDao().upsertEpisodes(episodes)
        }
    }

    private fun readPendingBackupText(context: Context, backupDirOverride: File?): String? {
        val directFile = resolveBackupFile(backupDirOverride)
        if (directFile.exists() && directFile.length() > 0L) {
            val text = runCatching { directFile.readText(Charsets.UTF_8) }.getOrNull()
            if (!text.isNullOrBlank()) return text
        }
        if (backupDirOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val uri = findMediaStoreDownloadUri(context, BACKUP_FILENAME) ?: return null
            return runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
        }
        return null
    }

    private fun archiveAndConsumeBackup(context: Context, rawJson: String, backupDirOverride: File?) {
        val dir = resolvePublicBackupDir(backupDirOverride)
        val pendingFile = File(dir, BACKUP_FILENAME)
        val archivedFile = File(dir, ARCHIVED_BACKUP_FILENAME)
        runCatching {
            if (dir.exists() || dir.mkdirs()) {
                archivedFile.writeText(rawJson, Charsets.UTF_8)
            }
        }
        runCatching {
            if (pendingFile.exists()) pendingFile.delete()
        }
        if (backupDirOverride == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val uri = findMediaStoreDownloadUri(context, BACKUP_FILENAME)
                if (uri != null) {
                    context.contentResolver.delete(uri, null, null)
                }
            }
        }
    }

    private fun findMediaStoreDownloadUri(context: Context, displayName: String): android.net.Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.RELATIVE_PATH)
            val selection = "${MediaStore.Downloads.DISPLAY_NAME} = ?"
            val args = arrayOf(displayName)
            context.contentResolver.query(collection, projection, selection, args, "${MediaStore.Downloads.DATE_MODIFIED} DESC")
                ?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(MediaStore.Downloads._ID)
                    val relIdx = cursor.getColumnIndex(MediaStore.Downloads.RELATIVE_PATH)
                    while (cursor.moveToNext()) {
                        val rel = if (relIdx >= 0) cursor.getString(relIdx).orEmpty() else ""
                        if (rel.contains(BACKUP_SUBDIR, ignoreCase = true) && idIdx >= 0) {
                            val id = cursor.getLong(idIdx)
                            return@runCatching android.content.ContentUris.withAppendedId(collection, id)
                        }
                    }
                    null
                }
        }.getOrNull()
    }

    private fun writeToMediaStoreDownloads(
        context: Context,
        displayName: String,
        mimeType: String,
        bytes: ByteArray
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val existing = findMediaStoreDownloadUri(context, displayName)
            if (existing != null) {
                runCatching { context.contentResolver.delete(existing, null, null) }
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            context.contentResolver.openOutputStream(uri, "w")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    private fun copyFileToMediaStoreDownloads(
        context: Context,
        sourceFile: File,
        displayName: String,
        mimeType: String
    ): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return runCatching {
            val existing = findMediaStoreDownloadUri(context, displayName)
            if (existing != null) {
                runCatching { context.contentResolver.delete(existing, null, null) }
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$BACKUP_SUBDIR")
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            context.contentResolver.openOutputStream(uri, "w")?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            } ?: return@runCatching false
            true
        }.getOrDefault(false)
    }

    // ── Entity JSON Codecs ──────────────────────────────────────────────────

    private fun encodeProfiles(list: List<UserProfileEntity>): JSONArray = JSONArray().apply {
        list.forEach { p ->
            put(
                JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("avatarColorHex", p.avatarColorHex)
                    put("avatarInitials", p.avatarInitials)
                    put("pinCode", p.pinCode ?: JSONObject.NULL)
                    put("isKidsProfile", p.isKidsProfile)
                    put("askOnStartup", p.askOnStartup)
                    put("createdAtMs", p.createdAtMs)
                }
            )
        }
    }

    private fun decodeProfiles(arr: JSONArray?): List<UserProfileEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                add(
                    UserProfileEntity(
                        id = id,
                        name = name,
                        avatarColorHex = obj.optString("avatarColorHex", UserProfileEntity.DEFAULT_PRIMARY_COLOR_HEX),
                        avatarInitials = obj.optString("avatarInitials", UserProfileEntity.deriveInitials(name)),
                        pinCode = obj.optString("pinCode").takeIf { !obj.isNull("pinCode") && it.isNotBlank() },
                        isKidsProfile = obj.optBoolean("isKidsProfile", false),
                        askOnStartup = obj.optBoolean("askOnStartup", false),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
                    )
                )
            }
        }
    }

    private fun encodeWatchlists(list: List<SyncedWatchlistEntity>): JSONArray = JSONArray().apply {
        list.forEach { wl ->
            put(
                JSONObject().apply {
                    put("watchlistId", wl.watchlistId)
                    put("name", wl.name)
                    put("description", wl.description)
                    put("source", wl.source)
                    put("traktListId", wl.traktListId)
                    put("traktSlug", wl.traktSlug)
                    put("isVipList", wl.isVipList)
                    put("showOnHome", wl.showOnHome)
                    put("homeOrder", wl.homeOrder)
                    put("itemCount", wl.itemCount)
                    put("createdAtMs", wl.createdAtMs)
                    put("updatedAtMs", wl.updatedAtMs)
                    put("profileId", wl.profileId)
                }
            )
        }
    }

    private fun decodeWatchlists(arr: JSONArray?): List<SyncedWatchlistEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("watchlistId").trim()
                if (id.isEmpty()) continue
                add(
                    SyncedWatchlistEntity(
                        watchlistId = id,
                        name = obj.optString("name", "Watchlist"),
                        description = obj.optString("description", ""),
                        source = obj.optString("source", SyncedWatchlistEntity.SOURCE_LOCAL),
                        traktListId = obj.optString("traktListId", ""),
                        traktSlug = obj.optString("traktSlug", ""),
                        isVipList = obj.optBoolean("isVipList", false),
                        showOnHome = obj.optBoolean("showOnHome", false),
                        homeOrder = obj.optInt("homeOrder", 0),
                        itemCount = obj.optInt("itemCount", 0),
                        createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        profileId = obj.optString("profileId", UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                    )
                )
            }
        }
    }

    private fun encodeWatchlistItems(list: List<SyncedWatchlistItemEntity>): JSONArray = JSONArray().apply {
        list.forEach { item ->
            put(
                JSONObject().apply {
                    put("entryKey", item.entryKey)
                    put("watchlistId", item.watchlistId)
                    put("mediaKey", item.mediaKey)
                    put("mediaType", item.mediaType)
                    put("title", item.title)
                    put("year", item.year)
                    put("tmdbId", item.tmdbId)
                    put("traktId", item.traktId)
                    put("imdbId", item.imdbId)
                    put("posterUrl", item.posterUrl ?: JSONObject.NULL)
                    put("backdropUrl", item.backdropUrl ?: JSONObject.NULL)
                    put("rating", item.rating)
                    put("position", item.position)
                    put("addedAtMs", item.addedAtMs)
                    put("isCam", item.isCam)
                }
            )
        }
    }

    private fun decodeWatchlistItems(arr: JSONArray?): List<SyncedWatchlistItemEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val entryKey = obj.optString("entryKey").trim()
                val watchlistId = obj.optString("watchlistId").trim()
                val mediaKey = obj.optString("mediaKey").trim()
                if (entryKey.isEmpty() || watchlistId.isEmpty() || mediaKey.isEmpty()) continue
                add(
                    SyncedWatchlistItemEntity(
                        entryKey = entryKey,
                        watchlistId = watchlistId,
                        mediaKey = mediaKey,
                        mediaType = obj.optString("mediaType", "movie"),
                        title = obj.optString("title", ""),
                        year = obj.optInt("year", 0),
                        tmdbId = obj.optInt("tmdbId", 0),
                        traktId = obj.optInt("traktId", 0),
                        imdbId = obj.optString("imdbId", ""),
                        posterUrl = obj.optString("posterUrl").takeIf { !obj.isNull("posterUrl") && it.isNotBlank() },
                        backdropUrl = obj.optString("backdropUrl").takeIf { !obj.isNull("backdropUrl") && it.isNotBlank() },
                        rating = obj.optDouble("rating", 0.0),
                        position = obj.optInt("position", 0),
                        addedAtMs = obj.optLong("addedAtMs", System.currentTimeMillis()),
                        isCam = obj.optBoolean("isCam", false)
                    )
                )
            }
        }
    }

    private fun encodeMovieProgress(list: List<MovieWatchProgressEntity>): JSONArray = JSONArray().apply {
        list.forEach { m ->
            put(
                JSONObject().apply {
                    put("mediaKey", m.mediaKey)
                    put("tmdbId", m.tmdbId)
                    put("traktId", m.traktId)
                    put("imdbId", m.imdbId)
                    put("title", m.title)
                    put("releaseDate", m.releaseDate ?: JSONObject.NULL)
                    put("runtimeMinutes", m.runtimeMinutes)
                    put("progress", m.progress.toDouble())
                    put("isWatched", m.isWatched)
                    put("lastWatchedAtMs", m.lastWatchedAtMs ?: JSONObject.NULL)
                    put("updatedAtMs", m.updatedAtMs)
                    put("profileId", m.profileId)
                }
            )
        }
    }

    private fun decodeMovieProgress(arr: JSONArray?): List<MovieWatchProgressEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mediaKey = obj.optString("mediaKey").trim()
                if (mediaKey.isEmpty()) continue
                add(
                    MovieWatchProgressEntity(
                        mediaKey = mediaKey,
                        tmdbId = obj.optInt("tmdbId", 0),
                        traktId = obj.optInt("traktId", 0),
                        imdbId = obj.optString("imdbId", ""),
                        title = obj.optString("title", ""),
                        releaseDate = obj.optString("releaseDate").takeIf { !obj.isNull("releaseDate") && it.isNotBlank() },
                        runtimeMinutes = obj.optInt("runtimeMinutes", 0),
                        progress = obj.optDouble("progress", 0.0).toFloat(),
                        isWatched = obj.optBoolean("isWatched", false),
                        lastWatchedAtMs = if (obj.isNull("lastWatchedAtMs")) null else obj.optLong("lastWatchedAtMs"),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        profileId = obj.optString("profileId", UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                    )
                )
            }
        }
    }

    private fun encodeEpisodeProgress(list: List<EpisodeWatchProgressEntity>): JSONArray = JSONArray().apply {
        list.forEach { ep ->
            put(
                JSONObject().apply {
                    put("episodeKey", ep.episodeKey)
                    put("showMediaKey", ep.showMediaKey)
                    put("showTmdbId", ep.showTmdbId)
                    put("showImdbId", ep.showImdbId)
                    put("seasonNumber", ep.seasonNumber)
                    put("episodeNumber", ep.episodeNumber)
                    put("title", ep.title)
                    put("overview", ep.overview)
                    put("airDate", ep.airDate ?: JSONObject.NULL)
                    put("isAvailable", ep.isAvailable)
                    put("runtimeMinutes", ep.runtimeMinutes)
                    put("stillUrl", ep.stillUrl ?: JSONObject.NULL)
                    put("voteAverage", ep.voteAverage)
                    put("progress", ep.progress.toDouble())
                    put("isWatched", ep.isWatched)
                    put("lastWatchedAtMs", ep.lastWatchedAtMs ?: JSONObject.NULL)
                    put("updatedAtMs", ep.updatedAtMs)
                    put("isSeasonPremiere", ep.isSeasonPremiere)
                    put("isSeriesPremiere", ep.isSeriesPremiere)
                    put("isSeasonFinale", ep.isSeasonFinale)
                    put("isSeriesFinale", ep.isSeriesFinale)
                    put("profileId", ep.profileId)
                }
            )
        }
    }

    private fun decodeEpisodeProgress(arr: JSONArray?): List<EpisodeWatchProgressEntity> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val epKey = obj.optString("episodeKey").trim()
                val showKey = obj.optString("showMediaKey").trim()
                if (epKey.isEmpty() || showKey.isEmpty()) continue
                add(
                    EpisodeWatchProgressEntity(
                        episodeKey = epKey,
                        showMediaKey = showKey,
                        showTmdbId = obj.optInt("showTmdbId", 0),
                        showImdbId = obj.optString("showImdbId", ""),
                        seasonNumber = obj.optInt("seasonNumber", 0),
                        episodeNumber = obj.optInt("episodeNumber", 0),
                        title = obj.optString("title", ""),
                        overview = obj.optString("overview", ""),
                        airDate = obj.optString("airDate").takeIf { !obj.isNull("airDate") && it.isNotBlank() },
                        isAvailable = obj.optBoolean("isAvailable", true),
                        runtimeMinutes = obj.optInt("runtimeMinutes", 0),
                        stillUrl = obj.optString("stillUrl").takeIf { !obj.isNull("stillUrl") && it.isNotBlank() },
                        voteAverage = obj.optDouble("voteAverage", 0.0),
                        progress = obj.optDouble("progress", 0.0).toFloat(),
                        isWatched = obj.optBoolean("isWatched", false),
                        lastWatchedAtMs = if (obj.isNull("lastWatchedAtMs")) null else obj.optLong("lastWatchedAtMs"),
                        updatedAtMs = obj.optLong("updatedAtMs", System.currentTimeMillis()),
                        isSeasonPremiere = obj.optBoolean("isSeasonPremiere", false),
                        isSeriesPremiere = obj.optBoolean("isSeriesPremiere", false),
                        isSeasonFinale = obj.optBoolean("isSeasonFinale", false),
                        isSeriesFinale = obj.optBoolean("isSeriesFinale", false),
                        profileId = obj.optString("profileId", UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID)
                    )
                )
            }
        }
    }
}
