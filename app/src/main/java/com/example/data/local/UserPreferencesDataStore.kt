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
        const val DEFAULT_WATCHED_THRESHOLD: Float = 0.90f
        const val MIN_WATCHED_THRESHOLD: Float = 0.50f
        const val MAX_WATCHED_THRESHOLD: Float = 1.00f
        const val DEFAULT_HIDE_CAM_VIDEOS: Boolean = true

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
    }

    private object Keys {
        val TRAKT_ACCESS_TOKEN = stringPreferencesKey("trakt_access_token")
        val TRAKT_REFRESH_TOKEN = stringPreferencesKey("trakt_refresh_token")
        val TRAKT_EXPIRES_AT = longPreferencesKey("trakt_expires_at")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val EPISODE_NOTIFICATIONS = booleanPreferencesKey("episode_notifications")
        val LAST_KNOWN_EPISODES_JSON = stringPreferencesKey("last_known_episodes_json")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val UP_NEXT_VIEW_MODE = stringPreferencesKey("up_next_view_mode")
        val UPDATE_FEED_URL = stringPreferencesKey("update_feed_url")
        val LAST_UPDATE_CHECK_MS = longPreferencesKey("last_update_check_ms")
        val TV_PREVIEW_LANDSCAPE = booleanPreferencesKey("tv_preview_landscape")
        val HOME_WATCHLIST_IDS_JSON = stringPreferencesKey("home_watchlist_ids_json")
        val HOME_WATCHLIST_ORDER_JSON = stringPreferencesKey("home_watchlist_order_json")
        val DISMISSED_UP_NEXT_JSON = stringPreferencesKey("dismissed_up_next_json")
        val DISMISSED_RECOMMENDED_JSON = stringPreferencesKey("dismissed_recommended_json")
        val VOD_LAUNCH_MODE = stringPreferencesKey("vod_launch_mode")
        val AUTO_PLAY_ON_LAUNCH = booleanPreferencesKey("auto_play_on_launch")
        val TV_RECEIVER_ENABLED = booleanPreferencesKey("tv_receiver_enabled")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val STARRED_LIVE_CHANNELS_JSON = stringPreferencesKey("starred_live_channels_json")
        val WATCHED_THRESHOLD = floatPreferencesKey("watched_threshold")
        val HIDE_CAM = booleanPreferencesKey("hide_cam")
        val SHOW_TRAKT_HUB = booleanPreferencesKey("show_trakt_hub")
        val DEFAULT_FILTER_JSON = stringPreferencesKey("default_filter_json")
        val SMART_LISTS_JSON = stringPreferencesKey("smart_lists_json")
        val TRAKT_FILTER_DRAWER_MODE = stringPreferencesKey("trakt_filter_drawer_mode")
        val THEATRE_REMINDERS_JSON = stringPreferencesKey("theatre_reminders_json")
    }

    private fun isAndroidTvHardware(): Boolean {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val isTvMode = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return isTvMode || hasLeanback
    }

    val isTraktConnected: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        !prefs[Keys.TRAKT_ACCESS_TOKEN].isNullOrBlank() || !prefs[Keys.TRAKT_REFRESH_TOKEN].isNullOrBlank()
    }

    val darkModeFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE] ?: true
    }

    val notificationsEnabledFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.EPISODE_NOTIFICATIONS] ?: true
    }

    val activeProfileIdFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_PROFILE_ID] ?: "prof_main"
    }

    val upNextViewModeFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.UP_NEXT_VIEW_MODE] ?: "BOTH"
    }

    val updateFeedUrlFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.UPDATE_FEED_URL] ?: ""
    }

    val lastUpdateCheckMsFlow: Flow<Long> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.LAST_UPDATE_CHECK_MS] ?: 0L
    }

    val tvPreviewLandscapeFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.TV_PREVIEW_LANDSCAPE] ?: true
    }

    val homeWatchlistIdsJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.HOME_WATCHLIST_IDS_JSON] ?: "{}"
    }

    /**
     * True once the user has explicitly configured their Home Screen Rails selection
     * (stored as a JSON array in HOME_WATCHLIST_IDS_JSON, distinguishing from legacy "{}" default).
     */
    val hasCustomHomeRailSelectionFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        val raw = prefs[Keys.HOME_WATCHLIST_IDS_JSON]?.trim().orEmpty()
        raw.startsWith("[")
    }

    val enabledHomeRailIdsFlow: Flow<Set<String>> = context.vseeDataStore.data.map { prefs ->
        decodeIdListJson(prefs[Keys.HOME_WATCHLIST_IDS_JSON]).toSet()
    }

    val dismissedUpNextJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.DISMISSED_UP_NEXT_JSON] ?: "{}"
    }

    val dismissedRecommendedJsonFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.DISMISSED_RECOMMENDED_JSON] ?: "{}"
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

    val watchedThresholdFlow: Flow<Float> = context.vseeDataStore.data.map { prefs ->
        (prefs[Keys.WATCHED_THRESHOLD] ?: DEFAULT_WATCHED_THRESHOLD)
            .coerceIn(MIN_WATCHED_THRESHOLD, MAX_WATCHED_THRESHOLD)
    }

    val hideCamFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.HIDE_CAM] ?: DEFAULT_HIDE_CAM_VIDEOS
    }

    /**
     * Global CAM filtering preference (defaults to true so CAM/telesync releases are hidden across
     * Home, Watchlists, Home Rails, and Discover unless explicitly enabled by the user).
     */
    val hideCamVideos: Flow<Boolean> = hideCamFlow

    val showTraktHubFlow: Flow<Boolean> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.SHOW_TRAKT_HUB] ?: false
    }

    val defaultFilterFlow: Flow<com.example.ember.EmberFilters?> = context.vseeDataStore.data.map { prefs ->
        com.example.ember.EmberFilters.fromJson(prefs[Keys.DEFAULT_FILTER_JSON])
    }

    val smartListsFlow: Flow<List<com.example.ember.SmartFilterList>> = context.vseeDataStore.data.map { prefs ->
        com.example.ember.SmartFilterList.decodeListJson(prefs[Keys.SMART_LISTS_JSON])
    }

    val traktFilterDrawerModeFlow: Flow<String> = context.vseeDataStore.data.map { prefs ->
        prefs[Keys.TRAKT_FILTER_DRAWER_MODE]?.takeIf { it == "simple" || it == "advanced" } ?: "simple"
    }

    val homeWatchlistOrderFlow: Flow<List<String>> = context.vseeDataStore.data.map { prefs ->
        decodeIdListJson(prefs[Keys.HOME_WATCHLIST_ORDER_JSON])
    }

    val starredLiveChannelsFlow: Flow<Set<String>> = context.vseeDataStore.data.map { prefs ->
        val raw = prefs[Keys.STARRED_LIVE_CHANNELS_JSON].orEmpty()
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

    suspend fun getWatchedThreshold(): Float = watchedThresholdFlow.first()

    suspend fun setWatchedThreshold(threshold: Float) {
        val clamped = threshold.coerceIn(MIN_WATCHED_THRESHOLD, MAX_WATCHED_THRESHOLD)
        context.vseeDataStore.edit { it[Keys.WATCHED_THRESHOLD] = clamped }
    }

    suspend fun getHideCam(): Boolean = hideCamFlow.first()

    suspend fun setHideCam(hide: Boolean) {
        context.vseeDataStore.edit { it[Keys.HIDE_CAM] = hide }
    }

    suspend fun getHideCamVideos(): Boolean = hideCamVideos.first()

    suspend fun setHideCamVideos(hide: Boolean) = setHideCam(hide)

    suspend fun getShowTraktHub(): Boolean = showTraktHubFlow.first()

    suspend fun setShowTraktHub(show: Boolean) {
        context.vseeDataStore.edit { it[Keys.SHOW_TRAKT_HUB] = show }
    }

    suspend fun getDefaultFilter(): com.example.ember.EmberFilters? = defaultFilterFlow.first()

    suspend fun saveDefaultFilter(filters: com.example.ember.EmberFilters) {
        context.vseeDataStore.edit { it[Keys.DEFAULT_FILTER_JSON] = filters.toJson() }
    }

    suspend fun clearDefaultFilter() {
        context.vseeDataStore.edit { it.remove(Keys.DEFAULT_FILTER_JSON) }
    }

    suspend fun getSmartLists(): List<com.example.ember.SmartFilterList> = smartListsFlow.first()

    suspend fun saveSmartList(smartList: com.example.ember.SmartFilterList): List<com.example.ember.SmartFilterList> {
        val existing = getSmartLists().filterNot { it.id == smartList.id }
        val updated = listOf(smartList) + existing
        context.vseeDataStore.edit {
            it[Keys.SMART_LISTS_JSON] = com.example.ember.SmartFilterList.encodeListJson(updated)
        }
        return updated
    }

    suspend fun deleteSmartList(smartListId: String): List<com.example.ember.SmartFilterList> {
        val updated = getSmartLists().filterNot { it.id == smartListId }
        context.vseeDataStore.edit {
            it[Keys.SMART_LISTS_JSON] = com.example.ember.SmartFilterList.encodeListJson(updated)
        }
        return updated
    }

    suspend fun setTraktFilterDrawerMode(mode: String) {
        val clean = if (mode == "advanced") "advanced" else "simple"
        context.vseeDataStore.edit { it[Keys.TRAKT_FILTER_DRAWER_MODE] = clean }
    }

    suspend fun getEnabledHomeRailIds(): Set<String> = enabledHomeRailIdsFlow.first()

    suspend fun setEnabledHomeRailIds(railIds: Collection<String>) {
        context.vseeDataStore.edit { it[Keys.HOME_WATCHLIST_IDS_JSON] = encodeIdListJson(railIds) }
    }

    suspend fun getHomeWatchlistOrder(): List<String> = homeWatchlistOrderFlow.first()

    suspend fun setHomeWatchlistOrder(watchlistIds: List<String>) {
        context.vseeDataStore.edit { it[Keys.HOME_WATCHLIST_ORDER_JSON] = encodeIdListJson(watchlistIds) }
    }

    suspend fun setDarkMode(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        context.vseeDataStore.edit { it[Keys.EPISODE_NOTIFICATIONS] = enabled }
    }

    suspend fun setActiveProfileId(profileId: String) {
        context.vseeDataStore.edit { it[Keys.ACTIVE_PROFILE_ID] = profileId }
    }

    suspend fun setUpNextViewMode(modeKey: String) {
        context.vseeDataStore.edit { it[Keys.UP_NEXT_VIEW_MODE] = modeKey }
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
        context.vseeDataStore.edit { it[Keys.HOME_WATCHLIST_IDS_JSON] = json }
    }

    suspend fun setDismissedUpNextJson(json: String) {
        context.vseeDataStore.edit { it[Keys.DISMISSED_UP_NEXT_JSON] = json }
    }

    suspend fun setDismissedRecommendedJson(json: String) {
        context.vseeDataStore.edit { it[Keys.DISMISSED_RECOMMENDED_JSON] = json }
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
        val arr = org.json.JSONArray()
        slugs.forEach { arr.put(it) }
        context.vseeDataStore.edit { it[Keys.STARRED_LIVE_CHANNELS_JSON] = arr.toString() }
    }

    suspend fun getOrCreateDeviceId(): String {
        val existing = context.vseeDataStore.data.first()[Keys.DEVICE_ID]
        if (!existing.isNullOrBlank()) return existing
        val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.vseeDataStore.edit { it[Keys.DEVICE_ID] = generated }
        return generated
    }

    suspend fun saveTraktTokens(accessToken: String, refreshToken: String, expiresAtSec: Long) {
        context.vseeDataStore.edit { prefs ->
            prefs[Keys.TRAKT_ACCESS_TOKEN] = accessToken
            prefs[Keys.TRAKT_REFRESH_TOKEN] = refreshToken
            prefs[Keys.TRAKT_EXPIRES_AT] = expiresAtSec
        }
    }

    suspend fun clearTraktTokens() {
        context.vseeDataStore.edit { prefs ->
            prefs.remove(Keys.TRAKT_ACCESS_TOKEN)
            prefs.remove(Keys.TRAKT_REFRESH_TOKEN)
            prefs.remove(Keys.TRAKT_EXPIRES_AT)
        }
    }

    suspend fun getTraktAccessToken(): String? =
        context.vseeDataStore.data.first()[Keys.TRAKT_ACCESS_TOKEN]

    suspend fun getTraktRefreshToken(): String? =
        context.vseeDataStore.data.first()[Keys.TRAKT_REFRESH_TOKEN]

    suspend fun getTraktExpiresAt(): Long =
        context.vseeDataStore.data.first()[Keys.TRAKT_EXPIRES_AT] ?: 0L

    suspend fun getLastKnownEpisodesJson(): String =
        context.vseeDataStore.data.first()[Keys.LAST_KNOWN_EPISODES_JSON] ?: "{}"

    suspend fun saveLastKnownEpisodesJson(json: String) {
        context.vseeDataStore.edit { it[Keys.LAST_KNOWN_EPISODES_JSON] = json }
    }

    val theatreRemindersFlow: Flow<List<com.example.data.repository.TheatreReleaseReminder>> =
        context.vseeDataStore.data.map { prefs ->
            decodeTheatreRemindersJson(prefs[Keys.THEATRE_REMINDERS_JSON])
        }

    suspend fun toggleTheatreReminder(
        reminder: com.example.data.repository.TheatreReleaseReminder
    ): Boolean {
        var isNowSet = false
        context.vseeDataStore.edit { prefs ->
            val current = decodeTheatreRemindersJson(prefs[Keys.THEATRE_REMINDERS_JSON]).toMutableList()
            val existingIdx = current.indexOfFirst { it.tmdbId == reminder.tmdbId }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                isNowSet = false
            } else {
                current.add(0, reminder)
                isNowSet = true
            }
            prefs[Keys.THEATRE_REMINDERS_JSON] = encodeTheatreRemindersJson(current)
        }
        return isNowSet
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

    internal suspend fun clearAll() {
        context.vseeDataStore.edit { it.clear() }
    }
}
