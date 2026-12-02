package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.worker.EpisodeReleaseWorker
import com.example.worker.NotificationHelper
import com.example.worker.OfflineSyncWorker
import com.google.firebase.FirebaseApp

object StartupCrashStore {
    private const val PREFS_NAME = "vseetrakr_crash_log"
    private const val KEY_LAST_CRASH = "last_crash_summary"

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val summary = buildString {
                    append(throwable.javaClass.simpleName)
                    val msg = throwable.message?.take(220)
                    if (!msg.isNullOrBlank()) append(": ").append(msg)
                    val frames = throwable.stackTrace.take(3).joinToString(" <- ") {
                        "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}"
                    }
                    if (frames.isNotBlank()) append("\n").append(frames)
                }
                appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, summary)
                    .commit()
            }
            Log.e("VSeeTrakrCrash", "Uncaught exception on thread ${thread.name}", throwable)
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLastCrash(context: Context): String? = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clearLastCrash(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .apply()
        }
    }
}

class VSeeTrakrApp : Application(), ImageLoaderFactory {

    override fun onCreate() {
        super.onCreate()
        StartupCrashStore.install(this)
        runCatching {
            if (FirebaseApp.getApps(this).isEmpty()) {
                FirebaseApp.initializeApp(this)
            }
        }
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
