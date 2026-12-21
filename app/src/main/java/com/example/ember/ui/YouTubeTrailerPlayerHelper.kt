package com.example.ember.ui

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Valid HTTPS origin + Referer configurations for Android WebView YouTube trailer playback.
 * Using `loadDataWithBaseURL(origin.baseUrl, ...)` with matching `origin` + `strict-origin-when-cross-origin`
 * resolves YouTube Error 153 ("Video player configuration error") caused by missing Referer/origin headers.
 */
enum class YouTubeEmbedOrigin(
    val baseUrl: String,
    val host: String,
    val referer: String
) {
    YOUTUBE_NOCOOKIE(
        baseUrl = "https://www.youtube-nocookie.com",
        host = "www.youtube-nocookie.com",
        referer = "https://www.youtube-nocookie.com/"
    ),
    YOUTUBE_STANDARD(
        baseUrl = "https://www.youtube.com",
        host = "www.youtube.com",
        referer = "https://www.youtube.com/"
    )
}

/**
 * Pure deterministic recovery state machine for YouTube Error 153 and embed-blocked playback.
 * Attempt 0 uses `youtube-nocookie.com` with valid origin + Referer.
 * On Error 153 or any embed-blocked playback failure, retries ONCE using `youtube.com`.
 * On a second failure, signals clean fallback to the next trailer key (if any) or external YouTube TV intent.
 */
data class YouTubeError153RecoveryState(
    val attempt: Int = 0,
    val origin: YouTubeEmbedOrigin = YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE,
    val lastErrorCode: Int? = null,
    val shouldFallbackToExternal: Boolean = false
) {
    val hasRetried: Boolean get() = attempt >= 1

    fun onPlaybackError(errorCode: Int): YouTubeError153RecoveryState {
        if (shouldFallbackToExternal) return this
        return if (attempt == 0) {
            val nextOrigin = if (origin == YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE) {
                YouTubeEmbedOrigin.YOUTUBE_STANDARD
            } else {
                YouTubeEmbedOrigin.YOUTUBE_NOCOOKIE
            }
            copy(
                attempt = 1,
                origin = nextOrigin,
                lastErrorCode = errorCode,
                shouldFallbackToExternal = false
            )
        } else {
            copy(
                attempt = attempt + 1,
                lastErrorCode = errorCode,
                shouldFallbackToExternal = true
            )
        }
    }
}

object YouTubeEmbedConfig {
    const val ERROR_PLAYER_CONFIG_153 = 153
    const val MAX_EMBED_RETRIES = 1
    private val VALID_ID_REGEX = Regex("^[A-Za-z0-9_-]{6,20}$")
    private val WATCH_PARAM_REGEX = Regex("[?&]v=([A-Za-z0-9_-]{6,20})")
    private val SHORT_URL_REGEX = Regex("(?:youtu\\.be/|/embed/|/shorts/)([A-Za-z0-9_-]{6,20})")

    val EMBED_BLOCKED_ERROR_CODES: Set<Int> = setOf(153, 150, 101, 100, 2, 5)

    fun sanitizeVideoId(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        if (VALID_ID_REGEX.matches(trimmed)) return trimmed
        WATCH_PARAM_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        SHORT_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let { return it }
        return trimmed.filter { it.isLetterOrDigit() || it == '_' || it == '-' }.take(20)
    }

    fun buildEmbedUrl(videoId: String, origin: YouTubeEmbedOrigin): String {
        val safeId = sanitizeVideoId(videoId)
        return "${origin.baseUrl}/embed/$safeId?autoplay=1&rel=0&playsinline=1&modestbranding=1&enablejsapi=1&iv_load_policy=3&origin=${origin.baseUrl}"
    }

    /**
     * Builds a self-contained HTML wrapper that loads the YouTube IFrame Player API with valid
     * `strict-origin-when-cross-origin` referrer policy, opaque black background, explicit 100%
     * viewport sizing (preventing zero-height audio-only frames on Android 14 TV WebView),
     * iframe media permissions, and a playback watchdog that triggers fallback if frames fail.
     */
    fun buildEmbedHtml(videoId: String, origin: YouTubeEmbedOrigin): String {
        val safeId = sanitizeVideoId(videoId)
        val originBase = origin.baseUrl
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
              <meta name="referrer" content="strict-origin-when-cross-origin" />
              <style>
                html, body {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background-color: #000000;
                  overflow: hidden;
                }
                #player {
                  position: fixed;
                  inset: 0;
                  width: 100vw;
                  height: 100vh;
                  background-color: #000000;
                }
                iframe {
                  display: block;
                  width: 100%;
                  height: 100%;
                  border: 0;
                  background-color: #000000;
                }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script>
                var _reportedError = false;
                var _playbackActive = false;
                function reportEmbedError(code) {
                  if (_reportedError) return;
                  _reportedError = true;
                  try {
                    if (window.VSeeTrakrYouTubeBridge && window.VSeeTrakrYouTubeBridge.onPlayerError) {
                      window.VSeeTrakrYouTubeBridge.onPlayerError(Number(code) || 153);
                    }
                  } catch (e) {}
                }
                function reportPlaybackStarted() {
                  if (_playbackActive) return;
                  _playbackActive = true;
                  try {
                    if (window.VSeeTrakrYouTubeBridge && window.VSeeTrakrYouTubeBridge.onPlaybackStarted) {
                      window.VSeeTrakrYouTubeBridge.onPlaybackStarted();
                    }
                  } catch (e) {}
                }
                var _watchdog = setTimeout(function() {
                  if (!_playbackActive && !_reportedError) {
                    reportEmbedError(153);
                  }
                }, 9000);

                var tag = document.createElement('script');
                tag.src = 'https://www.youtube.com/iframe_api';
                tag.onerror = function() { reportEmbedError(153); };
                var firstScriptTag = document.getElementsByTagName('script')[0];
                firstScriptTag.parentNode.insertBefore(tag, firstScriptTag);

                var player;
                function onYouTubeIframeAPIReady() {
                  try {
                    player = new YT.Player('player', {
                      width: '100%',
                      height: '100%',
                      host: '$originBase',
                      videoId: '$safeId',
                      playerVars: {
                        autoplay: 1,
                        playsinline: 1,
                        fs: 1,
                        rel: 0,
                        modestbranding: 1,
                        enablejsapi: 1,
                        iv_load_policy: 3,
                        origin: '$originBase'
                      },
                      events: {
                        onReady: function(event) {
                          try {
                            var iframe = event.target.getIframe && event.target.getIframe();
                            if (iframe) {
                              iframe.setAttribute('allow', 'autoplay; encrypted-media; fullscreen; picture-in-picture');
                              iframe.style.width = '100%';
                              iframe.style.height = '100%';
                            }
                            event.target.playVideo();
                          } catch (e) {}
                        },
                        onStateChange: function(event) {
                          var st = event && typeof event.data === 'number' ? event.data : -1;
                          if (st === 1 || st === 3 || st === 5) {
                            clearTimeout(_watchdog);
                            reportPlaybackStarted();
                          }
                        },
                        onError: function(event) {
                          clearTimeout(_watchdog);
                          reportEmbedError(event && event.data ? event.data : 153);
                        }
                      }
                    });
                  } catch (e) {
                    clearTimeout(_watchdog);
                    reportEmbedError(153);
                  }
                }
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}

private class YouTubePlayerJsBridge(
    private val mainHandler: Handler,
    private val onError: (Int) -> Unit,
    private val onStarted: () -> Unit = {}
) {
    @JavascriptInterface
    fun onPlayerError(code: Int) {
        mainHandler.post { onError(code) }
    }

    @JavascriptInterface
    fun onPlaybackStarted() {
        mainHandler.post { onStarted() }
    }
}

/**
 * Configures an Android TV WebView for hardware-accelerated YouTube IFrame trailer playback
 * with opaque black backing, full MATCH_PARENT layout params, custom video chrome client
 * (suppressing broken gray default video posters and handling fullscreen surface requests),
 * and valid origin/Referer headers for Error 153 recovery.
 */
@SuppressLint("SetJavaScriptEnabled")
fun configureAndLoadYouTubeTrailerWebView(
    webView: WebView,
    videoId: String,
    origin: YouTubeEmbedOrigin,
    onPlaybackError: (Int) -> Unit,
    onPlaybackStarted: () -> Unit = {}
) {
    val safeId = YouTubeEmbedConfig.sanitizeVideoId(videoId)
    if (safeId.isBlank()) {
        onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
        return
    }
    val mainHandler = Handler(Looper.getMainLooper())
    webView.layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT
    )
    webView.setBackgroundColor(AndroidColor.BLACK)
    webView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    webView.isFocusable = true
    webView.isFocusableInTouchMode = true
    webView.isVerticalScrollBarEnabled = false
    webView.isHorizontalScrollBarEnabled = false

    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
        useWideViewPort = true
        loadWithOverviewMode = true
        allowContentAccess = true
        cacheMode = WebSettings.LOAD_DEFAULT
        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
        javaScriptCanOpenWindowsAutomatically = false
        val currentUa = userAgentString.orEmpty()
        if (currentUa.contains("; wv)")) {
            userAgentString = currentUa.replace("; wv)", ")")
        }
    }
    webView.removeJavascriptInterface("VSeeTrakrYouTubeBridge")
    webView.addJavascriptInterface(
        YouTubePlayerJsBridge(
            mainHandler = mainHandler,
            onError = onPlaybackError,
            onStarted = onPlaybackStarted
        ),
        "VSeeTrakrYouTubeBridge"
    )
    webView.webChromeClient = object : WebChromeClient() {
        private var customView: View? = null
        private var customViewCallback: CustomViewCallback? = null

        override fun getDefaultVideoPoster(): Bitmap {
            return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
                eraseColor(AndroidColor.BLACK)
            }
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
            customView?.let { webView.removeView(it) }
            customView = view
            customViewCallback = callback
            if (view != null) {
                view.setBackgroundColor(AndroidColor.BLACK)
                webView.addView(
                    view,
                    ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
            }
        }

        override fun onHideCustomView() {
            customView?.let { webView.removeView(it) }
            customView = null
            customViewCallback?.onCustomViewHidden()
            customViewCallback = null
        }
    }
    webView.webViewClient = object : WebViewClient() {
        override fun onReceivedError(
            view: WebView?,
            request: WebResourceRequest?,
            error: WebResourceError?
        ) {
            super.onReceivedError(view, request, error)
            val url = request?.url?.toString().orEmpty()
            if (request?.isForMainFrame == true || url.contains("youtube", ignoreCase = true)) {
                mainHandler.post { onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153) }
            }
        }

        override fun onReceivedHttpError(
            view: WebView?,
            request: WebResourceRequest?,
            errorResponse: WebResourceResponse?
        ) {
            super.onReceivedHttpError(view, request, errorResponse)
            val status = errorResponse?.statusCode ?: 0
            val url = request?.url?.toString().orEmpty()
            if ((status == 400 || status == 403 || status == 404) &&
                (request?.isForMainFrame == true || url.contains("/embed/", ignoreCase = true))
            ) {
                mainHandler.post { onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153) }
            }
        }
    }
    webView.onResume()
    webView.resumeTimers()
    val html = YouTubeEmbedConfig.buildEmbedHtml(safeId, origin)
    webView.loadDataWithBaseURL(origin.baseUrl, html, "text/html", "UTF-8", null)
}

/**
 * Cleanly stops playback and releases Chromium hardware video decoders when a trailer modal
 * closes or switches titles so re-entering trailers across Movies & TV never stalls into an
 * audio-only black screen on Android 14 TV hardware (e.g., vSeeBox V6 Plus).
 */
fun releaseYouTubeTrailerWebView(webView: WebView) {
    runCatching {
        webView.onPause()
        webView.stopLoading()
        webView.removeJavascriptInterface("VSeeTrakrYouTubeBridge")
        webView.webChromeClient = WebChromeClient()
        webView.webViewClient = WebViewClient()
        webView.loadUrl("about:blank")
        webView.clearHistory()
        webView.removeAllViews()
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
    }
}
