package com.example.flip3dlauncher

import android.Manifest
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.ceil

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

    // Категория приложения: 0 — системные, 1 — Google, 2 — игры, 3 — остальные
    private fun categorize(pkg: String, label: String): Int {
        val lower = pkg.lowercase()
        val labelLower = label.lowercase()
        return when {
            lower.startsWith("com.android.") ||
                lower.startsWith("com.samsung.") ||
                lower.startsWith("com.sec.") ||
                lower.startsWith("com.miui.") ||
                lower.startsWith("com.xiaomi.") ||
                lower.startsWith("com.oneplus.") ||
                lower.startsWith("com.oplus.") ||
                lower.startsWith("com.coloros.") ||
                lower.startsWith("com.huawei.") ||
                lower.startsWith("com.honor.") -> 0

            lower.startsWith("com.google.") -> 1

            labelLower.contains("game") || labelLower.contains("игр") -> 2

            else -> 3
        }
    }

    private fun queryLauncherActivities(pm: PackageManager, intent: Intent): List<ResolveInfo> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

    fun getInstalledApps(limit: Int = Int.MAX_VALUE): List<LauncherAppItem> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveList = queryLauncherActivities(pm, mainIntent)
        val seenPackages = HashSet<String>()

        return resolveList
            .mapNotNull { ri ->
                val pkgName = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkgName == appContext.packageName) return@mapNotNull null
                if (!seenPackages.add(pkgName)) return@mapNotNull null

                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgName }
                val drawable = ri.loadIcon(pm)
                val base64 = getCachedIconBase64(pkgName, drawable)

                LauncherAppItem(label = label, packageName = pkgName, iconBase64 = base64)
            }
            .sortedWith(compareBy({ categorize(it.packageName, it.label) }, { it.label.lowercase() }))
            .let { if (limit == Int.MAX_VALUE) it else it.take(limit) }
    }

    fun buildPagesJson(appsPerPage: Int = 24, minPages: Int = 6): String {
        val allApps = getInstalledApps()
        val totalPages = maxOf(minPages, ceil(allApps.size / appsPerPage.toDouble()).toInt())
        val pageTitles = listOf(
            "Системные",
            "Google",
            "Игры",
            "Приложения",
            "Разное",
            "Ещё"
        )
        val pagesArray = JSONArray()

        for (pageIndex in 0 until totalPages) {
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

    private fun resolveSlotApp(
        pm: PackageManager,
        candidates: List<String>,
        fallbackIntents: List<Intent>,
        blockedPackages: Set<String>
    ): LauncherAppItem? {
        for (pkg in candidates) {
            if (pkg == appContext.packageName || pkg in blockedPackages) continue
            val launchIntent = pm.getLaunchIntentForPackage(pkg) ?: continue
            val resolveInfo = queryLauncherActivities(pm, launchIntent).firstOrNull() ?: continue
            val pkgName = resolveInfo.activityInfo?.packageName ?: pkg
            if (pkgName in blockedPackages) continue

            val label = resolveInfo.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgName }
            val drawable = resolveInfo.loadIcon(pm)
            return LauncherAppItem(
                label = label,
                packageName = pkgName,
                iconBase64 = getCachedIconBase64(pkgName, drawable)
            )
        }

        for (intent in fallbackIntents) {
            val resolves = queryLauncherActivities(pm, intent)
            for (ri in resolves) {
                val pkgName = ri.activityInfo?.packageName ?: continue
                if (pkgName == appContext.packageName || pkgName in blockedPackages) continue
                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgName }
                val drawable = resolveInfoOrDrawable(pm, ri)
                return LauncherAppItem(
                    label = label,
                    packageName = pkgName,
                    iconBase64 = getCachedIconBase64(pkgName, drawable)
                )
            }
        }
        return null
    }

    private fun resolveInfoOrDrawable(pm: PackageManager, ri: ResolveInfo): Drawable =
        ri.loadIcon(pm)

    // Dock по умолчанию — звонки, SMS, камера (с fallback через системные intent'ы)
    fun buildDockJson(): String {
        val pm = appContext.packageManager

        val dialCandidates = listOf(
            "com.android.dialer",
            "com.google.android.dialer",
            "com.samsung.android.dialer",
            "com.samsung.android.contacts",
            "com.miui.dialer",
            "com.oneplus.dialer",
            "com.coloros.dialer",
            "com.oplus.dialer",
            "com.huawei.contacts",
            "com.hihonor.contacts"
        )
        val smsCandidates = listOf(
            "com.android.mms",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.miui.smsextra",
            "com.oneplus.mms",
            "com.coloros.mms",
            "com.oplus.mms",
            "com.huawei.message"
        )
        val cameraCandidates = listOf(
            "com.android.camera",
            "com.android.camera2",
            "com.google.android.GoogleCamera",
            "com.sec.android.app.camera",
            "com.miui.camera",
            "com.oneplus.camera",
            "com.oplus.camera",
            "com.coloros.camera",
            "com.huawei.camera"
        )

        val seen = mutableSetOf<String>()
        val dialApp = resolveSlotApp(pm, dialCandidates, listOf(Intent(Intent.ACTION_DIAL)), seen)
        dialApp?.let { seen.add(it.packageName) }

        val smsApp = resolveSlotApp(pm, smsCandidates, listOf(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))), seen)
        smsApp?.let { seen.add(it.packageName) }

        val cameraApp = resolveSlotApp(pm, cameraCandidates, listOf(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)), seen)
        cameraApp?.let { seen.add(it.packageName) }

        val dock = JSONArray()
        for (app in listOfNotNull(dialApp, smsApp, cameraApp)) {
            dock.put(JSONObject().apply {
                put("label", app.label)
                put("packageName", app.packageName)
                put("iconBase64", app.iconBase64)
                put("color", "#1f2937")
            })
        }

        return dock.toString()
    }

    @JavascriptInterface
    fun getDockApps(): String {
        return buildDockJson()
    }

    @JavascriptInterface
    fun savePages(json: String) {
        appContext.getSharedPreferences("launcher_layout", Context.MODE_PRIVATE)
            .edit()
            .putString("pages_json", json)
            .apply()
    }

    @JavascriptInterface
    fun saveDockApps(json: String) {
        appContext.getSharedPreferences("launcher_layout", Context.MODE_PRIVATE)
            .edit()
            .putString("dock_json", json)
            .apply()
    }

    @JavascriptInterface
    fun clearIconCache() {
        val dir = File(appContext.filesDir, "icon_cache")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    @JavascriptInterface
    fun openAppInfo(packageName: String) {
        if (packageName.isBlank()) return
        mainHandler.post {
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$packageName")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appContext.startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(appContext, "Не удалось открыть настройки: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @JavascriptInterface
    fun launchApp(packageName: String, fallbackLabel: String) {
        mainHandler.post {
            if (packageName.isBlank()) {
                Toast.makeText(appContext, "Для «$fallbackLabel» не привязан пакет", Toast.LENGTH_SHORT).show()
                return@post
            }
            val intent = appContext.packageManager.getLaunchIntentForPackage(packageName)
                ?: when (packageName) {
                    "com.android.dialer" -> Intent(Intent.ACTION_DIAL)
                    else -> null
                }
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    appContext.startActivity(intent)
                    onAppLaunched?.invoke(packageName)
                } catch (e: Exception) {
                    Toast.makeText(appContext, "Не удалось запустить $fallbackLabel", Toast.LENGTH_SHORT).show()
                }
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

                clearIconCache()

                val wallpaperPath = theme.optString("wallpaper", "")
                if (wallpaperPath.isNotBlank()) {
                    applyWallpaperFromAssetsAsync(wallpaperPath)
                }

                Toast.makeText(
                    appContext,
                    "Тема «${theme.optString("name", id)}» применена",
                    Toast.LENGTH_SHORT
                ).show()

                mainHandler.postDelayed({
                    onReloadRequested?.invoke()
                }, 120)
            } catch (e: Exception) {
                Toast.makeText(appContext, "Ошибка темы: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun applyWallpaperFromAssetsAsync(relativePath: String) {
        Thread {
            try {
                val hasPermission = ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.SET_WALLPAPER
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasPermission) {
                    showToast("Нет разрешения SET_WALLPAPER")
                    return@Thread
                }

                val wm = WallpaperManager.getInstance(appContext)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !wm.isWallpaperSupported) {
                    showToast("Смена обоев не поддерживается")
                    return@Thread
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && !wm.isSetWallpaperAllowed) {
                    showToast("Смена обоев запрещена системой")
                    return@Thread
                }

                val bitmap = appContext.assets.open(relativePath).use { input ->
                    BitmapFactory.decodeStream(input)
                } ?: return@Thread

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    wm.setBitmap(bitmap, null, true, WallpaperManager.FLAG_SYSTEM)
                    wm.setBitmap(bitmap, null, true, WallpaperManager.FLAG_LOCK)
                } else {
                    wm.setBitmap(bitmap)
                }
            } catch (e: Exception) {
                showToast("Не удалось установить обои: ${e.message}")
            }
        }.start()
    }

    private fun showToast(message: String) {
        mainHandler.post {
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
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
        val file = File(dir, "${packageName}_v2.png")
        if (file.exists() && file.length() > 0) {
            return try {
                Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            } catch (_: Exception) { "" }
        }
        val base64 = drawableToBase64(drawable)
        if (base64.isNotEmpty()) {
            try {
                file.writeBytes(Base64.decode(base64, Base64.NO_WRAP))
            } catch (_: Exception) { }
        }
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

    private fun adaptiveIconToBitmap(drawable: AdaptiveIconDrawable, sizePx: Int): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }
}
