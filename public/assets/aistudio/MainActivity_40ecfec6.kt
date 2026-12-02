package com.example.vseetrakr

import android.app.AlertDialog
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.widget.AppCompatButton
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.example.vseetrakr.auth.PollResult
import com.example.vseetrakr.auth.QrCodeGenerator
import com.example.vseetrakr.auth.TraktAuthManager
import com.example.vseetrakr.hub.HubMediaItem
import com.example.vseetrakr.hub.TraktHubManager
import com.example.vseetrakr.worker.WatchCompletionWorker
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    private val traktClientId = "T4zVWTVqHntLjFa_uZXG0a81FTGObnrgEKNlg2jqZzM"
    private val traktClientSecret = ""

    // Exact vSeeBox V6 Pro VOD package names
    private val pkgHeatVod = "com.google.heatvod"
    private val pkgVodUltra = "com.google.heatvodultra"

    private lateinit var authManager: TraktAuthManager
    private lateinit var hubManager: TraktHubManager

    private lateinit var tvTraktStatus: TextView
    private lateinit var tvDeviceCode: TextView
    private lateinit var ivTraktQr: ImageView
    private lateinit var btnConnectTrakt: AppCompatButton
    private lateinit var btnRefreshHub: AppCompatButton
    private lateinit var llQueueContainer: LinearLayout

    // Active 80% runtime watch session tracking
    private var activeWatchItem: HubMediaItem? = null
    private var activeWatchStartMs: Long = 0L
    private var activeWatchRuntimeMin: Int = 45

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        authManager = TraktAuthManager(this, traktClientId, traktClientSecret)
        hubManager = TraktHubManager(this, traktClientId, traktClientSecret)

        tvTraktStatus = findViewById(R.id.tvTraktStatus)
        tvDeviceCode = findViewById(R.id.tvDeviceCode)
        ivTraktQr = findViewById(R.id.ivTraktQr)
        btnConnectTrakt = findViewById(R.id.btnConnectTrakt)
        btnRefreshHub = findViewById(R.id.btnRefreshHub)
        llQueueContainer = findViewById(R.id.llQueueContainer)

        btnConnectTrakt.setOnClickListener { startTraktLogin() }
        btnRefreshHub.setOnClickListener { loadTraktQueue() }

        findViewById<AppCompatButton>(R.id.btnLaunchHeatVod).setOnClickListener {
            launchVodWithTitle(pkgHeatVod, "Heat VOD")
        }
        findViewById<AppCompatButton>(R.id.btnLaunchVodUltra).setOnClickListener {
            launchVodWithTitle(pkgVodUltra, "Heat VOD Ultra")
        }

        btnConnectTrakt.requestFocus()
        updateAuthBanner()
        loadTraktQueue()
    }

    private fun updateAuthBanner() {
        val prefs = getSharedPreferences("trakt_auth_prefs", Context.MODE_PRIVATE)
        val connected = !prefs.getString("access_token", null).isNullOrEmpty()
        if (connected) {
            tvTraktStatus.text = "Trakt VIP: Connected ✓"
            tvTraktStatus.setTextColor(Color.parseColor("#81C995"))
            btnConnectTrakt.text = "Reconnect Trakt"
            tvDeviceCode.visibility = View.GONE
            ivTraktQr.visibility = View.GONE
        } else {
            tvTraktStatus.text = "Trakt: Not Connected"
            tvTraktStatus.setTextColor(Color.parseColor("#F28B82"))
            btnConnectTrakt.text = "Connect Trakt Account"
        }
    }

    private fun startTraktLogin() {
        btnConnectTrakt.isEnabled = false
        btnConnectTrakt.text = "Requesting Code..."

        lifecycleScope.launch {
            val code = authManager.requestDeviceCode()
            if (code == null) {
                btnConnectTrakt.isEnabled = true
                btnConnectTrakt.text = "Connect Trakt Account"
                Toast.makeText(this@MainActivity, "Failed to reach Trakt", Toast.LENGTH_SHORT).show()
                return@launch
            }

            tvDeviceCode.text = "Scan QR or visit trakt.tv/activate\nCode: ${code.userCode}"
            tvDeviceCode.visibility = View.VISIBLE

            val activationUrlWithCode = "${code.verificationUrl}?code=${code.userCode}"
            val qrBitmap = QrCodeGenerator.generateQrBitmap(activationUrlWithCode, 360)
            if (qrBitmap != null) {
                ivTraktQr.setImageBitmap(qrBitmap)
                ivTraktQr.visibility = View.VISIBLE
            }
            btnConnectTrakt.text = "Waiting for phone..."

            when (val res = authManager.pollForAccessToken(code)) {
                is PollResult.Success -> {
                    btnConnectTrakt.isEnabled = true
                    updateAuthBanner()
                    loadTraktQueue()
                    Toast.makeText(this@MainActivity, "Trakt VIP Connected!", Toast.LENGTH_SHORT).show()
                }
                is PollResult.Error -> {
                    btnConnectTrakt.isEnabled = true
                    btnConnectTrakt.text = "Retry Connection"
                    ivTraktQr.visibility = View.GONE
                    Toast.makeText(this@MainActivity, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun loadTraktQueue() {
        llQueueContainer.removeAllViews()
        val loadingText = TextView(this).apply {
            text = "Syncing Trakt VIP Up Next & Watchlist..."
            setTextColor(Color.parseColor("#BDC1C6"))
            textSize = 16f
        }
        llQueueContainer.addView(loadingText)

        lifecycleScope.launch {
            val upNext = hubManager.fetchUpNextEpisodes()
            val watchlist = hubManager.fetchMovieWatchlist()
            val combined = upNext + watchlist

            llQueueContainer.removeAllViews()
            if (combined.isEmpty()) {
                val emptyText = TextView(this@MainActivity).apply {
                    text = "No items found. Connect Trakt on the left or add shows to your Watchlist."
                    setTextColor(Color.parseColor("#9AA0A6"))
                    textSize = 16f
                }
                llQueueContainer.addView(emptyText)
                return@launch
            }

            for ((index, item) in combined.withIndex()) {
                val card = AppCompatButton(this@MainActivity).apply {
                    text = "${item.title}\n${item.subtitle}"
                    isAllCaps = false
                    textAlignment = View.TEXT_ALIGNMENT_VIEW_START
                    setBackgroundResource(R.drawable.tv_button_focus)
                    setTextColor(Color.WHITE)
                    setPadding(24, 18, 24, 18)
                    textSize = 16f
                    isFocusable = true
                    val params = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 12 }
                    layoutParams = params
                    setOnClickListener { showItemActionDialog(item) }
                }
                llQueueContainer.addView(card)
                if (index == 0) {
                    card.requestFocus()
                }
            }
        }
    }

    private fun showItemActionDialog(item: HubMediaItem) {
        val options = arrayOf(
            "Watch on Heat VOD (Auto-log at 80%)",
            "Watch on Heat VOD Ultra (Auto-log at 80%)",
            "Mark Watched Immediately",
            "Cancel Active Watch Timer"
        )
        AlertDialog.Builder(this)
            .setTitle("${item.title} (${item.subtitle})")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        startTimedWatchSession(item)
                        launchVodWithTitle(pkgHeatVod, "Heat VOD", item)
                    }
                    1 -> {
                        startTimedWatchSession(item)
                        launchVodWithTitle(pkgVodUltra, "Heat VOD Ultra", item)
                    }
                    2 -> {
                        lifecycleScope.launch {
                            cancelActiveWatchSession(markIfOver80 = false)
                            val logged = hubManager.markAsWatched(item)
                            Toast.makeText(
                                this@MainActivity,
                                if (logged) "Marked Watched ✓" else "Failed to log on Trakt",
                                Toast.LENGTH_SHORT
                            ).show()
                            loadTraktQueue()
                        }
                    }
                    3 -> {
                        lifecycleScope.launch {
                            cancelActiveWatchSession(markIfOver80 = true)
                            Toast.makeText(this@MainActivity, "Watch timer stopped", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            .show()
    }

    private fun startTimedWatchSession(item: HubMediaItem) {
        lifecycleScope.launch {
            // 1. Stop any previous item if you switched shows before 80%
            cancelActiveWatchSession(markIfOver80 = true)

            // 2. Fetch exact runtime from Trakt and calculate 80% mark
            val runtimeMin = hubManager.fetchRuntimeMinutes(item)
            val triggerMins = (runtimeMin * 0.80).toInt().coerceAtLeast(1)

            activeWatchItem = item
            activeWatchStartMs = System.currentTimeMillis()
            activeWatchRuntimeMin = runtimeMin

            // 3. Set Trakt status to "Currently Watching" (1% = NOT marked watched yet)
            hubManager.sendScrobble("start", item, 1.0)

            // 4. Schedule WorkManager to mark it watched at 80% runtime
            WatchCompletionWorker.scheduleAt80Percent(
                applicationContext,
                item,
                runtimeMin
            )

            Toast.makeText(
                this@MainActivity,
                "Watching • Will log watched in ~$triggerMins mins (80%)",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private suspend fun cancelActiveWatchSession(markIfOver80: Boolean) {
        WatchCompletionWorker.cancelPending(applicationContext)
        val prev = activeWatchItem ?: return
        activeWatchItem = null

        val elapsedMin = (System.currentTimeMillis() - activeWatchStartMs) / 60000.0
        val pct = ((elapsedMin / activeWatchRuntimeMin.coerceAtLeast(1)) * 100.0).coerceIn(1.0, 100.0)

        // Sending stop with < 80% clears "Currently Watching" WITHOUT logging a watched play
        val finalProgress = if (markIfOver80 && pct >= 80.0) pct else pct.coerceAtMost(79.0)
        hubManager.sendScrobble("stop", prev, finalProgress)
    }

    private fun launchVodWithTitle(pkg: String, label: String, item: HubMediaItem? = null) {
        val cleanTitle = item?.title?.trim().orEmpty()

        // 1. Copy the show/movie title to the V6 Pro clipboard for instant pasting in search
        if (cleanTitle.isNotEmpty()) {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("vSeeTrakrTitle", cleanTitle))
        }

        // 2. Try launching with search query extras attached; fall back cleanly to standard launch
        val baseIntent = packageManager.getLaunchIntentForPackage(pkg)
        if (baseIntent == null) {
            Toast.makeText(this, "$label ($pkg) not found on this box.", Toast.LENGTH_LONG).show()
            return
        }

        if (cleanTitle.isNotEmpty()) {
            baseIntent.putExtra(SearchManager.QUERY, cleanTitle)
            baseIntent.putExtra(Intent.EXTRA_TEXT, cleanTitle)
            val msg = if (item?.isTvShow == true && item.season != null && item.episode != null) {
                "Copied '$cleanTitle' (S%02dE%02d) — paste in $label search!".format(item.season, item.episode)
            } else {
                "Copied '$cleanTitle' — paste in $label search!"
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }

        startActivity(baseIntent)
    }
}
