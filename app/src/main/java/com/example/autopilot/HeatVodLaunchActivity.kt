package com.example.autopilot

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.activity.ComponentActivity
import com.chuangkevideo.bean.Movie

/**
 * Season episode bundle sent to Heat VOD's PlayActivity so it plays the exact episode
 * and advances seamlessly through the rest of the season.
 */
data class EpisodeLaunchPayload(
    val season: Int,
    val episode: Int,
    val index: Int,
    val ids: ArrayList<String>,
    val titles: ArrayList<String>
)

/**
 * Helper object for direct Heat VOD and VOD Ultra launches following the Ember architecture.
 */
object HeatVodLauncher {
    const val HEAT_VOD = "com.google.heatvod"
    const val VOD_ULTRA = "com.google.heatvodultra"
    internal const val SPLASH_WAIT_MS = 4_500L
    private const val TAG = "HeatVodLauncher"

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun openInHeatVod(
        context: Context,
        contentId: String,
        title: String,
        isShow: Boolean,
        year: Int,
        autoPlay: Boolean,
        episode: EpisodeLaunchPayload? = null
    ): Boolean {
        if (!isInstalled(context, HEAT_VOD)) return false
        val intent = Intent(context, HeatVodLaunchActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(HeatVodLaunchActivity.EXTRA_ID, contentId)
            .putExtra(HeatVodLaunchActivity.EXTRA_TITLE, title)
            .putExtra(HeatVodLaunchActivity.EXTRA_SHOW, isShow)
            .putExtra(HeatVodLaunchActivity.EXTRA_YEAR, year)
            .putExtra(HeatVodLaunchActivity.EXTRA_AUTO_PLAY, autoPlay)
        if (episode != null) {
            intent.putExtra(HeatVodLaunchActivity.EXTRA_SEASON, episode.season)
                .putExtra(HeatVodLaunchActivity.EXTRA_EPISODE, episode.episode)
                .putExtra(HeatVodLaunchActivity.EXTRA_EP_INDEX, episode.index)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_IDS, episode.ids)
                .putStringArrayListExtra(HeatVodLaunchActivity.EXTRA_EP_TITLES, episode.titles)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to launch HeatVodLaunchActivity", e)
            false
        }
    }

    internal fun heatVodSplash(): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.SplashActivity")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodPlayer(id: String, title: String, year: Int): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.PlayActivity")
        putExtra("load_datas", Movie().apply {
            contentId = id
            titleEn = title
            type = 0
            releaseYear = year
        })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodEpisode(
        showId: String,
        showTitle: String,
        season: Int,
        episode: Int,
        index: Int,
        ids: ArrayList<String>,
        titles: ArrayList<String>
    ): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.PlayActivity")
        putExtra("load_datas", Movie().apply {
            contentId = ids[index]
            titleEn = showTitle
            type = 1
            seriesId = showId
            seasonIndex = season
            episodeIndex = episode
        })
        putExtra("movieContentId", showId)
        putExtra("episodeIndex", index)
        putStringArrayListExtra("episodeList", ids)
        putStringArrayListExtra("episodeTitleList", titles)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    internal fun heatVodDetail(id: String, title: String, show: Boolean, year: Int): Intent = Intent().apply {
        component = ComponentName(HEAT_VOD, "com.chuangkevideo.DetailActivity")
        putExtra("load_datas", Movie().apply {
            contentId = id
            titleEn = title
            type = if (show) 1 else 0
            releaseYear = year
        })
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun searchInHeatVod(context: Context, title: String): Boolean = try {
        context.startActivity(Intent().apply {
            component = ComponentName(HEAT_VOD, "com.chuangkevideo.VodSearchActivity")
            putExtra("data", title)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
    } catch (e: Exception) {
        Log.w(TAG, "Heat VOD search activity refused", e)
        false
    }

    fun openVodUltra(context: Context, fresh: Boolean = false): Boolean {
        val intent = context.packageManager.getLaunchIntentForPackage(VOD_ULTRA)
            ?: context.packageManager.getLeanbackLaunchIntentForPackage(VOD_ULTRA)
            ?: Intent().setComponent(ComponentName(VOD_ULTRA, "com.google.chuangke.page.SplashActivity"))
        return try {
            context.startActivity(
                intent.addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or if (fresh) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0
                )
            )
            true
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't open VOD Ultra", e)
            false
        }
    }
}

/**
 * Invisible translucent trampoline activity for Heat VOD.
 * Starts Heat VOD's SplashActivity to authenticate it, then opens PlayActivity or DetailActivity
 * inside Android's background-launch grace window once Heat VOD's home screen is ready.
 */
class HeatVodLaunchActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var opened = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            finish()
            return
        }
        val id = intent.getStringExtra(EXTRA_ID)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        if (id.isNullOrBlank()) {
            if (title.isNotBlank()) HeatVodLauncher.searchInHeatVod(this, title)
            finish()
            return
        }
        val show = intent.getBooleanExtra(EXTRA_SHOW, false)
        val year = intent.getIntExtra(EXTRA_YEAR, 0)
        val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, true)
        val detail = HeatVodLauncher.heatVodDetail(id, title, show, year)
        val ids = intent.getStringArrayListExtra(EXTRA_EP_IDS)
        val titles = intent.getStringArrayListExtra(EXTRA_EP_TITLES)
        val index = intent.getIntExtra(EXTRA_EP_INDEX, -1)

        // An explicit episode launch always goes directly to PlayActivity with the season list;
        // a show without an episode opens DetailActivity; a movie opens PlayActivity (or Detail if autoPlay is off).
        val first = when {
            ids != null && titles != null && index in ids.indices && titles.size == ids.size -> {
                Log.i(TAG, "Launching Heat VOD episode: showId=$id epHeatId=${ids[index]} S${intent.getIntExtra(EXTRA_SEASON, 0)}E${intent.getIntExtra(EXTRA_EPISODE, 0)} idx=$index/${ids.size}")
                HeatVodLauncher.heatVodEpisode(
                    showId = id,
                    showTitle = title,
                    season = intent.getIntExtra(EXTRA_SEASON, 0),
                    episode = intent.getIntExtra(EXTRA_EPISODE, 0),
                    index = index,
                    ids = ids,
                    titles = titles
                )
            }
            show -> {
                Log.i(TAG, "Launching Heat VOD show detail: showId=$id title=$title year=$year")
                detail
            }
            autoPlay -> HeatVodLauncher.heatVodPlayer(id, title, year)
            else -> detail
        }

        val inFront = AutopilotController.heatVodInFront()
        if (inFront == true) {
            Log.i(TAG, "Heat VOD already in front: opening title directly")
            open(first, detail, title)
            return
        }

        try {
            startActivity(HeatVodLauncher.heatVodSplash())
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't start Heat VOD splash; trying direct open", e)
            open(first, detail, title)
            return
        }

        if (inFront == null) {
            handler.postDelayed({ open(first, detail, title) }, HeatVodLauncher.SPLASH_WAIT_MS)
        } else {
            AutopilotController.onHeatVodHome = {
                handler.postDelayed({ open(first, detail, title) }, READY_DELAY_MS)
            }
            handler.postDelayed({ open(first, detail, title) }, WATCHED_MAX_WAIT_MS)
        }
    }

    private fun open(first: Intent, detail: Intent, title: String) {
        if (opened) return
        opened = true
        AutopilotController.onHeatVodHome = null
        handler.removeCallbacksAndMessages(null)
        try {
            startActivity(first)
        } catch (e: Exception) {
            Log.w(TAG, "Heat VOD refused ${first.component?.shortClassName}; falling back to detail", e)
            try {
                startActivity(detail)
            } catch (e2: Exception) {
                Log.w(TAG, "Heat VOD detail refused; searching instead", e2)
                HeatVodLauncher.searchInHeatVod(this, title)
            }
        }
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        if (!opened) AutopilotController.onHeatVodHome = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ID = "id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_SHOW = "show"
        const val EXTRA_YEAR = "year"
        const val EXTRA_AUTO_PLAY = "auto_play"
        const val EXTRA_SEASON = "season"
        const val EXTRA_EPISODE = "episode"
        const val EXTRA_EP_INDEX = "ep_index"
        const val EXTRA_EP_IDS = "ep_ids"
        const val EXTRA_EP_TITLES = "ep_titles"

        private const val READY_DELAY_MS = 400L
        private const val WATCHED_MAX_WAIT_MS = 12_000L
        private const val TAG = "HeatVodLaunchActivity"
    }
}
