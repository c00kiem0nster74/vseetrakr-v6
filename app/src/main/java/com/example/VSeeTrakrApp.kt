package com.example

import android.app.Application
import android.content.Context
import android.os.Build
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.ember.WovbAuthTokenExtractor
import com.example.updater.AppUpdateManager
import com.example.worker.EpisodeReleaseWorker
import com.example.worker.NotificationHelper
import com.example.worker.OfflineSyncWorker
import com.google.firebase.FirebaseApp
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class CrashLogEntry(
    val timestampMs: Long,
    val timestampIso: String,
    val threadName: String,
    val exceptionClass: String,
    val message: String,
    val stackTrace: String,
    val fatal: Boolean = true,
    val appVersion: String = BuildConfig.VERSION_NAME,
    val sdkInt: Int = Build.VERSION.SDK_INT,
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
) {
    fun toJsonLine(): String = JSONObject().apply {
        put("timestampMs", timestampMs)
        put("timestampIso", timestampIso)
        put("threadName", threadName)
        put("exceptionClass", exceptionClass)
        put("message", message)
        put("stackTrace", stackTrace)
        put("fatal", fatal)
        put("appVersion", appVersion)
        put("sdkInt", sdkInt)
        put("deviceModel", deviceModel)
    }.toString()

    fun shortHeadline(): String {
        val msg = message.take(100)
        return if (msg.isBlank()) "$timestampIso [$threadName] $exceptionClass"
        else "$timestampIso [$threadName] $exceptionClass: $msg"
    }

    companion object {
        fun fromJsonLine(line: String): CrashLogEntry? = runCatching {
            val obj = JSONObject(line)
            CrashLogEntry(
                timestampMs = obj.optLong("timestampMs", 0L),
                timestampIso = obj.optString("timestampIso"),
                threadName = obj.optString("threadName", "unknown"),
                exceptionClass = obj.optString("exceptionClass", "Throwable"),
                message = obj.optString("message"),
                stackTrace = obj.optString("stackTrace"),
                fatal = obj.optBoolean("fatal", true),
                appVersion = obj.optString("appVersion"),
                sdkInt = obj.optInt("sdkInt", 0),
                deviceModel = obj.optString("deviceModel")
            )
        }.getOrNull()
    }
}

/**
 * Global uncaught exception handler and local persistent crash log store.
 *
 * Captures uncaught exceptions globally, redacts bearer/API secrets, writes a fast last-crash
 * summary to SharedPreferences, and appends full rotating crash records to app-private storage
 * (`filesDir/diagnostics/crash_logs.jsonl`).
 */
object StartupCrashStore {
    private const val PREFS_NAME = "vseetrakr_crash_log"
    private const val KEY_LAST_CRASH = "last_crash_summary"
    private const val CRASH_DIR = "diagnostics"
    private const val CRASH_LOG_FILE = "crash_logs.jsonl"
    private const val MAX_PERSISTED_CRASHES = 25
    private const val MAX_STACK_CHARS = 8_000

    private val installed = AtomicBoolean(false)
    private val fileLock = Any()

    fun install(context: Context) {
        if (!installed.compareAndSet(false, true)) return
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                recordException(
                    context = appCtx,
                    threadName = thread.name,
                    throwable = throwable,
                    fatal = true
                )
            }
            Log.e("VSeeTrakrCrash", "Uncaught exception on thread ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    /**
     * Records a fatal or non-fatal exception into both the last-crash summary preference
     * and the persistent rotating local crash log file (`filesDir/diagnostics/crash_logs.jsonl`).
     */
    fun recordException(
        context: Context,
        threadName: String = Thread.currentThread().name,
        throwable: Throwable,
        fatal: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): CrashLogEntry {
        val appCtx = context.applicationContext
        val sanitizedMsg = redactSecrets(throwable.message.orEmpty()).take(400)
        val fullStack = runCatching {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            redactSecrets(sw.toString()).take(MAX_STACK_CHARS)
        }.getOrDefault(throwable.stackTrace.joinToString("\n") { it.toString() }.take(MAX_STACK_CHARS))

        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(Date(nowMs))
        val entry = CrashLogEntry(
            timestampMs = nowMs,
            timestampIso = iso,
            threadName = threadName.ifBlank { "unknown" }.take(64),
            exceptionClass = throwable.javaClass.name,
            message = sanitizedMsg,
            stackTrace = fullStack,
            fatal = fatal
        )

        val summary = buildString {
            append(throwable.javaClass.simpleName)
            val msg = sanitizedMsg.take(220)
            if (msg.isNotBlank()) append(": ").append(msg)
            val frames = throwable.stackTrace.take(3).joinToString(" <- ") {
                "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
            }
            if (frames.isNotBlank()) append("\n").append(frames)
        }

        if (fatal) {
            runCatching {
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, summary)
                    .commit()
            }
        }

        appendToPersistentStore(appCtx, entry)
        return entry
    }

    fun readLastCrash(context: Context): String? = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun readAllCrashes(context: Context, limit: Int = MAX_PERSISTED_CRASHES): List<CrashLogEntry> =
        synchronized(fileLock) {
            runCatching {
                val file = crashLogFile(context.applicationContext)
                if (!file.exists()) return emptyList()
                file.readLines(Charsets.UTF_8)
                    .asSequence()
                    .filter { it.isNotBlank() }
                    .mapNotNull { CrashLogEntry.fromJsonLine(it) }
                    .toList()
                    .takeLast(limit.coerceIn(1, MAX_PERSISTED_CRASHES))
                    .reversed()
            }.getOrDefault(emptyList())
        }

    fun clearLastCrash(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .apply()
        }
    }

    fun clearAllCrashes(context: Context) {
        clearLastCrash(context)
        synchronized(fileLock) {
            runCatching {
                val file = crashLogFile(context.applicationContext)
                if (file.exists()) file.delete()
            }
        }
    }

    internal fun crashLogFile(appContext: Context): File {
        val dir = File(appContext.filesDir, CRASH_DIR).apply { mkdirs() }
        return File(dir, CRASH_LOG_FILE)
    }

    private fun appendToPersistentStore(appContext: Context, entry: CrashLogEntry) {
        synchronized(fileLock) {
            runCatching {
                val file = crashLogFile(appContext)
                val existing = if (file.exists()) {
                    file.readLines(Charsets.UTF_8).filter { it.isNotBlank() }
                } else {
                    emptyList()
                }
                val rotated = (existing + entry.toJsonLine()).takeLast(MAX_PERSISTED_CRASHES)
                val tmp = File(file.parentFile, "$CRASH_LOG_FILE.tmp")
                tmp.writeText(rotated.joinToString("\n") + "\n", Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(rotated.joinToString("\n") + "\n", Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
    }

    internal fun redactSecrets(raw: String): String =
        WovbAuthTokenExtractor.redactForLog(raw)
            .replace(Regex("ya29\\.[A-Za-z0-9_\\-.]+"), "ya29.[REDACTED]")
            .replace(Regex("AIza[0-9A-Za-z_\\-]{20,}"), "AIza[REDACTED]")
            .replace(Regex("(?i)(access_token|refresh_token|client_secret|id_token|api_key)\\s*[:=]\\s*\"?[^\\s\",}]+\"?"), "$1=[REDACTED]")
}

class VSeeTrakrApp : Application(), ImageLoaderFactory {

    val appUpdateManager: AppUpdateManager by lazy {
        AppUpdateManager(applicationContext)
    }

    val entitlementManager: com.example.auth.EntitlementManager by lazy {
        com.example.auth.EntitlementManager(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        StartupCrashStore.install(this)
        runCatching { com.example.diagnostics.ErrorLogStore.initialize(this) }
        // Restore pre-uninstall upgrade backup (if present in Downloads/vSeeTrakr_Backup/)
        // before UI state or ViewModels initialize so settings, profiles, Trakt tokens,
        // watchlists, and watch history come back seamlessly after a clean reinstall.
        runCatching {
            if (com.example.data.local.UpdateBackupManager.hasPendingBackup(this)) {
                kotlinx.coroutines.runBlocking(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.data.local.UpdateBackupManager.restoreBackupIfPresentOnStartup(this@VSeeTrakrApp)
                }
            }
        }
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        }
        runCatching { entitlementManager.start() }
        runCatching { NotificationHelper.ensureChannel(this) }
        runCatching { EpisodeReleaseWorker.schedulePeriodic(this) }
        runCatching { OfflineSyncWorker.scheduleOnConnectivity(this) }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("poster_image_cache"))
                    .maxSizeBytes(150L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(true)
            .build()
    }
}
