package com.example.ui.components

import android.annotation.SuppressLint
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.BorderStroke
import com.example.data.network.YouTubeSessionManager
import com.example.ui.theme.SwaraGlassBorder
import com.example.ui.theme.SwaraGlassBorderBright
import com.example.ui.theme.SwaraMonoFont
import com.example.ui.theme.SwaraSheetBackground
import com.example.ui.theme.SwaraTextPrimary
import com.example.ui.theme.SwaraTextSecondary
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure-Kotlin state guard mirroring the WebView JS bridge logic so unit tests can verify
 * bounded auto-resume, cooldown, debounce, and user-pause precedence without a browser.
 */
class WebPlayerPlaybackGuard(
    private val maxAutoResumeAttempts: Int = DEFAULT_MAX_AUTO_RESUME_ATTEMPTS,
    private val autoResumeCooldownMs: Long = DEFAULT_AUTO_RESUME_COOLDOWN_MS,
) {
    var userPaused: Boolean = false
        private set

    var autoResumeAttempts: Int = 0
        private set

    var lastAutoResumeAtMs: Long = -1L
        private set

    fun onUserPause() {
        userPaused = true
    }

    fun onUserPlay() {
        userPaused = false
        autoResumeAttempts = 0
        lastAutoResumeAtMs = -1L
    }

    fun onTrackEnded() {
        userPaused = true
    }

    fun onStablePlaying() {
        userPaused = false
        autoResumeAttempts = 0
    }

    /**
     * Evaluates an unexpected HTML5 pause event.
     * Returns true if auto-resume should be attempted (and pause UI notification held briefly),
     * or false if the paused state should be emitted immediately to the UI.
     */
    fun shouldAttemptAutoResume(
        isEnded: Boolean,
        currentTimeSec: Double,
        nowMs: Long,
    ): Boolean {
        if (userPaused || isEnded || currentTimeSec <= 0.2) return false
        if (autoResumeAttempts >= maxAutoResumeAttempts) return false
        if (lastAutoResumeAtMs >= 0L && (nowMs - lastAutoResumeAtMs) < autoResumeCooldownMs) {
            return false
        }
        autoResumeAttempts++
        lastAutoResumeAtMs = nowMs
        return true
    }

    companion object {
        const val DEFAULT_MAX_AUTO_RESUME_ATTEMPTS = 3
        const val DEFAULT_AUTO_RESUME_COOLDOWN_MS = 650L
    }
}

interface EmbeddedYouTubeListener {
    fun onStateChanged(isPlaying: Boolean, isBuffering: Boolean)
    fun onProgress(positionMs: Long, durationMs: Long)
    fun onEnded()
    fun onNeedsInteraction(message: String)
    fun onError(errorCode: Int, message: String)
}

/**
 * Controls a persistent YouTube Mobile Watch-Page WebView (https://m.youtube.com/watch?v=...).
 * Loading the full watch page avoids iframe Error 101/150 on copyrighted/label music videos
 * and supplies genuine HTTPS origin, Referer, cookies, and browser player context.
 */
class EmbeddedYouTubeController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var pendingVideoId: String? = null
    private var activeVideoId: String? = null

    @Volatile
    var listener: EmbeddedYouTubeListener? = null

    fun attach(view: WebView) {
        webView = view
        val pending = pendingVideoId
        if (pending != null) {
            loadVideoOnWebView(view, pending)
        }
    }

    fun detach() {
        webView?.let { wv ->
            runCatching {
                wv.stopLoading()
                wv.removeJavascriptInterface("SwaraBridge")
                wv.destroy()
            }
        }
        webView = null
        activeVideoId = null
    }

    fun handleRendererCrash(crashedView: WebView?) {
        if (crashedView != null && crashedView === webView) {
            webView = null
        }
        crashedView?.let { wv ->
            runCatching {
                wv.removeJavascriptInterface("SwaraBridge")
                wv.destroy()
            }
        }
        listener?.onError(-2, "Web Player renderer restarted — tap Show Player or retry track.")
    }

    fun loadAndPlay(rawVideoId: String) {
        val safeId = sanitizeVideoId(rawVideoId) ?: run {
            listener?.onError(-1, "Invalid YouTube video ID for Web Player.")
            return
        }
        mainHandler.post {
            pendingVideoId = safeId
            val wv = webView ?: return@post
            loadVideoOnWebView(wv, safeId)
        }
    }

    fun reload() {
        mainHandler.post {
            val wv = webView ?: return@post
            val id = activeVideoId ?: pendingVideoId
            if (id != null) {
                loadVideoOnWebView(wv, id)
            } else {
                wv.reload()
            }
        }
    }

    private fun loadVideoOnWebView(view: WebView, safeId: String) {
        activeVideoId = safeId
        val targetUrl = "https://m.youtube.com/watch?v=$safeId&autoplay=1"
        view.loadUrl(targetUrl, mapOf("Referer" to "https://m.youtube.com/"))
    }

    fun play() {
        evalJsOnAllowedHost("if (window.swaraPlay) window.swaraPlay();")
    }

    fun pause() {
        evalJsOnAllowedHost("if (window.swaraPause) window.swaraPause();")
    }

    fun onExpandedChanged(isExpanded: Boolean) {
        if (!isExpanded) {
            // Gently keep audio flowing after modal chrome closes without reloading the watch page
            mainHandler.postDelayed({
                val wv = webView ?: return@postDelayed
                if (isWatchHost(wv.url)) {
                    wv.evaluateJavascript("if (window.swaraEnsurePlayingIfActive) window.swaraEnsurePlayingIfActive();", null)
                }
            }, 140L)
        }
    }

    fun stop() {
        pendingVideoId = null
        activeVideoId = null
        mainHandler.post {
            val wv = webView ?: return@post
            if (isWatchHost(wv.url)) {
                wv.evaluateJavascript("if (window.swaraStop) window.swaraStop();", null)
            }
            wv.loadUrl("about:blank")
        }
    }

    fun seekTo(positionMs: Long) {
        val seconds = (positionMs.coerceAtLeast(0L)) / 1000.0
        evalJsOnAllowedHost("if (window.swaraSeek) window.swaraSeek($seconds);")
    }

    fun setVolume(volume: Float) {
        val safeVol = volume.coerceIn(0f, 1f)
        evalJsOnAllowedHost("if (window.swaraSetVolume) window.swaraSetVolume($safeVol);")
    }

    fun injectWatchHookIfAllowed(view: WebView?) {
        if (view == null || !isWatchHost(view.url)) return
        view.evaluateJavascript(WATCH_PLAYER_BRIDGE_JS, null)
    }

    private fun evalJsOnAllowedHost(script: String) {
        mainHandler.post {
            val wv = webView ?: return@post
            if (isWatchHost(wv.url)) {
                wv.evaluateJavascript(script, null)
            }
        }
    }

    inner class JsBridge {
        @JavascriptInterface
        fun onState(isPlaying: Boolean, isBuffering: Boolean) {
            mainHandler.post {
                listener?.onStateChanged(isPlaying = isPlaying, isBuffering = isBuffering)
            }
        }

        @JavascriptInterface
        fun onProgress(currentSec: Double, durationSec: Double) {
            mainHandler.post {
                val posMs = (currentSec * 1000.0).toLong().coerceAtLeast(0L)
                val durMs = (durationSec * 1000.0).toLong().coerceAtLeast(0L)
                listener?.onProgress(posMs, durMs)
            }
        }

        @JavascriptInterface
        fun onEnded() {
            mainHandler.post {
                listener?.onStateChanged(isPlaying = false, isBuffering = false)
                listener?.onEnded()
            }
        }

        @JavascriptInterface
        fun onNeedsInteraction(reason: String) {
            mainHandler.post {
                listener?.onNeedsInteraction(reason)
            }
        }

        @JavascriptInterface
        fun onError(code: Int, message: String) {
            mainHandler.post {
                listener?.onError(code, message)
            }
        }
    }

    private fun sanitizeVideoId(raw: String): String? {
        val cleaned = raw.trim()
        return if (SAFE_VIDEO_ID_REGEX.matches(cleaned)) cleaned else null
    }

    companion object {
        private val SAFE_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{6,20}$")

        fun isSoftwareEmulator(): Boolean {
            val fp = Build.FINGERPRINT.orEmpty()
            val model = Build.MODEL.orEmpty()
            val hardware = Build.HARDWARE.orEmpty()
            val product = Build.PRODUCT.orEmpty()
            return fp.startsWith("generic") ||
                fp.contains("emu", ignoreCase = true) ||
                model.contains("Emulator", ignoreCase = true) ||
                model.contains("sdk_gphone", ignoreCase = true) ||
                hardware.contains("ranchu", ignoreCase = true) ||
                hardware.contains("goldfish", ignoreCase = true) ||
                product.contains("sdk_gphone", ignoreCase = true) ||
                product.contains("emulator", ignoreCase = true)
        }

        private val WATCH_HOSTS = setOf(
            "m.youtube.com",
            "music.youtube.com",
            "www.youtube.com",
        )

        private val ALLOWED_NAV_HOSTS = setOf(
            "m.youtube.com",
            "music.youtube.com",
            "www.youtube.com",
            "youtu.be",
            "accounts.google.com",
            "consent.youtube.com",
            "consent.google.com",
            "myaccount.google.com",
        )

        fun isWatchHost(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val host = runCatching { Uri.parse(url).host?.lowercase() }.getOrNull() ?: return false
            return host in WATCH_HOSTS
        }

        fun isAllowedNavigation(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            if (url == "about:blank") return true
            val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
            if (uri.scheme?.lowercase() != "https") return false
            val host = uri.host?.lowercase() ?: return false
            return host in ALLOWED_NAV_HOSTS ||
                host.endsWith(".youtube.com") ||
                host.endsWith(".googlevideo.com") ||
                host.endsWith(".google.com")
        }

        private val WATCH_PLAYER_BRIDGE_JS = """
            (function() {
                if (window.__swaraHooked) {
                    if (window.swaraEnsurePlayingIfActive) window.swaraEnsurePlayingIfActive();
                    return;
                }
                window.__swaraHooked = true;
                window.__swaraUserPaused = false;
                var boundVideo = null;
                var endedSent = false;
                var interactionNotified = false;
                var lastPromptCheck = 0;
                var autoResumeAttempts = 0;
                var lastAutoResumeAt = 0;
                var MAX_AUTO_RESUME = 3;
                var AUTO_RESUME_COOLDOWN_MS = 650;
                var PAUSE_REPORT_DEBOUNCE_MS = 350;
                var STABLE_PLAY_RESET_MS = 2000;
                var pendingPauseTimer = null;
                var pendingResumeTimer = null;
                var stablePlayTimer = null;

                function clearRecoveryTimers() {
                    if (pendingPauseTimer) { clearTimeout(pendingPauseTimer); pendingPauseTimer = null; }
                    if (pendingResumeTimer) { clearTimeout(pendingResumeTimer); pendingResumeTimer = null; }
                }

                function clearStableTimer() {
                    if (stablePlayTimer) { clearTimeout(stablePlayTimer); stablePlayTimer = null; }
                }

                function disableAutoplay() {
                    try {
                        var toggle = document.querySelector('button[aria-label*="Autoplay" i][aria-pressed="true"], .ytm-autonav-toggle-button-container[aria-pressed="true"]');
                        if (toggle) toggle.click();
                    } catch (e) {}
                }

                function detectPrompt() {
                    var now = Date.now();
                    if (now - lastPromptCheck < 1500) return;
                    lastPromptCheck = now;
                    try {
                        var txt = (document.body && document.body.innerText) ? document.body.innerText : '';
                        if (txt.indexOf("confirm you're not a bot") !== -1 || txt.indexOf("not a bot") !== -1) {
                            if (!interactionNotified) {
                                interactionNotified = true;
                                SwaraBridge.onNeedsInteraction("YouTube needs separate bot verification. Swara login doesn't carry over to YouTube Web.");
                            }
                        } else if (txt.indexOf("Before you continue") !== -1 && txt.indexOf("Accept") !== -1) {
                            if (!interactionNotified) {
                                interactionNotified = true;
                                SwaraBridge.onNeedsInteraction("Accept YouTube prompt — tap Show Player.");
                            }
                        }
                    } catch (e) {}
                }

                function tryPlay(video, isUserAction) {
                    if (!video) return;
                    if (isUserAction) {
                        window.__swaraUserPaused = false;
                        autoResumeAttempts = 0;
                        lastAutoResumeAt = 0;
                    }
                    try {
                        video.muted = false;
                        var p = video.play();
                        if (p && typeof p.catch === 'function') {
                            p.catch(function(err) {
                                var name = (err && err.name) ? err.name : '';
                                if (name === 'NotAllowedError' && !interactionNotified) {
                                    interactionNotified = true;
                                    SwaraBridge.onNeedsInteraction("Tap Play inside Web Player to start audio.");
                                }
                            });
                        }
                    } catch (e) {}
                }

                function bindVideo(video) {
                    if (!video || video === boundVideo) return;
                    boundVideo = video;
                    endedSent = false;
                    autoResumeAttempts = 0;
                    lastAutoResumeAt = 0;
                    clearRecoveryTimers();
                    clearStableTimer();
                    window.__swaraUserPaused = false;
                    video.setAttribute('playsinline', '');
                    video.setAttribute('webkit-playsinline', '');

                    video.addEventListener('playing', function() {
                        endedSent = false;
                        interactionNotified = false;
                        window.__swaraUserPaused = false;
                        clearRecoveryTimers();
                        clearStableTimer();
                        stablePlayTimer = setTimeout(function() {
                            if (!video.paused && !endedSent) {
                                autoResumeAttempts = 0;
                            }
                        }, STABLE_PLAY_RESET_MS);
                        SwaraBridge.onState(true, false);
                    });
                    video.addEventListener('play', function() {
                        window.__swaraUserPaused = false;
                        clearRecoveryTimers();
                        SwaraBridge.onState(true, video.readyState < 3);
                    });
                    video.addEventListener('pause', function() {
                        clearStableTimer();
                        if (endedSent || video.ended) return;

                        if (window.__swaraUserPaused) {
                            clearRecoveryTimers();
                            SwaraBridge.onState(false, false);
                            return;
                        }

                        var now = Date.now();
                        var canRetry = video.currentTime > 0.2 &&
                            autoResumeAttempts < MAX_AUTO_RESUME &&
                            (lastAutoResumeAt === 0 || (now - lastAutoResumeAt) >= AUTO_RESUME_COOLDOWN_MS);

                        if (canRetry) {
                            autoResumeAttempts++;
                            lastAutoResumeAt = now;
                            clearRecoveryTimers();
                            // Delay emitting paused state slightly so successful silent recovery causes zero UI flicker
                            pendingResumeTimer = setTimeout(function() {
                                pendingResumeTimer = null;
                                if (!window.__swaraUserPaused && !endedSent && video.paused) {
                                    tryPlay(video, false);
                                }
                            }, 160);
                            pendingPauseTimer = setTimeout(function() {
                                pendingPauseTimer = null;
                                if (!endedSent && video.paused) {
                                    SwaraBridge.onState(false, false);
                                }
                            }, PAUSE_REPORT_DEBOUNCE_MS);
                        } else {
                            clearRecoveryTimers();
                            SwaraBridge.onState(false, false);
                        }
                    });
                    video.addEventListener('waiting', function() {
                        SwaraBridge.onState(!video.paused, true);
                    });
                    video.addEventListener('ended', function() {
                        if (!endedSent) {
                            endedSent = true;
                            window.__swaraUserPaused = true;
                            clearRecoveryTimers();
                            clearStableTimer();
                            video.pause();
                            SwaraBridge.onEnded();
                        }
                    });
                    video.addEventListener('timeupdate', function() {
                        if (video.duration > 0 && !endedSent && !video.paused) {
                            SwaraBridge.onProgress(video.currentTime || 0, video.duration || 0);
                        }
                    });
                    video.addEventListener('error', function() {
                        clearRecoveryTimers();
                        SwaraBridge.onNeedsInteraction("Stream blocked in Web Player — tap Show Player.");
                    });

                    disableAutoplay();
                    tryPlay(video, true);
                }

                // Prevent mobile YouTube visibility/pagehide listeners from forcing a pause when hidden behind UI
                try {
                    Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                    Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                    var blockVisibility = function(ev) {
                        try { ev.stopImmediatePropagation(); } catch (e) {}
                    };
                    document.addEventListener('visibilitychange', blockVisibility, true);
                    document.addEventListener('webkitvisibilitychange', blockVisibility, true);
                    window.addEventListener('pagehide', blockVisibility, true);
                } catch (e) {}

                window.swaraEnsurePlayingIfActive = function() {
                    if (window.__swaraUserPaused || endedSent) return;
                    var v = document.querySelector('video');
                    if (v) {
                        if (v !== boundVideo) {
                            bindVideo(v);
                        } else if (v.paused && !v.ended) {
                            tryPlay(v, false);
                        }
                    }
                };
                window.swaraTryPlay = function() {
                    var v = document.querySelector('video');
                    if (v) {
                        bindVideo(v);
                        tryPlay(v, true);
                    }
                };
                window.swaraPlay = function() {
                    clearRecoveryTimers();
                    window.__swaraUserPaused = false;
                    autoResumeAttempts = 0;
                    lastAutoResumeAt = 0;
                    var v = document.querySelector('video');
                    if (v) tryPlay(v, true);
                };
                window.swaraPause = function() {
                    clearRecoveryTimers();
                    clearStableTimer();
                    window.__swaraUserPaused = true;
                    var v = document.querySelector('video');
                    if (v) v.pause();
                    SwaraBridge.onState(false, false);
                };
                window.swaraStop = function() {
                    clearRecoveryTimers();
                    clearStableTimer();
                    window.__swaraUserPaused = true;
                    var v = document.querySelector('video');
                    if (v) {
                        try { v.pause(); v.currentTime = 0; } catch (e) {}
                    }
                    SwaraBridge.onState(false, false);
                };
                window.swaraSeek = function(seconds) {
                    var v = document.querySelector('video');
                    if (v && isFinite(seconds)) {
                        try { v.currentTime = seconds; } catch (e) {}
                    }
                };
                window.swaraSetVolume = function(vol) {
                    var v = document.querySelector('video');
                    if (v && isFinite(vol)) {
                        try {
                            v.volume = Math.max(0, Math.min(1, vol));
                            v.muted = (vol <= 0.001);
                        } catch (e) {}
                    }
                };

                setInterval(function() {
                    var v = document.querySelector('video');
                    if (v) {
                        if (v !== boundVideo) bindVideo(v);
                        if (v.duration > 0 && !endedSent && !v.paused) {
                            SwaraBridge.onProgress(v.currentTime || 0, v.duration || 0);
                        }
                        if (v.paused && !window.__swaraUserPaused) detectPrompt();
                    } else {
                        detectPrompt();
                    }
                }, 500);
            })();
        """.trimIndent()
    }
}

/**
 * Single persistent WebView host keeping the watch-page HTML5 player at a constant full-size
 * viewport behind the opaque Swara UI when collapsed, and raised above the UI when expanded.
 * Opening or closing the modal (X) never resizes, translates, or drops alpha on the WebView,
 * preventing Chromium/YouTube visibility pauses and play/pause loops.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun EmbeddedYouTubeWebViewHost(
    controller: EmbeddedYouTubeController,
    isActive: Boolean,
    isExpanded: Boolean,
    showConnectYouTubeBanner: Boolean = false,
    onConnectYouTube: () -> Unit = {},
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!isActive) return

    val touchAllowed = remember { AtomicBoolean(isExpanded) }
    LaunchedEffect(isExpanded) {
        touchAllowed.set(isExpanded)
        controller.onExpandedChanged(isExpanded)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.detach()
        }
    }

    // Constant full-size container anchored at (0, 0) behind UI when collapsed (via zIndex in parent).
    // Header chrome is overlaid as a sibling so toggling isExpanded causes ZERO WebView re-measure.
    Box(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (isExpanded) {
                    Modifier.background(SwaraSheetBackground)
                } else {
                    Modifier
                }
            ),
    ) {
        // Stable WebView slot: exact same bounds, scale, alpha, and layerType whether open or closed
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 60.dp),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val useSoftwareLayer = EmbeddedYouTubeController.isSoftwareEmulator()
                    WebView(context).apply {
                        setLayerType(
                            if (useSoftwareLayer) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_HARDWARE,
                            null,
                        )
                        isFocusable = isExpanded
                        isFocusableInTouchMode = isExpanded
                        importantForAccessibility = if (isExpanded) {
                            View.IMPORTANT_FOR_ACCESSIBILITY_YES
                        } else {
                            View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                        }
                        setOnTouchListener { _, _ -> !touchAllowed.get() }
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            mediaPlaybackRequiresUserGesture = false
                            cacheMode = WebSettings.LOAD_DEFAULT
                            userAgentString =
                                "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
                        }
                        runCatching {
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        }
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): Boolean {
                                val url = request?.url?.toString()
                                return !EmbeddedYouTubeController.isAllowedNavigation(url)
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                controller.injectWatchHookIfAllowed(view)
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                controller.handleRendererCrash(view)
                                return true
                            }
                        }
                        addJavascriptInterface(controller.JsBridge(), "SwaraBridge")
                        controller.attach(this)
                    }
                },
                update = { view ->
                    // Update interactivity only — never change layout, visibility, or layer type
                    touchAllowed.set(isExpanded)
                    view.isFocusable = isExpanded
                    view.isFocusableInTouchMode = isExpanded
                    view.importantForAccessibility = if (isExpanded) {
                        View.IMPORTANT_FOR_ACCESSIBILITY_YES
                    } else {
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    }
                    if (!isExpanded) {
                        view.clearFocus()
                    }
                },
            )
        }

        // Sibling modal chrome overlay — adding/removing this never resizes or moves the WebView
        if (isExpanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(SwaraSheetBackground)
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Live Web Player",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SwaraTextPrimary,
                        )
                        Text(
                            text = "Tutup (X) untuk lanjut dengar di latar belakang",
                            style = MaterialTheme.typography.bodySmall,
                            color = SwaraTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = controller::reload,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reload_web_player_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Reload Web Player",
                                tint = SwaraTextPrimary,
                            )
                        }
                        IconButton(
                            onClick = onCollapse,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("close_web_player_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Hide Web Player",
                                tint = SwaraTextPrimary,
                            )
                        }
                    }
                }

                if (showConnectYouTubeBanner) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, SwaraGlassBorderBright, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Swara login (Firebase) terpisah dari cookie YouTube Web. Hubungkan YouTube sekali jika diminta verifikasi.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SwaraTextSecondary,
                            modifier = Modifier.weight(1f),
                        )
                        GlassPillButton(
                            text = "Connect YouTube",
                            onClick = onConnectYouTube,
                            modifier = Modifier.testTag("web_player_connect_youtube_button"),
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(SwaraGlassBorder),
                )
            }
        }
    }
}

/**
 * Optional HTTPS Google/YouTube Sign-In modal WebView so users can authenticate their own
 * browser session to bypass bot checks on InnerTube/NewPipe requests.
 * Cookies stay strictly inside Android's native CookieManager. No JS bridge is attached.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeSignInDialog(
    sessionManager: YouTubeSessionManager,
    firebaseEmail: String? = null,
    onEmailCopied: (String) -> Unit = {},
    onSignedIn: () -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    var statusText by remember {
        mutableStateOf("Masuk ke Google/YouTube sekali untuk mengurangi verifikasi bot")
    }
    var hasFinishedCallback by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        runCatching { CookieManager.getInstance().setAcceptCookie(true) }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 28.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(SwaraSheetBackground)
                .border(1.dp, SwaraGlassBorderBright, RoundedCornerShape(26.dp)),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Sign in to YouTube",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = SwaraTextPrimary,
                        )
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = SwaraTextSecondary,
                        )
                    }

                    IconButton(
                        onClick = {
                            sessionManager.refreshSessionState()
                            onDismiss()
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("close_yt_signin_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close sign in",
                            tint = SwaraTextPrimary,
                        )
                    }
                }

                // Clear, honest explanation + 1-tap email copy when signed in via Firebase
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = Color.White.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, SwaraGlassBorder),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Google memisahkan token login Firebase dari cookie sesi YouTube Web, sehingga login tidak bisa otomatis disalin.",
                            style = MaterialTheme.typography.labelSmall,
                            color = SwaraTextSecondary,
                        )
                        if (!firebaseEmail.isNullOrBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = firebaseEmail,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = SwaraMonoFont,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    color = SwaraTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(firebaseEmail))
                                        onEmailCopied(firebaseEmail)
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("copy_firebase_email_yt_signin"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Salin email Firebase",
                                        tint = SwaraTextPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { context ->
                        WebView(context).apply {
                            if (EmbeddedYouTubeController.isSoftwareEmulator()) {
                                setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                            }
                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                userAgentString =
                                    "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
                            }
                            runCatching {
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            }
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    val signedInNow = sessionManager.refreshSessionState()
                                    val lowerHost = url
                                        ?.let { runCatching { Uri.parse(it).host.orEmpty() }.getOrDefault("") }
                                        .orEmpty()
                                        .lowercase()
                                    val reachedYouTube = lowerHost == "music.youtube.com" ||
                                        lowerHost == "www.youtube.com" ||
                                        lowerHost == "m.youtube.com" ||
                                        lowerHost == "youtube.com"
                                    if (signedInNow && reachedYouTube && !hasFinishedCallback) {
                                        hasFinishedCallback = true
                                        statusText = "Sesi YouTube terverifikasi!"
                                        onSignedIn()
                                    }
                                }

                                override fun onRenderProcessGone(
                                    view: WebView?,
                                    detail: RenderProcessGoneDetail?
                                ): Boolean {
                                    runCatching { view?.destroy() }
                                    onDismiss()
                                    return true
                                }
                            }
                            loadUrl(
                                "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com"
                            )
                        }
                    },
                    onRelease = { view ->
                        runCatching {
                            view.stopLoading()
                            view.destroy()
                        }
                    }
                )
            }
        }
    }
}
