package com.example.autopilot

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast
import androidx.annotation.Keep

/**
 * Accessibility auto-tuner for Heat Live (`com.google.heatlive`), Live Ultra (`com.google.liveultra`),
 * and Live Ultra+ (`com.google.liveultraplus`) using Android 13+/14 DPAD actions.
 *
 * Flow:
 * 1. Player overlay -> press `GLOBAL_ACTION_DPAD_CENTER` to open Channel List.
 * 2. Channel List -> locate & select `"Search"` tab.
 * 3. Search screen -> enter exact channel digits via on-screen keypad Accessibility nodes (`0`..`9`)
 *    (falling back to channel name letters if digit keys are unavailable on a variant skin).
 * 4. Confirm matching channel row (`tv_item_channel_no` == exact channel number) to tune automatically.
 */
@Keep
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
        internal var useNameFallback = false
        internal var lastActionAt = 0L
        internal var playerSeenAt = 0L
        internal var menuPresses = 0
        internal var scrolls = 0
        internal var tagScrolls = 0
        internal var pickedAt = 0L
    }

    fun supported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /**
     * Exact digit sequence for channel tuning (e.g., `206` -> `"206"`).
     */
    fun digitQuery(number: Int): String =
        number.toString().filter { it.isDigit() }.take(MAX_TYPED)

    fun step(service: AccessibilityService, root: AccessibilityNodeInfo?, t: Tune): Result? {
        val now = SystemClock.elapsedRealtime()
        if (now > t.deadline) return Result.TimedOut
        if (!supported()) return Result.Unsupported
        if (root?.packageName?.toString() != t.pkg) return null
        val node = { id: String -> node(root, t.pkg, id) }
        val all = { id: String -> all(root, t.pkg, id) }
        val since = now - t.lastActionAt

        // 1. Search screen: match exact channel row or type channel digits via on-screen keypad nodes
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

            // Primary: enter exact channel digits via on-screen keypad Accessibility nodes
            val digits = digitQuery(t.number)
            val targetSequence = if (!t.useNameFallback && digits.isNotEmpty()) digits else query(t.name)
            val next = targetSequence.getOrNull(t.typed.length)
            var key = next?.let { keyFor(root, t.pkg, it) }

            // If digit keypad key is not available on this skin and nothing typed yet, fall back to name query
            if (key == null && !t.useNameFallback && t.typed.isEmpty() && next != null) {
                t.useNameFallback = true
                val nameNext = query(t.name).getOrNull(0)
                key = nameNext?.let { keyFor(root, t.pkg, it) }
                if (key != null && nameNext != null) {
                    click(key)
                    t.typed += nameNext
                    Log.d(TAG, "live autopilot (name fallback): typed \"${t.typed}\"")
                    t.lastActionAt = now
                    return null
                }
            }

            if (key == null) {
                if (results != null && t.scrolls < MAX_SCROLLS && results.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                    t.scrolls++
                    t.lastActionAt = now
                    return null
                }
                // If digits finished typing and no exact channel number row appeared, try clearing and using channel name
                if (!t.useNameFallback && t.typed == digits && since > 1_200 && query(t.name).isNotEmpty()) {
                    t.useNameFallback = true
                    t.typed = ""
                    node("iv_activity_channel_search_clear")?.let { click(it) }
                    t.lastActionAt = now
                    return null
                }
                return if (since > 2_500) Result.NotFound else null
            }
            click(key)
            t.typed += next
            Log.d(TAG, "live autopilot: typed \"${t.typed}\" (digitsMode=${!t.useNameFallback})")
            t.lastActionAt = now
            return null
        }

        if (t.stage == Stage.Picked) return Result.Tuned

        // 2. Channel list -> Search tab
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

        // 3. Player overlay -> press OK (DPAD_CENTER) to open Channel List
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
        copyChannelToClipboard(context, t.number, t.name)
        Toast.makeText(
            context.applicationContext,
            "Press ${LiveLauncher.spaced(t.number)} on your remote for ${t.name} (or OK → Search → ${t.number})",
            Toast.LENGTH_LONG
        ).show()
    }

    fun copyChannelToClipboard(context: Context, number: Int?, name: String?) {
        val clip = buildString {
            if (number != null && number > 0) append(number)
            if (!name.isNullOrBlank()) {
                if (isNotEmpty()) append(" ")
                append(name.trim())
            }
        }.trim()
        if (clip.isEmpty()) return
        runCatching {
            val cm = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("vSeeTrakr Live Channel", clip))
        }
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

    internal fun keyFor(root: AccessibilityNodeInfo, pkg: String, c: Char): AccessibilityNodeInfo? = when (c) {
        ' ' -> node(root, pkg, "tv_activity_channel_search_space")
        '.' -> node(root, pkg, "tv_activity_channel_search_dot")
        '\'' -> node(root, pkg, "tv_activity_channel_search_0")
        in '0'..'9' -> {
            // 1. Primary search keypad tile matching exact digit text
            all(root, pkg, "tv_item_fragment_menu_search_key")
                .firstOrNull { it.text?.toString()?.trim() == c.toString() }
                // 2. Dedicated digit button ID fallback (e.g. tv_activity_channel_search_2)
                ?: node(root, pkg, "tv_activity_channel_search_$c")
                // 3. Generic clickable text match for digit on-screen keypad
                ?: root.findAccessibilityNodeInfosByText(c.toString())
                    .firstOrNull {
                        it.isVisibleToUser &&
                            it.text?.toString()?.trim() == c.toString() &&
                            (it.isClickable || it.parent?.isClickable == true)
                    }
        }
        else -> all(root, pkg, "tv_item_fragment_menu_search_key")
            .firstOrNull { it.text?.toString()?.trim() == c.toString() }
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
