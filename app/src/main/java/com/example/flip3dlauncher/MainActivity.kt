package com.example.flip3dlauncher

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.webkit.WebViewAssetLoader
import org.json.JSONObject
import org.json.JSONArray
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private lateinit var webView: WebView
    private lateinit var bridge: LauncherBridge
    private val assetHost = "appassets.androidplatform.net"
    private val launcherUrl = "https://$assetHost/assets/public/launcher.html"
    private val themesUrl = "https://$assetHost/assets/public/index.html"
    private var currentPage = ""
    private var pageReady = false
    private var generation = 0L
    private var receiverRegistered = false
    private var cachedSnapshotJs: String? = null
    private var wasDefault = false
    private val loader = Executors.newSingleThreadExecutor()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null || isDestroyed) return
            // Replacing an app sends a temporary removal; do not discard its saved slot.
            if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            if (intent.action == Intent.ACTION_PACKAGE_ADDED &&
                intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            intent.data?.schemeSpecificPart?.let { bridge.invalidateIcon(it) }
            cachedSnapshotJs = null
            if (currentPage == launcherUrl && pageReady) refreshApps()
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = Color.parseColor("#10141c")
        window.navigationBarColor = Color.parseColor("#10141c")
        WebView.setWebContentsDebuggingEnabled(false)
        webView = WebView(this).apply { setBackgroundColor(Color.parseColor("#090B10")) }
        setContentView(webView)

        bridge = LauncherBridge(
            context = this,
            onOpenThemes = { navigate(themesUrl) },
            onCloseThemes = { navigate(launcherUrl) },
            onReloadRequested = { navigate(launcherUrl) },
            onRefreshRequested = { cachedSnapshotJs = null; if (pageReady && currentPage == launcherUrl) refreshApps() }
        )
        wasDefault = bridge.isDefaultLauncher()

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
        }
        webView.addJavascriptInterface(bridge, "AndroidBridge")
        val assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()
        webView.webViewClient = object : WebViewClient() {
            private fun local(uri: Uri) = uri.scheme == "https" &&
                uri.host == assetHost && (uri.port == -1 || uri.port == 443) &&
                uri.encodedPath?.startsWith("/assets/public/") == true

            private fun blocked() = WebResourceResponse(
                "text/plain", "UTF-8", 403, "Forbidden", emptyMap(),
                ByteArrayInputStream(ByteArray(0))
            )

            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                if (local(request.url)) assets.shouldInterceptRequest(request.url) ?: blocked() else blocked()

            // Only the two explicitly controlled local documents may be top-level pages.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                !request.isForMainFrame || request.url.toString() !in setOf(launcherUrl, themesUrl)

            override fun onPageFinished(view: WebView, url: String) {
                super.onPageFinished(view, url)
                if (url != currentPage || view.url != url || pageReady) return
                pageReady = true
                if (url == launcherUrl) {
                    val cached = cachedSnapshotJs
                    if (cached != null) webView.evaluateJavascript(cached, null) else refreshApps()
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        receiverRegistered = true

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentPage == themesUrl) {
                    webView.evaluateJavascript("window.ThemesUI?.back?.() === true") { result ->
                        if (result != "true" && currentPage == themesUrl && !isDestroyed) navigate(launcherUrl)
                    }
                } else if (pageReady) {
                    // Back closes an open drawer, folder or settings sheet. It never opens themes.
                    webView.evaluateJavascript("window.LauncherUI?.back?.()", null)
                }
            }
        })
        navigate(launcherUrl)
    }

    private fun navigate(url: String) {
        if (isDestroyed || isFinishing) return
        if (currentPage == url && pageReady) return
        generation++
        currentPage = url
        pageReady = false
        webView.loadUrl(url)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (currentPage != launcherUrl) navigate(launcherUrl)
        else if (pageReady) {
            // Returning from an app must not rebuild the whole workspace or reset its dock.
            webView.evaluateJavascript("window.LauncherUI?.home?.()", null)
        }
    }

    private fun refreshApps() {
        if (isDestroyed || isFinishing || currentPage != launcherUrl || !pageReady) return
        val request = ++generation
        loader.execute {
            try {
                val dock = bridge.buildDockJson()
                val entries = JSONArray(dock)
                val dockPackages = (0 until entries.length()).mapNotNull {
                    entries.optJSONObject(it)?.optString("packageName")?.takeIf(String::isNotBlank)
                }.toSet()
                val pages = bridge.buildPagesJson(appsPerPage = 24, minPages = 6, excludedPackages = dockPackages)
                val js = "window.LauncherAPI?.setSnapshot(JSON.parse(" +
                    JSONObject.quote(pages) + "),JSON.parse(" + JSONObject.quote(dock) + "))"
                runOnUiThread {
                    if (!isDestroyed && !isFinishing && generation == request && pageReady &&
                        currentPage == launcherUrl) {
                        cachedSnapshotJs = js
                        webView.evaluateJavascript(js, null)
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isDestroyed && generation == request && pageReady && currentPage == launcherUrl) {
                        webView.evaluateJavascript("window.LauncherAPI?.showLoadError('Не удалось загрузить приложения')", null)
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::webView.isInitialized) return
        webView.onResume()
        val nowDefault = bridge.isDefaultLauncher()
        if (nowDefault && !wasDefault && currentPage != launcherUrl) navigate(launcherUrl)
        wasDefault = nowDefault
        if (pageReady && currentPage == launcherUrl) {
            webView.evaluateJavascript("window.LauncherUI?.updateDefaultStatus?.()", null)
        }
    }

    override fun onPause() {
        if (::webView.isInitialized) webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        generation++
        loader.shutdownNow()
        if (receiverRegistered) unregisterReceiver(receiver)
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidBridge")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }
}
