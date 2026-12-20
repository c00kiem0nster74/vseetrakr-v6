package com.example.ember.ui

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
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
 * On a second failure, signals clean fallback to the external YouTube TV / YouTube app intent.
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
     * `strict-origin-when-cross-origin` referrer policy and explicit `origin` matching `baseUrl`,
     * reporting Error 153 / 150 / 101 / etc. directly to Android via `VSeeTrakrYouTubeBridge`.
     */
    fun buildEmbedHtml(videoId: String, origin: YouTubeEmbedOrigin): String {
        val safeId = sanitizeVideoId(videoId)
        val originBase = origin.baseUrl
        return """
            <!DOCTYPE html>
            <html>
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0" />
              <meta name="referrer" content="strict-origin-when-cross-origin" />
              <style>
                html, body, #player {
                  margin: 0;
                  padding: 0;
                  width: 100%;
                  height: 100%;
                  background-color: #000000;
                  overflow: hidden;
                }
                iframe {
                  width: 100%;
                  height: 100%;
                  border: 0;
                }
              </style>
            </head>
            <body>
              <div id="player"></div>
              <script>
                var _reportedError = false;
                function reportEmbedError(code) {
                  if (_reportedError) return;
                  _reportedError = true;
                  try {
                    if (window.VSeeTrakrYouTubeBridge && window.VSeeTrakrYouTubeBridge.onPlayerError) {
                      window.VSeeTrakrYouTubeBridge.onPlayerError(Number(code) || 153);
                    }
                  } catch (e) {}
                }
                var tag = document.createElement('script');
                tag.src = 'https://www.youtube.com/iframe_api';
                tag.onerror = function() { reportEmbedError(153); };
                var firstScriptTag = document.getElementsByTagName('script')[0];
                firstScriptTag.parentNode.insertBefore(tag, firstScriptTag);

                var player;
                function onYouTubeIframeAPIReady() {
                  try {
                    player = new YT.Player('player', {
                      host: '$originBase',
                      videoId: '$safeId',
                      playerVars: {
                        autoplay: 1,
                        playsinline: 1,
                        rel: 0,
                        modestbranding: 1,
                        enablejsapi: 1,
                        iv_load_policy: 3,
                        origin: '$originBase'
                      },
                      events: {
                        onReady: function(event) {
                          try { event.target.playVideo(); } catch (e) {}
                        },
                        onError: function(event) {
                          reportEmbedError(event && event.data ? event.data : 153);
                        }
                      }
                    });
                  } catch (e) {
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
    private val onError: (Int) -> Unit
) {
    @JavascriptInterface
    fun onPlayerError(code: Int) {
        mainHandler.post { onError(code) }
    }
}

/**
 * Configures an Android TV WebView for compliant YouTube IFrame trailer playback with valid
 * origin/Referer headers and automatic JS + WebView error hooks for Error 153 recovery.
 */
@SuppressLint("SetJavaScriptEnabled")
fun configureAndLoadYouTubeTrailerWebView(
    webView: WebView,
    videoId: String,
    origin: YouTubeEmbedOrigin,
    onPlaybackError: (Int) -> Unit
) {
    val safeId = YouTubeEmbedConfig.sanitizeVideoId(videoId)
    if (safeId.isBlank()) {
        onPlaybackError(YouTubeEmbedConfig.ERROR_PLAYER_CONFIG_153)
        return
    }
    val mainHandler = Handler(Looper.getMainLooper())
    webView.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        mediaPlaybackRequiresUserGesture = false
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
        YouTubePlayerJsBridge(mainHandler = mainHandler, onError = onPlaybackError),
        "VSeeTrakrYouTubeBridge"
    )
    webView.webChromeClient = WebChromeClient()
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
    val html = YouTubeEmbedConfig.buildEmbedHtml(safeId, origin)
    webView.loadDataWithBaseURL(origin.baseUrl, html, "text/html", "UTF-8", null)
}
