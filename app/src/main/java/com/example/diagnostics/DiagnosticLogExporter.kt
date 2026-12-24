package com.example.diagnostics

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import com.example.BuildConfig
import com.example.CrashLogEntry
import com.example.StartupCrashStore
import com.example.auth.readAppSigningDiagnostics
import com.example.autopilot.AutopilotController
import com.example.autopilot.VSeeBoxIntentDispatcher
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.QrCodeGenerator
import com.example.ember.EmberSession
import com.example.ember.WovbAuthTokenExtractor
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SystemDiagnosticDetails(
    val packageName: String,
    val appVersionName: String,
    val appVersionCode: Int,
    val androidRelease: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    val signingSha1Prefix: String,
    val installedVseeBoxApps: List<String>,
    val autopilotAccessibilityEnabled: Boolean,
    val autopilotServiceBound: Boolean
)

data class SyncStateDiagnostics(
    val googleSignedIn: Boolean,
    val googleUidPrefix: String,
    val traktConnected: Boolean,
    val traktVip: Boolean,
    val vseeBoxPaired: Boolean,
    val localWatchlistCount: Int,
    val localWatchlistItemCount: Int,
    val localMovieProgressCount: Int,
    val localEpisodeProgressCount: Int,
    val watchedThreshold: Float,
    val hideCamVideos: Boolean
)

data class DiagnosticSnapshot(
    val generatedAtIso: String,
    val generatedAtMs: Long,
    val system: SystemDiagnosticDetails,
    val syncState: SyncStateDiagnostics,
    val lastCrashSummary: String?,
    val crashLogs: List<CrashLogEntry>,
    val debugLogs: List<String> = emptyList()
)

data class DiagnosticExportResult(
    val snapshot: DiagnosticSnapshot,
    val qrPayload: String,
    val qrBitmap: Bitmap?,
    val exportedFile: File?,
    val errorMessage: String? = null
)

/**
 * Diagnostic Log Exporter for vSeeTrakr.
 *
 * Collects system details, installed vSeeBox native apps, Autopilot status, sync states
 * (Google Auth, Trakt, Watch on vSeeBox, Room database counts), and persisted crash logs
 * from [StartupCrashStore]. All sensitive bearer/OAuth/API tokens are redacted prior to
 * generating a scannable TV QR code payload or writing a local scoped-storage diagnostic dump.
 */
class DiagnosticLogExporter(
    private val context: Context,
    private val dbProvider: () -> VSeeTrakrDatabase = { VSeeTrakrDatabase.getInstance(context) },
    private val prefsProvider: () -> UserPreferencesDataStore = { UserPreferencesDataStore(context) },
    private val nowProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val appContext = context.applicationContext

    suspend fun collectSnapshot(
        traktConnected: Boolean? = null,
        traktVip: Boolean = false
    ): DiagnosticSnapshot = withContext(Dispatchers.IO) {
        val nowMs = nowProvider()
        val nowIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }.format(Date(nowMs))

        val signing = runCatching { readAppSigningDiagnostics(appContext) }.getOrNull()
        val installedApps = runCatching {
            VSeeBoxIntentDispatcher.installedNativeApps(appContext).map { it.packageName }
        }.getOrDefault(emptyList())
        val autopilotDiag = runCatching { AutopilotController.diagnose(appContext) }.getOrNull()

        val system = SystemDiagnosticDetails(
            packageName = appContext.packageName,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            signingSha1Prefix = signing?.sha1?.take(17).orEmpty().ifBlank { "unavailable" },
            installedVseeBoxApps = installedApps,
            autopilotAccessibilityEnabled = autopilotDiag?.serviceEnabled ?: false,
            autopilotServiceBound = autopilotDiag?.serviceConnected ?: false
        )

        val firebaseUser = runCatching { Firebase.auth.currentUser }.getOrNull()
        val emberSession = runCatching { EmberSession(appContext) }.getOrNull()
        val prefs = runCatching { prefsProvider() }.getOrNull()
        val threshold = runCatching { prefs?.watchedThresholdFlow?.first() }.getOrNull()
            ?: UserPreferencesDataStore.DEFAULT_WATCHED_THRESHOLD
        val hideCam = runCatching { prefs?.hideCamFlow?.first() }.getOrNull() ?: true
        val resolvedTraktConnected = traktConnected ?: runCatching {
            prefs?.isTraktConnected?.first()
        }.getOrNull() ?: false

        var wlCount = 0
        var wlItemCount = 0
        var movieProgCount = 0
        var epProgCount = 0
        runCatching {
            val db = dbProvider()
            val lists = db.syncedWatchlistDao().getAllWatchlists()
            wlCount = lists.size
            wlItemCount = lists.sumOf { db.syncedWatchlistDao().getWatchlistItems(it.watchlistId).size }
            movieProgCount = db.watchProgressDao().getAllMovieProgress().size
            epProgCount = db.watchProgressDao().getAllEpisodes().size
        }

        val syncState = SyncStateDiagnostics(
            googleSignedIn = firebaseUser != null,
            googleUidPrefix = firebaseUser?.uid?.take(8)?.plus("…").orEmpty().ifBlank { "none" },
            traktConnected = resolvedTraktConnected,
            traktVip = traktVip,
            vseeBoxPaired = emberSession?.hasWovbToken ?: false,
            localWatchlistCount = wlCount,
            localWatchlistItemCount = wlItemCount,
            localMovieProgressCount = movieProgCount,
            localEpisodeProgressCount = epProgCount,
            watchedThreshold = threshold,
            hideCamVideos = hideCam
        )

        val lastCrash = StartupCrashStore.readLastCrash(appContext)?.let(::redactSensitiveData)
        val crashes = StartupCrashStore.readAllCrashes(appContext).map { entry ->
            entry.copy(
                message = redactSensitiveData(entry.message),
                stackTrace = redactSensitiveData(entry.stackTrace)
            )
        }

        DiagnosticSnapshot(
            generatedAtIso = nowIso,
            generatedAtMs = nowMs,
            system = system,
            syncState = syncState,
            lastCrashSummary = lastCrash,
            crashLogs = crashes,
            debugLogs = DebugLogBuffer.snapshot()
        )
    }

    /**
     * Produces a compact, human-readable QR payload strictly bounded to [maxChars] bytes/chars
     * (default 1500 chars) so ZXing generates a clean, TV-scannable QR code.
     */
    fun buildQrPayload(
        snapshot: DiagnosticSnapshot,
        maxChars: Int = MAX_QR_PAYLOAD_CHARS
    ): String {
        val raw = buildString {
            appendLine("vSeeTrakr Diagnostics ${snapshot.generatedAtIso}")
            appendLine("App: ${snapshot.system.packageName} v${snapshot.system.appVersionName} (${snapshot.system.appVersionCode})")
            appendLine("Device: ${snapshot.system.manufacturer} ${snapshot.system.model} / Android ${snapshot.system.androidRelease} (SDK ${snapshot.system.sdkInt})")
            appendLine("Apps: ${snapshot.system.installedVseeBoxApps.ifEmpty { listOf("none") }.joinToString(",")}")
            appendLine("Autopilot: a11y=${snapshot.system.autopilotAccessibilityEnabled} bound=${snapshot.system.autopilotServiceBound}")
            appendLine(
                "Sync: google=${snapshot.syncState.googleSignedIn}(${snapshot.syncState.googleUidPrefix}) " +
                    "trakt=${snapshot.syncState.traktConnected}(vip=${snapshot.syncState.traktVip}) " +
                    "wovb=${snapshot.syncState.vseeBoxPaired}"
            )
            appendLine(
                "LocalDB: lists=${snapshot.syncState.localWatchlistCount} items=${snapshot.syncState.localWatchlistItemCount} " +
                    "movies=${snapshot.syncState.localMovieProgressCount} eps=${snapshot.syncState.localEpisodeProgressCount} " +
                    "thr=${(snapshot.syncState.watchedThreshold * 100).toInt()}% hideCam=${snapshot.syncState.hideCamVideos}"
            )
            appendLine("Crashes: ${snapshot.crashLogs.size}")
            snapshot.crashLogs.take(3).forEachIndexed { idx, crash ->
                appendLine("#${idx + 1}: ${crash.shortHeadline()}")
            }
            if (snapshot.crashLogs.isEmpty() && !snapshot.lastCrashSummary.isNullOrBlank()) {
                appendLine("LastCrash: ${snapshot.lastCrashSummary.take(180)}")
            }
        }
        val redacted = redactSensitiveData(raw).trim()
        val bound = maxChars.coerceIn(256, 2000)
        return if (redacted.length <= bound) redacted else redacted.take(bound - 3) + "..."
    }

    fun generateQrBitmap(
        snapshot: DiagnosticSnapshot,
        sizePx: Int = 512
    ): Bitmap? {
        val payload = buildQrPayload(snapshot)
        return QrCodeGenerator.generateQrBitmap(payload, sizePx = sizePx)
    }

    fun formatReadableReport(snapshot: DiagnosticSnapshot): String = redactSensitiveData(
        buildString {
            appendLine("=== vSeeTrakr Diagnostic Report ===")
            appendLine("Generated: ${snapshot.generatedAtIso}")
            appendLine()
            appendLine("[System]")
            appendLine("Package: ${snapshot.system.packageName}")
            appendLine("Version: ${snapshot.system.appVersionName} (code ${snapshot.system.appVersionCode})")
            appendLine("Device: ${snapshot.system.manufacturer} ${snapshot.system.model}")
            appendLine("OS: Android ${snapshot.system.androidRelease} (SDK ${snapshot.system.sdkInt})")
            appendLine("Signing SHA1 Prefix: ${snapshot.system.signingSha1Prefix}")
            appendLine("Installed vSeeBox Apps: ${snapshot.system.installedVseeBoxApps.ifEmpty { listOf("none") }.joinToString(", ")}")
            appendLine("Autopilot Accessibility Enabled: ${snapshot.system.autopilotAccessibilityEnabled}")
            appendLine("Autopilot Service Bound: ${snapshot.system.autopilotServiceBound}")
            appendLine()
            appendLine("[Sync State]")
            appendLine("Google Auth Signed In: ${snapshot.syncState.googleSignedIn} (uid=${snapshot.syncState.googleUidPrefix})")
            appendLine("Trakt Connected: ${snapshot.syncState.traktConnected} (VIP=${snapshot.syncState.traktVip})")
            appendLine("Watch on vSeeBox Paired: ${snapshot.syncState.vseeBoxPaired}")
            appendLine("Local Watchlists: ${snapshot.syncState.localWatchlistCount} (${snapshot.syncState.localWatchlistItemCount} items)")
            appendLine("Local Movie Progress Rows: ${snapshot.syncState.localMovieProgressCount}")
            appendLine("Local Episode Progress Rows: ${snapshot.syncState.localEpisodeProgressCount}")
            appendLine("Watched Threshold: ${(snapshot.syncState.watchedThreshold * 100).toInt()}%")
            appendLine("Hide CAM Videos: ${snapshot.syncState.hideCamVideos}")
            appendLine()
            appendLine("[Crash Logs (${snapshot.crashLogs.size})]")
            if (snapshot.crashLogs.isEmpty()) {
                appendLine(snapshot.lastCrashSummary ?: "No crashes recorded.")
            } else {
                snapshot.crashLogs.forEachIndexed { index, crash ->
                    appendLine("--- Crash #${index + 1} (${crash.timestampIso}, fatal=${crash.fatal}, thread=${crash.threadName}) ---")
                    appendLine("${crash.exceptionClass}: ${crash.message}")
                    appendLine(crash.stackTrace)
                    appendLine()
                }
            }
            if (snapshot.debugLogs.isNotEmpty()) {
                appendLine()
                appendLine("[Debug Logs (${snapshot.debugLogs.size})]")
                snapshot.debugLogs.forEach { line -> appendLine(line) }
            }
        }
    )

    fun formatJsonReport(snapshot: DiagnosticSnapshot): String {
        val crashesArr = JSONArray()
        snapshot.crashLogs.forEach { crash ->
            crashesArr.put(
                JSONObject().apply {
                    put("timestampIso", crash.timestampIso)
                    put("timestampMs", crash.timestampMs)
                    put("threadName", crash.threadName)
                    put("exceptionClass", crash.exceptionClass)
                    put("message", redactSensitiveData(crash.message))
                    put("stackTrace", redactSensitiveData(crash.stackTrace))
                    put("fatal", crash.fatal)
                }
            )
        }
        val root = JSONObject().apply {
            put("generatedAtIso", snapshot.generatedAtIso)
            put("generatedAtMs", snapshot.generatedAtMs)
            put(
                "system",
                JSONObject().apply {
                    put("packageName", snapshot.system.packageName)
                    put("appVersionName", snapshot.system.appVersionName)
                    put("appVersionCode", snapshot.system.appVersionCode)
                    put("androidRelease", snapshot.system.androidRelease)
                    put("sdkInt", snapshot.system.sdkInt)
                    put("manufacturer", snapshot.system.manufacturer)
                    put("model", snapshot.system.model)
                    put("signingSha1Prefix", snapshot.system.signingSha1Prefix)
                    put("installedVseeBoxApps", JSONArray(snapshot.system.installedVseeBoxApps))
                    put("autopilotAccessibilityEnabled", snapshot.system.autopilotAccessibilityEnabled)
                    put("autopilotServiceBound", snapshot.system.autopilotServiceBound)
                }
            )
            put(
                "syncState",
                JSONObject().apply {
                    put("googleSignedIn", snapshot.syncState.googleSignedIn)
                    put("googleUidPrefix", snapshot.syncState.googleUidPrefix)
                    put("traktConnected", snapshot.syncState.traktConnected)
                    put("traktVip", snapshot.syncState.traktVip)
                    put("vseeBoxPaired", snapshot.syncState.vseeBoxPaired)
                    put("localWatchlistCount", snapshot.syncState.localWatchlistCount)
                    put("localWatchlistItemCount", snapshot.syncState.localWatchlistItemCount)
                    put("localMovieProgressCount", snapshot.syncState.localMovieProgressCount)
                    put("localEpisodeProgressCount", snapshot.syncState.localEpisodeProgressCount)
                    put("watchedThreshold", snapshot.syncState.watchedThreshold.toDouble())
                    put("hideCamVideos", snapshot.syncState.hideCamVideos)
                }
            )
            snapshot.lastCrashSummary?.let { put("lastCrashSummary", redactSensitiveData(it)) }
            put("crashLogs", crashesArr)
            put("debugLogs", JSONArray(snapshot.debugLogs.map(::redactSensitiveData)))
        }
        return redactSensitiveData(root.toString(2))
    }

    /**
     * Writes the diagnostic report to app-scoped Documents storage (`Documents/vSeeTrakrDiagnostics/`),
     * requiring zero Android runtime storage permissions.
     */
    suspend fun exportToLocalFile(
        snapshot: DiagnosticSnapshot,
        asJson: Boolean = false
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val baseDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
                ?: appContext.filesDir
            val diagDir = File(baseDir, DIAGNOSTICS_DIR).apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(snapshot.generatedAtMs))
            val ext = if (asJson) "json" else "txt"
            val target = File(diagDir, "vseetrakr_diagnostics_$stamp.$ext")
            require(target.canonicalPath.startsWith(diagDir.canonicalPath)) {
                "Refused unsafe diagnostic file path."
            }
            val content = if (asJson) formatJsonReport(snapshot) else formatReadableReport(snapshot)
            target.writeText(content, Charsets.UTF_8)
            target
        }
    }

    /**
     * One-shot helper that collects diagnostics, generates both the scannable QR code payload/bitmap
     * and the scoped-storage file dump.
     */
    suspend fun exportAll(
        asJson: Boolean = false,
        qrSizePx: Int = 512,
        traktConnected: Boolean? = null,
        traktVip: Boolean = false
    ): DiagnosticExportResult {
        val snapshot = collectSnapshot(traktConnected = traktConnected, traktVip = traktVip)
        val qrPayload = buildQrPayload(snapshot)
        val qrBitmap = QrCodeGenerator.generateQrBitmap(qrPayload, sizePx = qrSizePx)
        val fileResult = exportToLocalFile(snapshot, asJson = asJson)
        return DiagnosticExportResult(
            snapshot = snapshot,
            qrPayload = qrPayload,
            qrBitmap = qrBitmap,
            exportedFile = fileResult.getOrNull(),
            errorMessage = fileResult.exceptionOrNull()?.message
        )
    }

    companion object {
        const val DIAGNOSTICS_DIR = "vSeeTrakrDiagnostics"
        const val MAX_QR_PAYLOAD_CHARS = 1500

        fun redactSensitiveData(raw: String): String =
            WovbAuthTokenExtractor.redactForLog(raw)
                .replace(Regex("ya29\\.[A-Za-z0-9_\\-.]+"), "ya29.[REDACTED]")
                .replace(Regex("AIza[0-9A-Za-z_\\-]{20,}"), "AIza[REDACTED]")
                .replace(
                    Regex("(?i)(access_token|refresh_token|client_secret|id_token|api_key|password)\\s*[:=]\\s*\"?[^\\s\",}&]+\"?"),
                    "$1=[REDACTED]"
                )
    }
}
