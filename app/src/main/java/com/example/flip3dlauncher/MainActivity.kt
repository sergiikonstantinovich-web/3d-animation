package com.example.flip3dlauncher

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: LauncherBridge

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        enableImmersiveFullscreen()

        webView = WebView(this)
        setContentView(webView)

        bridge = LauncherBridge(
            context = this,
            onOpenThemes = {
                webView.loadUrl("file:///android_asset/public/index.html")
            },
            onCloseThemes = {
                webView.loadUrl("file:///android_asset/public/launcher.html")
            },
            onReloadRequested = {
                webView.loadUrl("file:///android_asset/public/launcher.html")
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
                    applyStoredThemeToPage(view)
                    loadRealApps(view)
                }
            }
        }

        webView.loadUrl("file:///android_asset/public/index.html")
    }

    private fun applyStoredThemeToPage(view: WebView?) {
        val themeJson = bridge.getAppliedTheme()
        if (themeJson.isBlank()) return

        view?.post {
            view.evaluateJavascript(
                """
                (function() {
                    try {
                        var theme = $themeJson;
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

    private fun loadRealApps(view: WebView?) {
        Thread {
            // 🔥 24 приложения на страницу × 6 страниц = 144
            val pagesJson = bridge.buildPagesJson(appsPerPage = 24, maxPages = 6)
            val dockJson = bridge.buildDockJson()
            view?.post {
                view.evaluateJavascript(
                    """
                    (function() {
                        if (window.LauncherAPI && window.LauncherAPI.setPages) {
                            window.LauncherAPI.setPages($pagesJson);
                        } else {
                            setTimeout(function() {
                                if (window.LauncherAPI && window.LauncherAPI.setPages) {
                                    window.LauncherAPI.setPages($pagesJson);
                                }
                            }, 200);
                        }
                        if (window.LauncherAPI && window.LauncherAPI.setDock) {
                            window.LauncherAPI.setDock($dockJson);
                        } else {
                            setTimeout(function() {
                                if (window.LauncherAPI && window.LauncherAPI.setDock) {
                                    window.LauncherAPI.setDock($dockJson);
                                }
                            }, 200);
                        }
                    })();
                    """.trimIndent(),
                    null
                )
            }
        }.start()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(
            WindowInsetsCompat.Type.statusBars() or WindowInsetsCompat.Type.navigationBars()
        )
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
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
        (webView.parent as? android.view.ViewGroup)?.removeView(webView)
        webView.destroy()
        super.onDestroy()
    }
}