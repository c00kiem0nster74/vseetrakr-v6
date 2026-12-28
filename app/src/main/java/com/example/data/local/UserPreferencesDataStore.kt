package com.example.data.local

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.vseeDataStore: DataStore<Preferences> by preferencesDataStore(name = "vseetrakr_prefs")

class UserPreferencesDataStore(private val context: Context) {
    companion object {
        const val DEFAULT_WATCHED_THRESHOLD: Float = 0.85f
        const val MIN_WATCHED_THRESHOLD: Float = 0.50f
        const val MAX_WATCHED_THRESHOLD: Float = 1.00f
        val WATCHED_THRESHOLD_PRESETS: List<Pair<Float, String>> = listOf(
            0.80f to "80%",
            0.85f to "85% (Default)",
            0.90f to "90%",
            0.95f to "95%"
        )
        const val DEFAULT_HIDE_CAM_VIDEOS: Boolean = true

        const val DEFAULT_POSTER_SCALE: Float = 1.00f
        const val MIN_POSTER_SCALE: Float = 0.75f
        const val MAX_POSTER_SCALE: Float = 1.40f
        const val POSTER_SCALE_STEP: Float = 0.05f

        const val DEFAULT_FONT_SCALE: Float = 1.00f
        const val MIN_FONT_SCALE: Float = 0.80f
        const val MAX_FONT_SCALE: Float = 1.50f
        const val FONT_SCALE_STEP: Float = 0.05f

        private val PROFILE_KEY_SANITIZER = Regex("[^a-zA-Z0-9_]")

        fun encodeIdListJson(ids: Collection<String>): String {
            val arr = org.json.JSONArray()
            ids.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
            return arr.toString()
        }

        fun decodeIdListJson(raw: String?): List<String> {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isBlank() || !trimmed.startsWith("[")) return emptyList()
            return runCatching {
                val arr = org.json.JSONArray(trimmed)
                buildList {
                    for (i in 0 until arr.length()) {
                        val id = arr.optString(i).trim()
                        if (id.isNotEmpty()) add(id)
                    }
                }
            }.getOrDefault(emptyList())
        }

        internal fun sanitizeProfilePrefix(profileId: String): String {
            val trimmed = profileId.trim()
            if (trimmed.isEmpty() || trimmed == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID) return ""
            return "p_${trimmed.replace(PROFILE_KEY_SANITIZER, "_")}_"
        }

        /**
         * Single canonical Trakt activation gate: requires explicit opt-in (`traktSyncEnabled`)
         * AND a non-blank OAuth access token.
         */
        fun isTraktActive(syncEnabled: Boolean, accessToken: String?): Boolean =
            syncEnabled && !accessToken.isNullOrBlank()
    }

    private object Keys {
        // Device / global keys
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val EPISODE_NOTIFICATIONS = booleanPreferencesKey("episode_notifications")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val SHOW_PROFILE_PICKER_ON_LAUNCH = booleanPreferencesKey("show_profile_picker_on_launch")
        val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val DISMISSED_OR_FAILED_UPDATE_TAG = stringPreferencesKey("dismissed_or_failed_update_tag")
        val TV_PREVIEW_LANDSCAPE = booleanPreferencesKey("tv_preview_landscape")
        val VOD_LAUNCH_MODE = stringPreferencesKey("vod_launch_mode")
        val AUTO_PLAY_ON_LAUNCH = booleanPreferencesKey("auto_play_on_launch")
        val TV_RECEIVER_ENABLED = booleanPreferencesKey("tv_receiver_enabled")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LINKED_EMAILS_JSON = stringPreferencesKey("linked_emails_json")
        val ACTIVE_ACCOUNT_EMAIL = stringPreferencesKey("active_account_email")
        val PREFERRED_VOICE_APP_PACKAGE = stringPreferencesKey("preferred_voice_app_package")
        val PROFILE_AVATAR_URLS_JSON = stringPreferencesKey("profile_avatar_urls_json")

        // Cached Firestore app_config/global remote config keys
        val APP_CONFIG_INVITE_ONLY = booleanPreferencesKey("app_config_invite_only")
        val APP_CONFIG_MIN_VERSION_CODE = intPreferencesKey("app_config_min_version_code")
        val APP_CONFIG_BANNER_MESSAGE = stringPreferencesKey("app_config_banner_message")
        val APP_CONFIG_ENFORCE_TIERS = booleanPreferencesKey("app_config_enforce_tiers")

        // Base names for per-profile isolated keys (Primary profile uses legacy bare names;
        // additional profiles use `p_<profileId>_<baseName>` for full isolation)
        const val TRAKT_ACCESS_TOKEN_NAME = "trakt_access_token"
        const val TRAKT_REFRESH_TOKEN_NAME = "trakt_refresh_token"
        const val TRAKT_EXPIRES_AT_NAME = "trakt_expires_at"
        const val TRAKT_SYNC_ENABLED_NAME = "trakt_sync_enabled"
        const val TRAKT_USERNAME_NAME = "trakt_username"
        const val TRAKT_SLUG_NAME = "trakt_slug"
        const val LINKED_TRAKT_ACCOUNT_NAME = "linked_trakt_account"
        const val LAST_KNOWN_EPISODES_JSON_NAME = "last_known_episodes_json"
        const val UP_NEXT_VIEW_MODE_NAME = "up_next_view_mode"
        const val HOME_WATCHLIST_IDS_JSON_NAME = "home_watchlist_ids_json"
        const val HOME_WATCHLIST_ORDER_JSON_NAME = "home_watchlist_order_json"
        const val DISMISSED_UP_NEXT_JSON_NAME = "dismissed_up_next_json"
        const val DISMISSED_RECOMMENDED_JSON_NAME = "dismissed_recommended_json"
        const val STARRED_LIVE_CHANNELS_JSON_NAME = "starred_live_channels_json"
        const val WATCHED_THRESHOLD_NAME = "watched_threshold"
        const val POSTER_SCALE_NAME = "poster_scale"
        const val FONT_SCALE_NAME = "font_scale"
        const val HIDE_CAM_NAME = "hide_cam"
        const val SHOW_TRAKT_HUB_NAME = "show_trakt_hub"
        const val DEFAULT_FILTER_JSON_NAME = "default_filter_json"
        const val SMART_LISTS_JSON_NAME = "smart_lists_json"
        const val TRAKT_FILTER_DRAWER_MODE_NAME = "trakt_filter_drawer_mode"
        const val THEATRE_REMINDERS_JSON_NAME = "theatre_reminders_json"
        const val DISMISSED_CONTINUE_WATCHING_JSON_NAME = "dismissed_continue_watching_json"
        const val GLOBAL_STREAMING_SERVICES_JSON_NAME = "global_streaming_services_json"
        const val FAVORITE_STREAMING_SERVICES_JSON_NAME = "favorite_streaming_services_json"
        const val LAST_VIEWED_HOME_RAIL_ID_NAME = "last_viewed_home_rail_id"
        const val DEFAULT_STARTUP_WATCHLIST_ID_NAME = "default_startup_watchlist_id"
        const val PERSONAL_RATINGS_JSON_NAME = "personal_ratings_json"
        const val ACTIVE_MEDIA_TYPE_NAME = "active_media_type"
        const val COMBINED_WATCHLISTS_JSON_NAME = "combined_watchlists_json"
        const val PENDING_CLEAN_STARTUP_RESET_NAME = "pending_clean_startup_reset"

        val ALL_SCOPED_STRING_NAMES = listOf(
            TRAKT_ACCESS_TOKEN_NAME,
            TRAKT_REFRESH_TOKEN_NAME,
            TRAKT_USERNAME_NAME,
            TRAKT_SLUG_NAME,
            LINKED_TRAKT_ACCOUNT_NAME,
            LAST_KNOWN_EPISODES_JSON_NAME,
            UP_NEXT_VIEW_MODE_NAME,
            HOME_WATCHLIST_IDS_JSON_NAME,
            HOME_WATCHLIST_ORDER_JSON_NAME,
            DISMISSED_UP_NEXT_JSON_NAME,
            DISMISSED_RECOMMENDED_JSON_NAME,
            STARRED_LIVE_CHANNELS_JSON_NAME,
            DEFAULT_FILTER_JSON_NAME,
            SMART_LISTS_JSON_NAME,
            TRAKT_FILTER_DRAWER_MODE_NAME,
            THEATRE_REMINDERS_JSON_NAME,
            DISMISSED_CONTINUE_WATCHING_JSON_NAME,
            GLOBAL_STREAMING_SERVICES_JSON_NAME,
            FAVORITE_STREAMING_SERVICES_JSON_NAME,
            LAST_VIEWED_HOME_RAIL_ID_NAME,
            DEFAULT_STARTUP_WATCHLIST_ID_NAME,
            PERSONAL_RATINGS_JSON_NAME,
            ACTIVE_MEDIA_TYPE_NAME,
            COMBINED_WATCHLISTS_JSON_NAME
        )
        val ALL_SCOPED_LONG_NAMES = listOf(TRAKT_EXPIRES_AT_NAME)
        val ALL_SCOPED_FLOAT_NAMES = listOf(WATCHED_THRESHOLD_NAME, POSTER_SCALE_NAME, FONT_SCALE_NAME)
        val ALL_SCOPED_BOOL_NAMES = listOf(
            HIDE_CAM_NAME,
            SHOW_TRAKT_HUB_NAME,
            PENDING_CLEAN_STARTUP_RESET_NAME,
            TRAKT_SYNC_ENABLED_NAME
        )
    }

    private fun activeProfileOf(prefs: Preferences): String =
        prefs[Keys.ACTIVE_PROFILE_ID]?.trim()?.takeIf { it.isNotEmpty() }
            ?: UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID

    private fun stringKey(profileId: String, baseName: String): Preferences.Key<String> =
        stringPreferencesKey("${sanitizeProfilePrefix(profileId)}$baseName")

    private fun booleanKey(profileId: String, baseName: String): Preferences.Key<Boolean> =
        booleanPreferencesKey("${sanitizeProfilePrefix(profileId)}$baseName")

    private fun floatKey(profileId: String, baseName: String): Preferences.Key<Float> =
        floatPreferencesKey("${sanitizeProfilePrefix(profileId)}$baseName")

    private fun longKey(profileId: String, baseName: String): Preferences.Key<Long> =
        longPreferencesKey("${sanitizeProfilePrefix(profileId)}$baseName")

    private fun isAndroidTvHardware(): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return isTvMode || hasLeanback
    }

    // ── Profile Selection & Startup Picker Preferences ──────────────────────

    val activeProfileIdFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        activeProfileOf(prefs)
    }

    suspend fun getActiveProfileId(): String = activeProfileIdFlow.first()

    suspend fun setActiveProfileId(profileId: String) {
        val clean = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        context.vseeDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = clean }
    }

    val showProfilePickerOnLaunchFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.SHOW_PROFILE_PICKER_ON_LAUNCH] ?: false
    }

    suspend fun getShowProfilePickerOnLaunch(): Boolean = showProfilePickerOnLaunchFlow.first()

    suspend fun setShowProfilePickerOnLaunch(show: Boolean) {
        context.vseeDataStore.edit { it[Keys.SHOW_PROFILE_PICKER_ON_LAUNCH] = show }
    }

    // ── Global Poster & Font Scaling Preferences (Profile-Scoped) ───────────

    val posterScaleFlow: Flow<Float> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[floatKey(pid, Keys.POSTER_SCALE_NAME)] ?: DEFAULT_POSTER_SCALE
        com.example.ember.ui.UiScalingConfig.snapPosterScale(raw)
    }

    suspend fun getPosterScale(): Float = posterScaleFlow.first()

    suspend fun setPosterScale(scale: Float) {
        val pid = getActiveProfileId()
        val snapped = com.example.ember.ui.UiScalingConfig.snapPosterScale(scale)
        context.vseeDataStore.edit { it[floatKey(pid, Keys.POSTER_SCALE_NAME)] = snapped }
    }

    val fontScaleFlow: Flow<Float> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[floatKey(pid, Keys.FONT_SCALE_NAME)] ?: DEFAULT_FONT_SCALE
        com.example.ember.ui.UiScalingConfig.snapFontScale(raw)
    }

    suspend fun getFontScale(): Float = fontScaleFlow.first()

    suspend fun setFontScale(scale: Float) {
        val pid = getActiveProfileId()
        val snapped = com.example.ember.ui.UiScalingConfig.snapFontScale(scale)
        context.vseeDataStore.edit { it[floatKey(pid, Keys.FONT_SCALE_NAME)] = snapped }
    }

    suspend fun resetDisplayScaling() {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit {
            it[floatKey(pid, Keys.POSTER_SCALE_NAME)] = DEFAULT_POSTER_SCALE
            it[floatKey(pid, Keys.FONT_SCALE_NAME)] = DEFAULT_FONT_SCALE
        }
    }

    // ── Per-Profile Isolated Trakt Credentials & Optional Trakt Mode ─────────
    // Trakt credentials are completely decoupled from Google/Firebase auth and linked emails.

    val traktSyncEnabledFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[booleanKey(pid, Keys.TRAKT_SYNC_ENABLED_NAME)] ?: false
    }

    suspend fun isTraktSyncEnabled(): Boolean = traktSyncEnabledFlow.first()

    suspend fun isTraktSyncEnabledForProfile(profileId: String): Boolean =
        context.vseeDataStore.data.first()[booleanKey(profileId, Keys.TRAKT_SYNC_ENABLED_NAME)] ?: false

    suspend fun setTraktSyncEnabled(enabled: Boolean) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            prefs[booleanKey(pid, Keys.TRAKT_SYNC_ENABLED_NAME)] = enabled
        }
    }

    val isTraktActiveFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        isTraktActive(
            syncEnabled = prefs[booleanKey(pid, Keys.TRAKT_SYNC_ENABLED_NAME)] ?: false,
            accessToken = prefs[stringKey(pid, Keys.TRAKT_ACCESS_TOKEN_NAME)]
        )
    }

    suspend fun isTraktActive(): Boolean = isTraktActiveFlow.first()

    suspend fun isTraktActiveForProfile(profileId: String): Boolean {
        val prefs = context.vseeDataStore.data.first()
        return isTraktActive(
            syncEnabled = prefs[booleanKey(profileId, Keys.TRAKT_SYNC_ENABLED_NAME)] ?: false,
            accessToken = prefs[stringKey(profileId, Keys.TRAKT_ACCESS_TOKEN_NAME)]
        )
    }

    val traktUsernameFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.TRAKT_USERNAME_NAME)]?.trim().orEmpty()
    }

    suspend fun getTraktUsername(): String = traktUsernameFlow.first()

    val linkedTraktAccountFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.LINKED_TRAKT_ACCOUNT_NAME)]?.trim().orEmpty()
    }

    suspend fun getLinkedTraktAccount(): String = linkedTraktAccountFlow.first()

    suspend fun setLinkedTraktAccount(traktAccountLabel: String) {
        val pid = getActiveProfileId()
        val clean = traktAccountLabel.trim()
        context.vseeDataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(stringKey(pid, Keys.LINKED_TRAKT_ACCOUNT_NAME))
            } else {
                prefs[stringKey(pid, Keys.LINKED_TRAKT_ACCOUNT_NAME)] = clean
            }
        }
    }

    suspend fun saveTraktIdentity(username: String, slug: String = "") {
        val pid = getActiveProfileId()
        val cleanUser = username.trim()
        val cleanSlug = slug.trim()
        context.vseeDataStore.edit { prefs ->
            if (cleanUser.isNotEmpty()) {
                prefs[stringKey(pid, Keys.TRAKT_USERNAME_NAME)] = cleanUser
                prefs[stringKey(pid, Keys.LINKED_TRAKT_ACCOUNT_NAME)] = cleanUser
            }
            if (cleanSlug.isNotEmpty()) {
                prefs[stringKey(pid, Keys.TRAKT_SLUG_NAME)] = cleanSlug
            }
        }
    }

    val isTraktConnected: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        !prefs[stringKey(pid, Keys.TRAKT_ACCESS_TOKEN_NAME)].isNullOrBlank() ||
            !prefs[stringKey(pid, Keys.TRAKT_REFRESH_TOKEN_NAME)].isNullOrBlank()
    }

    suspend fun isTraktConnectedForProfile(profileId: String): Boolean {
        val prefs = context.vseeDataStore.data.first()
        return !prefs[stringKey(profileId, Keys.TRAKT_ACCESS_TOKEN_NAME)].isNullOrBlank() ||
            !prefs[stringKey(profileId, Keys.TRAKT_REFRESH_TOKEN_NAME)].isNullOrBlank()
    }

    suspend fun saveTraktTokens(accessToken: String, refreshToken: String, expiresAtSec: Long) {
        saveTraktTokensForProfile(getActiveProfileId(), accessToken, refreshToken, expiresAtSec)
    }

    suspend fun saveTraktTokensForProfile(
        profileId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtSec: Long
    ) {
        context.vseeDataStore.edit { prefs ->
            prefs[stringKey(profileId, Keys.TRAKT_ACCESS_TOKEN_NAME)] = accessToken
            prefs[stringKey(profileId, Keys.TRAKT_REFRESH_TOKEN_NAME)] = refreshToken
            prefs[longKey(profileId, Keys.TRAKT_EXPIRES_AT_NAME)] = expiresAtSec
        }
    }

    suspend fun clearTraktTokens() {
        clearTraktTokensForProfile(getActiveProfileId())
    }

    suspend fun clearTraktTokensForProfile(profileId: String) {
        context.vseeDataStore.edit { prefs ->
            prefs.remove(stringKey(profileId, Keys.TRAKT_ACCESS_TOKEN_NAME))
            prefs.remove(stringKey(profileId, Keys.TRAKT_REFRESH_TOKEN_NAME))
            prefs.remove(longKey(profileId, Keys.TRAKT_EXPIRES_AT_NAME))
            prefs.remove(stringKey(profileId, Keys.TRAKT_USERNAME_NAME))
            prefs.remove(stringKey(profileId, Keys.TRAKT_SLUG_NAME))
            prefs.remove(stringKey(profileId, Keys.LINKED_TRAKT_ACCOUNT_NAME))
        }
    }

    suspend fun getTraktAccessToken(): String? = getTraktAccessTokenForProfile(getActiveProfileId())

    suspend fun getTraktAccessTokenForProfile(profileId: String): String? =
        context.vseeDataStore.data.first()[stringKey(profileId, Keys.TRAKT_ACCESS_TOKEN_NAME)]

    suspend fun getTraktRefreshToken(): String? = getTraktRefreshTokenForProfile(getActiveProfileId())

    suspend fun getTraktRefreshTokenForProfile(profileId: String): String? =
        context.vseeDataStore.data.first()[stringKey(profileId, Keys.TRAKT_REFRESH_TOKEN_NAME)]

    suspend fun getTraktExpiresAt(): Long = getTraktExpiresAtForProfile(getActiveProfileId())

    suspend fun getTraktExpiresAtForProfile(profileId: String): Long =
        context.vseeDataStore.data.first()[longKey(profileId, Keys.TRAKT_EXPIRES_AT_NAME)] ?: 0L

    // ── Linked Google/Cloud Account Emails (Supports Second Email) ──────────
    // Completely independent of Trakt OAuth tokens.

    val linkedEmailsFlow: Flow<List<String>> = context.vseeDataStore.data.map { prefs ->
        decodeIdListJson(prefs[Keys.LINKED_EMAILS_JSON])
            .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
            .filter { it.contains("@") }
            .distinct()
    }

    suspend fun getLinkedEmails(): List<String> = linkedEmailsFlow.first()

    val activeAccountEmailFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        com.example.data.repository.CanonicalSyncEngine.normalizeEmail(prefs[Keys.ACTIVE_ACCOUNT_EMAIL])
    }

    suspend fun getActiveAccountEmail(): String = activeAccountEmailFlow.first()

    suspend fun setActiveAccountEmail(email: String?) {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(email)
        context.vseeDataStore.edit { prefs ->
            if (normalized.isEmpty()) {
                prefs.remove(Keys.ACTIVE_ACCOUNT_EMAIL)
            } else {
                prefs[Keys.ACTIVE_ACCOUNT_EMAIL] = normalized
                val existing = decodeIdListJson(prefs[Keys.LINKED_EMAILS_JSON])
                    .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
                    .filter { it.contains("@") }
                if (normalized.contains("@") && normalized !in existing) {
                    prefs[Keys.LINKED_EMAILS_JSON] = encodeIdListJson(existing + normalized)
                }
            }
        }
    }

    suspend fun addLinkedEmail(email: String, makeActive: Boolean = false): List<String> {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(email)
        if (!normalized.contains("@")) return getLinkedEmails()
        var updated = emptyList<String>()
        context.vseeDataStore.edit { prefs ->
            val existing = decodeIdListJson(prefs[Keys.LINKED_EMAILS_JSON])
                .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
                .filter { it.contains("@") }
            updated = (existing + normalized).distinct()
            prefs[Keys.LINKED_EMAILS_JSON] = encodeIdListJson(updated)
            if (makeActive || prefs[Keys.ACTIVE_ACCOUNT_EMAIL].isNullOrBlank()) {
                prefs[Keys.ACTIVE_ACCOUNT_EMAIL] = normalized
            }
        }
        return updated
    }

    suspend fun setLinkedEmails(emails: Collection<String>) {
        val clean = emails
            .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
            .filter { it.contains("@") }
            .distinct()
        context.vseeDataStore.edit { prefs ->
            prefs[Keys.LINKED_EMAILS_JSON] = encodeIdListJson(clean)
        }
    }

    suspend fun unlinkEmail(email: String, fallbackPrimaryEmail: String? = null): List<String> {
        val normalized = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(email)
        val fallback = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(fallbackPrimaryEmail)
        var updated = emptyList<String>()
        context.vseeDataStore.edit { prefs ->
            val existing = decodeIdListJson(prefs[Keys.LINKED_EMAILS_JSON])
                .map { com.example.data.repository.CanonicalSyncEngine.normalizeEmail(it) }
                .filter { it.contains("@") }
            updated = existing.filterNot { it == normalized }
            prefs[Keys.LINKED_EMAILS_JSON] = encodeIdListJson(updated)
            val currentActive = com.example.data.repository.CanonicalSyncEngine.normalizeEmail(
                prefs[Keys.ACTIVE_ACCOUNT_EMAIL]
            )
            if (currentActive == normalized) {
                val nextActive = fallback.takeIf { it.isNotEmpty() && it != normalized }
                    ?: updated.firstOrNull().orEmpty()
                if (nextActive.isEmpty()) {
                    prefs.remove(Keys.ACTIVE_ACCOUNT_EMAIL)
                } else {
                    prefs[Keys.ACTIVE_ACCOUNT_EMAIL] = nextActive
                }
            }
        }
        return updated
    }

    // ── Device-Global Preferences ───────────────────────────────────────────

    val darkModeFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE] ?: true
    }

    val notificationsEnabledFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.EPISODE_NOTIFICATIONS] ?: true
    }

    val updateFeedUrlFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.UPDATE_FEED_URL] ?: ""
    }

    val lastUpdateCheckMsFlow: Flow<Long> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    val dismissedOrFailedUpdateTagFlow: Flow<String?> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.DISMISSED_OR_FAILED_UPDATE_TAG]?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun getDismissedOrFailedUpdateTag(): String? = dismissedOrFailedUpdateTagFlow.first()

    suspend fun setDismissedOrFailedUpdateTag(tag: String?) {
        val clean = tag?.trim().orEmpty()
        context.vseeDataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(Keys.DISMISSED_OR_FAILED_UPDATE_TAG)
            } else {
                prefs[Keys.DISMISSED_OR_FAILED_UPDATE_TAG] = clean
            }
        }
    }

    suspend fun clearDismissedOrFailedUpdateTag() {
        setDismissedOrFailedUpdateTag(null)
    }

    val tvPreviewLandscapeFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.TV_PREVIEW_LANDSCAPE] ?: true
    }

    val vodLaunchModeFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.VOD_LAUNCH_MODE] ?: "BUILT_IN_AUTOPILOT"
    }

    val autoPlayOnLaunchFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.AUTO_PLAY_ON_LAUNCH] ?: false
    }

    val tvReceiverEnabledFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.TV_RECEIVER_ENABLED] ?: isAndroidTvHardware()
    }

    // ── Per-Profile Isolated User Settings, Home Rails, Filters & Smart Lists ─

    val upNextViewModeFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.UP_NEXT_VIEW_MODE_NAME)] ?: "BOTH"
    }

    val homeWatchlistIdsJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.HOME_WATCHLIST_IDS_JSON_NAME)] ?: "{}"
    }

    val hasCustomHomeRailSelectionFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[stringKey(pid, Keys.HOME_WATCHLIST_IDS_JSON_NAME)]?.trim().orEmpty()
        raw.startsWith("[")
    }

    val enabledHomeRailIdsFlow: Flow<Set<String>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        decodeIdListJson(prefs[stringKey(pid, Keys.HOME_WATCHLIST_IDS_JSON_NAME)]).toSet()
    }

    val homeWatchlistOrderFlow: Flow<List<String>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        decodeIdListJson(prefs[stringKey(pid, Keys.HOME_WATCHLIST_ORDER_JSON_NAME)])
    }

    val dismissedUpNextJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.DISMISSED_UP_NEXT_JSON_NAME)] ?: "{}"
    }

    val dismissedRecommendedJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.DISMISSED_RECOMMENDED_JSON_NAME)] ?: "{}"
    }

    val dismissedContinueWatchingMapFlow: Flow<Map<String, Long>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[stringKey(pid, Keys.DISMISSED_CONTINUE_WATCHING_JSON_NAME)].orEmpty().trim()
        if (raw.isBlank() || !raw.startsWith("{")) {
            emptyMap()
        } else {
            runCatching {
                val obj = org.json.JSONObject(raw)
                val out = LinkedHashMap<String, Long>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val ts = obj.optLong(k, 0L)
                    if (k.isNotEmpty() && ts > 0L) out[k] = ts
                }
                out
            }.getOrDefault(emptyMap())
        }
    }

    val watchedThresholdFlow: Flow<Float> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        (prefs[floatKey(pid, Keys.WATCHED_THRESHOLD_NAME)] ?: DEFAULT_WATCHED_THRESHOLD)
            .coerceIn(MIN_WATCHED_THRESHOLD, MAX_WATCHED_THRESHOLD)
    }

    val hideCamFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[booleanKey(pid, Keys.HIDE_CAM_NAME)] ?: DEFAULT_HIDE_CAM_VIDEOS
    }

    val hideCamVideos: Flow<Boolean> = hideCamFlow

    val showTraktHubFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[booleanKey(pid, Keys.SHOW_TRAKT_HUB_NAME)] ?: false
    }

    val defaultFilterFlow: Flow<com.example.ember.EmberFilters?> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        com.example.ember.EmberFilters.fromJson(prefs[stringKey(pid, Keys.DEFAULT_FILTER_JSON_NAME)])
    }

    val smartListsFlow: Flow<List<com.example.ember.SmartFilterList>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        com.example.ember.SmartFilterList.decodeListJson(prefs[stringKey(pid, Keys.SMART_LISTS_JSON_NAME)])
    }

    val globalStreamingServicesFlow: Flow<List<String>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        decodeIdListJson(prefs[stringKey(pid, Keys.GLOBAL_STREAMING_SERVICES_JSON_NAME)])
            .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(java.util.Locale.US) }
    }

    val lastViewedHomeRailIdFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.LAST_VIEWED_HOME_RAIL_ID_NAME)]?.trim().orEmpty()
    }

    val defaultStartupWatchlistIdFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.DEFAULT_STARTUP_WATCHLIST_ID_NAME)]?.trim().orEmpty()
    }

    val activeMediaTypeFlow: Flow<com.example.model.MediaType> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        when (prefs[stringKey(pid, Keys.ACTIVE_MEDIA_TYPE_NAME)]?.trim()?.lowercase(java.util.Locale.US)) {
            "movie", "movies" -> com.example.model.MediaType.MOVIE
            else -> com.example.model.MediaType.SHOW
        }
    }

    val traktFilterDrawerModeFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        prefs[stringKey(pid, Keys.TRAKT_FILTER_DRAWER_MODE_NAME)]
            ?.takeIf { it == "simple" || it == "advanced" } ?: "simple"
    }

    val starredLiveChannelsFlow: Flow<Set<String>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[stringKey(pid, Keys.STARRED_LIVE_CHANNELS_JSON_NAME)].orEmpty()
        if (raw.isBlank()) {
            emptySet()
        } else {
            runCatching {
                val arr = org.json.JSONArray(raw)
                buildSet {
                    for (i in 0 until arr.length()) {
                        val slug = arr.optString(i).trim()
                        if (slug.isNotEmpty()) add(slug)
                    }
                }
            }.getOrDefault(emptySet())
        }
    }

    val theatreRemindersFlow: Flow<List<com.example.data.repository.TheatreReleaseReminder>> =
        context.vseeDataStore.data.map { prefs ->
            val pid = activeProfileOf(prefs)
            decodeTheatreRemindersJson(prefs[stringKey(pid, Keys.THEATRE_REMINDERS_JSON_NAME)])
        }

    // ── Active-Profile & Profile-Scoped Mutators ────────────────────────────

    suspend fun getWatchedThreshold(): Float = watchedThresholdFlow.first()

    suspend fun setWatchedThreshold(threshold: Float) {
        val pid = getActiveProfileId()
        val clamped = threshold.coerceIn(MIN_WATCHED_THRESHOLD, MAX_WATCHED_THRESHOLD)
        context.vseeDataStore.edit { it[floatKey(pid, Keys.WATCHED_THRESHOLD_NAME)] = clamped }
    }

    suspend fun getHideCam(): Boolean = hideCamFlow.first()

    suspend fun setHideCam(hide: Boolean) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[booleanKey(pid, Keys.HIDE_CAM_NAME)] = hide }
    }

    suspend fun getHideCamVideos(): Boolean = hideCamVideos.first()

    suspend fun setHideCamVideos(hide: Boolean) = setHideCam(hide)

    suspend fun getShowTraktHub(): Boolean = showTraktHubFlow.first()

    suspend fun setShowTraktHub(show: Boolean) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[booleanKey(pid, Keys.SHOW_TRAKT_HUB_NAME)] = show }
    }

    suspend fun getActiveMediaType(): com.example.model.MediaType = activeMediaTypeFlow.first()

    suspend fun setActiveMediaType(mediaType: com.example.model.MediaType) {
        val pid = getActiveProfileId()
        val stored = if (mediaType == com.example.model.MediaType.MOVIE) "movie" else "show"
        context.vseeDataStore.edit { it[stringKey(pid, Keys.ACTIVE_MEDIA_TYPE_NAME)] = stored }
    }

    suspend fun getDefaultFilter(): com.example.ember.EmberFilters? = defaultFilterFlow.first()

    suspend fun getDefaultFilterForProfile(profileId: String): com.example.ember.EmberFilters? {
        val prefs = context.vseeDataStore.data.first()
        return com.example.ember.EmberFilters.fromJson(prefs[stringKey(profileId, Keys.DEFAULT_FILTER_JSON_NAME)])
    }

    suspend fun getGlobalStreamingServices(): List<String> = globalStreamingServicesFlow.first()

    suspend fun setGlobalStreamingServices(services: List<String>) {
        val pid = getActiveProfileId()
        val clean = services
            .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(java.util.Locale.US) }
        context.vseeDataStore.edit {
            it[stringKey(pid, Keys.GLOBAL_STREAMING_SERVICES_JSON_NAME)] = encodeIdListJson(clean)
        }
    }

    suspend fun getLastViewedHomeRailId(): String = lastViewedHomeRailIdFlow.first()

    suspend fun setLastViewedHomeRailId(railId: String) {
        val pid = getActiveProfileId()
        val clean = railId.trim()
        context.vseeDataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(stringKey(pid, Keys.LAST_VIEWED_HOME_RAIL_ID_NAME))
            } else {
                prefs[stringKey(pid, Keys.LAST_VIEWED_HOME_RAIL_ID_NAME)] = clean
            }
        }
    }

    suspend fun getDefaultStartupWatchlistId(): String = defaultStartupWatchlistIdFlow.first()

    suspend fun setDefaultStartupWatchlistId(railId: String?) {
        val pid = getActiveProfileId()
        val clean = railId?.trim().orEmpty()
        context.vseeDataStore.edit { prefs ->
            if (clean.isEmpty() || clean == "continue_watching") {
                prefs.remove(stringKey(pid, Keys.DEFAULT_STARTUP_WATCHLIST_ID_NAME))
            } else {
                prefs[stringKey(pid, Keys.DEFAULT_STARTUP_WATCHLIST_ID_NAME)] = clean
            }
        }
    }

    /**
     * Persists clean startup defaults when exiting via the Home exit confirmation dialog so
     * the next cold start opens on Home with Shows selected, saved/default filters applied,
     * and Continue Watching as the active Home rail.
     */
    suspend fun persistCleanStartupResetForExit() {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            prefs[booleanKey(pid, Keys.PENDING_CLEAN_STARTUP_RESET_NAME)] = true
            prefs[stringKey(pid, Keys.ACTIVE_MEDIA_TYPE_NAME)] = "show"
            prefs[stringKey(pid, Keys.LAST_VIEWED_HOME_RAIL_ID_NAME)] = "continue_watching"
            val savedDefault = com.example.ember.EmberFilters.fromJson(
                prefs[stringKey(pid, Keys.DEFAULT_FILTER_JSON_NAME)]
            )
            val defaultServices = savedDefault?.services
                .orEmpty()
                .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase(java.util.Locale.US) }
            prefs[stringKey(pid, Keys.GLOBAL_STREAMING_SERVICES_JSON_NAME)] = encodeIdListJson(defaultServices)
        }
    }

    suspend fun hasPendingCleanStartupReset(): Boolean {
        val pid = getActiveProfileId()
        return context.vseeDataStore.data.first()[booleanKey(pid, Keys.PENDING_CLEAN_STARTUP_RESET_NAME)] == true
    }

    suspend fun consumePendingCleanStartupReset(): Boolean {
        val pid = getActiveProfileId()
        var wasPending = false
        context.vseeDataStore.edit { prefs ->
            val key = booleanKey(pid, Keys.PENDING_CLEAN_STARTUP_RESET_NAME)
            wasPending = prefs[key] == true
            if (wasPending) {
                prefs[key] = false
            }
        }
        return wasPending
    }

    suspend fun saveDefaultFilter(filters: com.example.ember.EmberFilters) {
        saveDefaultFilterForProfile(getActiveProfileId(), filters)
    }

    suspend fun saveDefaultFilterForProfile(profileId: String, filters: com.example.ember.EmberFilters) {
        context.vseeDataStore.edit { it[stringKey(profileId, Keys.DEFAULT_FILTER_JSON_NAME)] = filters.toJson() }
    }

    suspend fun clearDefaultFilter() {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it.remove(stringKey(pid, Keys.DEFAULT_FILTER_JSON_NAME)) }
    }

    suspend fun getSmartLists(): List<com.example.ember.SmartFilterList> = smartListsFlow.first()

    suspend fun getSmartListsForProfile(profileId: String): List<com.example.ember.SmartFilterList> {
        val prefs = context.vseeDataStore.data.first()
        return com.example.ember.SmartFilterList.decodeListJson(prefs[stringKey(profileId, Keys.SMART_LISTS_JSON_NAME)])
    }

    suspend fun saveSmartList(smartList: com.example.ember.SmartFilterList): List<com.example.ember.SmartFilterList> =
        saveSmartListForProfile(getActiveProfileId(), smartList)

    suspend fun saveSmartListForProfile(
        profileId: String,
        smartList: com.example.ember.SmartFilterList
    ): List<com.example.ember.SmartFilterList> {
        val existing = getSmartListsForProfile(profileId).filterNot { it.id == smartList.id }
        val updated = listOf(smartList) + existing
        context.vseeDataStore.edit {
            it[stringKey(profileId, Keys.SMART_LISTS_JSON_NAME)] =
                com.example.ember.SmartFilterList.encodeListJson(updated)
        }
        return updated
    }

    suspend fun deleteSmartList(smartListId: String): List<com.example.ember.SmartFilterList> {
        val pid = getActiveProfileId()
        val updated = getSmartListsForProfile(pid).filterNot { it.id == smartListId }
        context.vseeDataStore.edit {
            it[stringKey(pid, Keys.SMART_LISTS_JSON_NAME)] =
                com.example.ember.SmartFilterList.encodeListJson(updated)
        }
        return updated
    }

    suspend fun setTraktFilterDrawerMode(mode: String) {
        val pid = getActiveProfileId()
        val clean = if (mode == "advanced") "advanced" else "simple"
        context.vseeDataStore.edit { it[stringKey(pid, Keys.TRAKT_FILTER_DRAWER_MODE_NAME)] = clean }
    }

    suspend fun getEnabledHomeRailIds(): Set<String> = enabledHomeRailIdsFlow.first()

    suspend fun setEnabledHomeRailIds(railIds: Collection<String>) {
        setEnabledHomeRailIdsForProfile(getActiveProfileId(), railIds)
    }

    suspend fun setEnabledHomeRailIdsForProfile(profileId: String, railIds: Collection<String>) {
        context.vseeDataStore.edit {
            it[stringKey(profileId, Keys.HOME_WATCHLIST_IDS_JSON_NAME)] = encodeIdListJson(railIds)
        }
    }

    suspend fun getHomeWatchlistOrder(): List<String> = homeWatchlistOrderFlow.first()

    suspend fun setHomeWatchlistOrder(watchlistIds: List<String>) {
        setHomeWatchlistOrderForProfile(getActiveProfileId(), watchlistIds)
    }

    suspend fun setHomeWatchlistOrderForProfile(profileId: String, watchlistIds: List<String>) {
        context.vseeDataStore.edit {
            it[stringKey(profileId, Keys.HOME_WATCHLIST_ORDER_JSON_NAME)] = encodeIdListJson(watchlistIds)
        }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.EPISODE_NOTIFICATIONS] = enabled }
    }

    suspend fun setUpNextViewMode(modeKey: String) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[stringKey(pid, Keys.UP_NEXT_VIEW_MODE_NAME)] = modeKey }
    }

    suspend fun setUpdateFeedUrl(url: String) {
        context.vseeDataStore.edit { it[Keys.UPDATE_FEED_URL] = url }
    }

    suspend fun setLastUpdateCheckMs(timestampMs: Long) {
        context.vseeDataStore.edit { it[Keys.LAST_UPDATE_CHECK_MS] = timestampMs }
    }

    suspend fun setTvPreviewLandscape(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.TV_PREVIEW_LANDSCAPE] = enabled }
    }

    suspend fun setHomeWatchlistIdsJson(json: String) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[stringKey(pid, Keys.HOME_WATCHLIST_IDS_JSON_NAME)] = json }
    }

    suspend fun setDismissedUpNextJson(json: String) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[stringKey(pid, Keys.DISMISSED_UP_NEXT_JSON_NAME)] = json }
    }

    suspend fun setDismissedRecommendedJson(json: String) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[stringKey(pid, Keys.DISMISSED_RECOMMENDED_JSON_NAME)] = json }
    }

    suspend fun dismissContinueWatchingItem(
        mediaKey: String,
        dismissedAtMs: Long = System.currentTimeMillis()
    ) {
        val cleanKey = mediaKey.trim()
        if (cleanKey.isEmpty()) return
        val pid = getActiveProfileId()
        val current = dismissedContinueWatchingMapFlow.first().toMutableMap()
        current[cleanKey] = dismissedAtMs
        val obj = org.json.JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        context.vseeDataStore.edit {
            it[stringKey(pid, Keys.DISMISSED_CONTINUE_WATCHING_JSON_NAME)] = obj.toString()
        }
    }

    suspend fun clearContinueWatchingDismissal(mediaKey: String) {
        val cleanKey = mediaKey.trim()
        if (cleanKey.isEmpty()) return
        val pid = getActiveProfileId()
        val current = dismissedContinueWatchingMapFlow.first().toMutableMap()
        if (current.remove(cleanKey) == null) return
        val obj = org.json.JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        context.vseeDataStore.edit {
            it[stringKey(pid, Keys.DISMISSED_CONTINUE_WATCHING_JSON_NAME)] = obj.toString()
        }
    }

    suspend fun restoreAllDismissedContinueWatching() {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit {
            it.remove(stringKey(pid, Keys.DISMISSED_CONTINUE_WATCHING_JSON_NAME))
        }
    }

    suspend fun setVodLaunchMode(modeKey: String) {
        context.vseeDataStore.edit { it[Keys.VOD_LAUNCH_MODE] = modeKey }
    }

    suspend fun setAutoPlayOnLaunch(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.AUTO_PLAY_ON_LAUNCH] = enabled }
    }

    suspend fun setTvReceiverEnabled(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.TV_RECEIVER_ENABLED] = enabled }
    }

    suspend fun setStarredLiveChannels(slugs: Set<String>) {
        val pid = getActiveProfileId()
        val arr = org.json.JSONArray()
        slugs.forEach { arr.put(it) }
        context.vseeDataStore.edit { it[stringKey(pid, Keys.STARRED_LIVE_CHANNELS_JSON_NAME)] = arr.toString() }
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.vseeDataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.vseeDataStore.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    suspend fun getLastKnownEpisodesJson(): String {
        val pid = getActiveProfileId()
        return context.vseeDataStore.data.first()[stringKey(pid, Keys.LAST_KNOWN_EPISODES_JSON_NAME)] ?: "{}"
    }

    suspend fun saveLastKnownEpisodesJson(json: String) {
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { it[stringKey(pid, Keys.LAST_KNOWN_EPISODES_JSON_NAME)] = json }
    }

    suspend fun toggleTheatreReminder(
        reminder: com.example.data.repository.TheatreReleaseReminder
    ): Boolean {
        val pid = getActiveProfileId()
        var isNowSet = false
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.THEATRE_REMINDERS_JSON_NAME)
            val current = decodeTheatreRemindersJson(prefs[key]).toMutableList()
            val existingIdx = current.indexOfFirst { it.tmdbId == reminder.tmdbId }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                isNowSet = false
            } else {
                current.add(0, reminder)
                isNowSet = true
            }
            prefs[key] = encodeTheatreRemindersJson(current)
        }
        return isNowSet
    }

    /**
     * Captures an isolated snapshot of a single profile's settings for Firestore profile sync.
     */
    suspend fun snapshotProfileSettings(profileId: String): ProfilePreferencesSnapshot {
        val prefs = context.vseeDataStore.data.first()
        return ProfilePreferencesSnapshot(
            profileId = profileId,
            defaultFilterJson = prefs[stringKey(profileId, Keys.DEFAULT_FILTER_JSON_NAME)].orEmpty(),
            smartListsJson = prefs[stringKey(profileId, Keys.SMART_LISTS_JSON_NAME)].orEmpty(),
            homeWatchlistIdsJson = prefs[stringKey(profileId, Keys.HOME_WATCHLIST_IDS_JSON_NAME)] ?: "{}",
            homeWatchlistOrderJson = prefs[stringKey(profileId, Keys.HOME_WATCHLIST_ORDER_JSON_NAME)] ?: "[]",
            watchedThreshold = (prefs[floatKey(profileId, Keys.WATCHED_THRESHOLD_NAME)] ?: DEFAULT_WATCHED_THRESHOLD)
                .coerceIn(MIN_WATCHED_THRESHOLD, MAX_WATCHED_THRESHOLD),
            hideCam = prefs[booleanKey(profileId, Keys.HIDE_CAM_NAME)] ?: DEFAULT_HIDE_CAM_VIDEOS
        )
    }

    /**
     * Clears all isolated preferences belonging to [profileId] (never touches other profiles).
     */
    suspend fun clearProfilePreferences(profileId: String) {
        val clean = profileId.trim()
        if (clean.isEmpty() || clean == UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID) return
        context.vseeDataStore.edit { prefs ->
            Keys.ALL_SCOPED_STRING_NAMES.forEach { prefs.remove(stringKey(clean, it)) }
            Keys.ALL_SCOPED_LONG_NAMES.forEach { prefs.remove(longKey(clean, it)) }
            Keys.ALL_SCOPED_FLOAT_NAMES.forEach { prefs.remove(floatKey(clean, it)) }
            Keys.ALL_SCOPED_BOOL_NAMES.forEach { prefs.remove(booleanKey(clean, it)) }
        }
    }

    private fun decodeTheatreRemindersJson(raw: String?): List<com.example.data.repository.TheatreReleaseReminder> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("[")) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val tmdbId = obj.optInt("tmdbId", 0)
                    if (tmdbId <= 0) continue
                    add(
                        com.example.data.repository.TheatreReleaseReminder(
                            tmdbId = tmdbId,
                            title = obj.optString("title", ""),
                            releaseDate = obj.optString("releaseDate", ""),
                            posterUrl = obj.optString("posterUrl", ""),
                            createdAtMs = obj.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeTheatreRemindersJson(
        list: List<com.example.data.repository.TheatreReleaseReminder>
    ): String {
        val arr = org.json.JSONArray()
        list.forEach { r ->
            arr.put(
                org.json.JSONObject().apply {
                    put("tmdbId", r.tmdbId)
                    put("title", r.title)
                    put("releaseDate", r.releaseDate)
                    put("posterUrl", r.posterUrl)
                    put("createdAtMs", r.createdAtMs)
                }
            )
        }
        return arr.toString()
    }

    /**
     * Exports every persisted DataStore preference (global and per-profile isolated keys,
     * including Trakt tokens, display scales, default filters, Smart Lists, and Home Rails)
     * with explicit type metadata for lossless restore across clean app reinstalls.
     */
    suspend fun exportAllPreferencesJson(): org.json.JSONObject {
        val prefs = context.vseeDataStore.data.first()
        val entries = org.json.JSONObject()
        prefs.asMap().forEach { (key, value) ->
            val entry = org.json.JSONObject()
            when (value) {
                is Boolean -> {
                    entry.put("type", "boolean")
                    entry.put("value", value)
                    entries.put(key.name, entry)
                }
                is Float -> {
                    entry.put("type", "float")
                    entry.put("value", value.toDouble())
                    entries.put(key.name, entry)
                }
                is Long -> {
                    entry.put("type", "long")
                    entry.put("value", value)
                    entries.put(key.name, entry)
                }
                is Int -> {
                    entry.put("type", "int")
                    entry.put("value", value)
                    entries.put(key.name, entry)
                }
                is String -> {
                    entry.put("type", "string")
                    entry.put("value", value)
                    entries.put(key.name, entry)
                }
            }
        }
        return entries
    }

    /**
     * Restores all preferences exported by [exportAllPreferencesJson] into DataStore.
     */
    suspend fun importAllPreferencesJson(entries: org.json.JSONObject) {
        context.vseeDataStore.edit { mutablePrefs ->
            val keysIter = entries.keys()
            while (keysIter.hasNext()) {
                val keyName = keysIter.next()
                val obj = entries.optJSONObject(keyName) ?: continue
                when (obj.optString("type")) {
                    "boolean" -> mutablePrefs[booleanPreferencesKey(keyName)] = obj.optBoolean("value")
                    "float" -> mutablePrefs[floatPreferencesKey(keyName)] = obj.optDouble("value").toFloat()
                    "long" -> mutablePrefs[longPreferencesKey(keyName)] = obj.optLong("value")
                    "int" -> mutablePrefs[androidx.datastore.preferences.core.intPreferencesKey(keyName)] = obj.optInt("value")
                    "string" -> mutablePrefs[stringPreferencesKey(keyName)] = obj.optString("value")
                }
            }
        }
    }

    // ── Cached Global App Config (app_config/global) ───────────────────────

    val globalAppConfigFlow: Flow<com.example.auth.GlobalAppConfig> = context.vseeDataStore.data.map { prefs ->
        com.example.auth.GlobalAppConfig(
            inviteOnly = prefs[Keys.APP_CONFIG_INVITE_ONLY] ?: false,
            minVersionCode = (prefs[Keys.APP_CONFIG_MIN_VERSION_CODE] ?: 1).coerceAtLeast(1),
            bannerMessage = prefs[Keys.APP_CONFIG_BANNER_MESSAGE]?.trim()?.takeIf { it.isNotBlank() },
            enforceTiers = prefs[Keys.APP_CONFIG_ENFORCE_TIERS] ?: false
        )
    }

    suspend fun getGlobalAppConfig(): com.example.auth.GlobalAppConfig = globalAppConfigFlow.first()

    suspend fun saveGlobalAppConfig(config: com.example.auth.GlobalAppConfig) {
        context.vseeDataStore.edit { prefs ->
            prefs[Keys.APP_CONFIG_INVITE_ONLY] = config.inviteOnly
            prefs[Keys.APP_CONFIG_MIN_VERSION_CODE] = config.minVersionCode.coerceAtLeast(1)
            val cleanBanner = config.bannerMessage?.trim().orEmpty()
            if (cleanBanner.isBlank()) {
                prefs.remove(Keys.APP_CONFIG_BANNER_MESSAGE)
            } else {
                prefs[Keys.APP_CONFIG_BANNER_MESSAGE] = cleanBanner
            }
            prefs[Keys.APP_CONFIG_ENFORCE_TIERS] = config.enforceTiers
        }
    }

    // ── Per-Profile Personal 0–4 Ratings Cache (Synced with Firebase) ─────

    val personalRatingsMapFlow: Flow<Map<String, Int>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        decodePersonalRatingsJson(prefs[stringKey(pid, Keys.PERSONAL_RATINGS_JSON_NAME)])
    }

    suspend fun getPersonalRatingsMap(): Map<String, Int> = personalRatingsMapFlow.first()

    suspend fun setPersonalRating(mediaKey: String, rating: Int?) {
        val cleanKey = mediaKey.trim()
        if (cleanKey.isBlank()) return
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.PERSONAL_RATINGS_JSON_NAME)
            val current = decodePersonalRatingsJson(prefs[key]).toMutableMap()
            if (rating == null) {
                current.remove(cleanKey)
            } else {
                current[cleanKey] = rating.coerceIn(0, 4)
            }
            prefs[key] = encodePersonalRatingsJson(current)
        }
    }

    suspend fun mergeRemotePersonalRatings(remote: Map<String, Int>) {
        if (remote.isEmpty()) return
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.PERSONAL_RATINGS_JSON_NAME)
            val merged = decodePersonalRatingsJson(prefs[key]).toMutableMap()
            remote.forEach { (k, v) ->
                val cleanKey = k.trim()
                if (cleanKey.isNotEmpty() && v in 0..4) {
                    merged[cleanKey] = v
                }
            }
            prefs[key] = encodePersonalRatingsJson(merged)
        }
    }

    private fun decodePersonalRatingsJson(raw: String?): Map<String, Int> {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isBlank() || !trimmed.startsWith("{")) return emptyMap()
        return runCatching {
            val obj = org.json.JSONObject(trimmed)
            buildMap {
                val iter = obj.keys()
                while (iter.hasNext()) {
                    val k = iter.next().trim()
                    val score = obj.optInt(k, -1)
                    if (k.isNotEmpty() && score in 0..4) {
                        put(k, score)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun encodePersonalRatingsJson(map: Map<String, Int>): String {
        val obj = org.json.JSONObject()
        map.forEach { (k, v) ->
            if (k.isNotBlank() && v in 0..4) {
                obj.put(k, v)
            }
        }
        return obj.toString()
    }

    // ── Per-Profile Favorite Streaming Services (Long-Press OK Add / Remove) ──

    val favoriteStreamingServicesFlow: Flow<List<String>> = context.vseeDataStore.data.map { prefs ->
        val pid = activeProfileOf(prefs)
        val raw = prefs[stringKey(pid, Keys.FAVORITE_STREAMING_SERVICES_JSON_NAME)]
        if (raw == null) {
            com.example.ember.StreamingServiceCatalog.DEFAULT_FAVORITE_SERVICES
        } else {
            decodeIdListJson(raw)
                .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
                .filter { it.isNotBlank() && com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
                .distinctBy { it.lowercase() }
                .sortedBy { it.lowercase() }
        }
    }

    suspend fun getFavoriteStreamingServices(): List<String> = favoriteStreamingServicesFlow.first()

    suspend fun setFavoriteStreamingServices(services: Collection<String>) {
        val pid = getActiveProfileId()
        val normalized = services
            .map { com.example.ember.StreamingServiceCatalog.canonicalize(it) }
            .filter { it.isNotBlank() && com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(it) }
            .distinctBy { it.lowercase() }
            .sortedBy { it.lowercase() }
        context.vseeDataStore.edit { prefs ->
            prefs[stringKey(pid, Keys.FAVORITE_STREAMING_SERVICES_JSON_NAME)] = encodeIdListJson(normalized)
        }
    }

    suspend fun addFavoriteStreamingService(service: String) {
        val canonical = com.example.ember.StreamingServiceCatalog.canonicalize(service)
        if (canonical.isBlank() || !com.example.ember.StreamingServiceCatalog.isEnglishPrimaryService(canonical)) return
        val current = getFavoriteStreamingServices()
        if (current.any { it.equals(canonical, ignoreCase = true) }) return
        setFavoriteStreamingServices(current + canonical)
    }

    suspend fun removeFavoriteStreamingService(service: String) {
        val canonical = com.example.ember.StreamingServiceCatalog.canonicalize(service)
        if (canonical.isBlank()) return
        val current = getFavoriteStreamingServices()
        setFavoriteStreamingServices(current.filterNot { it.equals(canonical, ignoreCase = true) })
    }

    // ── Per-Profile Persistent Combined Watchlists ──────────────────────────

    val combinedWatchlistsFlow: Flow<List<com.example.ember.CombinedWatchlistDefinition>> =
        context.vseeDataStore.data.map { prefs ->
            val pid = activeProfileOf(prefs)
            com.example.ember.CombinedWatchlistEngine.decodeDefinitionsJson(
                prefs[stringKey(pid, Keys.COMBINED_WATCHLISTS_JSON_NAME)]
            )
        }

    suspend fun getCombinedWatchlists(): List<com.example.ember.CombinedWatchlistDefinition> =
        combinedWatchlistsFlow.first()

    suspend fun saveCombinedWatchlist(definition: com.example.ember.CombinedWatchlistDefinition) {
        val cleanMembers = definition.memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (definition.id.isBlank() || definition.name.isBlank() || cleanMembers.size < 2) return
        val normalized = definition.copy(
            id = definition.id.trim(),
            name = definition.name.trim(),
            memberListIds = cleanMembers,
            defaultSourceListId = definition.defaultSourceListId.trim()
                .takeIf { it in cleanMembers } ?: cleanMembers.first()
        )
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.COMBINED_WATCHLISTS_JSON_NAME)
            val current = com.example.ember.CombinedWatchlistEngine.decodeDefinitionsJson(prefs[key])
                .toMutableList()
            val idx = current.indexOfFirst { it.id == normalized.id }
            if (idx >= 0) {
                current[idx] = normalized
            } else {
                current.add(normalized)
            }
            prefs[key] = com.example.ember.CombinedWatchlistEngine.encodeDefinitionsJson(current)
        }
    }

    suspend fun deleteCombinedWatchlist(combinedId: String) {
        val cleanId = combinedId.trim()
        if (cleanId.isEmpty()) return
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.COMBINED_WATCHLISTS_JSON_NAME)
            val updated = com.example.ember.CombinedWatchlistEngine.decodeDefinitionsJson(prefs[key])
                .filterNot { it.id == cleanId }
            prefs[key] = com.example.ember.CombinedWatchlistEngine.encodeDefinitionsJson(updated)
        }
    }

    suspend fun mergeRemoteCombinedWatchlist(remote: com.example.ember.CombinedWatchlistDefinition) {
        val cleanMembers = remote.memberListIds.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (remote.id.isBlank() || remote.name.isBlank() || cleanMembers.size < 2) return
        val pid = getActiveProfileId()
        context.vseeDataStore.edit { prefs ->
            val key = stringKey(pid, Keys.COMBINED_WATCHLISTS_JSON_NAME)
            val current = com.example.ember.CombinedWatchlistEngine.decodeDefinitionsJson(prefs[key])
                .toMutableList()
            val idx = current.indexOfFirst { it.id == remote.id }
            if (idx < 0) {
                current.add(remote)
                prefs[key] = com.example.ember.CombinedWatchlistEngine.encodeDefinitionsJson(current)
            } else if (remote.updatedAtMs > current[idx].updatedAtMs) {
                current[idx] = remote
                prefs[key] = com.example.ember.CombinedWatchlistEngine.encodeDefinitionsJson(current)
            }
        }
    }

    // ── Voice Search App & Custom Profile Avatars (Device-Global) ──────────

    val preferredVoiceAppPackageFlow: Flow<String?> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.PREFERRED_VOICE_APP_PACKAGE]?.trim()?.takeIf { it.isNotEmpty() }
    }

    suspend fun getPreferredVoiceAppPackage(): String? = preferredVoiceAppPackageFlow.first()

    suspend fun setPreferredVoiceAppPackage(packageName: String?) {
        val clean = packageName?.trim().orEmpty()
        context.vseeDataStore.edit { prefs ->
            if (clean.isEmpty()) {
                prefs.remove(Keys.PREFERRED_VOICE_APP_PACKAGE)
            } else {
                prefs[Keys.PREFERRED_VOICE_APP_PACKAGE] = clean
            }
        }
    }

    val profileAvatarUrlsFlow: Flow<Map<String, String>> = context.vseeDataStore.data.map { prefs ->
        val raw = prefs[Keys.PROFILE_AVATAR_URLS_JSON]?.trim().orEmpty()
        if (raw.isBlank() || !raw.startsWith("{")) {
            emptyMap()
        } else {
            runCatching {
                val obj = org.json.JSONObject(raw)
                val out = LinkedHashMap<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next().trim()
                    val v = obj.optString(k).trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) out[k] = v
                }
                out
            }.getOrDefault(emptyMap())
        }
    }

    suspend fun getProfileAvatarUrls(): Map<String, String> = profileAvatarUrlsFlow.first()

    suspend fun setProfileAvatarUrl(profileId: String, avatarUrlOrPath: String?) {
        val cleanId = profileId.trim().ifBlank { UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID }
        val cleanUrl = avatarUrlOrPath?.trim().orEmpty()
        context.vseeDataStore.edit { prefs ->
            val current = runCatching {
                val raw = prefs[Keys.PROFILE_AVATAR_URLS_JSON]?.trim().orEmpty()
                if (raw.startsWith("{")) org.json.JSONObject(raw) else org.json.JSONObject()
            }.getOrDefault(org.json.JSONObject())
            if (cleanUrl.isEmpty()) {
                current.remove(cleanId)
            } else {
                current.put(cleanId, cleanUrl)
            }
            prefs[Keys.PROFILE_AVATAR_URLS_JSON] = current.toString()
        }
    }

    internal suspend fun clearAll() {
        context.vseeDataStore.edit { it.clear() }
    }
}

data class ProfilePreferencesSnapshot(
    val profileId: String,
    val defaultFilterJson: String = "",
    val smartListsJson: String = "",
    val homeWatchlistIdsJson: String = "{}",
    val homeWatchlistOrderJson: String = "[]",
    val watchedThreshold: Float = UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD,
    val hideCam: Boolean = UserPreferencesDataStore.DEFAULT_HIDE_CAM_VIDEOS
)
