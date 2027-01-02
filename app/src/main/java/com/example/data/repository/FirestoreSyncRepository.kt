package com.example.data.repository

import android.content.Context
import android.util.Log
import com.example.R
import com.example.data.local.UserProfileEntity
import com.example.diagnostics.DebugLogBuffer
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
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap

class FirestoreSyncRepository(
    private val dbOrNull: FirebaseFirestore?,
    private val authOrNull: FirebaseAuth? = FirebaseRuntimeGuard.safeFirebaseAuth(),
    private val appContext: Context? = null
) {
    constructor(context: Context) : this(
        FirebaseRuntimeGuard.safeFirestore(context),
        FirebaseRuntimeGuard.safeFirebaseAuth(context),
        context.applicationContext ?: context
    )

    private fun resolvedDbOrNull(): FirebaseFirestore? =
        dbOrNull ?: appContext?.let { FirebaseRuntimeGuard.safeFirestore(it) }

    private fun resolvedAuthOrNull(): FirebaseAuth? =
        authOrNull ?: FirebaseRuntimeGuard.safeFirebaseAuth(appContext)

    private val db: FirebaseFirestore
        get() = resolvedDbOrNull() ?: throw IllegalStateException("Firebase Firestore is not initialized.")

    private val auth: FirebaseAuth?
        get() = resolvedAuthOrNull()

    val isAvailable: Boolean
        get() = resolvedDbOrNull() != null && resolvedAuthOrNull() != null

    private fun requireUserId(): String =
        auth?.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")

    private val knownExistingDocPaths = ConcurrentHashMap.newKeySet<String>()

    private fun sanitizeDocId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120).ifBlank { "doc_default" }

    private fun normalizeProfileId(profileId: String?): String =
        profileId?.trim()?.take(64)?.ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
            ?: UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID

    private fun canonicalProgressDocId(profileId: String, rawMediaKey: String): String {
        val safeProfile = normalizeProfileId(profileId)
        val unscoped = UserProfileEntity.unscopeKey(safeProfile, rawMediaKey.trim())
            .replace("movie/", "movie_")
            .replace("show/", "tv_")
            .replace("tv/", "tv_")
        return if (safeProfile == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID) {
            sanitizeDocId(unscoped)
        } else {
            sanitizeDocId("${safeProfile}_$unscoped")
        }
    }

    private fun logSyncInfo(message: String) {
        runCatching { Log.d(SYNC_LOG_TAG, message) }
        runCatching { DebugLogBuffer.add(SYNC_DEBUG_TAG, message, bridgeToErrorLog = false) }
    }

    private fun logSyncWarn(message: String) {
        runCatching { Log.w(SYNC_LOG_TAG, message) }
        runCatching { DebugLogBuffer.add(SYNC_DEBUG_TAG, message, bridgeToErrorLog = true) }
    }

    /**
     * Guards every Firestore real-time listener against cold-start FirebaseAuth readiness races
     * and uninitialized Firestore instances. Never silently strands a collector in an empty state
     * without emitting a structured diagnostic entry.
     */
    private suspend fun awaitListenerReady(
        op: OperationType,
        path: String,
        requestedUid: String,
        waitTimeoutMs: Long = AUTH_READY_WAIT_MS
    ): FirebaseFirestore? {
        if (requestedUid.isBlank()) {
            logSyncWarn("listener_gated reason=blank_uid op=${op.value} uid=<blank> path=$path")
            return null
        }
        val firestore = resolvedDbOrNull()
        if (firestore == null) {
            logSyncWarn("listener_gated reason=firestore_unavailable op=${op.value} uid=$requestedUid path=$path")
            return null
        }
        val firebaseAuth = resolvedAuthOrNull()
        if (firebaseAuth == null) {
            logSyncWarn("listener_gated reason=auth_unavailable op=${op.value} uid=$requestedUid path=$path")
            return null
        }
        val immediateUid = firebaseAuth.currentUser?.uid
        if (immediateUid == requestedUid) {
            logSyncInfo("listener_attach op=${op.value} uid=$requestedUid path=$path")
            return firestore
        }
        if (immediateUid == null && waitTimeoutMs > 0L) {
            logSyncInfo("listener_auth_wait op=${op.value} requestedUid=$requestedUid path=$path timeoutMs=$waitTimeoutMs")
            val awaitedUid = withTimeoutOrNull(waitTimeoutMs) {
                callbackFlow<String?> {
                    val listener = FirebaseAuth.AuthStateListener { fa ->
                        val active = fa.currentUser?.uid
                        if (active != null) {
                            trySend(active)
                        }
                    }
                    firebaseAuth.addAuthStateListener(listener)
                    firebaseAuth.currentUser?.uid?.let { trySend(it) }
                    awaitClose { firebaseAuth.removeAuthStateListener(listener) }
                }.firstOrNull { it == requestedUid }
            }
            if (awaitedUid == requestedUid) {
                logSyncInfo("listener_attach_after_auth_wait op=${op.value} uid=$requestedUid path=$path")
                return firestore
            }
        }
        val finalUid = firebaseAuth.currentUser?.uid
        logSyncWarn(
            "listener_gated reason=uid_mismatch op=${op.value} requestedUid=$requestedUid " +
                "activeAuthUid=${finalUid ?: "null"} path=$path"
        )
        return null
    }

    private fun resolveUpdatedAtMs(doc: DocumentSnapshot): Long {
        val explicitMs = (doc.get("updatedAtMs") as? Number)?.toLong()
        val updatedTsMs = runCatching {
            doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
        }.getOrNull()
        val createdTsMs = runCatching {
            doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time
        }.getOrNull()
        return resolveTimestampMs(
            explicitUpdatedAtMs = explicitMs,
            serverUpdatedAtMs = updatedTsMs,
            fallbackCreatedAtMs = createdTsMs
        )
    }

    private fun parseCloudWatchlistDoc(doc: DocumentSnapshot): CloudWatchlistDoc? {
        val isDeleted = doc.getBoolean("isDeleted") ?: false
        val rawName = doc.getString("name")?.trim().orEmpty()
        if (rawName.isBlank() && !isDeleted) return null
        val profileId = normalizeProfileId(doc.getString("profileId"))
        val ownerEmail = CanonicalSyncEngine.normalizeEmail(doc.getString("ownerEmail"))
        val source = doc.getString("source")?.trim().orEmpty()
            .ifBlank { doc.getString("type")?.trim().orEmpty() }
            .ifBlank { "local" }
        val showOnHome = doc.getBoolean("showOnHome")
            ?: doc.getBoolean("isRailEnabled")
            ?: false
        return CloudWatchlistDoc(
            watchlistId = doc.id,
            name = rawName.ifBlank { "Deleted Watchlist" },
            description = doc.getString("description").orEmpty(),
            source = source,
            traktListId = doc.getString("traktListId").orEmpty(),
            traktSlug = doc.getString("traktSlug").orEmpty(),
            isVipList = doc.getBoolean("isVipList") ?: false,
            showOnHome = showOnHome,
            homeOrder = (doc.getLong("homeOrder") ?: 0L).toInt(),
            itemCount = (doc.getLong("itemCount") ?: 0L).toInt(),
            itemsJson = doc.getString("itemsJson").orEmpty(),
            updatedAtMs = resolveUpdatedAtMs(doc),
            profileId = profileId,
            ownerEmail = ownerEmail,
            isDeleted = isDeleted
        )
    }

    private fun parseCloudProgressDoc(doc: DocumentSnapshot): CloudProgressDoc? {
        val rawMediaKey = doc.getString("mediaKey")?.trim().orEmpty()
            .ifBlank { doc.getString("canonicalKey")?.trim().orEmpty() }
            .ifBlank { doc.id }
        if (rawMediaKey.isBlank()) return null
        val profileId = normalizeProfileId(doc.getString("profileId"))
        val progressPctFromDoc = (doc.get("progressPct") as? Number)?.toDouble()
        val rawProgress = (doc.get("progress") as? Number)?.toDouble()
            ?: progressPctFromDoc?.div(100.0)
            ?: 0.0
        val percent = (doc.get("percentComplete") as? Number)?.toInt()
            ?: progressPctFromDoc?.toInt()
            ?: (rawProgress * 100.0).toInt()
        val mediaTypeRaw = doc.getString("mediaType").orEmpty().ifBlank {
            if (rawMediaKey.startsWith("tv_", true) || rawMediaKey.startsWith("show_", true)) "SHOW" else "MOVIE"
        }
        val safeMediaType = if (mediaTypeRaw.equals("SHOW", true) || mediaTypeRaw.equals("tv", true)) "SHOW" else "MOVIE"
        val updatedAtMs = resolveUpdatedAtMs(doc)
        var episodesJson = doc.getString("episodesJson").orEmpty()
        if (episodesJson.isBlank() && safeMediaType == "SHOW") {
            val season = (doc.get("season") as? Number)?.toInt() ?: -1
            val episode = (doc.get("episode") as? Number)?.toInt() ?: -1
            if (season >= 0 && episode > 0) {
                val isWatched = doc.getBoolean("isWatched") ?: false
                val lw = (doc.get("lastWatchedAtMs") as? Number)?.toLong()
                val obj = org.json.JSONObject().apply {
                    put("s", season)
                    put("e", episode)
                    put("w", isWatched)
                    put("p", rawProgress.coerceIn(0.0, 1.0))
                    if (lw != null && lw > 0L) put("lw", lw)
                    put("u", updatedAtMs)
                }
                episodesJson = org.json.JSONArray().put(obj).toString()
            }
        }
        return CloudProgressDoc(
            mediaKey = UserProfileEntity.unscopeKey(profileId, rawMediaKey),
            mediaType = safeMediaType,
            tmdbId = (doc.get("tmdbId") as? Number)?.toInt() ?: 0,
            traktId = (doc.get("traktId") as? Number)?.toInt() ?: 0,
            imdbId = doc.getString("imdbId").orEmpty(),
            title = doc.getString("title").orEmpty(),
            progress = rawProgress.toFloat().coerceIn(0f, 1f),
            percentComplete = percent.coerceIn(0, 100),
            isWatched = doc.getBoolean("isWatched") ?: false,
            lastWatchedAtMs = (doc.get("lastWatchedAtMs") as? Number)?.toLong(),
            episodesJson = episodesJson,
            updatedAtMs = updatedAtMs,
            profileId = profileId,
            unwatchedAtMs = (doc.get("unwatchedAtMs") as? Number)?.toLong()
        )
    }

    private fun parsePersonalRatingDoc(
        doc: DocumentSnapshot,
        fallbackProfileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID
    ): PersonalRatingDoc? {
        val mediaKey = doc.getString("mediaKey")?.trim().orEmpty()
            .ifBlank { doc.getString("canonicalKey")?.trim().orEmpty() }
            .ifBlank { doc.id }
        val rating = (doc.get("rating") as? Number)?.toInt()
            ?: (doc.get("personalRating") as? Number)?.toInt()
            ?: return null
        if (mediaKey.isBlank() || rating !in 0..4) return null
        return PersonalRatingDoc(
            mediaKey = mediaKey,
            mediaType = doc.getString("mediaType").orEmpty().ifBlank { "MOVIE" },
            profileId = normalizeProfileId(doc.getString("profileId") ?: fallbackProfileId),
            tmdbId = (doc.get("tmdbId") as? Number)?.toInt() ?: 0,
            title = doc.getString("title").orEmpty(),
            rating = rating,
            updatedAtMs = resolveUpdatedAtMs(doc)
        )
    }

    /**
     * Writes an existing document in a single network round-trip without a blocking pre-write
     * server `ref.get().await()`:
     * - When the document is known in session memory or local Firestore cache (`Source.CACHE`,
     *   zero network I/O), uses `SetOptions.merge()` with [updateFields] so immutable fields like
     *   `createdAt` (and untouched fields such as `userRating`) are preserved automatically; if the
     *   document was removed remotely (`PERMISSION_DENIED` on implicit create), falls back once to
     *   creating via `SetOptions.merge()` with [createFields].
     * - When not yet known locally, attempts `ref.update(updateFields)` directly and only falls
     *   back to `ref.set(createFields, SetOptions.merge())` on `NOT_FOUND`.
     */
    private suspend fun mergeOrCreateWithoutPreRead(
        ref: DocumentReference,
        updateFields: Map<String, Any>,
        createFields: Map<String, Any>
    ) {
        val docPath = ref.path
        val knownLocally = (docPath in knownExistingDocPaths) ||
            runCatching { ref.get(Source.CACHE).await().exists() }.getOrDefault(false)

        if (knownLocally) {
            try {
                ref.set(updateFields, SetOptions.merge()).await()
                knownExistingDocPaths.add(docPath)
                return
            } catch (e: FirebaseFirestoreException) {
                if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED &&
                    e.code != FirebaseFirestoreException.Code.NOT_FOUND
                ) {
                    throw e
                }
                knownExistingDocPaths.remove(docPath)
            }
            ref.set(createFields, SetOptions.merge()).await()
            knownExistingDocPaths.add(docPath)
            return
        }

        try {
            ref.update(updateFields).await()
            knownExistingDocPaths.add(docPath)
        } catch (e: FirebaseFirestoreException) {
            if (e.code != FirebaseFirestoreException.Code.NOT_FOUND) {
                throw e
            }
            ref.set(createFields, SetOptions.merge()).await()
            knownExistingDocPaths.add(docPath)
        }
    }

    // --- OBSERVE STREAMS ---

    fun observeUserAccount(userId: String): Flow<UserAccount?> = flow {
        val path = "users/$userId"
        val firestore = awaitListenerReady(OperationType.GET, path, userId)
        if (firestore == null) {
            emit(null)
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    val account = snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo(
                        "snapshot uid=$userId path=$path exists=${snap.exists()} " +
                            "fromCache=${snap.metadata.isFromCache} updatedAtMs=${resolveUpdatedAtMs(snap)}"
                    )
                    account
                }
                .catch { error ->
                    handleStreamError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    fun observeProfiles(userId: String): Flow<List<HouseholdProfile>> = flow {
        val path = "users/$userId/profiles"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("profiles")
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(HouseholdProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchlists(userId: String): Flow<List<UserWatchlist>> = flow {
        val path = "users/$userId/watchlists"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("watchlists")
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(UserWatchlist::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchlistItems(userId: String): Flow<List<WatchlistEntry>> = flow {
        val path = "users/$userId/watchlist_items"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("watchlist_items")
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(WatchlistEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeWatchedHistory(userId: String): Flow<List<WatchedRecord>> = flow {
        val path = "users/$userId/watched_history"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("watched_history")
                .snapshots()
                .map { snap ->
                    snap.documents.forEach { knownExistingDocPaths.add(it.reference.path) }
                    val items = snap.toObjects(WatchedRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeEpisodeProgress(userId: String): Flow<List<EpisodeProgress>> = flow {
        val path = "users/$userId/episode_progress"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("episode_progress")
                .snapshots()
                .map { snap ->
                    snap.documents.forEach { knownExistingDocPaths.add(it.reference.path) }
                    val items = snap.toObjects(EpisodeProgress::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observePersonalRatings(userId: String): Flow<List<PersonalRatingDoc>> = flow {
        val path = "users/$userId/personal_ratings"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("personal_ratings")
                .snapshots()
                .map { snap ->
                    val parsed = snap.documents.mapNotNull { doc -> parsePersonalRatingDoc(doc) }
                    val maxTs = parsed.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} parsed=${parsed.size} " +
                            "maxUpdatedAtMs=$maxTs fromCache=${snap.metadata.isFromCache}"
                    )
                    parsed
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
            val safeProfile = normalizeProfileId(profileId)
            val safeKey = UserProfileEntity.unscopeKey(safeProfile, mediaKey.trim()).take(100)
            require(safeKey.isNotEmpty()) { "Media key cannot be empty." }
            val docId = sanitizeDocId("${safeProfile}_$safeKey")
            val ref = db.collection("users").document(uid).collection("personal_ratings").document(docId)
            path = ref.path
            val safeMediaType = if (mediaType.equals("SHOW", true) || mediaType.equals("tv", true)) "SHOW" else "MOVIE"
            val safeTitle = title.trim().take(200).ifBlank { "Untitled" }
            val nowMs = System.currentTimeMillis()
            val updatePayload = mapOf(
                "rating" to rating.toLong(),
                "personalRating" to rating.toLong(),
                "title" to safeTitle,
                "profileId" to safeProfile,
                "mediaKey" to safeKey,
                "canonicalKey" to safeKey,
                "updatedAtMs" to nowMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                ref.update(updatePayload).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    ref.set(
                        mapOf(
                            "userId" to uid,
                            "profileId" to safeProfile,
                            "mediaKey" to safeKey,
                            "canonicalKey" to safeKey,
                            "mediaType" to safeMediaType,
                            "tmdbId" to tmdbId.coerceAtLeast(0).toLong(),
                            "title" to safeTitle,
                            "rating" to rating.toLong(),
                            "personalRating" to rating.toLong(),
                            "updatedAtMs" to nowMs,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    throw e
                }
            }
            // Mirror to profile-scoped ratings subcollection so dual-path reads stay aligned
            mirrorProfileRatingInternal(
                firestore = db,
                uid = uid,
                profileId = safeProfile,
                canonicalKey = safeKey,
                mediaType = safeMediaType,
                personalRating = rating,
                updatedAtMs = nowMs
            )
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
            val safeProfile = normalizeProfileId(profileId)
            val safeKey = UserProfileEntity.unscopeKey(safeProfile, mediaKey.trim()).take(100)
            if (safeKey.isEmpty()) return Result.success(Unit)
            val docId = sanitizeDocId("${safeProfile}_$safeKey")
            val ref = db.collection("users").document(uid).collection("personal_ratings").document(docId)
            path = ref.path
            ref.delete().await()
            // Also delete mirrored profile-scoped rating doc
            val profileRatingRef = db.collection("users").document(uid)
                .collection("profiles").document(sanitizeDocId(safeProfile))
                .collection("ratings").document(sanitizeDocId(safeKey))
            try {
                profileRatingRef.delete().await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.DELETE, profileRatingRef.path)
            }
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
        val codeName = firestoreError?.code?.name ?: "NON_FIRESTORE_ERROR"
        val activeUid = auth?.currentUser?.uid
        logSyncWarn(
            "listener_error op=${op.value} code=$codeName expectedUid=$expectedUid " +
                "activeAuthUid=${activeUid ?: "null"} path=$path err=${firestoreError?.message ?: error.message ?: error.javaClass.simpleName}"
        )
        val exceptionToLog = firestoreError ?: (error as? Exception) ?: RuntimeException(error)
        handleFirestoreError(exceptionToLog, op, path)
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
                val safeEmail = auth?.currentUser?.email?.trim().orEmpty().take(160)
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
            val safeTitle = title.title.trim().take(200).ifBlank { "Untitled" }
            val safePosterUrl = title.posterUrl?.take(500)
            val safeGenresCsv = title.genres.joinToString(",").take(200)
            val safeReleaseYear = title.releaseYear.coerceIn(0, 2100).toLong()
            val safeProgress = progressPercent.coerceIn(0, 100).toLong()
            val safeRuntime = title.runtimeMinutes.coerceIn(0, 600).toLong()
            val safeLastSeason = lastSeason.coerceIn(0, 200).toLong()
            val safeLastEpisode = lastEpisode.coerceIn(0, 2000).toLong()
            val safeTmdbId = title.tmdbId.coerceAtLeast(0).toLong()
            val safeTraktId = title.traktId.coerceAtLeast(0).toLong()

            // Omit userRating when null on update/merge so any existing server rating is preserved
            // without a pre-write server read.
            val updateFields = mutableMapOf<String, Any?>(
                "title" to safeTitle,
                "posterUrl" to safePosterUrl,
                "genresCsv" to safeGenresCsv,
                "releaseYear" to safeReleaseYear,
                "userRating" to userRating?.coerceIn(0, 10)?.toLong(),
                "watchedCompleted" to watchedCompleted,
                "progressPercent" to safeProgress,
                "runtimeMinutes" to safeRuntime,
                "lastSeason" to safeLastSeason,
                "lastEpisode" to safeLastEpisode,
                "tmdbId" to safeTmdbId,
                "traktId" to safeTraktId,
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            val createFields = mapOf(
                "userId" to uid,
                "profileId" to profileId.take(64),
                "mediaKey" to title.mediaKey.take(80),
                "mediaType" to title.mediaType.apiValue,
                "tmdbId" to safeTmdbId,
                "traktId" to safeTraktId,
                "title" to safeTitle,
                "posterUrl" to safePosterUrl,
                "genresCsv" to safeGenresCsv,
                "releaseYear" to safeReleaseYear,
                "userRating" to (userRating ?: 0).coerceIn(0, 10).toLong(),
                "watchedCompleted" to watchedCompleted,
                "progressPercent" to safeProgress,
                "runtimeMinutes" to safeRuntime,
                "lastSeason" to safeLastSeason,
                "lastEpisode" to safeLastEpisode,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null }

            @Suppress("UNCHECKED_CAST")
            mergeOrCreateWithoutPreRead(
                ref = ref,
                updateFields = updateFields as Map<String, Any>,
                createFields = createFields as Map<String, Any>
            )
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
            val safeEpisodeTitle = episodeTitle.take(200)
            val updateFields = mapOf<String, Any>(
                "episodeTitle" to safeEpisodeTitle,
                "watched" to watched,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            val createFields = mapOf<String, Any>(
                "userId" to uid,
                "profileId" to profileId.take(64),
                "showMediaKey" to showMediaKey.take(80),
                "tmdbShowId" to tmdbShowId.coerceAtLeast(0).toLong(),
                "seasonNumber" to seasonNumber.coerceIn(0, 200).toLong(),
                "episodeNumber" to episodeNumber.coerceIn(0, 2000).toLong(),
                "episodeTitle" to safeEpisodeTitle,
                "watched" to watched,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            mergeOrCreateWithoutPreRead(
                ref = ref,
                updateFields = updateFields,
                createFields = createFields
            )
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
        val path = "users/$userId/tv_commands"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("tv_commands")
                .whereEqualTo("status", "PENDING")
                .snapshots()
                .map { snap ->
                    val items = snap.toObjects(TvLaunchCommand::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                    logSyncInfo("snapshot uid=$userId path=$path docs=${snap.size()} fromCache=${snap.metadata.isFromCache}")
                    items
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeTvCommandStatus(userId: String, commandId: String): Flow<String?> = flow {
        val safeId = sanitizeDocId(commandId)
        val path = "users/$userId/tv_commands/$safeId"
        if (commandId.isBlank()) {
            logSyncWarn("listener_gated reason=blank_command_id op=get uid=$userId path=$path")
            emit(null)
            return@flow
        }
        val firestore = awaitListenerReady(OperationType.GET, path, userId)
        if (firestore == null) {
            emit(null)
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("tv_commands").document(safeId)
                .snapshots()
                .map { snap ->
                    val status = snap.getString("status")
                    logSyncInfo("snapshot uid=$userId path=$path exists=${snap.exists()} status=$status fromCache=${snap.metadata.isFromCache}")
                    status
                }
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
        val path = "users/$userId/watchlists"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("watchlists")
                .snapshots()
                .map { snap ->
                    val docs = snap.documents.mapNotNull { doc -> parseCloudWatchlistDoc(doc) }
                    val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} parsed=${docs.size} " +
                            "maxUpdatedAtMs=$maxTs fromCache=${snap.metadata.isFromCache}"
                    )
                    docs
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeCloudProgress(userId: String): Flow<List<CloudProgressDoc>> = flow {
        val path = "users/$userId/progress"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId).collection("progress")
                .snapshots()
                .map { snap ->
                    val docs = snap.documents.mapNotNull { doc -> parseCloudProgressDoc(doc) }
                    val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} parsed=${docs.size} " +
                            "maxUpdatedAtMs=$maxTs fromCache=${snap.metadata.isFromCache}"
                    )
                    docs
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeProfileWatchlists(userId: String, profileId: String): Flow<List<StructuredWatchlistDoc>> = flow {
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/$userId/profiles/$safeProfile/watchlists"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId)
                .collection("profiles").document(safeProfile)
                .collection("watchlists")
                .snapshots()
                .map { snap ->
                    val docs = snap.documents.map { doc -> parseStructuredWatchlistDoc(doc) }
                    val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} maxUpdatedAtMs=$maxTs " +
                            "fromCache=${snap.metadata.isFromCache}"
                    )
                    docs
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeProfileProgress(userId: String, profileId: String): Flow<List<StructuredProgressDoc>> = flow {
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/$userId/profiles/$safeProfile/progress"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId)
                .collection("profiles").document(safeProfile)
                .collection("progress")
                .snapshots()
                .map { snap ->
                    val docs = snap.documents.map { doc -> parseStructuredProgressDoc(doc) }
                    val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} maxUpdatedAtMs=$maxTs " +
                            "fromCache=${snap.metadata.isFromCache}"
                    )
                    docs
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeProfileRatings(userId: String, profileId: String): Flow<List<StructuredRatingDoc>> = flow {
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/$userId/profiles/$safeProfile/ratings"
        val firestore = awaitListenerReady(OperationType.LIST, path, userId)
        if (firestore == null) {
            emit(emptyList())
            return@flow
        }
        emitAll(
            firestore.collection("users").document(userId)
                .collection("profiles").document(safeProfile)
                .collection("ratings")
                .snapshots()
                .map { snap ->
                    val docs = snap.documents.mapNotNull { doc -> parseStructuredRatingDoc(doc) }
                    val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
                    logSyncInfo(
                        "snapshot uid=$userId path=$path docs=${snap.size()} parsed=${docs.size} " +
                            "maxUpdatedAtMs=$maxTs fromCache=${snap.metadata.isFromCache}"
                    )
                    docs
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
            val resolvedProfile = normalizeProfileId(doc.profileId.ifBlank { profileId })
            val normalizedOwner = CanonicalSyncEngine.normalizeEmail(doc.ownerEmail)
            val ref = db.collection("users").document(uid).collection("watchlists").document(safeId)
            path = ref.path
            val safeItemsJson = doc.itemsJson.take(195_000)
            val safeName = doc.name.trim().take(80).ifBlank { if (doc.isDeleted) "Deleted Watchlist" else "Watchlist" }
            val safeDesc = doc.description.trim().take(300)
            val safeSource = doc.source.take(32).ifBlank { "local" }
            val updatePayload = mapOf(
                "name" to safeName,
                "description" to safeDesc,
                "iconKey" to "bookmark",
                "profileId" to resolvedProfile,
                "ownerEmail" to normalizedOwner.take(160),
                "itemCount" to doc.itemCount.coerceIn(0, 10_000).toLong(),
                "showOnHome" to doc.showOnHome,
                "isRailEnabled" to doc.showOnHome,
                "isDeleted" to doc.isDeleted,
                "homeOrder" to doc.homeOrder.coerceIn(0, 1000).toLong(),
                "source" to safeSource,
                "type" to safeSource,
                "traktListId" to doc.traktListId.take(80),
                "traktSlug" to doc.traktSlug.take(120),
                "isVipList" to doc.isVipList,
                "itemsJson" to safeItemsJson,
                "updatedAtMs" to doc.updatedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            try {
                ref.update(updatePayload).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    ref.set(
                        updatePayload + mapOf(
                            "userId" to uid,
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                } else {
                    throw e
                }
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
            updatedAtMs = definition.updatedAtMs,
            profileId = normalizeProfileId(profileId)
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
            val safeProfile = normalizeProfileId(doc.profileId)
            val unscopedKey = UserProfileEntity.unscopeKey(safeProfile, doc.mediaKey.trim())
                .replace("movie/", "movie_")
                .replace("show/", "tv_")
                .replace("tv/", "tv_")
                .ifBlank { doc.mediaKey.trim() }
            val safeDocId = canonicalProgressDocId(safeProfile, unscopedKey)
            val ref = db.collection("users").document(uid).collection("progress").document(safeDocId)
            path = ref.path
            val safeMediaType = if (doc.mediaType.equals("SHOW", true) || doc.mediaType.equals("tv", true)) "SHOW" else "MOVIE"
            val clampedProgress = doc.progress.coerceIn(0f, 1f)
            val clampedPct = doc.percentComplete.coerceIn(0, 100)
            val baseMap = mutableMapOf<String, Any>(
                "profileId" to safeProfile,
                "mediaKey" to unscopedKey.take(100),
                "canonicalKey" to unscopedKey.take(100),
                "mediaType" to safeMediaType,
                "tmdbId" to doc.tmdbId.coerceAtLeast(0).toLong(),
                "traktId" to doc.traktId.coerceAtLeast(0).toLong(),
                "imdbId" to doc.imdbId.trim().take(32),
                "title" to doc.title.trim().take(200),
                "progress" to clampedProgress.toDouble(),
                "progressPct" to clampedPct.toDouble(),
                "percentComplete" to clampedPct.toLong(),
                "isWatched" to doc.isWatched,
                "episodesJson" to doc.episodesJson.take(195_000),
                "updatedAtMs" to doc.updatedAtMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            doc.lastWatchedAtMs?.takeIf { it >= 0L }?.let { baseMap["lastWatchedAtMs"] = it }
            doc.unwatchedAtMs?.takeIf { it >= 0L }?.let { baseMap["unwatchedAtMs"] = it }

            try {
                ref.update(baseMap).await()
            } catch (e: FirebaseFirestoreException) {
                if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
                    baseMap["userId"] = uid
                    baseMap["createdAt"] = FieldValue.serverTimestamp()
                    ref.set(baseMap).await()
                } else {
                    throw e
                }
            }
            // Mirror to profile-scoped progress path with matching profileId & canonicalKey
            val mirrorRef = db.collection("users").document(uid)
                .collection("profiles").document(sanitizeDocId(safeProfile))
                .collection("progress").document(sanitizeDocId(unscopedKey))
            try {
                val mirrorPayload = baseMap.toMutableMap().apply {
                    put("userId", uid)
                }
                mirrorRef.set(mirrorPayload, SetOptions.merge()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, mirrorRef.path)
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

    suspend fun fetchUserAccount(userId: String = requireUserId()): Result<UserAccount?> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.failure(SecurityException("Cross-user Firestore read denied."))
            val snap = db.collection("users").document(uid).get().await()
            val account = if (snap.exists()) {
                snap.toObject(UserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else {
                null
            }
            logSyncInfo("fetch uid=$uid path=$path exists=${snap.exists()} updatedAtMs=${resolveUpdatedAtMs(snap)}")
            Result.success(account)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    suspend fun fetchPersonalRatings(userId: String = requireUserId()): Result<List<PersonalRatingDoc>> {
        val path = "users/$userId/personal_ratings"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.failure(SecurityException("Cross-user Firestore read denied."))
            val snap = db.collection("users").document(uid).collection("personal_ratings").get().await()
            val docs = snap.documents.mapNotNull { doc -> parsePersonalRatingDoc(doc) }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} parsed=${docs.size} maxUpdatedAtMs=$maxTs")
            Result.success(docs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun fetchCloudWatchlists(userId: String = requireUserId()): Result<List<CloudWatchlistDoc>> {
        val path = "users/$userId/watchlists"
        return try {
            val uid = requireUserId()
            if (uid != userId) return Result.failure(SecurityException("Cross-user Firestore read denied."))
            val snap = db.collection("users").document(uid).collection("watchlists").get().await()
            val docs = snap.documents.mapNotNull { doc -> parseCloudWatchlistDoc(doc) }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} parsed=${docs.size} maxUpdatedAtMs=$maxTs")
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
            val docs = snap.documents.mapNotNull { doc -> parseCloudProgressDoc(doc) }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} parsed=${docs.size} maxUpdatedAtMs=$maxTs")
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
            val remoteUpdatedAt = resolveUpdatedAtMs(existing)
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
            val safeKey = canonicalProgressDocId(doc.profileId, doc.mediaKey)
            val ref = db.collection("users").document(uid).collection("progress").document(safeKey)
            path = ref.path
            val existing = ref.get().await()
            val remoteUpdatedAt = resolveUpdatedAtMs(existing)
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
        var path = "users/watchlists"
        return try {
            val uid = requireUserId()
            path = "users/$uid/watchlists"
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
            logSyncInfo(
                "bidirectional_watchlists uid=$uid path=$path pushed=$pushed pulled=$pulled " +
                    "unchanged=${plan.unchangedCount} conflicts=${plan.conflictsResolvedCount}"
            )
            Result.success(
                BidirectionalSyncReport(
                    collection = path,
                    pushedCount = pushed,
                    pulledCount = pulled,
                    unchangedCount = plan.unchangedCount,
                    conflictsResolvedCount = plan.conflictsResolvedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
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
        var path = "users/progress"
        return try {
            val uid = requireUserId()
            path = "users/$uid/progress"
            val remote = fetchCloudProgress(uid).getOrThrow()
            val plan = TimestampConflictResolver.resolveByTimestamp(
                localItems = localProgress,
                remoteItems = remote,
                keySelector = { canonicalProgressDocId(it.profileId, it.mediaKey) },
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
            logSyncInfo(
                "bidirectional_progress uid=$uid path=$path pushed=$pushed pulled=$pulled " +
                    "unchanged=${plan.unchangedCount} conflicts=${plan.conflictsResolvedCount}"
            )
            Result.success(
                BidirectionalSyncReport(
                    collection = path,
                    pushedCount = pushed,
                    pulledCount = pulled,
                    unchangedCount = plan.unchangedCount,
                    conflictsResolvedCount = plan.conflictsResolvedCount
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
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
        private const val SYNC_LOG_TAG = "FirestoreSync"
        const val SYNC_DEBUG_TAG = "FIRESTORE_SYNC"
        private const val AUTH_READY_WAIT_MS = 4_000L

        /**
         * Resolves a document's canonical millisecond timestamp:
         * prefers explicit positive `updatedAtMs`, falling back to Firestore server `updatedAt`
         * Timestamp milliseconds (and then `createdAt`), so server-timestamped docs never evaluate as `0L`.
         */
        fun resolveTimestampMs(
            explicitUpdatedAtMs: Long?,
            serverUpdatedAtMs: Long?,
            fallbackCreatedAtMs: Long? = null
        ): Long = when {
            explicitUpdatedAtMs != null && explicitUpdatedAtMs > 0L -> explicitUpdatedAtMs
            serverUpdatedAtMs != null && serverUpdatedAtMs > 0L -> serverUpdatedAtMs
            fallbackCreatedAtMs != null && fallbackCreatedAtMs > 0L -> fallbackCreatedAtMs
            else -> 0L
        }

        private fun sanitizeStaticDocId(raw: String): String =
            raw.trim().replace(Regex("[^a-zA-Z0-9._:-]"), "_").take(120).ifBlank { "default" }

        fun profileDocumentPath(uid: String, profileId: String): String =
            "users/$uid/profiles/${sanitizeStaticDocId(profileId)}"

        fun profileWatchlistsCollectionPath(uid: String, profileId: String): String =
            "${profileDocumentPath(uid, profileId)}/watchlists"

        fun profileWatchlistItemsCollectionPath(uid: String, profileId: String, listId: String): String =
            "${profileWatchlistsCollectionPath(uid, profileId)}/${sanitizeStaticDocId(listId)}/items"

        fun profileProgressCollectionPath(uid: String, profileId: String): String =
            "${profileDocumentPath(uid, profileId)}/progress"

        fun profileRatingsCollectionPath(uid: String, profileId: String): String =
            "${profileDocumentPath(uid, profileId)}/ratings"

        fun isEligibleForCloudSync(profile: com.example.data.local.UserProfileEntity): Boolean =
            !profile.isKidsProfile
    }

    private fun parseStructuredWatchlistDoc(doc: DocumentSnapshot): StructuredWatchlistDoc {
        val owner = CanonicalSyncEngine.normalizeEmail(doc.getString("ownerEmail"))
        val sourceListIds = (doc.get("sourceListIds") as? List<*>)
            .orEmpty().mapNotNull { it as? String }
        val isDeleted = doc.getBoolean("isDeleted") ?: false
        val rawName = doc.getString("name")?.trim().orEmpty()
        return StructuredWatchlistDoc(
            listId = doc.id,
            name = rawName.ifBlank { if (isDeleted) "Deleted Watchlist" else "Watchlist" },
            type = doc.getString("type")?.trim().orEmpty()
                .ifBlank { doc.getString("source")?.trim().orEmpty() }
                .ifBlank { "local" },
            ownerEmail = owner,
            sourceListIds = sourceListIds,
            isRailEnabled = doc.getBoolean("isRailEnabled") ?: doc.getBoolean("showOnHome") ?: false,
            isDeleted = isDeleted,
            updatedAtMs = resolveUpdatedAtMs(doc),
            description = doc.getString("description").orEmpty(),
            itemsJson = doc.getString("itemsJson").orEmpty(),
            itemCount = (doc.get("itemCount") as? Number)?.toInt() ?: 0,
            homeOrder = (doc.get("homeOrder") as? Number)?.toInt() ?: 0,
            traktListId = doc.getString("traktListId").orEmpty(),
            traktSlug = doc.getString("traktSlug").orEmpty(),
            isVipList = doc.getBoolean("isVipList") ?: false
        )
    }

    private fun parseStructuredProgressDoc(doc: DocumentSnapshot): StructuredProgressDoc {
        val progressPct = (doc.get("progressPct") as? Number)?.toDouble()
            ?: (doc.get("progress") as? Number)?.toDouble()?.times(100.0)
            ?: (doc.get("percentComplete") as? Number)?.toDouble()
            ?: 0.0
        return StructuredProgressDoc(
            canonicalKey = doc.getString("canonicalKey")?.trim().orEmpty()
                .ifBlank { doc.getString("mediaKey")?.trim().orEmpty() }
                .ifBlank { doc.id },
            tmdbId = (doc.get("tmdbId") as? Number)?.toInt() ?: 0,
            mediaType = doc.getString("mediaType").orEmpty().ifBlank { "movie" },
            season = (doc.get("season") as? Number)?.toInt() ?: 0,
            episode = (doc.get("episode") as? Number)?.toInt() ?: 0,
            progressPct = progressPct.coerceIn(0.0, 100.0),
            isWatched = doc.getBoolean("isWatched") ?: false,
            lastWatchedAtMs = (doc.get("lastWatchedAtMs") as? Number)?.toLong(),
            unwatchedAtMs = (doc.get("unwatchedAtMs") as? Number)?.toLong(),
            updatedAtMs = resolveUpdatedAtMs(doc),
            title = doc.getString("title").orEmpty(),
            imdbId = doc.getString("imdbId").orEmpty(),
            traktId = (doc.get("traktId") as? Number)?.toInt() ?: 0,
            episodesJson = doc.getString("episodesJson").orEmpty()
        )
    }

    private fun parseStructuredRatingDoc(doc: DocumentSnapshot): StructuredRatingDoc? {
        val rating = (doc.get("personalRating") as? Number)?.toInt()
            ?: (doc.get("rating") as? Number)?.toInt()
            ?: return null
        if (rating !in 0..4) return null
        return StructuredRatingDoc(
            canonicalKey = doc.getString("canonicalKey")?.trim().orEmpty()
                .ifBlank { doc.getString("mediaKey")?.trim().orEmpty() }
                .ifBlank { doc.id },
            mediaType = doc.getString("mediaType").orEmpty().ifBlank { "movie" },
            personalRating = rating,
            updatedAtMs = resolveUpdatedAtMs(doc)
        )
    }

    private suspend fun mirrorProfileRatingInternal(
        firestore: FirebaseFirestore,
        uid: String,
        profileId: String,
        canonicalKey: String,
        mediaType: String,
        personalRating: Int,
        updatedAtMs: Long
    ) {
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val safeMediaKey = sanitizeDocId(UserProfileEntity.unscopeKey(safeProfile, canonicalKey.trim()))
        val ref = firestore.collection("users").document(uid)
            .collection("profiles").document(safeProfile)
            .collection("ratings").document(safeMediaKey)
        try {
            ref.set(
                mapOf(
                    "userId" to uid,
                    "profileId" to safeProfile,
                    "canonicalKey" to safeMediaKey,
                    "mediaKey" to safeMediaKey,
                    "mediaType" to mediaType.trim().lowercase().take(16).ifBlank { "movie" },
                    "personalRating" to personalRating.coerceIn(0, 4).toLong(),
                    "rating" to personalRating.coerceIn(0, 4).toLong(),
                    "updatedAtMs" to updatedAtMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, ref.path)
        }
    }

    // ── Structured Multi-Email & Profile-Scoped Cloud Sync Paths ────────────
    // Paths:
    //   users/{uid} (primaryEmail, linkedEmails[], updatedAtMs)
    //   users/{uid}/profiles/{profileId} (name, accountEmail, pinHash, isDefault, linkedTraktAccount, updatedAtMs)
    //   users/{uid}/profiles/{profileId}/watchlists/{listId} (name, type, ownerEmail, sourceListIds[], isRailEnabled, isDeleted, updatedAtMs)
    //   users/{uid}/profiles/{profileId}/watchlists/{listId}/items/{itemKey} (canonicalKey, tmdbId, imdbId, mediaType, title, year, addedAtMs, updatedAtMs, isRemoved)
    //   users/{uid}/profiles/{profileId}/progress/{mediaKey} (canonicalKey, tmdbId, mediaType, season, episode, progressPct, isWatched, lastWatchedAtMs, unwatchedAtMs, updatedAtMs)
    //   users/{uid}/profiles/{profileId}/ratings/{mediaKey} (canonicalKey, mediaType, personalRating, updatedAtMs)

    suspend fun upsertUserLinkedEmails(
        primaryEmail: String,
        linkedEmails: List<String>,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertUserLinkedEmails firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val path = "users/$uid"
        val normalizedPrimary = CanonicalSyncEngine.normalizeEmail(primaryEmail)
        val normalizedLinked = (listOfNotNull(normalizedPrimary.takeIf { it.contains("@") }) +
            linkedEmails.map { CanonicalSyncEngine.normalizeEmail(it) })
            .filter { it.contains("@") }
            .distinct()
            .take(10)
        return try {
            firestore.collection("users").document(uid).set(
                mapOf(
                    "userId" to uid,
                    "primaryEmail" to normalizedPrimary,
                    "linkedEmails" to normalizedLinked,
                    "updatedAtMs" to updatedAtMs,
                    "updatedAt" to FieldValue.serverTimestamp()
                ),
                SetOptions.merge()
            ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun fetchUserLinkedEmails(): Pair<String, List<String>>? {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("fetch_skipped op=fetchUserLinkedEmails firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return null
        }
        val path = "users/$uid"
        return try {
            val snap = firestore.collection("users").document(uid).get().await()
            if (!snap.exists()) return null
            val primary = CanonicalSyncEngine.normalizeEmail(
                snap.getString("primaryEmail") ?: snap.getString("email")
            )
            val rawList = snap.get("linkedEmails") as? List<*>
            val linked = rawList.orEmpty()
                .mapNotNull { it as? String }
                .map { CanonicalSyncEngine.normalizeEmail(it) }
                .filter { it.contains("@") }
                .distinct()
            logSyncInfo("fetch uid=$uid path=$path linkedEmails=${linked.size}")
            primary to linked
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    suspend fun upsertProfileMetadata(
        profileId: String,
        name: String,
        accountEmail: String,
        pinHash: String = "",
        isDefault: Boolean = profileId == com.example.data.local.UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
        linkedTraktAccount: String = "",
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileMetadata firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/$uid/profiles/$safeProfile"
        return try {
            firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "name" to name.trim().take(80).ifBlank { "Primary" },
                        "accountEmail" to CanonicalSyncEngine.normalizeEmail(accountEmail).take(160),
                        "pinHash" to pinHash.trim().take(128),
                        "isDefault" to isDefault,
                        "linkedTraktAccount" to linkedTraktAccount.trim().take(120),
                        "updatedAtMs" to updatedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun upsertProfileWatchlist(
        profileId: String,
        listId: String,
        name: String,
        type: String,
        ownerEmail: String,
        sourceListIds: List<String> = emptyList(),
        isRailEnabled: Boolean = false,
        isDeleted: Boolean = false,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileWatchlist firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val safeListId = sanitizeDocId(listId)
        val path = "users/$uid/profiles/$safeProfile/watchlists/$safeListId"
        return try {
            firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("watchlists").document(safeListId)
                .set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "listId" to safeListId,
                        "name" to name.trim().take(120).ifBlank { if (isDeleted) "Deleted Watchlist" else "Watchlist" },
                        "type" to type.trim().take(40).ifBlank { "local" },
                        "source" to type.trim().take(40).ifBlank { "local" },
                        "ownerEmail" to CanonicalSyncEngine.normalizeEmail(ownerEmail).take(160),
                        "sourceListIds" to sourceListIds.map { sanitizeDocId(it) }.distinct().take(20),
                        "isRailEnabled" to isRailEnabled,
                        "showOnHome" to isRailEnabled,
                        "isDeleted" to isDeleted,
                        "updatedAtMs" to updatedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun fetchProfileWatchlists(
        profileId: String,
        ownerEmailFilter: String? = null
    ): List<StructuredWatchlistDoc> {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/${uid ?: "null"}/profiles/$safeProfile/watchlists"
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("fetch_skipped op=fetchProfileWatchlists firestoreNull=${firestore == null} uid=${uid ?: "null"} path=$path")
            return emptyList()
        }
        val normalizedFilter = CanonicalSyncEngine.normalizeEmail(ownerEmailFilter)
        return try {
            val snap = firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("watchlists")
                .get().await()
            val docs = snap.documents.mapNotNull { doc ->
                val parsed = parseStructuredWatchlistDoc(doc)
                if (normalizedFilter.isNotEmpty() && parsed.ownerEmail.isNotEmpty() && parsed.ownerEmail != normalizedFilter) {
                    return@mapNotNull null
                }
                parsed
            }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} matched=${docs.size} maxUpdatedAtMs=$maxTs")
            docs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun upsertProfileWatchlistItem(
        profileId: String,
        listId: String,
        item: WatchlistItemSyncRecord
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileWatchlistItem firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val safeListId = sanitizeDocId(listId)
        val safeItemKey = sanitizeDocId(item.itemKey.ifBlank { item.canonicalKey })
        val path = "users/$uid/profiles/$safeProfile/watchlists/$safeListId/items/$safeItemKey"
        return try {
            firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("watchlists").document(safeListId)
                .collection("items").document(safeItemKey)
                .set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "listId" to safeListId,
                        "canonicalKey" to item.canonicalKey.ifBlank { safeItemKey }.take(120),
                        "tmdbId" to item.tmdbId.coerceAtLeast(0).toLong(),
                        "imdbId" to item.imdbId.trim().take(32),
                        "mediaType" to item.mediaType.trim().lowercase().take(16).ifBlank { "movie" },
                        "title" to item.title.trim().take(200),
                        "year" to item.year.coerceIn(0, 3000).toLong(),
                        "addedAtMs" to item.addedAtMs,
                        "updatedAtMs" to item.updatedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp(),
                        "isRemoved" to item.isRemoved
                    ),
                    SetOptions.merge()
                ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun upsertProfileWatchlistItemsBatch(
        profileId: String,
        listId: String,
        items: List<WatchlistItemSyncRecord>
    ): Boolean {
        if (items.isEmpty()) return true
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileWatchlistItemsBatch firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val safeListId = sanitizeDocId(listId)
        val path = "users/$uid/profiles/$safeProfile/watchlists/$safeListId/items"
        val itemsCollection = firestore.collection("users").document(uid)
            .collection("profiles").document(safeProfile)
            .collection("watchlists").document(safeListId)
            .collection("items")
        return try {
            items.chunked(400).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { item ->
                    val safeItemKey = sanitizeDocId(item.itemKey.ifBlank { item.canonicalKey })
                    val docRef = itemsCollection.document(safeItemKey)
                    batch.set(
                        docRef,
                        mapOf(
                            "userId" to uid,
                            "profileId" to safeProfile,
                            "listId" to safeListId,
                            "canonicalKey" to item.canonicalKey.ifBlank { safeItemKey }.take(120),
                            "tmdbId" to item.tmdbId.coerceAtLeast(0).toLong(),
                            "imdbId" to item.imdbId.trim().take(32),
                            "mediaType" to item.mediaType.trim().lowercase().take(16).ifBlank { "movie" },
                            "title" to item.title.trim().take(200),
                            "year" to item.year.coerceIn(0, 3000).toLong(),
                            "addedAtMs" to item.addedAtMs,
                            "updatedAtMs" to item.updatedAtMs,
                            "updatedAt" to FieldValue.serverTimestamp(),
                            "isRemoved" to item.isRemoved
                        ),
                        SetOptions.merge()
                    )
                }
                batch.commit().await()
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun fetchProfileWatchlistItems(
        profileId: String,
        listId: String
    ): List<WatchlistItemSyncRecord> {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val safeListId = sanitizeDocId(listId)
        val path = "users/${uid ?: "null"}/profiles/$safeProfile/watchlists/$safeListId/items"
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("fetch_skipped op=fetchProfileWatchlistItems firestoreNull=${firestore == null} uid=${uid ?: "null"} path=$path")
            return emptyList()
        }
        return try {
            val snap = firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("watchlists").document(safeListId)
                .collection("items")
                .get().await()
            snap.documents.map { doc ->
                val canonical = doc.getString("canonicalKey")?.trim().orEmpty().ifBlank { doc.id }
                WatchlistItemSyncRecord(
                    itemKey = doc.id,
                    canonicalKey = canonical,
                    tmdbId = (doc.get("tmdbId") as? Number)?.toInt() ?: 0,
                    imdbId = doc.getString("imdbId").orEmpty(),
                    mediaType = doc.getString("mediaType").orEmpty().ifBlank { "movie" },
                    title = doc.getString("title").orEmpty(),
                    year = (doc.get("year") as? Number)?.toInt() ?: 0,
                    addedAtMs = (doc.get("addedAtMs") as? Number)?.toLong() ?: 0L,
                    updatedAtMs = resolveUpdatedAtMs(doc),
                    isRemoved = doc.getBoolean("isRemoved") ?: false
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun upsertProfileProgress(
        profileId: String,
        canonicalKey: String,
        tmdbId: Int,
        mediaType: String,
        season: Int = 0,
        episode: Int = 0,
        progressPct: Double,
        isWatched: Boolean,
        lastWatchedAtMs: Long? = null,
        unwatchedAtMs: Long? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileProgress firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val unscopedKey = UserProfileEntity.unscopeKey(safeProfile, canonicalKey.trim())
        val safeMediaKey = sanitizeDocId(unscopedKey)
        val path = "users/$uid/profiles/$safeProfile/progress/$safeMediaKey"
        return try {
            val safeMediaTypeLower = mediaType.trim().lowercase().take(16).ifBlank { "movie" }
            val safeMediaTypeUpper = if (safeMediaTypeLower == "show" || safeMediaTypeLower == "tv") "SHOW" else "MOVIE"
            val clampedPct = progressPct.coerceIn(0.0, 100.0)
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "profileId" to safeProfile,
                "canonicalKey" to safeMediaKey,
                "mediaKey" to safeMediaKey,
                "tmdbId" to tmdbId.coerceAtLeast(0).toLong(),
                "mediaType" to safeMediaTypeLower,
                "season" to season.coerceAtLeast(0).toLong(),
                "episode" to episode.coerceAtLeast(0).toLong(),
                "progressPct" to clampedPct,
                "progress" to (clampedPct / 100.0).coerceIn(0.0, 1.0),
                "percentComplete" to clampedPct.toLong().coerceIn(0L, 100L),
                "isWatched" to isWatched,
                "updatedAtMs" to updatedAtMs,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (lastWatchedAtMs != null && lastWatchedAtMs > 0L) {
                payload["lastWatchedAtMs"] = lastWatchedAtMs
            }
            if (unwatchedAtMs != null && unwatchedAtMs > 0L) {
                payload["unwatchedAtMs"] = unwatchedAtMs
            }
            firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("progress").document(safeMediaKey)
                .set(payload, SetOptions.merge()).await()
            // Mirror to canonical root progress collection so root listeners stay aligned
            val rootDocId = canonicalProgressDocId(safeProfile, unscopedKey)
            val rootRef = firestore.collection("users").document(uid)
                .collection("progress").document(rootDocId)
            try {
                val rootPayload = payload.toMutableMap().apply {
                    put("mediaType", safeMediaTypeUpper)
                }
                rootRef.set(rootPayload, SetOptions.merge()).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, rootRef.path)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun fetchProfileProgress(profileId: String): List<StructuredProgressDoc> {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/${uid ?: "null"}/profiles/$safeProfile/progress"
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("fetch_skipped op=fetchProfileProgress firestoreNull=${firestore == null} uid=${uid ?: "null"} path=$path")
            return emptyList()
        }
        return try {
            val snap = firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("progress")
                .get().await()
            val docs = snap.documents.map { doc -> parseStructuredProgressDoc(doc) }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} maxUpdatedAtMs=$maxTs")
            docs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun upsertProfileRating(
        profileId: String,
        canonicalKey: String,
        mediaType: String,
        personalRating: Int,
        updatedAtMs: Long = System.currentTimeMillis()
    ): Boolean {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("write_skipped op=upsertProfileRating firestoreNull=${firestore == null} uid=${uid ?: "null"}")
            return false
        }
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val unscopedKey = UserProfileEntity.unscopeKey(safeProfile, canonicalKey.trim())
        val safeMediaKey = sanitizeDocId(unscopedKey)
        val path = "users/$uid/profiles/$safeProfile/ratings/$safeMediaKey"
        return try {
            val safeMediaTypeLower = mediaType.trim().lowercase().take(16).ifBlank { "movie" }
            val safeMediaTypeUpper = if (safeMediaTypeLower == "show" || safeMediaTypeLower == "tv") "SHOW" else "MOVIE"
            val clampedRating = personalRating.coerceIn(0, 4).toLong()
            firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("ratings").document(safeMediaKey)
                .set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "canonicalKey" to safeMediaKey,
                        "mediaKey" to safeMediaKey,
                        "mediaType" to safeMediaTypeLower,
                        "personalRating" to clampedRating,
                        "rating" to clampedRating,
                        "updatedAtMs" to updatedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            // Mirror to canonical root personal_ratings so OfflineSyncWorker replays notify live listeners
            val rootDocId = sanitizeDocId("${safeProfile}_$unscopedKey")
            val rootRef = firestore.collection("users").document(uid)
                .collection("personal_ratings").document(rootDocId)
            try {
                rootRef.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to safeProfile,
                        "mediaKey" to unscopedKey.take(100),
                        "canonicalKey" to safeMediaKey,
                        "mediaType" to safeMediaTypeUpper,
                        "rating" to clampedRating,
                        "personalRating" to clampedRating,
                        "updatedAtMs" to updatedAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    ),
                    SetOptions.merge()
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleFirestoreError(e, OperationType.WRITE, rootRef.path)
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            false
        }
    }

    suspend fun fetchProfileRatings(profileId: String): List<StructuredRatingDoc> {
        val firestore = resolvedDbOrNull()
        val uid = auth?.currentUser?.uid
        val safeProfile = sanitizeDocId(normalizeProfileId(profileId))
        val path = "users/${uid ?: "null"}/profiles/$safeProfile/ratings"
        if (firestore == null || uid.isNullOrBlank()) {
            logSyncWarn("fetch_skipped op=fetchProfileRatings firestoreNull=${firestore == null} uid=${uid ?: "null"} path=$path")
            return emptyList()
        }
        return try {
            val snap = firestore.collection("users").document(uid)
                .collection("profiles").document(safeProfile)
                .collection("ratings")
                .get().await()
            val docs = snap.documents.mapNotNull { doc -> parseStructuredRatingDoc(doc) }
            val maxTs = docs.maxOfOrNull { it.updatedAtMs } ?: 0L
            logSyncInfo("fetch uid=$uid path=$path docs=${snap.size()} parsed=${docs.size} maxUpdatedAtMs=$maxTs")
            docs
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }
}

data class StructuredWatchlistDoc(
    val listId: String,
    val name: String,
    val type: String = "local",
    val ownerEmail: String = "",
    val sourceListIds: List<String> = emptyList(),
    val isRailEnabled: Boolean = false,
    val isDeleted: Boolean = false,
    val updatedAtMs: Long = 0L,
    val description: String = "",
    val itemsJson: String = "",
    val itemCount: Int = 0,
    val homeOrder: Int = 0,
    val traktListId: String = "",
    val traktSlug: String = "",
    val isVipList: Boolean = false
)

data class StructuredProgressDoc(
    val canonicalKey: String,
    val tmdbId: Int = 0,
    val mediaType: String = "movie",
    val season: Int = 0,
    val episode: Int = 0,
    val progressPct: Double = 0.0,
    val isWatched: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val unwatchedAtMs: Long? = null,
    val updatedAtMs: Long = 0L,
    val title: String = "",
    val imdbId: String = "",
    val traktId: Int = 0,
    val episodesJson: String = ""
)

data class StructuredRatingDoc(
    val canonicalKey: String,
    val mediaType: String = "movie",
    val personalRating: Int = 0,
    val updatedAtMs: Long = 0L
)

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
    val updatedAtMs: Long = System.currentTimeMillis(),
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val ownerEmail: String = "",
    val isDeleted: Boolean = false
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
    val updatedAtMs: Long = System.currentTimeMillis(),
    val profileId: String = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID,
    val unwatchedAtMs: Long? = null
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

