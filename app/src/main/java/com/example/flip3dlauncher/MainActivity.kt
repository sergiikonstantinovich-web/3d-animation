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
                        var raw = $quoted;
                        var theme = typeof raw === "string" ? JSON.parse(raw) : raw;
                        if (theme && theme.colors) {
                            var r = document.documentElement;
                            if (theme.colors.bg) r.style.setProperty("--bg", theme.colors.bg);
                            if (theme.colors.accent) r.style.setProperty("--accent", theme.colors.accent);
                            if (theme.colors.text) r.style.setProperty("--text", theme.colors.text);
                            if (theme.colors.card) r.style.setProperty("--card", theme.colors.card);
                        }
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

    private fun loadRealApps(view: WebView?, resetDock: Boolean) {
        Thread {
            val pagesJson = bridge.buildPagesJson(appsPerPage = 24, minPages = 6)
            val dockJson = bridge.buildDockJson()
            val quotedPages = JSONObject.quote(pagesJson)
            val quotedDock = JSONObject.quote(dockJson)
            val resetFlag = if (resetDock) "true" else "false"

            view?.post {
                view.evaluateJavascript(
                    """
                    (function() {
                        function applyData() {
                            var ready = false;
                            var pages = JSON.parse($quotedPages);
                            var dock = JSON.parse($quotedDock);
                            if (window.LauncherAPI && window.LauncherAPI.setPages) {
                                window.LauncherAPI.setPages(pages);
                                ready = true;
                            }
                            if (window.LauncherAPI && window.LauncherAPI.setDock) {
                                window.LauncherAPI.setDock(dock, $resetFlag);
                                ready = true;
                            }
                            return ready;
                        }
                        if (!applyData()) {
                            setTimeout(applyData, 150);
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
