package com.example.diagnostics

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe bounded in-memory ring buffer capturing diagnostic warnings and errors
 * (such as `TMDB_DEBUG`, `AUTH_DEBUG`, `GEMINI_REC`, `CURATED_AUDIT`, and `VOD_RETRY`)
 * for runtime inspection, live auth diagnostics, and [DiagnosticLogExporter] dumps.
 *
 * All entries are automatically scrubbed via [DiagnosticLogExporter.redactSensitiveData]
 * so tokens, API keys, and credentials are never stored.
 */
object DebugLogBuffer {
    private const val MAX_ENTRIES = 250

    private val lock = Any()
    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)
    private val _entriesFlow = MutableStateFlow<List<Entry>>(emptyList())
    val entriesFlow: StateFlow<List<Entry>> = _entriesFlow.asStateFlow()

    data class Entry(
        val timestampMs: Long,
        val tag: String,
        val message: String
    ) {
        fun formatted(): String {
            val stamp = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(timestampMs))
            return "$stamp [$tag] $message"
        }
    }

    fun add(tag: String, message: String, bridgeToErrorLog: Boolean = true) {
        val cleanTag = tag.trim().ifBlank { "DEBUG" }
        val cleanMessage = DiagnosticLogExporter.redactSensitiveData(message)
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .take(512)
        val nowMs = System.currentTimeMillis()
        val entry = Entry(
            timestampMs = nowMs,
            tag = cleanTag,
            message = cleanMessage
        )
        val snapshot = synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(entry)
            entries.toList()
        }
        _entriesFlow.value = snapshot
        if (bridgeToErrorLog && ErrorLogStore.isErrorTagOrMessage(cleanTag, cleanMessage)) {
            ErrorLogStore.recordError(
                category = cleanTag,
                message = cleanMessage,
                nowMs = nowMs
            )
        }
    }

    fun snapshot(): List<String> = synchronized(lock) {
        entries.map { it.formatted() }
    }

    fun snapshotEntries(tag: String? = null): List<Entry> = synchronized(lock) {
        if (tag.isNullOrBlank()) {
            entries.toList()
        } else {
            entries.filter { it.tag == tag }
        }
    }

    fun recentEntries(tags: Set<String>? = null, limit: Int = 40): List<Entry> = synchronized(lock) {
        val filtered = if (tags.isNullOrEmpty()) {
            entries.toList()
        } else {
            entries.filter { it.tag in tags }
        }
        filtered.takeLast(limit.coerceAtLeast(1))
    }

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
        _entriesFlow.value = emptyList()
    }
}
