package dev.aura.music.auth

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.webkit.*
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.lifecycleScope
import dev.aura.music.AuraApp
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import moe.rukamori.archivetune.innertube.utils.hasCompleteYouTubeLoginCookies
import org.json.JSONArray
import org.json.JSONObject

/**
 * Google owns the sign-in form. Session extraction is restricted to actual YouTube content pages.
 */
class YouTubeLoginActivity : ComponentActivity() {
    private lateinit var browser: WebView
    private lateinit var status: TextView
    private lateinit var pageProgress: ProgressBar
    private lateinit var finishButton: Button
    private var pageWatchdog: Job? = null
    private var contextProbe: Job? = null
    private var connectJob: Job? = null
    private var attemptedCookieFingerprint: Int? = null
    private var verifying = false
    private var verificationFailed = false
    private var closed = false
    private val graph
        get() = (application as AuraApp).graph

    private val musicUrl = "https://music.youtube.com/"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
        val root =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(16), dp(12), dp(12))
                setBackgroundColor(Color.BLACK)
                fitsSystemWindows = true
            }
        status =
            TextView(this).apply {
                setTextColor(Color.WHITE)
                text =
                    "Sign in with Google. Aura will verify your account when you return to YouTube Music."
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setTextIsSelectable(true)
            }
        finishButton =
            Button(this).apply {
                text = "Connect this YouTube account"
                setOnClickListener { completeSignIn() }
            }
        val recovery = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val openMusic =
            Button(this).apply {
                text = "Open YouTube Music"
                setOnClickListener {
                    if (!verifying) {
                        browser.stopLoading()
                        browser.loadUrl(musicUrl)
                    }
                }
            }
        val retry =
            Button(this).apply {
                text = "Retry page"
                setOnClickListener {
                    if (!verifying) {
                        attemptedCookieFingerprint = null
                        browser.reload()
                    }
                }
            }
        recovery.addView(openMusic, LinearLayout.LayoutParams(0, -2, 1f))
        recovery.addView(retry, LinearLayout.LayoutParams(0, -2, 1f))
        val cancel =
            Button(this).apply {
                text = "Cancel"
                setOnClickListener { finish() }
            }
        pageProgress =
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        browser =
            WebView(this).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                CookieManager.getInstance().setAcceptCookie(true)
                // Only this restricted sign-in view accepts the Google -> YouTube cross-site
                // handoff.
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webChromeClient =
                    object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) {
                            pageProgress.progress = newProgress
                            pageProgress.visibility =
                                if (newProgress >= 100) android.view.View.GONE
                                else android.view.View.VISIBLE
                        }
                    }
                webViewClient =
                    object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest,
                        ): Boolean {
                            if (
                                !request.isForMainFrame ||
                                    AccountSessionRules.allowedLoginPage(request.url.toString())
                            )
                                return false
                            if (!verifying)
                                status.text =
                                    "This sign-in step opened an unsupported address. If you've finished signing in, tap Open YouTube Music, then Connect."
                            return true
                        }

                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            pageWatchdog?.cancel()
                            if (!verifying && !verificationFailed)
                                status.text = "Loading sign-in page…"
                            pageWatchdog = lifecycleScope.launch {
                                delay(25_000)
                                if (!closed && !verifying) {
                                    status.text =
                                        "This page is taking too long. If Google has accepted your sign-in, tap Open YouTube Music. Otherwise tap Retry page."
                                    pageProgress.visibility = android.view.View.GONE
                                }
                            }
                            probeForSession()
                        }

                        override fun onPageCommitVisible(view: WebView, url: String?) {
                            probeForSession()
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView,
                            url: String?,
                            isReload: Boolean,
                        ) {
                            probeForSession()
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            pageWatchdog?.cancel()
                            if (!verifying && !verificationFailed)
                                status.text =
                                    if (url != null && AccountSessionRules.isYouTubePage(url))
                                        "Checking for your signed-in YouTube session…"
                                    else
                                        "Complete Google sign-in. If you've already signed in and this page is stuck, tap Open YouTube Music."
                            probeForSession()
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: WebResourceError,
                        ) {
                            if (request.isForMainFrame) {
                                pageWatchdog?.cancel()
                                if (!verifying)
                                    status.text =
                                        "The sign-in page couldn't load. Check your connection and tap Retry page."
                                pageProgress.visibility = android.view.View.GONE
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView,
                            request: WebResourceRequest,
                            response: WebResourceResponse,
                        ) {
                            if (request.isForMainFrame) {
                                pageWatchdog?.cancel()
                                if (!verifying)
                                    status.text =
                                        "The sign-in page returned HTTP ${response.statusCode}. Tap Retry page or Open YouTube Music."
                                pageProgress.visibility = android.view.View.GONE
                            }
                        }
                        // SSL errors retain WebView's default cancellation. No certificate checks
                        // are bypassed.
                    }
            }
        root.addView(status)
        root.addView(finishButton)
        root.addView(recovery)
        root.addView(cancel)
        root.addView(pageProgress, LinearLayout.LayoutParams(-1, dp(3)))
        root.addView(browser, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        browser.loadUrl(
            "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com"
        )
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!verifying && browser.canGoBack()) browser.goBack() else finish()
                }
            },
        )
    }

    private fun youtubeCookies() =
        AccountSessionRules.mergeCookies(
            listOf("https://music.youtube.com", "https://www.youtube.com", "https://youtube.com")
                .map { CookieManager.getInstance().getCookie(it).orEmpty() }
        )

    /** Page completion isn't required: Google's return page may keep subrequests loading. */
    private fun probeForSession() {
        if (closed || verifying || !AccountSessionRules.isYouTubePage(browser.url.orEmpty())) return
        if (contextProbe?.isActive == true) return
        contextProbe = lifecycleScope.launch {
            repeat(12) {
                if (
                    closed || verifying || !AccountSessionRules.isYouTubePage(browser.url.orEmpty())
                )
                    return@launch
                val cookie = youtubeCookies()
                if (hasCompleteYouTubeLoginCookies(cookie)) {
                    if (attemptedCookieFingerprint != cookie.hashCode()) completeSignIn()
                    return@launch
                }
                delay(750)
            }
            if (!verifying)
                status.text =
                    "Finish Google sign-in, then tap Connect. If the last page is stuck, use Open YouTube Music."
        }
    }

    private suspend fun pageContext(): JSONObject {
        if (!AccountSessionRules.isYouTubePage(browser.url.orEmpty())) return JSONObject()
        val raw =
            withTimeoutOrNull(5_000) {
                suspendCancellableCoroutine<String> { continuation ->
                    browser.evaluateJavascript(
                        """(function(){try{var c=window.ytcfg;var y=window.yt&&window.yt.config_;return JSON.stringify({visitor:c&&c.get&&c.get('VISITOR_DATA')||y&&y.VISITOR_DATA||null,sync:c&&c.get&&c.get('DATASYNC_ID')||y&&y.DATASYNC_ID||null});}catch(e){return '{}';}})();"""
                    ) { value ->
                        if (continuation.isActive) continuation.resume(value ?: "null")
                    }
                }
            } ?: return JSONObject()
        return runCatching { JSONObject(JSONArray("[$raw]").optString(0)) }
            .getOrDefault(JSONObject())
    }

    private fun completeSignIn() {
        if (closed || connectJob?.isActive == true) return
        if (!hasCompleteYouTubeLoginCookies(youtubeCookies())) {
            status.text =
                "Google hasn't supplied a complete YouTube session yet. Finish signing in, or tap Open YouTube Music if the last page is stuck."
            return
        }
        if (!AccountSessionRules.isYouTubePage(browser.url.orEmpty())) {
            status.text = "Opening YouTube Music to finish the account handoff…"
            browser.stopLoading()
            browser.loadUrl(musicUrl)
            return
        }
        verifying = true
        verificationFailed = false
        finishButton.isEnabled = false
        status.text = "Verifying your YouTube account…"
        pageWatchdog?.cancel()
        connectJob = lifecycleScope.launch {
            try {
                val context = pageContext()
                if (!AccountSessionRules.isYouTubePage(browser.url.orEmpty()))
                    throw IllegalStateException(
                        "The page changed. Return to YouTube Music and tap Connect again."
                    )
                val cookie = youtubeCookies()
                attemptedCookieFingerprint = cookie.hashCode()
                graph.youtube.connect(
                    cookie,
                    context.optString("visitor").takeUnless { it.isBlank() || it == "null" },
                    context.optString("sync").takeUnless { it.isBlank() || it == "null" },
                )
                CookieManager.getInstance().flush()
                graph.message("YouTube Music connected. Refresh discovery or retry playback.")
                finish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                verificationFailed = true
                status.text = e.message ?: "Unable to verify this account. Please retry."
            } finally {
                verifying = false
                if (!closed) finishButton.isEnabled = true
            }
        }
    }

    override fun onDestroy() {
        closed = true
        pageWatchdog?.cancel()
        contextProbe?.cancel()
        connectJob?.cancel()
        CookieManager.getInstance().setAcceptThirdPartyCookies(browser, false)
        browser.stopLoading()
        browser.destroy()
        super.onDestroy()
    }
}
