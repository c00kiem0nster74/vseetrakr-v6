package com.example.data.repository

import android.content.Context
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Locale
import kotlin.math.abs

/**
 * Safe runtime guard for FirebaseAuth / FirebaseFirestore access.
 * Ensures local Room / UI hydration never crashes or blocks when `google-services.json`
 * is absent, when running in offline-only mode, or in unit test environments where
 * `FirebaseApp` is not initialized.
 */
object FirebaseRuntimeGuard {
    fun isFirebaseInitialized(context: Context? = null): Boolean = runCatching {
        if (context != null) {
            val appCtx = context.applicationContext ?: context
            if (FirebaseApp.getApps(appCtx).isNotEmpty()) {
                true
            } else {
                FirebaseApp.initializeApp(appCtx) != null || FirebaseApp.getApps(appCtx).isNotEmpty()
            }
        } else {
            FirebaseApp.getInstance()
            true
        }
    }.getOrDefault(false)

    fun safeFirebaseAuth(context: Context? = null): FirebaseAuth? {
        if (!isFirebaseInitialized(context)) return null
        return runCatching { FirebaseAuth.getInstance() }.getOrNull()
    }

    fun safeFirestore(context: Context): FirebaseFirestore? {
        if (!isFirebaseInitialized(context)) return null
        return runCatching {
            val dbId = context.applicationContext.getString(R.string.firestore_database_id).trim()
            if (dbId.isNotEmpty()) {
                FirebaseFirestore.getInstance(dbId)
            } else {
                FirebaseFirestore.getInstance()
            }
        }.getOrNull()
    }
}

/**
 * Normalizes voice recognition strings returned by Android TV / OEM speech engines
 * (e.g., stripping trailing punctuation like "Breaking Bad." or "Where's Waldo?")
 * before passing into the unified search submission path.
 */
object VoiceSearchNormalizer {
    private val LEADING_NOISE_REGEX = Regex("""^[\s"'“”‘’.,!?;:()\[\]-]+""")
    private val TRAILING_PUNCT_REGEX = Regex("""[\s"'“”‘’.,!?;:…]+$""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    fun normalize(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return ""
        return trimmed
            .replace(LEADING_NOISE_REGEX, "")
            .replace(TRAILING_PUNCT_REGEX, "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}

enum class SyncResolutionWinner {
    LOCAL,
    REMOTE,
    TIE
}

data class ProgressSyncState(
    val canonicalKey: String,
    val tmdbId: Int = 0,
    val mediaType: String = "MOVIE", // MOVIE | SHOW
    val season: Int = 0,
    val episode: Int = 0,
    val progressPct: Int = 0, // 0..100
    val isWatched: Boolean = false,
    val lastWatchedAtMs: Long? = null,
    val unwatchedAtMs: Long? = null,
    val updatedAtMs: Long = 0L
)

data class WatchlistItemSyncRecord(
    val itemKey: String,
    val canonicalKey: String,
    val tmdbId: Int = 0,
    val imdbId: String = "",
    val mediaType: String = "movie",
    val title: String = "",
    val year: Int = 0,
    val addedAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    val isRemoved: Boolean = false
)

/**
 * Pure, deterministic canonical key builder and conflict resolution engine shared across
 * Room, Firestore, and optional Trakt sync adapters.
 */
object CanonicalSyncEngine {

    /** Clock-skew tolerance window when comparing `lastWatchedAtMs` across devices. */
    const val CLOCK_SKEW_TOLERANCE_MS: Long = 5_000L

    private val NON_KEY_CHAR_REGEX = Regex("[^a-z0-9]+")

    fun normalizeEmail(email: String?): String =
        email?.trim()?.lowercase(Locale.US).orEmpty()

    fun sanitizeSlug(raw: String?): String {
        val norm = raw?.trim()?.lowercase(Locale.US).orEmpty()
        if (norm.isEmpty()) return "untitled"
        return norm.replace(NON_KEY_CHAR_REGEX, "_").trim('_').take(64).ifBlank { "untitled" }
    }

    /**
     * Canonical movie key: `movie_{tmdbId}` when TMDB ID is present, otherwise
     * `movie_{normalized_title}_{year}` strictly matching `^[a-z0-9_-]+$`.
     */
    fun canonicalMovieKey(tmdbId: Int, title: String = "", year: Int? = null): String {
        if (tmdbId > 0) return "movie_$tmdbId"
        val slug = sanitizeSlug(title)
        val safeYear = year?.takeIf { it in 1880..2150 } ?: 0
        return if (safeYear > 0) "movie_${slug}_$safeYear" else "movie_$slug"
    }

    /**
     * Canonical TV show key: `tv_{tmdbId}` when TMDB ID is present, otherwise
     * `tv_{normalized_title}_{year}`.
     */
    fun canonicalShowKey(tmdbId: Int, title: String = "", year: Int? = null): String {
        if (tmdbId > 0) return "tv_$tmdbId"
        val slug = sanitizeSlug(title)
        val safeYear = year?.takeIf { it in 1880..2150 } ?: 0
        return if (safeYear > 0) "tv_${slug}_$safeYear" else "tv_$slug"
    }

    /**
     * Canonical episode key: `tv_{tmdbId}_s{season}_e{episode}` when TMDB ID is present,
     * otherwise `tv_{normalized_title}_{year}_s{season}_e{episode}`.
     */
    fun canonicalEpisodeKey(
        tmdbId: Int,
        season: Int,
        episode: Int,
        title: String = "",
        year: Int? = null
    ): String {
        val base = canonicalShowKey(tmdbId, title, year)
        return "${base}_s${season.coerceAtLeast(0)}_e${episode.coerceAtLeast(0)}"
    }

    /**
     * Canonical media/item key for any movie, show, or episode.
     */
    fun canonicalKeyFor(
        mediaType: String,
        tmdbId: Int,
        title: String = "",
        year: Int? = null,
        season: Int? = null,
        episode: Int? = null
    ): String {
        val isShow = mediaType.equals("show", ignoreCase = true) ||
            mediaType.equals("tv", ignoreCase = true) ||
            mediaType.equals("episode", ignoreCase = true)
        return when {
            isShow && season != null && episode != null && episode > 0 ->
                canonicalEpisodeKey(tmdbId, season, episode, title, year)
            isShow ->
                canonicalShowKey(tmdbId, title, year)
            else ->
                canonicalMovieKey(tmdbId, title, year)
        }
    }

    /**
     * Last-write-wins metadata / rating / soft-delete resolution using `updatedAtMs`.
     * On exact timestamp ties, soft-delete tombstones (`isDeleted == true`) win conservatively
     * to prevent deleted items from resurrecting across devices.
     */
    fun resolveMetadataLww(
        localUpdatedAtMs: Long,
        remoteUpdatedAtMs: Long,
        localDeleted: Boolean = false,
        remoteDeleted: Boolean = false
    ): SyncResolutionWinner = when {
        localUpdatedAtMs > remoteUpdatedAtMs -> SyncResolutionWinner.LOCAL
        remoteUpdatedAtMs > localUpdatedAtMs -> SyncResolutionWinner.REMOTE
        localDeleted != remoteDeleted -> if (remoteDeleted) SyncResolutionWinner.REMOTE else SyncResolutionWinner.LOCAL
        else -> SyncResolutionWinner.TIE
    }

    /**
     * Resolves a watch-progress conflict between [local] and [remote]:
     * 1. Honor an explicit newer `unwatchedAtMs` tombstone if it is newer than both `lastWatchedAtMs` values.
     * 2. Otherwise compare `lastWatchedAtMs` first; if one is clearly newer (beyond clock skew tolerance), it wins.
     * 3. On ties or within clock skew tolerance, prefer `isWatched == true`, and keep the higher `progressPct`
     *    for the same watch session.
     */
    fun resolveProgressConflict(
        local: ProgressSyncState,
        remote: ProgressSyncState
    ): ProgressSyncState {
        val localWatchedTs = local.lastWatchedAtMs ?: 0L
        val remoteWatchedTs = remote.lastWatchedAtMs ?: 0L
        val maxWatchedTs = maxOf(localWatchedTs, remoteWatchedTs)

        val localUnwatchedTs = local.unwatchedAtMs ?: 0L
        val remoteUnwatchedTs = remote.unwatchedAtMs ?: 0L
        val maxUnwatchedTs = maxOf(localUnwatchedTs, remoteUnwatchedTs)

        // 1. Explicit newer unwatched tombstone supersedes older watched state
        if (maxUnwatchedTs > 0L && maxUnwatchedTs > maxWatchedTs) {
            val tombstoneWinner = if (remoteUnwatchedTs >= localUnwatchedTs) remote else local
            return tombstoneWinner.copy(
                isWatched = false,
                progressPct = 0,
                lastWatchedAtMs = null,
                unwatchedAtMs = maxUnwatchedTs,
                updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs, maxUnwatchedTs)
            )
        }

        // 2. Compare lastWatchedAtMs when separated by more than clock-skew tolerance
        val deltaWatched = localWatchedTs - remoteWatchedTs
        if (localWatchedTs > 0L || remoteWatchedTs > 0L) {
            if (abs(deltaWatched) > CLOCK_SKEW_TOLERANCE_MS) {
                val winner = if (deltaWatched > 0L) local else remote
                val other = if (deltaWatched > 0L) remote else local
                // If same episode/movie and both watched or same session, never regress higher progress
                val sameSession = winner.isWatched == other.isWatched &&
                    abs(winner.updatedAtMs - other.updatedAtMs) <= 60_000L
                return if (sameSession) {
                    winner.copy(progressPct = maxOf(winner.progressPct, other.progressPct).coerceIn(0, 100))
                } else {
                    winner
                }
            }
            // Within clock-skew tolerance or tied lastWatchedAtMs: prefer isWatched == true, then higher progressPct
            if (local.isWatched != remote.isWatched) {
                val watchedWinner = if (local.isWatched) local else remote
                return watchedWinner.copy(
                    isWatched = true,
                    progressPct = maxOf(watchedWinner.progressPct, 100).coerceIn(0, 100),
                    lastWatchedAtMs = maxWatchedTs.takeIf { it > 0L },
                    unwatchedAtMs = null,
                    updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs)
                )
            }
            val base = if (local.updatedAtMs >= remote.updatedAtMs) local else remote
            return base.copy(
                progressPct = maxOf(local.progressPct, remote.progressPct).coerceIn(0, 100),
                lastWatchedAtMs = maxWatchedTs.takeIf { it > 0L },
                updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs)
            )
        }

        // 3. Partial progress only (no lastWatchedAtMs on either side): prefer isWatched == true, else higher progressPct
        if (local.isWatched != remote.isWatched) {
            return if (local.isWatched) local else remote
        }
        val newer = if (local.updatedAtMs >= remote.updatedAtMs) local else remote
        return newer.copy(
            progressPct = maxOf(local.progressPct, remote.progressPct).coerceIn(0, 100),
            updatedAtMs = maxOf(local.updatedAtMs, remote.updatedAtMs)
        )
    }

    /**
     * Merges watchlist items by `{itemKey}` using union + tombstones (`isRemoved` + `updatedAtMs`)
     * rather than overwriting entire arrays.
     */
    fun mergeWatchlistItemsUnion(
        localItems: List<WatchlistItemSyncRecord>,
        remoteItems: List<WatchlistItemSyncRecord>
    ): List<WatchlistItemSyncRecord> {
        val merged = LinkedHashMap<String, WatchlistItemSyncRecord>()
        localItems.forEach { item ->
            val key = item.itemKey.trim().ifBlank { item.canonicalKey }
            if (key.isNotEmpty()) merged[key] = item.copy(itemKey = key)
        }
        remoteItems.forEach { remote ->
            val key = remote.itemKey.trim().ifBlank { remote.canonicalKey }
            if (key.isEmpty()) return@forEach
            val existing = merged[key]
            if (existing == null) {
                merged[key] = remote.copy(itemKey = key)
            } else {
                val winner = resolveMetadataLww(
                    localUpdatedAtMs = existing.updatedAtMs,
                    remoteUpdatedAtMs = remote.updatedAtMs,
                    localDeleted = existing.isRemoved,
                    remoteDeleted = remote.isRemoved
                )
                merged[key] = when (winner) {
                    SyncResolutionWinner.REMOTE -> remote.copy(
                        itemKey = key,
                        title = remote.title.ifBlank { existing.title },
                        imdbId = remote.imdbId.ifBlank { existing.imdbId },
                        tmdbId = if (remote.tmdbId > 0) remote.tmdbId else existing.tmdbId,
                        year = if (remote.year > 0) remote.year else existing.year
                    )
                    SyncResolutionWinner.LOCAL, SyncResolutionWinner.TIE -> existing.copy(
                        itemKey = key,
                        title = existing.title.ifBlank { remote.title },
                        imdbId = existing.imdbId.ifBlank { remote.imdbId },
                        tmdbId = if (existing.tmdbId > 0) existing.tmdbId else remote.tmdbId,
                        year = if (existing.year > 0) existing.year else remote.year
                    )
                }
            }
        }
        return merged.values.sortedByDescending { it.addedAtMs }
    }
}
