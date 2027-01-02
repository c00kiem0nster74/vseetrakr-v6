package com.example.model

import android.util.Log
import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write")
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val firestoreCode = (rootError as? FirebaseFirestoreException)?.code?.name ?: "UNKNOWN"
    val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("errorCode", firestoreCode)
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    runCatching { Log.e("FirestoreError", "Firestore Error: $jsonString") }
    runCatching {
        com.example.diagnostics.DebugLogBuffer.add(
            tag = "FIRESTORE_ERROR",
            message = "op=${operationType.value} code=$firestoreCode uid=${currentUser?.uid ?: "null"} path=${path.orEmpty()} err=${rootError.message ?: rootError.javaClass.simpleName}"
        )
    }
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val email: String = "",
    val displayName: String = "Viewer",
    val activeProfileId: String = "prof_main",
    val darkModeEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val autoScrobbleEnabled: Boolean = true,
    val preferredVodApp: String = "HEAT_VOD",
    val homeWatchlistIdsJson: String = "",
    val homeWatchlistOrderJson: String = "",
    val watchedThreshold: Double = 0.85,
    val upNextViewMode: String = "",
    val updateFeedUrl: String = "",
    val traktAccessToken: String = "",
    val traktRefreshToken: String = "",
    val traktExpiresAt: Long = 0L,
    val dismissedUpNextJson: String = "",
    val dismissedRecommendedJson: String = "",
    val vodLaunchMode: String = "BUILT_IN_AUTOPILOT",
    val autoPlayOnLaunch: Boolean = false,
    val appVersion: String = "",
    val deviceModel: String = "",
    val tier: String = "founder",
    val status: String = "active",
    val betaAccess: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
    @ServerTimestamp val lastSeenAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class HouseholdProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "Main Profile",
    val avatarColorHex: String = "#00E5FF",
    val kidFriendly: Boolean = false,
    val preferredGenres: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class UserWatchlist(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "prof_main",
    val name: String = "Favorites",
    val description: String? = null,
    val iconKey: String = "bookmark",
    val itemCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WatchlistEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val watchlistId: String = "",
    val profileId: String = "prof_main",
    val mediaKey: String = "",
    val mediaType: String = "MOVIE",
    val tmdbId: Long = 0L,
    val traktId: Long = 0L,
    val title: String = "",
    val posterUrl: String? = null,
    val releaseYear: Long = 0L,
    val genresCsv: String = "",
    val contentRating: String = "",
    val ratingScore: Double = 0.0,
    val vodSourcesCsv: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toVodTitle(): VodTitle = VodTitle(
        mediaKey = mediaKey,
        title = title,
        mediaType = MediaType.fromRaw(mediaType),
        tmdbId = tmdbId.toInt(),
        traktId = traktId.toInt(),
        posterUrl = posterUrl,
        releaseYear = releaseYear.toInt(),
        genres = genresCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() },
        contentRating = contentRating,
        imdbRating = ratingScore,
        tmdbRating = ratingScore,
        vodApps = vodSourcesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    )
}

@Keep
@IgnoreExtraProperties
data class WatchedRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "prof_main",
    val mediaKey: String = "",
    val mediaType: String = "MOVIE",
    val tmdbId: Long = 0L,
    val traktId: Long = 0L,
    val title: String = "",
    val posterUrl: String? = null,
    val genresCsv: String = "",
    val releaseYear: Long = 0L,
    val userRating: Long = 0L,
    val watchedCompleted: Boolean = false,
    val progressPercent: Long = 0L,
    val runtimeMinutes: Long = 0L,
    val lastSeason: Long = 0L,
    val lastEpisode: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EpisodeProgress(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "prof_main",
    val showMediaKey: String = "",
    val tmdbShowId: Long = 0L,
    val seasonNumber: Long = 0L,
    val episodeNumber: Long = 0L,
    val episodeTitle: String = "",
    val watched: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class TvLaunchCommand(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sourceDeviceId: String = "",
    val sourceDeviceName: String = "Phone",
    val status: String = "PENDING",
    val mediaKey: String = "",
    val mediaType: String = "MOVIE",
    val title: String = "",
    val tmdbId: Long = 0L,
    val imdbId: String = "",
    val slug: String = "",
    val watchOnVseeBoxUrl: String = "",
    val targetVodApp: String = "HEAT_VOD",
    val seasonNumber: Long = 0L,
    val episodeNumber: Long = 0L,
    val episodeTitle: String = "",
    val autoPlay: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toVodTitle(): VodTitle = VodTitle(
        mediaKey = mediaKey,
        title = title,
        mediaType = MediaType.fromRaw(mediaType),
        tmdbId = tmdbId.toInt(),
        imdbId = imdbId,
        slug = slug,
        watchOnVseeBoxUrl = watchOnVseeBoxUrl.takeIf { it.isNotBlank() },
        deepLinkUrl = watchOnVseeBoxUrl.takeIf { it.isNotBlank() }
    )
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
