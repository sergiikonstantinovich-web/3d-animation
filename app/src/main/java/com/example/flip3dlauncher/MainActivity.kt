package com.example.flip3dlauncher

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: LauncherBridge

    private val launcherUrl = "file:///android_asset/public/launcher.html"
    private val themesUrl = "file:///android_asset/public/index.html"

    private var pendingResetDockOnNextLoad = false
    private var packageReceiverRegistered = false
    private var lastLoadedLauncherUrl = ""

    private val packageChangeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (!::webView.isInitialized || isFinishing || isDestroyed) return
            val action = intent?.action ?: return
            if (
                action == Intent.ACTION_PACKAGE_ADDED ||
                action == Intent.ACTION_PACKAGE_REPLACED ||
                action == Intent.ACTION_PACKAGE_REMOVED
            ) {
                val currentUrl = webView.url.orEmpty()
                if (currentUrl.endsWith("launcher.html")) {
                    loadRealApps(webView, resetDock = false)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Для релизной сборки RuStore удалённую отладку WebView держим выключенной
        // if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
        //     WebView.setWebContentsDebuggingEnabled(true)
        // }

        WindowCompat.setDecorFitsSystemWindows(window, true)

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#090B10"))
        }
        setContentView(webView)

        bridge = LauncherBridge(
            context = this,
            onOpenThemes = {
                pendingResetDockOnNextLoad = false
                lastLoadedLauncherUrl = ""
                webView.loadUrl(themesUrl)
            },
            onCloseThemes = {
                pendingResetDockOnNextLoad = false
                lastLoadedLauncherUrl = ""
                webView.loadUrl(launcherUrl)
            },
            onReloadRequested = {
                pendingResetDockOnNextLoad = true
                lastLoadedLauncherUrl = ""
                webView.loadUrl(launcherUrl)
            }
        )

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            setSupportMultipleWindows(false)
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
        }

        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(bridge, "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            private fun shouldBlockExternalUrl(rawUrl: String?): Boolean {
                val url = rawUrl.orEmpty().trim()
                if (url.isEmpty() || url.startsWith("file:///android_asset/")) {
                    return false
                }
                val scheme = Uri.parse(url).scheme?.lowercase().orEmpty()
                return scheme in setOf(
                    "market",
                    "appmarket",
                    "hiapp",
                    "huaweistore",
                    "honorappmarket",
                    "intent",
                    "http",
                    "https"
                )
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean = shouldBlockExternalUrl(request?.url?.toString())

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                shouldBlockExternalUrl(url)

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                val safeUrl = url.orEmpty()
                if (safeUrl.endsWith("launcher.html")) {
                    if (lastLoadedLauncherUrl == safeUrl && !pendingResetDockOnNextLoad) return
                    lastLoadedLauncherUrl = safeUrl

                    val resetDock = pendingResetDockOnNextLoad
                    pendingResetDockOnNextLoad = false
                    applyStoredThemeToPage(view)
                    loadRealApps(view, resetDock = resetDock)
                }
            }
        }

        registerPackageChangeReceiver()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!::webView.isInitialized) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    return
                }

                val currentUrl = webView.url.orEmpty()
                if (currentUrl.endsWith("index.html")) {
                    pendingResetDockOnNextLoad = false
                    lastLoadedLauncherUrl = ""
                    webView.loadUrl(launcherUrl)
                    return
                }

                if (currentUrl.endsWith("launcher.html")) {
                    // На рабочем столе системный Back не должен закрывать лаунчер
                    return
                }

                if (webView.canGoBack()) {
                    webView.goBack()
                    return
                }

                pendingResetDockOnNextLoad = false
                lastLoadedLauncherUrl = ""
                webView.loadUrl(launcherUrl)
            }
        })

        // Старт сразу в рабочий стол с сохранённой темой и анимацией
        webView.loadUrl(launcherUrl)
    }

    private fun registerPackageChangeReceiver() {
        if (packageReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.RECEIVER_EXPORTED
        } else {
            0
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(packageChangeReceiver, filter, flags)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(packageChangeReceiver, filter)
        }
        packageReceiverRegistered = true
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::webView.isInitialized) {
            val currentUrl = webView.url.orEmpty()
            if (currentUrl.endsWith("launcher.html")) {
                applyStoredThemeToPage(webView)
                loadRealApps(webView, resetDock = false)
            } else {
                pendingResetDockOnNextLoad = false
                lastLoadedLauncherUrl = ""
                webView.loadUrl(launcherUrl)
            }
        }
    }

    private fun evalWhenApiReady(
        view: WebView?,
        bodyJs: String,
        retries: Int = 12,
        delayMs: Long = 150
    ) {
        if (view == null || isFinishing || isDestroyed) return
        val script = """
            (function() {
                var attempts = 0;
                function run() {
                    attempts++;
                    var api = window.LauncherAPI;
                    if (
                        api &&
                        typeof api.setTheme === "function" &&
                        typeof api.setPages === "function" &&
                        typeof api.setDock === "function"
                    ) {
                        try {
                            $bodyJs
                        } catch (e) {
                            console.error("LauncherAPI eval error:", e);
                        }
                        return;
                    }
                    if (attempts < $retries) {
                        setTimeout(run, $delayMs);
                    } else {
                        console.warn("LauncherAPI not ready after retries");
                    }
                }
                run();
            })();
        """.trimIndent()

        view.post {
            if (!isFinishing && !isDestroyed) {
                view.evaluateJavascript(script, null)
            }
        }
    }

    private fun applyStoredThemeToPage(view: WebView?) {
        val themeJson = bridge.getAppliedTheme()
        if (themeJson.isBlank()) return
        val quoted = JSONObject.quote(themeJson)

        evalWhenApiReady(
            view = view,
            bodyJs = """
                var theme = JSON.parse($quoted);
                if (typeof theme === "string") theme = JSON.parse(theme);
                if (theme && typeof theme === "object") {
                    window.LauncherAPI.setTheme(theme);
                }
            """.trimIndent()
        )
    }

    private fun loadRealApps(view: WebView?, resetDock: Boolean = false) {
        Thread {
            if (isFinishing || isDestroyed) return@Thread

            val pagesJson = try {
                bridge.buildPagesJson(appsPerPage = 24, minPages = 6)
            } catch (_: Exception) {
                "[]"
            }
            val dockJson = try {
                bridge.buildDockJson()
            } catch (_: Exception) {
                "[]"
            }

            val quotedPages = JSONObject.quote(pagesJson)
            val quotedDock = JSONObject.quote(dockJson)
            val resetFlag = if (resetDock) "true" else "false"

            evalWhenApiReady(
                view = view,
                bodyJs = """
                    var pages = JSON.parse($quotedPages);
                    if (typeof pages === "string") pages = JSON.parse(pages);
                    if (Array.isArray(pages) && window.LauncherAPI.setPages) {
                        window.LauncherAPI.setPages(pages);
                    }

                    var dock = JSON.parse($quotedDock);
                    if (typeof dock === "string") dock = JSON.parse(dock);
                    if (Array.isArray(dock) && window.LauncherAPI.setDock) {
                        window.LauncherAPI.setDock(dock, $resetFlag);
                    }
                """.trimIndent()
            )
        }.start()
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        if (packageReceiverRegistered) {
            try {
                unregisterReceiver(packageChangeReceiver)
            } catch (_: IllegalArgumentException) {
            }
            packageReceiverRegistered = false
        }
        webView.removeJavascriptInterface("AndroidBridge")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
