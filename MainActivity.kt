package com.example.flip3dlauncher

import android.annotation.SuppressLint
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
                // после применения темы — переходим на рабочий стол
                webView.loadUrl("file:///android_asset/public/launcher.html")
            }
        )

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }

        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(bridge, "AndroidBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url?.endsWith("launcher.html") == true) {
                    loadRealApps(view)
                }
            }
        }

        // Стартовый экран — темы
        webView.loadUrl("file:///android_asset/public/index.html")
    }

    private fun loadRealApps(view: WebView?) {
        Thread {
            val pagesJson = bridge.buildPagesJson(appsPerPage = 9, maxPages = 4)
            view?.post {
                view.evaluateJavascript(
                    "window.LauncherAPI && window.LauncherAPI.setPages($pagesJson);",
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
        webView.destroy()
        super.onDestroy()
    }
}