package com.example.diagnostics

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe bounded in-memory ring buffer capturing diagnostic warnings and errors
 * (such as `TMDB_DEBUG` HTTP failures, empty results, parse exceptions, and catalog fallbacks)
 * for runtime inspection and [DiagnosticLogExporter] dumps.
 *
 * All entries are automatically scrubbed via [DiagnosticLogExporter.redactSensitiveData]
 * so tokens, API keys, and credentials are never stored.
 */
object DebugLogBuffer {
    private const val MAX_ENTRIES = 250

    private val lock = Any()
    private val entries = ArrayDeque<Entry>(MAX_ENTRIES)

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

    fun add(tag: String, message: String) {
        val cleanTag = tag.trim().ifBlank { "DEBUG" }
        val cleanMessage = DiagnosticLogExporter.redactSensitiveData(message)
            .replace(Regex("[\\r\\n]+"), " ")
            .trim()
            .take(512)
        val entry = Entry(
            timestampMs = System.currentTimeMillis(),
            tag = cleanTag,
            message = cleanMessage
        )
        synchronized(lock) {
            if (entries.size >= MAX_ENTRIES) {
                entries.removeFirst()
            }
            entries.addLast(entry)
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

    fun clear() {
        synchronized(lock) {
            entries.clear()
        }
    }
}
