package com.example.autopilot

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Accessibility auto-tuner for Heat Live, Live Ultra, and Live Ultra+ (Android 13+ DPAD actions).
 * Navigates player -> channel list -> Search tab -> on-screen keyboard -> exact channel number match.
 */
object LiveTuner {
    const val HEAT_LIVE = "com.google.heatlive"
    const val LIVE_ULTRA = "com.google.liveultra"
    const val LIVE_ULTRA_PLUS = "com.google.liveultraplus"

    val TUNABLE = setOf(HEAT_LIVE, LIVE_ULTRA, LIVE_ULTRA_PLUS)
    const val TIMEOUT_MS = 40_000L

    enum class Result { Tuned, NotFound, TimedOut, Unsupported }

    internal enum class Stage { Start, Search, Picked }

    class Tune(val number: Int, val name: String, val deadline: Long, val pkg: String = HEAT_LIVE) {
        internal var stage = Stage.Start
        internal var typed = ""
        internal var lastActionAt = 0L
        internal var playerSeenAt = 0L
        internal var menuPresses = 0
        internal var scrolls = 0
        internal var tagScrolls = 0
        internal var pickedAt = 0L
    }

    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    fun step(service: AccessibilityService, root: AccessibilityNodeInfo?, t: Tune): Result? {
        val now = SystemClock.elapsedRealtime()
        if (now > t.deadline) return Result.TimedOut
        if (!supported()) return Result.Unsupported
        if (root?.packageName?.toString() != t.pkg) return null
        val node = { id: String -> node(root, t.pkg, id) }
        val all = { id: String -> all(root, t.pkg, id) }
        val since = now - t.lastActionAt

        // Search screen
        node("tv_activity_channel_search_count")?.let { count ->
            t.stage = if (t.stage == Stage.Picked) Stage.Picked else Stage.Search
            val results = node("rv_activity_channel_search_result")
            val match = results?.let { channelRow(it, t.number, t.pkg) }
            if (t.stage == Stage.Picked) {
                if (now - t.pickedAt > 5_000) return Result.NotFound
                if (now - t.pickedAt > 2_000 && match != null && since > 1_500) {
                    match.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER)
                    t.lastActionAt = now
                }
                return null
            }
            if (match != null) {
                click(match)
                t.stage = Stage.Picked
                t.pickedAt = now
                t.lastActionAt = now
                return null
            }
            if (since < KEY_GAP_MS) return null

            val shown = Regex("""^(\d+)/""").find(count.text?.toString().orEmpty())?.groupValues?.get(1)?.toIntOrNull() ?: 0
            if (shown != t.typed.length) {
                if (shown > 0) {
                    node("iv_activity_channel_search_clear")?.let { click(it) } ?: return Result.NotFound
                    t.lastActionAt = now
                    return null
                }
                t.typed = ""
            }
            val query = query(t.name)
            val next = query.getOrNull(t.typed.length)
            val key = next?.let { keyFor(root, t.pkg, it) }
            if (key == null) {
                if (results != null && t.scrolls < MAX_SCROLLS && results.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    t.scrolls++
                    t.lastActionAt = now
                    return null
                }
                return if (since > 2_500) Result.NotFound else null
            }
            click(key)
            t.typed += next
            Log.d(TAG, "live autopilot: typed \"${t.typed}\"")
            t.lastActionAt = now
            return null
        }

        if (t.stage == Stage.Picked) return Result.Tuned

        // Channel list -> Search tab
        val tags = all("tv_item_tag")
        if (tags.isNotEmpty()) {
            if (since < MENU_GAP_MS) return null
            val search = tags.firstOrNull { it.text?.toString()?.trim().equals("Search", ignoreCase = true) }
            if (search == null) {
                val list = node("rv_fragment_channel_tag")
                if (list != null && t.tagScrolls < MAX_TAG_SCROLLS &&
                    list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                ) {
                    t.tagScrolls++
                    t.lastActionAt = now
                    return null
                }
                return Result.NotFound
            }
            if (!search.isFocused) {
                search.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            } else {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER)
            }
            t.lastActionAt = now
            return null
        }

        // Player -> OK to open channel list
        val player = node("focus_catcher") ?: node("playerMain") ?: node("tv_dialog_action_bar_channel_no")
        if (player != null) {
            if (t.playerSeenAt == 0L) t.playerSeenAt = now
            if (now - t.playerSeenAt < PLAYER_SETTLE_MS || since < MENU_GAP_MS * 2) return null
            if (t.menuPresses >= 3) return Result.NotFound
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DPAD_CENTER)
            t.menuPresses++
            t.lastActionAt = now
        }
        return null
    }

    fun fallback(context: Context, t: Tune) {
        Toast.makeText(
            context.applicationContext,
            "Press ${LiveLauncher.spaced(t.number)} on your remote for ${t.name}",
            Toast.LENGTH_LONG
        ).show()
    }

    internal fun query(name: String): String {
        val runs = mutableListOf<String>()
        val run = StringBuilder()
        for (c in name.uppercase()) {
            val ok = c in 'A'..'Z' || c in '0'..'9' || c in " /:&-'."
            if (ok) run.append(c) else {
                runs += run.toString()
                run.clear()
            }
        }
        runs += run.toString()
        val best = runs.map { it.trim().replace(Regex(" +"), " ") }.maxByOrNull { it.length }.orEmpty()
        return best.take(MAX_TYPED).trimEnd()
    }

    private fun channelRow(results: AccessibilityNodeInfo, number: Int, pkg: String): AccessibilityNodeInfo? {
        val no = results.findAccessibilityNodeInfosByViewId("$pkg:id/tv_item_channel_no")
            .firstOrNull { it.isVisibleToUser && it.text?.toString()?.trim() == number.toString() } ?: return null
        var n: AccessibilityNodeInfo = no
        while (n.viewIdResourceName?.endsWith("ll_item_channel_root") != true) n = n.parent ?: return null
        return n
    }

    private fun keyFor(root: AccessibilityNodeInfo, pkg: String, c: Char): AccessibilityNodeInfo? = when (c) {
        ' ' -> node(root, pkg, "tv_activity_channel_search_space")
        '.' -> node(root, pkg, "tv_activity_channel_search_dot")
        '\'' -> node(root, pkg, "tv_activity_channel_search_0")
        else -> all(root, pkg, "tv_item_fragment_menu_search_key").firstOrNull { it.text?.toString()?.trim() == c.toString() }
    }

    private fun all(root: AccessibilityNodeInfo, pkg: String, id: String): List<AccessibilityNodeInfo> =
        root.findAccessibilityNodeInfosByViewId("$pkg:id/$id").filter { it.isVisibleToUser }

    private fun node(root: AccessibilityNodeInfo, pkg: String, id: String): AccessibilityNodeInfo? =
        all(root, pkg, id).firstOrNull()

    private fun click(n: AccessibilityNodeInfo) {
        var target: AccessibilityNodeInfo? = n
        while (target != null && !target.isClickable) target = target.parent
        (target ?: n).performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private const val MAX_TYPED = 12
    private const val MAX_SCROLLS = 6
    private const val MAX_TAG_SCROLLS = 12
    private const val KEY_GAP_MS = 150L
    private const val MENU_GAP_MS = 700L
    private const val PLAYER_SETTLE_MS = 1_000L
    private const val TAG = "LiveTuner"
}
