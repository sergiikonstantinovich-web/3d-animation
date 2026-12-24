package com.example.flip3dlauncher

import android.Manifest
import android.annotation.SuppressLint
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var bridge: LauncherBridge

    private val launcherUrl = "file:///android_asset/public/launcher.html"
    private val themesUrl = "file:///android_asset/public/index.html"

    private var pendingResetDockOnNextLoad = false
    private var packageReceiverRegistered = false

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

        registerPackageChangeReceiver()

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

    private fun layoutPrefs() = getSharedPreferences("launcher_layout", Context.MODE_PRIVATE)

    private fun clearSavedLayout() {
        layoutPrefs().edit().clear().apply()
    }

    private fun isValidNonEmptyPagesJson(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return false
            for (i in 0 until arr.length()) {
                val pageObj = arr.optJSONObject(i) ?: continue
                val apps = pageObj.optJSONArray("apps") ?: continue
                for (j in 0 until apps.length()) {
                    val app = apps.optJSONObject(j) ?: continue
                    if (!app.optBoolean("__empty", false)) {
                        return true
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    private fun isValidNonEmptyDockJson(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return try {
            val arr = JSONArray(raw)
            if (arr.length() == 0) return false
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (!item.optBoolean("__empty", false)) {
                    return true
                }
            }
            false
        } catch (_: Exception) {
            false
        }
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
                val resetDock = pendingResetDockOnNextLoad
                pendingResetDockOnNextLoad = false
                applyStoredThemeToPage(webView)
                loadRealApps(webView, resetDock = resetDock)
            } else {
                webView.loadUrl(themesUrl)
            }
        }
    }

    private fun evalWhenApiReady(
        view: WebView?,
        bodyJs: String,
        retries: Int = 20,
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
        if (resetDock) {
            clearSavedLayout()
        }

        Thread {
            if (isFinishing || isDestroyed) return@Thread

            val prefs = layoutPrefs()
            val savedPages = prefs.getString("pages_json", null)
            val savedDock = prefs.getString("dock_json", null)

            val pagesJson = if (!resetDock && isValidNonEmptyPagesJson(savedPages)) {
                savedPages!!
            } else {
                try {
                    bridge.buildPagesJson(appsPerPage = 24, minPages = 6)
                } catch (e: Exception) {
                    Log.e("MainActivity", "buildPagesJson failed", e)
                    "[]"
                }
            }

            val dockJson = if (!resetDock && isValidNonEmptyDockJson(savedDock)) {
                savedDock!!
            } else {
                try {
                    bridge.buildDockJson()
                } catch (e: Exception) {
                    Log.e("MainActivity", "buildDockJson failed", e)
                    "[]"
                }
            }

            Log.d("MainActivity", "pagesJson len=${pagesJson.length}, dockJson len=${dockJson.length}")

            val quotedPages = JSONObject.quote(pagesJson)
            val quotedDock = JSONObject.quote(dockJson)
            val resetFlag = if (resetDock) "true" else "false"

            evalWhenApiReady(
                view = view,
                bodyJs = """
                    var pages = JSON.parse($quotedPages);
                    if (typeof pages === "string") pages = JSON.parse(pages);
                    if (Array.isArray(pages) && pages.length > 0 && window.LauncherAPI.setPages) {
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
        if (::webView.isInitialized) {
            webView.onResume()
        }
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
        }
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
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidBridge")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }
}
