package com.example.diagnostics

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Bounded, secret-redacted Error Log store for Advanced Settings diagnostics.
 *
 * Retention guarantees:
 * - Hard ring-buffer cap of [MAX_ENTRIES] (500) entries AND [MAX_BYTES] (~256 KB),
 *   pruning oldest entries first so log size never degrades UI or D-pad performance.
 * - Automatic log clear if the Error Log view remains unviewed for [AUTO_CLEAR_UNVIEWED_MS] (7 days),
 *   tracked via persisted `lastViewedAtMillis` and reset whenever the Error Log view is opened.
 * - Off-thread plain-text formatting via [buildPlainTextLog] on [Dispatchers.Default].
 */
object ErrorLogStore {
    const val MAX_ENTRIES: Int = 500
    const val MAX_BYTES: Int = 256 * 1024 // 256 KB
    const val AUTO_CLEAR_DAYS: Long = 7L
    const val AUTO_CLEAR_UNVIEWED_MS: Long = AUTO_CLEAR_DAYS * 24L * 60L * 60L * 1000L

    private const val PREFS_NAME = "vseetrakr_error_log_prefs"
    private const val KEY_LAST_VIEWED_AT_MS = "error_log_last_viewed_at_ms"

    data class ErrorLogEntry(
        val timestampMs: Long,
        val category: String,
        val message: String,
        val context: String = ""
    ) {
        val approxByteSize: Int
            get() = 32 + (category.length + message.length + context.length) * 2
    }

    private val lock = Any()
    private val entries = ArrayDeque<ErrorLogEntry>(MAX_ENTRIES + 1)
    private var totalBytes: Int = 0
    @Volatile
    private var prefs: SharedPreferences? = null
    @Volatile
    private var lastViewedAtMillisMemory: Long = 0L

    private val _entriesFlow = MutableStateFlow<List<ErrorLogEntry>>(emptyList())
    val entriesFlow: StateFlow<List<ErrorLogEntry>> = _entriesFlow.asStateFlow()

    private val _lastViewedAtFlow = MutableStateFlow(0L)
    val lastViewedAtFlow: StateFlow<Long> = _lastViewedAtFlow.asStateFlow()

    /**
     * Initializes persisted `lastViewedAtMillis` storage and immediately checks for 7-day
     * unviewed expiration. Safe to call multiple times (e.g., from Application.onCreate or Settings).
     */
    fun initialize(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        val appContext = context.applicationContext ?: context
        val sp = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        val stored = sp.getLong(KEY_LAST_VIEWED_AT_MS, 0L)
        if (stored <= 0L) {
            sp.edit().putLong(KEY_LAST_VIEWED_AT_MS, nowMs).apply()
            lastViewedAtMillisMemory = nowMs
            _lastViewedAtFlow.value = nowMs
            return false
        }
        lastViewedAtMillisMemory = stored
        _lastViewedAtFlow.value = stored
        return checkAutoExpireIfStale(nowMs)
    }

    /**
     * Returns the persisted `lastViewedAtMillis` (or in-memory fallback for pure JVM tests).
     */
    fun getLastViewedAtMillis(): Long {
        val stored = prefs?.getLong(KEY_LAST_VIEWED_AT_MS, 0L) ?: 0L
        return if (stored > 0L) stored else lastViewedAtMillisMemory
    }

    /**
     * Clears the error log automatically if it has not been viewed for at least 7 days.
     * Returns true if an automatic clear was triggered.
     */
    fun checkAutoExpireIfStale(nowMs: Long = System.currentTimeMillis()): Boolean {
        val lastViewed = getLastViewedAtMillis()
        if (lastViewed > 0L && (nowMs - lastViewed) >= AUTO_CLEAR_UNVIEWED_MS) {
            clear()
            return true
        }
        return false
    }

    /**
     * Called when the user opens the Error Log viewer under Advanced Settings.
     * First enforces 7-day staleness (auto-clearing stale logs if unviewed >= 7 days),
     * then resets `lastViewedAtMillis` to [nowMs].
     *
     * Returns true if stale entries were automatically cleared prior to opening.
     */
    fun onViewerOpened(context: Context? = null, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (context != null && prefs == null) {
            val appContext = context.applicationContext ?: context
            prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val stored = prefs?.getLong(KEY_LAST_VIEWED_AT_MS, 0L) ?: 0L
            if (stored > 0L && lastViewedAtMillisMemory <= 0L) {
                lastViewedAtMillisMemory = stored
            }
        }
        val wasAutoCleared = checkAutoExpireIfStale(nowMs)
        setLastViewedAtMillis(nowMs)
        return wasAutoCleared
    }

    /**
     * Explicitly updates persisted `lastViewedAtMillis`. Exposed for Settings lifecycle and tests.
     */
    fun setLastViewedAtMillis(timestampMs: Long) {
        lastViewedAtMillisMemory = timestampMs
        prefs?.edit()?.putLong(KEY_LAST_VIEWED_AT_MS, timestampMs)?.apply()
        _lastViewedAtFlow.value = timestampMs
    }

    /**
     * Records a runtime, API, sync, or parsing error with concise context and secret redaction.
     * Enforces [MAX_ENTRIES] (500) and [MAX_BYTES] (256 KB) by pruning oldest entries first.
     */
    fun recordError(
        category: String,
        message: String,
        context: String = "",
        throwable: Throwable? = null,
        nowMs: Long = System.currentTimeMillis()
    ) {
        // Initialize viewing anchor on first write if never set so 7-day timer starts cleanly
        if (getLastViewedAtMillis() <= 0L) {
            setLastViewedAtMillis(nowMs)
        } else {
            checkAutoExpireIfStale(nowMs)
        }

        val cleanCategory = category.trim().ifBlank { "RUNTIME" }.uppercase(Locale.US).take(32)
        val rawMsg = buildString {
            append(message.trim())
            if (throwable != null) {
                val exName = throwable::class.java.simpleName.ifBlank { "Exception" }
                val exMsg = throwable.message?.trim().orEmpty()
                if (isNotEmpty()) append(" | ")
                append(exName)
                if (exMsg.isNotBlank()) {
                    append(": ")
                    append(exMsg)
                }
            }
        }.ifBlank { "Unknown error" }

        val redactedMessage = DiagnosticLogExporter.redactSensitiveData(rawMsg)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(1024)
        val redactedContext = DiagnosticLogExporter.redactSensitiveData(context.trim())
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(256)

        val entry = ErrorLogEntry(
            timestampMs = nowMs,
            category = cleanCategory,
            message = redactedMessage,
            context = redactedContext
        )

        val updatedSnapshot: List<ErrorLogEntry>
        synchronized(lock) {
            entries.addLast(entry)
            totalBytes += entry.approxByteSize
            while (entries.size > MAX_ENTRIES || (totalBytes > MAX_BYTES && entries.size > 1)) {
                val removed = entries.removeFirst()
                totalBytes = (totalBytes - removed.approxByteSize).coerceAtLeast(0)
            }
            updatedSnapshot = entries.toList()
        }
        _entriesFlow.value = updatedSnapshot
    }

    fun snapshot(): List<ErrorLogEntry> = synchronized(lock) { entries.toList() }

    fun entryCount(): Int = synchronized(lock) { entries.size }

    fun approxByteSize(): Int = synchronized(lock) { totalBytes }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            totalBytes = 0
        }
        _entriesFlow.value = emptyList()
    }

    /**
     * Pure formatting helper for plain-text log output. Safe to invoke on background threads or in tests.
     */
    fun formatPlainText(entriesToFormat: List<ErrorLogEntry>): String {
        if (entriesToFormat.isEmpty()) return ""
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        return buildString(entriesToFormat.size * 96) {
            entriesToFormat.forEachIndexed { idx, entry ->
                if (idx > 0) append('\n')
                append('[')
                append(formatter.format(Date(entry.timestampMs)))
                append("] [")
                append(entry.category)
                append("] ")
                append(entry.message)
                if (entry.context.isNotBlank()) {
                    append(" (")
                    append(entry.context)
                    append(')')
                }
            }
        }
    }

    /**
     * Formats the full plain-text error log off the main thread on [Dispatchers.Default]
     * so large buffers never cause UI or D-pad frame drops.
     */
    suspend fun buildPlainTextLog(
        entriesToFormat: List<ErrorLogEntry> = snapshot()
    ): String = withContext(Dispatchers.Default) {
        formatPlainText(entriesToFormat)
    }

    /**
     * Heuristic classifier used by [DebugLogBuffer] bridge to capture error/failure log lines
     * automatically without duplicating routine info telemetry.
     */
    internal fun isErrorTagOrMessage(tag: String, message: String): Boolean {
        val tagUpper = tag.uppercase(Locale.US)
        if (tagUpper.contains("ERROR") || tagUpper.contains("CRASH") || tagUpper.contains("FAIL") || tagUpper.contains("EXCEPTION")) {
            return true
        }
        val msgLower = message.lowercase(Locale.US)
        return msgLower.contains("failed") ||
            msgLower.contains("error") ||
            msgLower.contains("exception") ||
            msgLower.contains("timeout") ||
            msgLower.contains("http 4") ||
            msgLower.contains("http 5") ||
            msgLower.contains("parse") && msgLower.contains("fail") ||
            msgLower.contains("unconfigured") ||
            msgLower.contains("rejected") ||
            msgLower.contains("denied")
    }
}
