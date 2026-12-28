package com.example.ember

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.speech.RecognizerIntent
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.data.repository.VoiceSearchNormalizer
import java.util.Locale

data class VoiceAppOption(
    val packageName: String,
    val label: String
)

/**
 * Provides the user's preferred voice recognition app package (or `null` for System Default)
 * to all search bars across the app.
 */
val LocalPreferredVoiceAppPackage = staticCompositionLocalOf<String?> { null }

/**
 * Centralized Android TV voice-search helper with preferred-app selection and automatic
 * fallback to the system voice recognizer if the chosen app cannot be resolved or launched.
 */
object VoiceSearchHelper {

    fun getInstalledVoiceApps(context: Context): List<VoiceAppOption> {
        val pm = context.packageManager
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        val resolved = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
        } catch (_: Throwable) {
            emptyList()
        }
        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val label = runCatching {
                    info.loadLabel(pm)?.toString()?.trim()
                }.getOrNull().orEmpty().ifBlank { pkg }
                VoiceAppOption(packageName = pkg, label = label)
            }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
    }

    fun isVoiceAppResolvable(context: Context, packageName: String?): Boolean {
        val pkg = packageName?.trim().takeIf { !it.isNullOrBlank() } ?: return false
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            setPackage(pkg)
        }
        return resolveActivityExists(context, intent)
    }

    fun resolveActivityExists(context: Context, intent: Intent): Boolean {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L)) != null
            } else {
                @Suppress("DEPRECATION")
                pm.resolveActivity(intent, 0) != null
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun buildSpeechIntent(
        context: Context,
        prompt: String,
        preferredPackage: String? = null
    ): Intent {
        val base = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }
        val cleanPkg = preferredPackage?.trim().takeIf { !it.isNullOrBlank() }
        if (cleanPkg != null && isVoiceAppResolvable(context, cleanPkg)) {
            base.setPackage(cleanPkg)
        }
        return base
    }

    /**
     * Launches speech recognition using [preferredPackage] if available, falling back
     * automatically to the system default recognizer if the preferred app is missing or fails.
     *
     * @return `true` if an intent was launched, `false` if no recognizer exists on the device.
     */
    fun launchWithFallback(
        context: Context,
        prompt: String,
        preferredPackage: String?,
        launcher: (Intent) -> Unit
    ): Boolean {
        val primary = buildSpeechIntent(context, prompt, preferredPackage)
        try {
            launcher(primary)
            return true
        } catch (_: ActivityNotFoundException) {
            // Fall through to system default if we attempted a preferred package.
        } catch (_: SecurityException) {
            // Fall through to system default if preferred app rejected external launch.
        }
        if (primary.`package` != null) {
            val fallback = buildSpeechIntent(context, prompt, preferredPackage = null)
            return try {
                launcher(fallback)
                true
            } catch (_: ActivityNotFoundException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }
        return false
    }

    /**
     * Extracts and normalizes the best spoken query candidate from a recognizer activity result.
     */
    fun extractSpokenQuery(data: Intent?): String {
        if (data == null) return ""
        val candidates = buildList {
            data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.let { addAll(it) }
            data.getStringArrayExtra(RecognizerIntent.EXTRA_RESULTS)?.let { addAll(it.toList()) }
            data.getCharSequenceArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.map { it.toString() }
                ?.let { addAll(it) }
            data.getStringExtra("query")?.let { add(it) }
            data.getStringExtra(RecognizerIntent.EXTRA_RESULTS)?.let { add(it) }
        }
        for (raw in candidates) {
            val normalized = VoiceSearchNormalizer.normalize(raw)
            if (normalized.isNotBlank()) return normalized
        }
        return ""
    }
}
