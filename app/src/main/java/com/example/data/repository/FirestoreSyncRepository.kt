package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.model.EpisodeProgress
import com.example.model.HouseholdProfile
import com.example.model.OperationType
import com.example.model.TvLaunchCommand
import com.example.model.UserAccount
import com.example.model.UserWatchlist
import com.example.model.VodTitle
import com.example.model.WatchedRecord
import com.example.model.WatchlistEntry
import com.example.model.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class FirestoreSyncRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "doc_default" }

    // --- OBSERVE STREAMS ---

    fun observeUserAccount(userId: String): Flow<UserAccount?> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeProfiles(userId: String): Flow<List<HouseholdProfile>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/profiles"
        emitAll(
            db.collection("users").document(userId).collection("profiles")
                .snapshots()
                .map { snap -> snap.toObjects(HouseholdProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchlists(userId: String): Flow<List<UserWatchlist>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/watchlists"
        emitAll(
            db.collection("users").document(userId).collection("watchlists")
                .snapshots()
                .map { snap -> snap.toObjects(UserWatchlist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchlistItems(userId: String): Flow<List<WatchlistEntry>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/watchlist_items"
        emitAll(
            db.collection("users").document(userId).collection("watchlist_items")
                .snapshots()
                .map { snap -> snap.toObjects(WatchlistEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchedHistory(userId: String): Flow<List<WatchedRecord>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/watched_history"
        emitAll(
            db.collection("users").document(userId).collection("watched_history")
                .snapshots()
                .map { snap -> snap.toObjects(WatchedRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeEpisodeProgress(userId: String): Flow<List<EpisodeProgress>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/episode_progress"
        emitAll(
            db.collection("users").document(userId).collection("episode_progress")
                .snapshots()
                .map { snap -> snap.toObjects(EpisodeProgress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observePersonalRatings(userId: String): Flow<List<PersonalRatingDoc>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/personal_ratings"
        emitAll(
            db.collection("users").document(userId).collection("personal_ratings")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val mediaKey = doc.getString("mediaKey")?.trim().orEmpty()
                        val rating = doc.getLong("rating")?.toInt() ?: return@mapNotNull null
                        if (mediaKey.isBlank() || rating !in 0..4) return@mapNotNull null
                        PersonalRatingDoc(
                            mediaKey = mediaKey,
                            mediaType = doc.getString("mediaType").orEmpty().ifBlank { "MOVIE" },
                            profileId = doc.getString("profileId").orEmpty().ifBlank { "prof_main" },
                            tmdbId = (doc.getLong("tmdbId") ?: 0L).toInt(),
                            title = doc.getString("title").orEmpty(),
                            rating = rating,
                            updatedAtMs = doc.getLong("updatedAtMs")
                                ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                                ?: 0L
                        )
                    }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun upsertPersonalRating(
        profileId: String,
        mediaKey: String,
        mediaType: String,
        tmdbId: Int,
        title: String,
        rating: Int
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            require(rating in 0..4) { "Personal rating must be between 0 and 4." }
            val safeProfile = profileId.trim().take(64).ifBlank { "prof_main" }
            val safeKey = mediaKey.trim().take(100)
            require(safeKey.isNotEmpty()) { "Media key cannot be empty." }
            val docId = sanitizeDocId("${safeProfile}_$safeKey")
            val ref = db.collection("users").document(uid).collection("personal_ratings").document(docId)
            path = ref.path
            val safeMediaType = if (mediaType.equals("SHOW", true) || mediaType.equals("tv", true)) "SHOW" else "MOVIE"
            val safeTitle = title.trim().take(200).ifBlank { "Untitled" }
            val nowMs = System.currentTimeMillis()
            val exists = ref.get().await().exists()
            if (exists) {
                ref.update(
                    mapOf(
                        "rating" to rating.toLong(),
                        "title" to safeTitle,
                        "updatedAtMs" to nowMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "mediaKey" to safeKey,
                        "mediaType" to safeMediaType,
                        "tmdbId" to tmdbId.coerceAtLeast(0).toLong(),
                        "title" to safeTitle,
                        "rating" to rating.toLong(),
                        "updatedAtMs" to nowMs,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePersonalRating(
        profileId: String,
        mediaKey: String
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeProfile = profileId.trim().take(64).ifBlank { "prof_main" }
            val safeKey = mediaKey.trim().take(100)
            if (safeKey.isEmpty()) return Result.success(Unit)
            val docId = sanitizeDocId("${safeProfile}_$safeKey")
            val ref = db.collection("users").document(uid).collection("personal_ratings").document(docId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun handleStreamError(error: Throwable, op: OperationType, path: String, expectedUid: String) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    // --- BOOTSTRAP & PROFILE MANAGEMENT ---

    suspend fun ensureUserInitialized(displayName: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val snap = userRef.get().await()
            val safeName = displayName.trim().take(80).ifBlank { "vSeeBox Viewer" }

            if (!snap.exists()) {
                val safeEmail = auth.currentUser?.email?.trim().orEmpty().take(160)
                val safeAppVersion = com.example.BuildConfig.VERSION_NAME.take(64)
                val safeDeviceModel = "${android.os.Build.MANUFACTURER.orEmpty()} ${android.os.Build.MODEL.orEmpty()}".trim().take(120)
                userRef.set(
                    mapOf(
                        "userId" to uid,
                        "email" to safeEmail,
                        "displayName" to safeName,
                        "activeProfileId" to "prof_main",
                        "darkModeEnabled" to true,
                        "notificationsEnabled" to true,
                        "autoScrobbleEnabled" to true,
                        "preferredVodApp" to "HEAT_VOD",
                        "homeWatchlistIdsJson" to "{}",
                        "upNextViewMode" to "BOTH",
                        "updateFeedUrl" to "",
                        "vodLaunchMode" to "WATCH_ON_VSEEBOX",
                        "autoPlayOnLaunch" to false,
                        "appVersion" to safeAppVersion,
                        "deviceModel" to safeDeviceModel,
                        "tier" to "founder",
                        "status" to "active",
                        "betaAccess" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "lastSeenAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            }

            // Only seed default profile/watchlist when the account has none yet,
            // so deleted defaults never resurrect when signing in on a second device.
            val existingProfiles = userRef.collection("profiles").limit(1).get().await()
            if (existingProfiles.isEmpty) {
                val profileRef = userRef.collection("profiles").document("prof_main")
                profileRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to "Living Room",
                        "avatarColorHex" to "#00E5FF",
                        "kidFriendly" to false,
                        "preferredGenres" to listOf("Sci-Fi", "Action", "Drama"),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val existingWatchlists = userRef.collection("watchlists").limit(1).get().await()
            if (existingWatchlists.isEmpty) {
                val defaultWlRef = userRef.collection("watchlists").document("wl_main")
                defaultWlRef.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to "prof_main",
                        "name" to "Must Watch",
                        "description" to "Synced queue for vSeeBox V6 Plus",
                        "iconKey" to "bookmark",
                        "itemCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateAccountPreferences(
        activeProfileId: String? = null,
        darkModeEnabled: Boolean? = null,
        notificationsEnabled: Boolean? = null,
        autoScrobbleEnabled: Boolean? = null,
        preferredVodApp: String? = null,
        homeWatchlistIdsJson: String? = null,
        upNextViewMode: String? = null,
        updateFeedUrl: String? = null,
        traktAccessToken: String? = null,
        traktRefreshToken: String? = null,
        traktExpiresAt: Long? = null,
        dismissedUpNextJson: String? = null,
        dismissedRecommendedJson: String? = null,
        vodLaunchMode: String? = null,
        autoPlayOnLaunch: Boolean? = null
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            activeProfileId?.let { updates["activeProfileId"] = it.take(64) }
            darkModeEnabled?.let { updates["darkModeEnabled"] = it }
            notificationsEnabled?.let { updates["notificationsEnabled"] = it }
            autoScrobbleEnabled?.let { updates["autoScrobbleEnabled"] = it }
            preferredVodApp?.let { updates["preferredVodApp"] = it }
            homeWatchlistIdsJson?.let { updates["homeWatchlistIdsJson"] = it.take(4000) }
            upNextViewMode?.takeIf { it in setOf("POSTERS", "LIST", "BOTH") }?.let { updates["upNextViewMode"] = it }
            updateFeedUrl?.let { updates["updateFeedUrl"] = it.take(300) }
            traktAccessToken?.let { updates["traktAccessToken"] = it.take(512) }
            traktRefreshToken?.let { updates["traktRefreshToken"] = it.take(512) }
            traktExpiresAt?.let { updates["traktExpiresAt"] = it.coerceAtLeast(0L) }
            dismissedUpNextJson?.let { updates["dismissedUpNextJson"] = it.take(4000) }
            dismissedRecommendedJson?.let { updates["dismissedRecommendedJson"] = it.take(4000) }
            vodLaunchMode?.takeIf { it in setOf("WATCH_ON_VSEEBOX", "DIRECT_VOD") }?.let { updates["vodLaunchMode"] = it }
            autoPlayOnLaunch?.let { updates["autoPlayOnLaunch"] = it }
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createHouseholdProfile(
        name: String,
        avatarColorHex: String,
        kidFriendly: Boolean,
        preferredGenres: List<String>
    ): Result<String> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(40).ifBlank { return Result.failure(IllegalArgumentException("Profile name required")) }
            val profileId = sanitizeDocId("prof_${System.currentTimeMillis()}")
            val ref = db.collection("users").document(uid).collection("profiles").document(profileId)
            path = ref.path
            ref.set(
                mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "avatarColorHex" to avatarColorHex.take(16),
                    "kidFriendly" to kidFriendly,
                    "preferredGenres" to preferredGenres.take(10),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(profileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // --- WATCHLISTS ---

    suspend fun createWatchlist(
        profileId: String,
        name: String,
        description: String?,
        iconKey: String
    ): Result<String> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val cleanName = name.trim().take(60)
            require(cleanName.isNotEmpty()) { "Watchlist name cannot be empty" }
            val watchlistId = sanitizeDocId("wl_${System.currentTimeMillis()}")
            val ref = db.collection("users").document(uid).collection("watchlists").document(watchlistId)
            path = ref.path
            val payload = mutableMapOf<String, Any?>(
                "userId" to uid,
                "profileId" to profileId.take(64),
                "name" to cleanName,
                "description" to description?.trim()?.take(200)?.takeIf { it.isNotEmpty() },
                "iconKey" to iconKey.take(32).ifBlank { "bookmark" },
                "itemCount" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }
            @Suppress("UNCHECKED_CAST")
            ref.set(payload as Map<String, Any>).await()
            Result.success(watchlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWatchlist(watchlistId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(watchlistId)
            val userDoc = db.collection("users").document(uid)
            val wlRef = userDoc.collection("watchlists").document(safeId)
            path = wlRef.path
            val itemsSnap = userDoc.collection("watchlist_items")
                .whereEqualTo("watchlistId", safeId)
                .get()
                .await()
            val batch = db.batch()
            itemsSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(wlRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addTitleToWatchlist(
        watchlistId: String,
        profileId: String,
        title: VodTitle
    ): Result<Boolean> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeWatchlistId = sanitizeDocId(watchlistId)
            val safeMediaKey = sanitizeDocId(title.mediaKey)
            val entryId = sanitizeDocId("${safeWatchlistId}_$safeMediaKey")
            val itemsCol = db.collection("users").document(uid).collection("watchlist_items")
            val ref = itemsCol.document(entryId)
            path = ref.path

            val directSnap = ref.get().await()
            val existingInList = if (!directSnap.exists()) {
                val snap = itemsCol.whereEqualTo("watchlistId", safeWatchlistId).get().await()
                val normTitle = title.title.trim().lowercase()
                snap.documents.firstOrNull { doc ->
                    val docType = doc.getString("mediaType").orEmpty()
                    val docTmdb = (doc.getLong("tmdbId") ?: 0L).toInt()
                    val docTitle = doc.getString("title").orEmpty().trim().lowercase()
                    val docYear = (doc.getLong("releaseYear") ?: 0L).toInt()
                    (title.tmdbId > 0 && docTmdb == title.tmdbId && docType.equals(title.mediaType.apiValue, true)) ||
                        (docType.equals(title.mediaType.apiValue, true) && docTitle == normTitle &&
                            (title.releaseYear == 0 || docYear == 0 || docYear == title.releaseYear))
                }
            } else {
                directSnap
            }

            val payload = mapOf(
                "userId" to uid,
                "watchlistId" to safeWatchlistId,
                "profileId" to profileId.take(64),
                "mediaKey" to title.mediaKey.take(80),
                "mediaType" to title.mediaType.apiValue,
                "tmdbId" to title.tmdbId.coerceAtLeast(0).toLong(),
                "traktId" to title.traktId.coerceAtLeast(0).toLong(),
                "title" to title.title.trim().take(200).ifBlank { "Untitled" },
                "posterUrl" to title.posterUrl?.take(500),
                "releaseYear" to title.releaseYear.coerceIn(0, 2100).toLong(),
                "genresCsv" to title.genres.joinToString(",").take(200),
                "contentRating" to title.contentRating.take(20),
                "ratingScore" to title.primaryRating.coerceIn(0.0, 10.0),
                "vodSourcesCsv" to title.vodApps.joinToString(",").take(120),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            if (existingInList != null && existingInList.exists()) {
                val updateMap = payload.toMutableMap()
                updateMap.remove("userId")
                updateMap.remove("createdAt")
                updateMap.remove("profileId")
                updateMap.remove("mediaKey")
                updateMap.remove("mediaType")
                @Suppress("UNCHECKED_CAST")
                existingInList.reference.update(updateMap as Map<String, Any>).await()
                Result.success(false)
            } else {
                @Suppress("UNCHECKED_CAST")
                ref.set(payload as Map<String, Any>).await()
                db.collection("users").document(uid).collection("watchlists").document(safeWatchlistId)
                    .update(
                        mapOf(
                            "itemCount" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeWatchlistEntry(entryId: String, watchlistId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeEntry = sanitizeDocId(entryId)
            val safeWl = sanitizeDocId(watchlistId)
            val ref = db.collection("users").document(uid).collection("watchlist_items").document(safeEntry)
            path = ref.path
            ref.delete().await()
            val wlRef = db.collection("users").document(uid).collection("watchlists").document(safeWl)
            val count = (wlRef.get().await().getLong("itemCount") ?: 0L)
            if (count > 0L) {
                wlRef.update(
                    mapOf(
                        "itemCount" to FieldValue.increment(-1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- WATCHED HISTORY & RATINGS ---

    suspend fun upsertWatchedRecord(
        profileId: String,
        title: VodTitle,
        watchedCompleted: Boolean,
        progressPercent: Int,
        userRating: Int? = null,
        lastSeason: Int = 0,
        lastEpisode: Int = 0
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val docId = sanitizeDocId("${profileId}_${title.mediaKey}")
            val ref = db.collection("users").document(uid).collection("watched_history").document(docId)
            path = ref.path
            val existingSnap = ref.get().await()
            val resolvedRating = (userRating ?: (existingSnap.getLong("userRating")?.toInt() ?: 0)).coerceIn(0, 10).toLong()

            if (existingSnap.exists()) {
                val updates = mutableMapOf<String, Any?>(
                    "title" to title.title.trim().take(200).ifBlank { "Untitled" },
                    "posterUrl" to title.posterUrl?.take(500),
                    "genresCsv" to title.genres.joinToString(",").take(200),
                    "releaseYear" to title.releaseYear.coerceIn(0, 2100).toLong(),
                    "userRating" to resolvedRating,
                    "watchedCompleted" to watchedCompleted,
                    "progressPercent" to progressPercent.coerceIn(0, 100).toLong(),
                    "runtimeMinutes" to title.runtimeMinutes.coerceIn(0, 600).toLong(),
                    "lastSeason" to lastSeason.coerceIn(0, 200).toLong(),
                    "lastEpisode" to lastEpisode.coerceIn(0, 2000).toLong(),
                    "tmdbId" to title.tmdbId.coerceAtLeast(0).toLong(),
                    "traktId" to title.traktId.coerceAtLeast(0).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                @Suppress("UNCHECKED_CAST")
                ref.update(updates as Map<String, Any>).await()
            } else {
                val createMap = mapOf(
                    "userId" to uid,
                    "profileId" to profileId.take(64),
                    "mediaKey" to title.mediaKey.take(80),
                    "mediaType" to title.mediaType.apiValue,
                    "tmdbId" to title.tmdbId.coerceAtLeast(0).toLong(),
                    "traktId" to title.traktId.coerceAtLeast(0).toLong(),
                    "title" to title.title.trim().take(200).ifBlank { "Untitled" },
                    "posterUrl" to title.posterUrl?.take(500),
                    "genresCsv" to title.genres.joinToString(",").take(200),
                    "releaseYear" to title.releaseYear.coerceIn(0, 2100).toLong(),
                    "userRating" to resolvedRating,
                    "watchedCompleted" to watchedCompleted,
                    "progressPercent" to progressPercent.coerceIn(0, 100).toLong(),
                    "runtimeMinutes" to title.runtimeMinutes.coerceIn(0, 600).toLong(),
                    "lastSeason" to lastSeason.coerceIn(0, 200).toLong(),
                    "lastEpisode" to lastEpisode.coerceIn(0, 2000).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null }
                @Suppress("UNCHECKED_CAST")
                ref.set(createMap as Map<String, Any>).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- EPISODE PROGRESS ---

    suspend fun setEpisodeWatched(
        profileId: String,
        showMediaKey: String,
        tmdbShowId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String,
        watched: Boolean
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val epDocId = sanitizeDocId("${profileId}_${showMediaKey}_s${seasonNumber}_e${episodeNumber}")
            val ref = db.collection("users").document(uid).collection("episode_progress").document(epDocId)
            path = ref.path
            val exists = ref.get().await().exists()
            if (exists) {
                ref.update(
                    mapOf(
                        "episodeTitle" to episodeTitle.take(200),
                        "watched" to watched,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to profileId.take(64),
                        "showMediaKey" to showMediaKey.take(80),
                        "tmdbShowId" to tmdbShowId.coerceAtLeast(0).toLong(),
                        "seasonNumber" to seasonNumber.coerceIn(0, 200).toLong(),
                        "episodeNumber" to episodeNumber.coerceIn(0, 2000).toLong(),
                        "episodeTitle" to episodeTitle.take(200),
                        "watched" to watched,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- PLAY ON TV REMOTE LAUNCH COMMANDS ---

    fun observePendingTvCommands(userId: String): Flow<List<TvLaunchCommand>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/tv_commands"
        emitAll(
            db.collection("users").document(userId).collection("tv_commands")
                .whereEqualTo("status", "PENDING")
                .snapshots()
                .map { snap ->
                    snap.toObjects(TvLaunchCommand::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeTvCommandStatus(userId: String, commandId: String): Flow<String?> = flow {
        if (userId.isBlank() || commandId.isBlank() || auth.currentUser?.uid != userId) {
            emit(null)
            return@flow
        }
        val safeId = sanitizeDocId(commandId)
        val path = "users/$userId/tv_commands/$safeId"
        emitAll(
            db.collection("users").document(userId).collection("tv_commands").document(safeId)
                .snapshots()
                .map { snap -> snap.getString("status") }
                .catch { error ->
                    handleStreamError(error, OperationType.GET, path, userId)
                    emit(null)
                }
        )
    }

    suspend fun sendTvLaunchCommand(
        sourceDeviceId: String,
        sourceDeviceName: String,
        item: VodTitle,
        watchOnVseeBoxUrl: String,
        targetVodApp: String,
        seasonNumber: Int?,
        episodeNumber: Int?,
        episodeTitle: String?,
        autoPlay: Boolean
    ): Result<String> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val commandId = sanitizeDocId("cmd_${System.currentTimeMillis()}")
            val ref = db.collection("users").document(uid).collection("tv_commands").document(commandId)
            path = ref.path
            val safeTarget = targetVodApp.takeIf { it in setOf("HEAT_VOD", "VOD_ULTRA", "ASK") } ?: "HEAT_VOD"
            ref.set(
                mapOf(
                    "userId" to uid,
                    "sourceDeviceId" to sourceDeviceId.trim().take(80).ifBlank { "dev_unknown" },
                    "sourceDeviceName" to sourceDeviceName.trim().take(80).ifBlank { "Phone" },
                    "status" to "PENDING",
                    "mediaKey" to item.mediaKey.trim().take(80).ifBlank { "media_unknown" },
                    "mediaType" to item.mediaType.apiValue,
                    "title" to item.title.trim().take(200).ifBlank { "Untitled" },
                    "tmdbId" to item.tmdbId.coerceAtLeast(0).toLong(),
                    "imdbId" to item.imdbId.trim().take(32),
                    "slug" to item.slug.trim().take(200),
                    "watchOnVseeBoxUrl" to watchOnVseeBoxUrl.trim().take(600),
                    "targetVodApp" to safeTarget,
                    "seasonNumber" to (seasonNumber ?: 0).coerceIn(0, 200).toLong(),
                    "episodeNumber" to (episodeNumber ?: 0).coerceIn(0, 2000).toLong(),
                    "episodeTitle" to (episodeTitle ?: "").trim().take(200),
                    "autoPlay" to autoPlay,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(commandId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTvCommandStatus(commandId: String, status: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(commandId)
            val safeStatus = status.takeIf { it in setOf("PENDING", "EXECUTED", "DISMISSED") } ?: "EXECUTED"
            val ref = db.collection("users").document(uid).collection("tv_commands").document(safeId)
            path = ref.path
            ref.update(
                mapOf(
                    "status" to safeStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- CROSS-DEVICE CLOUD WATCHLISTS & PROGRESS SYNC (users/{uid}/watchlists & users/{uid}/progress) ---

    fun observeCloudWatchlists(userId: String): Flow<List<CloudWatchlistDoc>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/watchlists"
        emitAll(
            db.collection("users").document(userId).collection("watchlists")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val name = doc.getString("name")?.trim().orEmpty()
                        if (name.isBlank()) return@mapNotNull null
                        CloudWatchlistDoc(
                            watchlistId = doc.id,
                            name = name,
                            description = doc.getString("description").orEmpty(),
                            source = doc.getString("source").orEmpty().ifBlank { "local" },
                            traktListId = doc.getString("traktListId").orEmpty(),
                            traktSlug = doc.getString("traktSlug").orEmpty(),
                            isVipList = doc.getBoolean("isVipList") ?: false,
                            showOnHome = doc.getBoolean("showOnHome") ?: false,
                            homeOrder = (doc.getLong("homeOrder") ?: 0L).toInt(),
                            itemCount = (doc.getLong("itemCount") ?: 0L).toInt(),
                            itemsJson = doc.getString("itemsJson").orEmpty(),
                            updatedAtMs = doc.getLong("updatedAtMs")
                                ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                                ?: 0L
                        )
                    }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeCloudProgress(userId: String): Flow<List<CloudProgressDoc>> = flow {
        if (userId.isBlank() || auth.currentUser?.uid != userId) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/progress"
        emitAll(
            db.collection("users").document(userId).collection("progress")
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val mediaKey = doc.getString("mediaKey")?.trim().orEmpty().ifBlank { doc.id }
                        if (mediaKey.isBlank()) return@mapNotNull null
                        CloudProgressDoc(
                            mediaKey = mediaKey,
                            mediaType = doc.getString("mediaType").orEmpty().ifBlank { "MOVIE" },
                            tmdbId = (doc.getLong("tmdbId") ?: 0L).toInt(),
                            traktId = (doc.getLong("traktId") ?: 0L).toInt(),
                            imdbId = doc.getString("imdbId").orEmpty(),
                            title = doc.getString("title").orEmpty(),
                            progress = (doc.getDouble("progress") ?: 0.0).toFloat().coerceIn(0f, 1f),
                            percentComplete = (doc.getLong("percentComplete") ?: 0L).toInt().coerceIn(0, 100),
                            isWatched = doc.getBoolean("isWatched") ?: false,
                            lastWatchedAtMs = doc.getLong("lastWatchedAtMs"),
                            episodesJson = doc.getString("episodesJson").orEmpty(),
                            updatedAtMs = doc.getLong("updatedAtMs")
                                ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                                ?: 0L
                        )
                    }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    suspend fun upsertCloudWatchlist(
        doc: CloudWatchlistDoc,
        profileId: String = "prof_main"
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(doc.watchlistId)
            val ref = db.collection("users").document(uid).collection("watchlists").document(safeId)
            path = ref.path
            val exists = ref.get().await().exists()
            val safeItemsJson = doc.itemsJson.take(195_000)
            if (exists) {
                ref.update(
                    mapOf(
                        "name" to doc.name.trim().take(80).ifBlank { "Watchlist" },
                        "description" to doc.description.trim().take(300),
                        "iconKey" to "bookmark",
                        "itemCount" to doc.itemCount.coerceIn(0, 10_000).toLong(),
                        "showOnHome" to doc.showOnHome,
                        "homeOrder" to doc.homeOrder.coerceIn(0, 1000).toLong(),
                        "source" to doc.source.take(32).ifBlank { "local" },
                        "traktListId" to doc.traktListId.take(80),
                        "traktSlug" to doc.traktSlug.take(120),
                        "isVipList" to doc.isVipList,
                        "itemsJson" to safeItemsJson,
                        "updatedAtMs" to doc.updatedAtMs.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to profileId.take(64).ifBlank { "prof_main" },
                        "name" to doc.name.trim().take(80).ifBlank { "Watchlist" },
                        "description" to doc.description.trim().take(300),
                        "iconKey" to "bookmark",
                        "itemCount" to doc.itemCount.coerceIn(0, 10_000).toLong(),
                        "showOnHome" to doc.showOnHome,
                        "homeOrder" to doc.homeOrder.coerceIn(0, 1000).toLong(),
                        "source" to doc.source.take(32).ifBlank { "local" },
                        "traktListId" to doc.traktListId.take(80),
                        "traktSlug" to doc.traktSlug.take(120),
                        "isVipList" to doc.isVipList,
                        "itemsJson" to safeItemsJson,
                        "updatedAtMs" to doc.updatedAtMs.coerceAtLeast(0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Persists a Combined Watchlist definition to `users/{uid}/watchlists/{combinedId}`
     * using `source = "combined"` and structured metadata in `itemsJson` so it syncs
     * seamlessly across devices under the existing zero-trust Firestore rules.
     */
    suspend fun upsertCombinedWatchlist(
        profileId: String,
        definition: com.example.ember.CombinedWatchlistDefinition,
        mergedItemCount: Int = 0
    ): Result<Unit> {
        val doc = CloudWatchlistDoc(
            watchlistId = definition.id,
            name = definition.name,
            description = "Combined (${definition.memberListIds.size} watchlists)",
            source = com.example.ember.CombinedWatchlistDefinition.SOURCE_COMBINED,
            showOnHome = definition.showOnHome,
            homeOrder = 0,
            itemCount = mergedItemCount.coerceAtLeast(0),
            itemsJson = com.example.ember.CombinedWatchlistEngine.encodeMetadataJson(definition),
            updatedAtMs = definition.updatedAtMs
        )
        return upsertCloudWatchlist(doc = doc, profileId = profileId)
    }

    /**
     * Deletes ONLY the combined watchlist document from Firestore without touching
     * any underlying member source watchlists.
     */
    suspend fun deleteCombinedWatchlist(combinedId: String): Result<Unit> =
        deleteWatchlist(combinedId)

    suspend fun upsertCloudProgress(doc: CloudProgressDoc): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeKey = sanitizeDocId(doc.mediaKey)
            val ref = db.collection("users").document(uid).collection("progress").document(safeKey)
            path = ref.path
            val exists = ref.get().await().exists()
            val safeMediaType = if (doc.mediaType.equals("SHOW", true) || doc.mediaType.equals("tv", true)) "SHOW" else "MOVIE"
            val baseMap = mutableMapOf<String, Any>(
                "mediaType" to safeMediaType,
                "tmdbId" to doc.tmdbId.coerceAtLeast(0).toLong(),
                "traktId" to doc.traktId.coerceAtLeast(0).toLong(),
                "imdbId" to doc.imdbId.trim().take(32),
                "title" to doc.title.trim().take(200),
                "progress" to doc.progress.coerceIn(0f, 1f).toDouble(),
                "percentComplete" to doc.percentComplete.coerceIn(0, 100).toLong(),
                "isWatched" to doc.isWatched,
                "episodesJson" to doc.episodesJson.take(195_000),
                "updatedAtMs" to doc.updatedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            doc.lastWatchedAtMs?.takeIf { it >= 0L }?.let { baseMap["lastWatchedAtMs"] = it }

            if (exists) {
                ref.update(baseMap).await()
            } else {
                baseMap["userId"] = uid
                baseMap["mediaKey"] = safeKey.take(100)
                baseMap["createdAt"] = FieldValue.serverTimestamp()
                ref.set(baseMap).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateHomePreferences(
        homeWatchlistIdsJson: String? = null,
        homeWatchlistOrderJson: String? = null,
        watchedThreshold: Float? = null
    ): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            homeWatchlistIdsJson?.let { updates["homeWatchlistIdsJson"] = it.take(4000) }
            homeWatchlistOrderJson?.let { updates["homeWatchlistOrderJson"] = it.take(4000) }
            watchedThreshold?.let { updates["watchedThreshold"] = it.coerceIn(0.5f, 1.0f).toDouble() }
            if (updates.size > 1) {
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- ONE-SHOT CLOUD FETCHERS & BIDIRECTIONAL TIMESTAMP CONFLICT RESOLUTION ---

    suspend fun fetchCloudWatchlists(userId: String = requireUserId()): Result<List<CloudWatchlistDoc>> {
        val path = "users/$userId/watchlists"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.failure(SecurityException("Cross-user Firestore read denied."))
            val snap = db.collection("users").document(uid).collection("watchlists").get().await()
            val docs = snap.documents.mapNotNull { doc ->
                val name = doc.getString("name")?.trim().orEmpty()
                if (name.isBlank()) return@mapNotNull null
                CloudWatchlistDoc(
                    watchlistId = doc.id,
                    name = name,
                    description = doc.getString("description").orEmpty(),
                    source = doc.getString("source").orEmpty().ifBlank { "local" },
                    traktListId = doc.getString("traktListId").orEmpty(),
                    traktSlug = doc.getString("traktSlug").orEmpty(),
                    isVipList = doc.getBoolean("isVipList") ?: false,
                    showOnHome = doc.getBoolean("showOnHome") ?: false,
                    homeOrder = (doc.getLong("homeOrder") ?: 0L).toInt(),
                    itemCount = (doc.getLong("itemCount") ?: 0L).toInt(),
                    itemsJson = doc.getString("itemsJson").orEmpty(),
                    updatedAtMs = doc.getLong("updatedAtMs")
                        ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                        ?: 0L
                )
            }
            Result.success(docs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudProgress(userId: String = requireUserId()): Result<List<CloudProgressDoc>> {
        val path = "users/$userId/progress"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.failure(SecurityException("Cross-user Firestore read denied."))
            val snap = db.collection("users").document(uid).collection("progress").get().await()
            val docs = snap.documents.mapNotNull { doc ->
                val mediaKey = doc.getString("mediaKey")?.trim().orEmpty().ifBlank { doc.id }
                if (mediaKey.isBlank()) return@mapNotNull null
                CloudProgressDoc(
                    mediaKey = mediaKey,
                    mediaType = doc.getString("mediaType").orEmpty().ifBlank { "MOVIE" },
                    tmdbId = (doc.getLong("tmdbId") ?: 0L).toInt(),
                    traktId = (doc.getLong("traktId") ?: 0L).toInt(),
                    imdbId = doc.getString("imdbId").orEmpty(),
                    title = doc.getString("title").orEmpty(),
                    progress = (doc.getDouble("progress") ?: 0.0).toFloat().coerceIn(0f, 1f),
                    percentComplete = (doc.getLong("percentComplete") ?: 0L).toInt().coerceIn(0, 100),
                    isWatched = doc.getBoolean("isWatched") ?: false,
                    lastWatchedAtMs = doc.getLong("lastWatchedAtMs"),
                    episodesJson = doc.getString("episodesJson").orEmpty(),
                    updatedAtMs = doc.getLong("updatedAtMs")
                        ?: doc.getTimestamp("updatedAt")?.toDate()?.time
                        ?: 0L
                )
            }
            Result.success(docs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    /**
     * Timestamp-guarded cloud write under `users/{uid}/watchlists/{watchlistId}`.
     * Returns `true` if local document won and was pushed, or `false` if remote was newer.
     */
    suspend fun upsertCloudWatchlistIfNewer(
        doc: CloudWatchlistDoc,
        profileId: String = "prof_main"
    ): Result<Boolean> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(doc.watchlistId)
            val ref = db.collection("users").document(uid).collection("watchlists").document(safeId)
            path = ref.path
            val existing = ref.get().await()
            val remoteUpdatedAt = existing.getLong("updatedAtMs")
                ?: existing.getTimestamp("updatedAt")?.toDate()?.time
                ?: 0L
            if (existing.exists() && remoteUpdatedAt > doc.updatedAtMs) {
                return Result.success(false)
            }
            upsertCloudWatchlist(doc, profileId).map { true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Timestamp-guarded cloud write under `users/{uid}/progress/{mediaKey}`.
     * Returns `true` if local document won and was pushed, or `false` if remote was newer.
     */
    suspend fun upsertCloudProgressIfNewer(doc: CloudProgressDoc): Result<Boolean> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeKey = sanitizeDocId(doc.mediaKey)
            val ref = db.collection("users").document(uid).collection("progress").document(safeKey)
            path = ref.path
            val existing = ref.get().await()
            val remoteUpdatedAt = existing.getLong("updatedAtMs")
                ?: existing.getTimestamp("updatedAt")?.toDate()?.time
                ?: 0L
            if (existing.exists() && remoteUpdatedAt > doc.updatedAtMs) {
                return Result.success(false)
            }
            upsertCloudProgress(doc).map { true }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudWatchlist(watchlistId: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(watchlistId)
            val ref = db.collection("users").document(uid).collection("watchlists").document(safeId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCloudProgress(mediaKey: String): Result<Unit> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeKey = sanitizeDocId(mediaKey)
            val ref = db.collection("users").document(uid).collection("progress").document(safeKey)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    /**
     * Full bidirectional sync for `users/{uid}/watchlists` using latest-`updatedAtMs`-wins
     * conflict resolution: pushes newer local watchlists to Firestore and invokes
     * [onApplyRemote] for newer cloud watchlists.
     */
    suspend fun syncBidirectionalWatchlists(
        localWatchlists: List<CloudWatchlistDoc>,
        onApplyRemote: suspend (CloudWatchlistDoc) -> Unit,
        profileId: String = "prof_main"
    ): Result<BidirectionalSyncReport> {
        return try {
            val uid = requireUserId()
            val remote = fetchCloudWatchlists(uid).getOrThrow()
            val plan = TimestampConflictResolver.resolveByTimestamp(
                localItems = localWatchlists,
                remoteItems = remote,
                keySelector = { sanitizeDocId(it.watchlistId) },
                updatedAtSelector = { it.updatedAtMs }
            )
            var pushed = 0
            plan.toPushToCloud.forEach { localDoc ->
                if (upsertCloudWatchlist(localDoc, profileId).isSuccess) pushed++
            }
            var pulled = 0
            plan.toApplyLocally.forEach { remoteDoc ->
                onApplyRemote(remoteDoc)
                pulled++
            }
            Result.success(
                BidirectionalSyncReport(
                    collection = "users/$uid/watchlists",
                    pushedCount = pushed,
                    pulledCount = pulled,
                    unchangedCount = plan.unchangedCount,
                    conflictsResolvedCount = plan.conflictsResolvedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Full bidirectional sync for `users/{uid}/progress` using latest-`updatedAtMs`-wins
     * conflict resolution: pushes newer local progress to Firestore and invokes
     * [onApplyRemote] for newer cloud progress.
     */
    suspend fun syncBidirectionalProgress(
        localProgress: List<CloudProgressDoc>,
        onApplyRemote: suspend (CloudProgressDoc) -> Unit
    ): Result<BidirectionalSyncReport> {
        return try {
            val uid = requireUserId()
            val remote = fetchCloudProgress(uid).getOrThrow()
            val plan = TimestampConflictResolver.resolveByTimestamp(
                localItems = localProgress,
                remoteItems = remote,
                keySelector = { sanitizeDocId(it.mediaKey) },
                updatedAtSelector = { it.updatedAtMs }
            )
            var pushed = 0
            plan.toPushToCloud.forEach { localDoc ->
                if (upsertCloudProgress(localDoc).isSuccess) pushed++
            }
            var pulled = 0
            plan.toApplyLocally.forEach { remoteDoc ->
                onApplyRemote(remoteDoc)
                pulled++
            }
            Result.success(
                BidirectionalSyncReport(
                    collection = "users/$uid/progress",
                    pushedCount = pushed,
                    pulledCount = pulled,
                    unchangedCount = plan.unchangedCount,
                    conflictsResolvedCount = plan.conflictsResolvedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    // --- PER-PROFILE CLOUD SYNC (users/{uid}/profiles/{profileId} for non-kids profiles) ---

    fun profileDocumentPath(uid: String, profileId: String): String =
        "users/$uid/profiles/${sanitizeDocId(profileId)}"

    fun profileWatchlistsCollectionPath(uid: String, profileId: String): String =
        "${profileDocumentPath(uid, profileId)}/watchlists"

    fun profileProgressCollectionPath(uid: String, profileId: String): String =
        "${profileDocumentPath(uid, profileId)}/progress"

    /**
     * Syncs an individual household profile to its own distinct Firestore subcollection
     * (`users/{uid}/profiles/{profileId}`, plus nested `watchlists` and `progress`).
     *
     * Kids profiles (`isKidsProfile == true`) are intentionally kept strictly device-local
     * and skipped during cloud sync. Raw 4-digit PIN codes are never uploaded to Firestore.
     */
    suspend fun syncNonKidsProfileToCloud(
        profile: com.example.data.local.UserProfileEntity,
        settingsSnapshot: com.example.data.local.ProfilePreferencesSnapshot,
        localWatchlists: List<CloudWatchlistDoc>,
        localProgress: List<CloudProgressDoc>
    ): Result<ProfileCloudSyncOutcome> {
        if (profile.isKidsProfile) {
            return Result.success(ProfileCloudSyncOutcome.SkippedKidsProfile(profile.id))
        }
        var path = "users"
        return try {
            val uid = requireUserId()
            val safeProfileId = sanitizeDocId(profile.id)
            val profileRef = db.collection("users")
                .document(uid)
                .collection("profiles")
                .document(safeProfileId)
            path = profileRef.path

            val now = Timestamp.now()
            val existing = profileRef.get().await()
            val createdAt = existing.getTimestamp("createdAt") ?: now

            val payload = hashMapOf<String, Any>(
                "userId" to uid,
                "name" to profile.name.trim().take(40).ifBlank { "Profile" },
                "avatarColorHex" to profile.avatarColorHex.ifBlank { "#6366F1" },
                "avatarInitials" to profile.avatarInitials.take(4).ifBlank { "P" },
                "kidFriendly" to false,
                "isKidsProfile" to false,
                "askOnStartup" to profile.askOnStartup,
                "hasPin" to profile.isPinProtected,
                "preferredGenres" to emptyList<String>(),
                "defaultFilterJson" to settingsSnapshot.defaultFilterJson.take(8_000),
                "smartListsJson" to settingsSnapshot.smartListsJson.take(32_000),
                "homeWatchlistIdsJson" to settingsSnapshot.homeWatchlistIdsJson.take(4_000),
                "homeWatchlistOrderJson" to settingsSnapshot.homeWatchlistOrderJson.take(4_000),
                "watchedThreshold" to settingsSnapshot.watchedThreshold.toDouble(),
                "hideCam" to settingsSnapshot.hideCam,
                "updatedAtMs" to System.currentTimeMillis(),
                "createdAt" to createdAt,
                "updatedAt" to now
            )
            profileRef.set(payload, SetOptions.merge()).await()

            // Sync profile-isolated watchlists under users/{uid}/profiles/{profileId}/watchlists
            var watchlistsPushed = 0
            localWatchlists.forEach { wl ->
                val safeWlId = sanitizeDocId(wl.watchlistId)
                val wlRef = profileRef.collection("watchlists").document(safeWlId)
                val wlExisting = wlRef.get().await()
                val wlCreatedAt = wlExisting.getTimestamp("createdAt") ?: now
                val wlData = hashMapOf<String, Any>(
                    "userId" to uid,
                    "profileId" to safeProfileId,
                    "name" to wl.name.take(80),
                    "description" to wl.description.take(300),
                    "iconKey" to "list",
                    "itemCount" to wl.itemCount.coerceIn(0, 10_000),
                    "showOnHome" to wl.showOnHome,
                    "homeOrder" to wl.homeOrder.coerceIn(0, 1000),
                    "source" to wl.source.take(32),
                    "traktListId" to wl.traktListId.take(80),
                    "traktSlug" to wl.traktSlug.take(120),
                    "isVipList" to wl.isVipList,
                    "itemsJson" to wl.itemsJson.take(190_000),
                    "updatedAtMs" to wl.updatedAtMs.coerceAtLeast(0L),
                    "createdAt" to wlCreatedAt,
                    "updatedAt" to now
                )
                wlRef.set(wlData, SetOptions.merge()).await()
                watchlistsPushed++
            }

            // Sync profile-isolated progress under users/{uid}/profiles/{profileId}/progress
            var progressPushed = 0
            localProgress.forEach { prog ->
                val safeKey = sanitizeDocId(prog.mediaKey)
                val progRef = profileRef.collection("progress").document(safeKey)
                val progExisting = progRef.get().await()
                val progCreatedAt = progExisting.getTimestamp("createdAt") ?: now
                val progData = hashMapOf<String, Any>(
                    "userId" to uid,
                    "mediaKey" to prog.mediaKey.take(100),
                    "mediaType" to if (prog.mediaType.equals("SHOW", true)) "SHOW" else "MOVIE",
                    "tmdbId" to prog.tmdbId.coerceAtLeast(0),
                    "traktId" to prog.traktId.coerceAtLeast(0),
                    "imdbId" to prog.imdbId.take(32),
                    "title" to prog.title.take(200),
                    "progress" to prog.progress.coerceIn(0f, 1f).toDouble(),
                    "percentComplete" to prog.percentComplete.coerceIn(0, 100),
                    "isWatched" to prog.isWatched,
                    "lastWatchedAtMs" to (prog.lastWatchedAtMs ?: 0L).coerceAtLeast(0L),
                    "episodesJson" to prog.episodesJson.take(190_000),
                    "updatedAtMs" to prog.updatedAtMs.coerceAtLeast(0L),
                    "createdAt" to progCreatedAt,
                    "updatedAt" to now
                )
                progRef.set(progData, SetOptions.merge()).await()
                progressPushed++
            }

            Result.success(
                ProfileCloudSyncOutcome.Synced(
                    profileId = profile.id,
                    firestorePath = profileRef.path,
                    watchlistsSynced = watchlistsPushed,
                    progressSynced = progressPushed
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- SILENT MULTI-USER TELEMETRY & GLOBAL APP CONFIG (ZERO PAYWALLS) ---

    /**
     * Merges lightweight user presence and future entitlement metadata into `users/{uid}`
     * (`SetOptions.merge()`). Sets `createdAt` and default `tier`/`status`/`betaAccess` ONLY
     * when missing so existing server-managed values and original creation timestamps are preserved.
     */
    suspend fun syncSignedInUserTelemetry(
        email: String,
        displayName: String,
        appVersion: String,
        deviceModel: String
    ): Result<UserAccount?> {
        var path = "users"
        return try {
            val uid = requireUserId()
            val userRef = db.collection("users").document(uid)
            path = userRef.path
            val snap = userRef.get().await()
            val safeName = displayName.trim().take(80).ifBlank { "vSeeBox Viewer" }
            val safeEmail = email.trim().take(160)
            val safeVersion = appVersion.trim().take(64)
            val safeModel = deviceModel.trim().take(120)

            val payload = mutableMapOf<String, Any>(
                "email" to safeEmail,
                "displayName" to safeName,
                "appVersion" to safeVersion,
                "deviceModel" to safeModel,
                "lastSeenAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            if (!snap.exists()) {
                payload["userId"] = uid
                payload["activeProfileId"] = "prof_main"
                payload["darkModeEnabled"] = true
                payload["notificationsEnabled"] = true
                payload["autoScrobbleEnabled"] = true
                payload["preferredVodApp"] = "HEAT_VOD"
                payload["tier"] = "founder"
                payload["status"] = "active"
                payload["betaAccess"] = true
                payload["createdAt"] = FieldValue.serverTimestamp()
            } else {
                if (snap.getString("tier").isNullOrBlank()) {
                    payload["tier"] = "founder"
                }
                if (snap.getString("status").isNullOrBlank()) {
                    payload["status"] = "active"
                }
                if (!snap.contains("betaAccess")) {
                    payload["betaAccess"] = true
                }
                if (snap.getTimestamp("createdAt") == null) {
                    payload["createdAt"] = FieldValue.serverTimestamp()
                }
            }

            userRef.set(payload, SetOptions.merge()).await()
            val updatedSnap = runCatching { userRef.get().await() }.getOrNull() ?: snap
            val account = updatedSnap.toObject(
                UserAccount::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            )
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Fetches read-only remote app configuration from `app_config/global`.
     * Returns safe non-blocking defaults when the document does not exist.
     */
    suspend fun fetchGlobalAppConfig(): Result<com.example.auth.GlobalAppConfig> {
        val path = "app_config/global"
        return try {
            requireUserId()
            val doc = db.collection("app_config").document("global").get().await()
            if (!doc.exists()) {
                return Result.success(com.example.auth.GlobalAppConfig())
            }
            val config = com.example.auth.GlobalAppConfig(
                inviteOnly = doc.getBoolean("inviteOnly") ?: false,
                minVersionCode = (doc.getLong("minVersionCode") ?: 1L).toInt().coerceAtLeast(1),
                bannerMessage = doc.getString("bannerMessage")?.trim()?.takeIf { it.isNotBlank() },
                enforceTiers = doc.getBoolean("enforceTiers") ?: false
            )
            Result.success(config)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    companion object {
        private fun sanitizeStaticDocId(raw: String): String =
            raw.trim().replace(Regex("[^a-zA-Z0-9._:-]"), "_").take(120).ifBlank { "default" }

        fun profileDocumentPath(uid: String, profileId: String): String =
            "users/$uid/profiles/${sanitizeStaticDocId(profileId)}"

        fun profileWatchlistsCollectionPath(uid: String, profileId: String): String =
            "${profileDocumentPath(uid, profileId)}/watchlists"

        fun profileProgressCollectionPath(uid: String, profileId: String): String =
            "${profileDocumentPath(uid, profileId)}/progress"

        fun isEligibleForCloudSync(profile: com.example.data.local.UserProfileEntity): Boolean =
            !profile.isKidsProfile
    }
}

sealed interface ProfileCloudSyncOutcome {
    data class SkippedKidsProfile(val profileId: String) : ProfileCloudSyncOutcome
    data class Synced(
        val profileId: String,
        val firestorePath: String,
        val watchlistsSynced: Int,
        val progressSynced: Int
    ) : ProfileCloudSyncOutcome
}

data class BidirectionalSyncReport(
    val collection: String,
    val pushedCount: Int,
    val pulledCount: Int,
    val unchangedCount: Int,
    val conflictsResolvedCount: Int
)

data class TimestampSyncPlan<T>(
    val toPushToCloud: List<T>,
    val toApplyLocally: List<T>,
    val unchangedCount: Int,
    val conflictsResolvedCount: Int
)

/**
 * Pure, deterministic latest-timestamp-wins conflict resolver shared by
 * `users/{uid}/watchlists` and `users/{uid}/progress` bidirectional sync.
 */
object TimestampConflictResolver {
    fun <T> resolveByTimestamp(
        localItems: List<T>,
        remoteItems: List<T>,
        keySelector: (T) -> String,
        updatedAtSelector: (T) -> Long
    ): TimestampSyncPlan<T> {
        val localByKey = localItems.associateBy(keySelector)
        val remoteByKey = remoteItems.associateBy(keySelector)
        val allKeys = (localByKey.keys + remoteByKey.keys)

        val toPush = mutableListOf<T>()
        val toPull = mutableListOf<T>()
        var unchanged = 0
        var conflicts = 0

        for (key in allKeys) {
            val local = localByKey[key]
            val remote = remoteByKey[key]
            when {
                local != null && remote == null -> toPush.add(local)
                local == null && remote != null -> toPull.add(remote)
                local != null && remote != null -> {
                    val localTs = updatedAtSelector(local)
                    val remoteTs = updatedAtSelector(remote)
                    when {
                        localTs > remoteTs -> {
                            toPush.add(local)
                            conflicts++
                        }
                        remoteTs > localTs -> {
                            toPull.add(remote)
                            conflicts++
                        }
                        else -> unchanged++
                    }
                }
            }
        }
        return TimestampSyncPlan(
            toPushToCloud = toPush,
            toApplyLocally = toPull,
            unchangedCount = unchanged,
            conflictsResolvedCount = conflicts
        )
    }
}

data class CloudWatchlistDoc(
    val watchlistId: String,
    val name: String,
    val description: String = "",
    val source: String = "local",
    val traktListId: String = "",
    val traktSlug: String = "",
    val isVipList: Boolean = false,
    val showOnHome: Boolean = false,
    val homeOrder: Int = 0,
    val itemCount: Int = 0,
    val itemsJson: String = "[]",
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class CloudProgressDoc(
    val mediaKey: String,
    val mediaType: String, // MOVIE | SHOW
    val tmdbId: Int = 0,
    val traktId: Int = 0,
    val imdbId: String = "",
    val title: String = "",
    val progress: Float = 0f,
    val percentComplete: Int = 0,
    val isWatched: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val episodesJson: String = "[]",
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class PersonalRatingDoc(
    val mediaKey: String,
    val mediaType: String, // MOVIE | SHOW
    val profileId: String = "prof_main",
    val tmdbId: Int = 0,
    val title: String = "",
    val rating: Int = 0, // 0..4 personal rating scale
    val updatedAtMs: Long = System.currentTimeMillis()
)

