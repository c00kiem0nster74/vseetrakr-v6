package com.example.ember

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight local session & preferences store for the watchonvseebox baseline + Trakt settings.
 * Signing in to watchonvseebox.com is completely optional — Home, Trakt, Live TV, and Settings
 * all work immediately on launch.
 */
class EmberSession(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _signedIn = MutableStateFlow(!prefs.getString(KEY_TOKEN, null).isNullOrBlank())
    val signedIn: StateFlow<Boolean> = _signedIn.asStateFlow()

    val token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.takeIf { it.isNotBlank() }

    val email: String?
        get() = prefs.getString(KEY_EMAIL, null)?.takeIf { it.isNotBlank() }

    var defaultFilters: String
        get() = prefs.getString(KEY_DEFAULTS, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_DEFAULTS, value).apply()
        }

    var autoPlayOnLaunch: Boolean
        get() = prefs.getBoolean(KEY_AUTO_PLAY, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_PLAY, value).apply()
        }

    var autoScrobbleTrakt: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SCROBBLE, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_SCROBBLE, value).apply()
        }

    var liveTvEnabled: Boolean
        get() = prefs.getBoolean(KEY_LIVE_TV_ENABLED, false)
        set(value) {
            prefs.edit().putBoolean(KEY_LIVE_TV_ENABLED, value).apply()
        }

    val hasWovbToken: Boolean
        get() = WovbAuthTokenExtractor.isValidWovbToken(token)

    fun saveAccount(token: String, email: String) {
        val cleanToken = WovbAuthTokenExtractor.stripBearerPrefix(token)
        prefs.edit()
            .putString(KEY_TOKEN, cleanToken)
            .putString(KEY_EMAIL, email.trim())
            .apply()
        _signedIn.value = cleanToken.isNotBlank()
    }

    fun clearAccount() {
        prefs.edit()
            .remove(KEY_TOKEN)
            .remove(KEY_EMAIL)
            .remove(KEY_DEFAULTS)
            .apply()
        _signedIn.value = false
    }

    companion object {
        private const val PREFS_NAME = "ember_session"
        private const val KEY_TOKEN = "token"
        private const val KEY_EMAIL = "email"
        private const val KEY_DEFAULTS = "default_filters"
        private const val KEY_AUTO_PLAY = "auto_play_on_launch"
        private const val KEY_AUTO_SCROBBLE = "auto_scrobble_trakt"
        private const val KEY_LIVE_TV_ENABLED = "live_tv_enabled"
    }
}

/** Local watched-episode store matching Ember's watched_episodes format. */
object EmberWatchedStore {
    private const val PREFS = "ember_watched_episodes"
    private const val MAX_SHOWS = 300

    fun loadLocal(context: Context, cardKey: String): Map<Pair<Int, Int>, Long> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(cardKey, null)
        return decode(raw)
    }

    fun markLocal(context: Context, cardKey: String, season: Int, episode: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = loadLocal(context, cardKey) + ((season to episode) to System.currentTimeMillis())
        prefs.edit().putString(cardKey, encode(updated)).apply()
        val all = prefs.all
        if (all.size > MAX_SHOWS) {
            val oldest = all.entries
                .sortedBy { entry -> decode(entry.value as? String).values.maxOrNull() ?: 0L }
                .take(all.size - MAX_SHOWS)
            prefs.edit().apply { oldest.forEach { remove(it.key) } }.apply()
        }
    }

    fun unmarkLocal(context: Context, cardKey: String, season: Int, episode: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val updated = loadLocal(context, cardKey) - (season to episode)
        prefs.edit().putString(cardKey, encode(updated)).apply()
    }

    private fun encode(map: Map<Pair<Int, Int>, Long>): String =
        map.entries.joinToString(",") { (k, at) -> "${k.first}.${k.second}@$at" }

    private fun decode(raw: String?): Map<Pair<Int, Int>, Long> =
        raw.orEmpty().split(',').mapNotNull { part ->
            val (se, at) = part.split('@').takeIf { it.size == 2 } ?: return@mapNotNull null
            val (s, e) = se.split('.').takeIf { it.size == 2 } ?: return@mapNotNull null
            val season = s.toIntOrNull() ?: return@mapNotNull null
            val ep = e.toIntOrNull() ?: return@mapNotNull null
            (season to ep) to (at.toLongOrNull() ?: return@mapNotNull null)
        }.toMap()
}
