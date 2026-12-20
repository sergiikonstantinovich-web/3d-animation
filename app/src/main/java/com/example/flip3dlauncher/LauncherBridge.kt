package com.example.flip3dlauncher

import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Base64
import android.widget.Toast
import android.webkit.JavascriptInterface
import androidx.annotation.RequiresApi
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

data class LauncherAppItem(
    val label: String,
    val packageName: String,
    val iconBase64: String
)

class LauncherBridge(
    context: Context,
    private val onAppLaunched: ((String) -> Unit)? = null,
    private val onOpenThemes: (() -> Unit)? = null,
    private val onCloseThemes: (() -> Unit)? = null,
    private val onReloadRequested: (() -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    fun getInstalledApps(limit: Int = 96): List<LauncherAppItem> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveList = pm.queryIntentActivities(mainIntent, PackageManager.MATCH_DEFAULT_ONLY)
        return resolveList
            .mapNotNull { ri ->
                val pkgName = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkgName == appContext.packageName) return@mapNotNull null

                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgName }
                val drawable = ri.loadIcon(pm)
                val base64 = getCachedIconBase64(pkgName, drawable)

                LauncherAppItem(label = label, packageName = pkgName, iconBase64 = base64)
            }
            .sortedBy { it.label.lowercase() }
            .take(limit)
    }

    fun buildPagesJson(appsPerPage: Int = 24, maxPages: Int = 4): String {
        val allApps = getInstalledApps(limit = appsPerPage * maxPages)
        val pageTitles = listOf("Главная", "Игры и 3D", "Утилиты", "Медиа")
        val pagesArray = JSONArray()

        for (pageIndex in 0 until maxPages) {
            val from = pageIndex * appsPerPage
            val to = minOf(from + appsPerPage, allApps.size)
            val slice = if (from < allApps.size) allApps.subList(from, to) else emptyList()

            val appsArray = JSONArray()
            for (app in slice) {
                appsArray.put(JSONObject().apply {
                    put("label", app.label)
                    put("packageName", app.packageName)
                    put("iconBase64", app.iconBase64)
                    put("color", "#1f2937")
                })
            }

            pagesArray.put(JSONObject().apply {
                put("name", pageTitles.getOrElse(pageIndex) { "Экран ${pageIndex + 1}" })
                put("apps", appsArray)
            })
        }
        return pagesArray.toString()
    }

    // 🔥 Dock — до 5 приложений (звонки, SMS, камера + запасные)
    fun buildDockJson(): String {
        val pm = appContext.packageManager

        // Приоритетный список пакетов: звонки, SMS, камера, браузер, контакты
        val dockPackages = listOf(
            "com.android.dialer",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.android.contacts",
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
            "com.android.chrome",
            "org.chromium.chrome",
            "com.android.browser"
        )

        val dock = JSONArray()
        val addedPackages = mutableSetOf<String>()

        for (pkg in dockPackages) {
            if (dock.length() >= 5) break
            if (addedPackages.contains(pkg)) continue

            val resolveInfo = pm.resolveActivity(
                Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setPackage(pkg),
                PackageManager.MATCH_DEFAULT_ONLY
            ) ?: continue

            val label = resolveInfo.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
            val drawable = resolveInfo.loadIcon(pm)
            val base64 = getCachedIconBase64(pkg, drawable)

            dock.put(JSONObject().apply {
                put("label", label)
                put("packageName", pkg)
                put("iconBase64", base64)
                put("color", "#1f2937")
            })
            addedPackages.add(pkg)
        }

        return dock.toString()
    }

    @JavascriptInterface
    fun getDockApps(): String {
        return buildDockJson()
    }

    @JavascriptInterface
    fun launchApp(packageName: String, fallbackLabel: String) {
        mainHandler.post {
            if (packageName.isBlank()) {
                Toast.makeText(appContext, "Для «$fallbackLabel» не привязан пакет", Toast.LENGTH_SHORT).show()
                return@post
            }
            val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appContext.startActivity(intent)
                onAppLaunched?.invoke(packageName)
            } else {
                Toast.makeText(appContext, "Не удалось запустить $fallbackLabel", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun getAppliedThemeId(): String {
        return appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            .getString("theme_id", "default") ?: "default"
    }

    @JavascriptInterface
    fun getAppliedTheme(): String {
        return appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            .getString("theme_json", "") ?: ""
    }

    @JavascriptInterface
    fun applyTheme(themeJson: String) {
        mainHandler.post {
            try {
                val theme = JSONObject(themeJson)
                val id = theme.optString("id", "default")

                appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
                    .edit()
                    .putString("theme_id", id)
                    .putString("theme_json", themeJson)
                    .apply()

                val wallpaperPath = theme.optString("wallpaper", "")
                if (wallpaperPath.isNotBlank()) {
                    applyWallpaperFromAssets(wallpaperPath)
                }

                Toast.makeText(
                    appContext,
                    "Тема «${theme.optString("name", id)}» применена",
                    Toast.LENGTH_SHORT
                ).show()

                onReloadRequested?.invoke()
            } catch (e: Exception) {
                Toast.makeText(appContext, "Ошибка темы: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyWallpaperFromAssets(relativePath: String) {
        try {
            val input = appContext.assets.open(relativePath)
            val bitmap = BitmapFactory.decodeStream(input)
            input.close()

            val wm = WallpaperManager.getInstance(appContext)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                wm.setBitmap(bitmap, null, true, WallpaperManager.FLAG_SYSTEM)
                wm.setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
            } else {
                wm.setBitmap(bitmap)
            }
        } catch (e: Exception) {
            Toast.makeText(appContext, "Не удалось установить обои: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    @JavascriptInterface
    fun openThemes() {
        mainHandler.post { onOpenThemes?.invoke() }
    }

    @JavascriptInterface
    fun closeThemes() {
        mainHandler.post { onCloseThemes?.invoke() }
    }

    private fun getCachedIconBase64(packageName: String, drawable: Drawable): String {
        val dir = File(appContext.filesDir, "icon_cache").apply { mkdirs() }
        val file = File(dir, "$packageName.png")
        if (file.exists() && file.length() > 0) {
            return try {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } catch (_: Exception) { "" }
        }
        val base64 = drawableToBase64(drawable)
        try {
            file.writeBytes(Base64.decode(base64, Base64.NO_WRAP))
        } catch (_: Exception) { }
        return base64
    }

    private fun drawableToBase64(drawable: Drawable, sizePx: Int = 96): String {
        val bitmap: Bitmap = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && drawable is AdaptiveIconDrawable ->
                adaptiveIconToBitmap(drawable, sizePx)
            drawable is BitmapDrawable && drawable.bitmap != null ->
                Bitmap.createScaledBitmap(drawable.bitmap, sizePx, sizePx, true)
            else -> {
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                drawable.setBounds(0, 0, c.width, c.height)
                drawable.draw(c)
                bmp
            }
        }
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun adaptiveIconToBitmap(drawable: AdaptiveIconDrawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val radius = sizePx * 0.22f
        val path = Path().apply {
            addRoundRect(0f, 0f, sizePx.toFloat(), sizePx.toFloat(), radius, radius, Path.Direction.CW)
        }
        canvas.clipPath(path)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }
}