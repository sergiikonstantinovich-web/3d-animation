package com.example.flip3dlauncher

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: LauncherBridge

    private val launcherUrl = "file:///android_asset/public/launcher.html"
    private val themesUrl = "file:///android_asset/public/index.html"

    private var pendingResetDockOnNextLoad = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        // Status bar и nav bar видны — WebView под ними
        WindowCompat.setDecorFitsSystemWindows(window, true)

        webView = WebView(this).apply {
            setBackgroundColor(Color.parseColor("#090B10"))
        }
        setContentView(webView)

        bridge = LauncherBridge(
            context = this,
            onOpenThemes = {
                pendingResetDockOnNextLoad = false
                webView.loadUrl(themesUrl)
            },
            onCloseThemes = {
                pendingResetDockOnNextLoad = false
                webView.loadUrl(launcherUrl)
            },
            onReloadRequested = {
                pendingResetDockOnNextLoad = true
                webView.loadUrl(launcherUrl)
            }
        )

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
        }

        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(bridge, "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.endsWith("launcher.html") == true) {
                    val resetDock = pendingResetDockOnNextLoad
                    pendingResetDockOnNextLoad = false
                    applyStoredThemeToPage(view)
                    loadRealApps(view, resetDock = resetDock)
                }
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!::webView.isInitialized) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    return
                }

                val currentUrl = webView.url.orEmpty()
                if (currentUrl.endsWith("launcher.html")) {
                    pendingResetDockOnNextLoad = false
                    webView.loadUrl(themesUrl)
                    return
                }

                if (webView.canGoBack()) {
                    webView.goBack()
                    return
                }

                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        })

        // Старт всегда в выбор тем (index.html)
        webView.loadUrl(themesUrl)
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
                webView.loadUrl(themesUrl)
            }
        }
    }

    private fun applyStoredThemeToPage(view: WebView?) {
        val themeJson = bridge.getAppliedTheme()
        if (themeJson.isBlank()) return
        val quoted = JSONObject.quote(themeJson)

        view?.post {
            view.evaluateJavascript(
                """
                (function() {
                    try {
                        var theme = JSON.parse($quoted);
                        if (typeof theme === "string") theme = JSON.parse(theme);
                        if (window.LauncherAPI && window.LauncherAPI.setTheme) {
                            window.LauncherAPI.setTheme(theme);
                        }
                    } catch (e) {
                        console.error("applyStoredThemeToPage error:", e);
                    }
                })();
                """.trimIndent(),
                null
            )
        }
    }

    private fun loadRealApps(view: WebView?, resetDock: Boolean = false) {
        Thread {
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

            view?.post {
                view.evaluateJavascript(
                    """
                    (function() {
                        function applyData() {
                            if (!window.LauncherAPI) return false;
                            try {
                                var pages = JSON.parse($quotedPages);
                                if (typeof pages === "string") pages = JSON.parse(pages);
                                if (Array.isArray(pages) && pages.length && window.LauncherAPI.setPages) {
                                    window.LauncherAPI.setPages(pages);
                                }
                            } catch (e) {
                                console.error("setPages error:", e);
                            }
                            try {
                                var dock = JSON.parse($quotedDock);
                                if (typeof dock === "string") dock = JSON.parse(dock);
                                if (Array.isArray(dock) && window.LauncherAPI.setDock) {
                                    window.LauncherAPI.setDock(dock, $resetFlag);
                                }
                            } catch (e) {
                                console.error("setDock error:", e);
                            }
                            return true;
                        }
                        if (!applyData()) {
                            setTimeout(applyData, 250);
                        }
                    })();
                    """.trimIndent(),
                    null
                )
            }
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
        webView.removeJavascriptInterface("AndroidBridge")
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}
