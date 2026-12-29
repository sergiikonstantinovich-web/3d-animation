package com.example.flip3dlauncher

import android.Manifest
import android.app.WallpaperManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.annotation.RequiresApi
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
    private val onReloadRequested: (() -> Unit)? = null,
    private val onRefreshRequested: (() -> Unit)? = null
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val prefs = appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)

    @JavascriptInterface
    fun getSavedLayout(): String = prefs.getString("workspace_layout_v1", "") ?: ""

    /** The entire layout is stored atomically; icon bitmaps are not stored here. */
    @JavascriptInterface
    fun saveLayout(layoutJson: String): Boolean = try {
        val obj = JSONObject(layoutJson)
        val pages = obj.optJSONArray("pages")
        val dock = obj.optJSONArray("dock")
        if (layoutJson.length > 2_000_000 || obj.optInt("version") != 1 ||
            pages == null || pages.length() !in 1..200 || dock == null || dock.length() != 5) false
        else prefs.edit().putString("workspace_layout_v1", obj.toString()).commit()
    } catch (_: Exception) { false }

    @JavascriptInterface
    fun isDefaultLauncher(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val manager = appContext.getSystemService(RoleManager::class.java)
            if (manager != null && manager.isRoleAvailable(RoleManager.ROLE_HOME)) {
                return manager.isRoleHeld(RoleManager.ROLE_HOME)
            }
        }
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        return appContext.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == appContext.packageName
    }

    @JavascriptInterface
    fun openHomeSettings() {
        mainHandler.post {
            try {
                appContext.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
                showToast("Выбери лаунчер в системных настройках приложений по умолчанию")
            }
        }
    }

    @JavascriptInterface
    fun refreshApps() { mainHandler.post { onRefreshRequested?.invoke() } }


    private companion object {
        // Not an Android package name. A separate stable identity is necessary
        // when the OEM exposes Phone and Contacts from the same package.
        const val PHONE_SHORTCUT_ID = "@launcher:phone"
    }

    private fun defaultDialerPackage(): String? = runCatching {
        appContext.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            ?.takeIf { it.isNotBlank() && it != appContext.packageName }
    }.getOrNull()

    // No number is supplied and no CALL_PHONE permission is requested.
    private fun dialIntents(): List<Intent> = listOf(
        Intent(Intent.ACTION_DIAL, Uri.parse("tel:")),
        Intent(Intent.ACTION_DIAL)
    )

    private fun resolveDialActivity(pm: PackageManager, selected: String?): ResolveInfo? {
        val requests = dialIntents()
        val scoped = if (selected != null) requests.map { Intent(it).setPackage(selected) } else emptyList()
        for (intent in scoped + requests) {
            @Suppress("DEPRECATION")
            val info = runCatching { pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
            val activity = info?.activityInfo ?: continue
            if (!activity.exported || !activity.enabled || activity.packageName == "android" ||
                activity.packageName == appContext.packageName) continue
            // With a known default, avoid borrowing an unrelated app's icon.
            if (selected != null && activity.packageName != selected) continue
            return info
        }
        return null
    }

    private fun buildPhoneShortcut(pm: PackageManager): JSONObject? {
        val selected = defaultDialerPackage()
        val resolved = resolveDialActivity(pm, selected)
        if (selected == null && resolved == null && !pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)) {
            return null
        }
        // Keep a recognizable handset glyph if the resolved activity advertises
        // itself as Contacts, or if Android hides its icon from this process.
        val base64 = runCatching {
            val label = resolved?.loadLabel(pm)?.toString().orEmpty().lowercase()
            if (resolved != null && !label.contains("контакт") && !label.contains("contact")) {
                drawableToBase64(resolved.loadIcon(pm))
            } else ""
        }.getOrDefault("")
        return JSONObject().apply {
            put("label", "Телефон")
            put("packageName", PHONE_SHORTCUT_ID)
            put("icon", "☎")
            put("color", "#21875C")
            put("iconBase64", base64)
        }
    }

    private fun openSystemPhone() {
        val selected = defaultDialerPackage()
        val requests = dialIntents()
        val scoped = if (selected != null) requests.map { Intent(it).setPackage(selected) } else emptyList()
        // Try the actual default dialer first. If OEM-specific dispatch fails,
        // let Android resolve the standard dial intent. Do not start Contacts'
        // generic launcher activity or initiate a phone call automatically.
        for (intent in scoped + requests) {
            try {
                appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                onAppLaunched?.invoke(selected ?: PHONE_SHORTCUT_ID)
                return
            } catch (_: android.content.ActivityNotFoundException) {
                // Try the next standard variant.
            } catch (_: SecurityException) {
                // Some OEMs restrict particular activities.
            } catch (_: Exception) {
                // Do not crash the launcher on an OEM-specific dispatch failure.
            }
        }
        showToast("Не удалось открыть системное приложение «Телефон»")
    }

    private val smsCandidates = listOf(
        "com.android.mms",
        "com.google.android.apps.messaging",
        "com.samsung.android.messaging",
        "com.miui.smsextra",
        "com.oneplus.mms",
        "com.coloros.mms",
        "com.oplus.mms",
        "com.huawei.message"
    )

    private val cameraCandidates = listOf(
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

    fun getInstalledApps(
        limit: Int = Int.MAX_VALUE,
        excludedPackages: Set<String> = emptySet()
    ): List<LauncherAppItem> {
        val pm = appContext.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveList = queryLauncherActivities(pm, mainIntent)
        val seenPackages = HashSet<String>()
        val excludedLower = excludedPackages.map { it.lowercase() }.toSet()

        return resolveList
            .mapNotNull { ri ->
                val pkgName = ri.activityInfo?.packageName ?: return@mapNotNull null
                if (pkgName == appContext.packageName) return@mapNotNull null
                if (pkgName.lowercase() in excludedLower) return@mapNotNull null
                if (!seenPackages.add(pkgName)) return@mapNotNull null

                val label = ri.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgName }
                val drawable = ri.loadIcon(pm)
                val base64 = getCachedIconBase64(pkgName, drawable)

                LauncherAppItem(label = label, packageName = pkgName, iconBase64 = base64)
            }
            .sortedWith(compareBy({ categorize(it.packageName, it.label) }, { it.label.lowercase() }))
            .let { if (limit == Int.MAX_VALUE) it else it.take(limit) }
    }

    private fun resolveSlotPackage(
        pm: PackageManager,
        candidates: List<String>,
        fallbackIntent: Intent? = null
    ): Pair<String, ResolveInfo>? {
        for (pkg in candidates) {
            val launchIntent = pm.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                val info = queryLauncherActivities(pm, launchIntent).firstOrNull()
                if (info != null && pkg != appContext.packageName) return pkg to info
            }
            if (fallbackIntent != null) {
                val intentForPkg = Intent(fallbackIntent).apply { setPackage(pkg) }
                val resolved = queryLauncherActivities(pm, intentForPkg).firstOrNull()
                if (resolved != null && pkg != appContext.packageName) return pkg to resolved
            }
        }
        if (fallbackIntent != null) {
            val resolved = queryLauncherActivities(pm, fallbackIntent)
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == appContext.packageName) continue
                return pkg to ri
            }
        }
        return null
    }

    private fun resolveDefaultDockEntries(pm: PackageManager): List<Pair<String, ResolveInfo>> {
        val smsIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
        val cameraIntent = Intent("android.media.action.STILL_IMAGE_CAMERA")

        val slots = listOf(
            resolveSlotPackage(pm, smsCandidates, smsIntent),
            resolveSlotPackage(pm, cameraCandidates, cameraIntent)
        )

        val result = mutableListOf<Pair<String, ResolveInfo>>()
        val addedPackages = mutableSetOf<String>()

        for (entry in slots) {
            val (pkg, resolveInfo) = entry ?: continue
            if (!addedPackages.add(pkg.lowercase())) continue
            result.add(pkg to resolveInfo)
        }
        return result
    }

    fun getDefaultDockPackages(): Set<String> {
        val pm = appContext.packageManager
        return resolveDefaultDockEntries(pm).map { it.first }.toSet()
    }

    fun buildPagesJson(
        appsPerPage: Int = 24,
        minPages: Int = 6,
        excludedPackages: Set<String> = getDefaultDockPackages()
    ): String {
        val allApps = getInstalledApps(excludedPackages = excludedPackages)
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

    // Phone has its own stable shortcut; Contacts remains an ordinary application.
    // On a new layout the phone is the first dock item, followed by SMS and camera.
    fun buildDockJson(): String {
        val pm = appContext.packageManager
        val entries = resolveDefaultDockEntries(pm)
        val dock = JSONArray()
        buildPhoneShortcut(pm)?.let { dock.put(it) }

        for ((pkg, resolveInfo) in entries) {
            val label = resolveInfo.loadLabel(pm)?.toString().orEmpty().ifBlank { pkg }
            val drawable = resolveInfo.loadIcon(pm)
            val base64 = getCachedIconBase64(pkg, drawable)

            dock.put(JSONObject().apply {
                put("label", label)
                put("packageName", pkg)
                put("iconBase64", base64)
                put("color", "#1f2937")
            })
        }

        return dock.toString()
    }

    @JavascriptInterface
    fun getDockApps(): String = buildDockJson()

    @JavascriptInterface
    fun openAppInfo(packageName: String) {
        if (packageName.isBlank()) return
        mainHandler.post {
            val actualPackage = if (packageName == PHONE_SHORTCUT_ID) {
                defaultDialerPackage()
                    ?: resolveDialActivity(appContext.packageManager, null)?.activityInfo?.packageName
            } else packageName
            if (actualPackage.isNullOrBlank()) {
                showToast("Системное приложение «Телефон» не найдено")
                return@post
            }
            try {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:$actualPackage")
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
            if (packageName == PHONE_SHORTCUT_ID) {
                openSystemPhone()
                return@post
            }
            if (packageName.isBlank()) {
                Toast.makeText(appContext, "Для «$fallbackLabel» не привязан пакет", Toast.LENGTH_SHORT).show()
                return@post
            }
            val pm = appContext.packageManager
            try {
                val intent = pm.getLaunchIntentForPackage(packageName)
                    ?: listOf(
                        Intent(Intent.ACTION_DIAL),
                        Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
                        Intent("android.media.action.STILL_IMAGE_CAMERA")
                    ).map { it.setPackage(packageName) }.firstOrNull { it.resolveActivity(pm) != null }
                if (intent == null) {
                    showToast("Не удалось запустить $fallbackLabel")
                } else {
                    appContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    onAppLaunched?.invoke(packageName)
                }
            } catch (_: Exception) {
                showToast("Не удалось запустить $fallbackLabel")
            }
        }
    }

    @JavascriptInterface
    fun getAppliedThemeId(): String =
        appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            .getString("theme_id", "default") ?: "default"

    @JavascriptInterface
    fun getAppliedTheme(): String =
        appContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            .getString("theme_json", "") ?: ""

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
                    applyWallpaperFromAssetsAsync(wallpaperPath)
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

    fun invalidateIcon(packageName: String) {
        if (packageName.matches(Regex("[A-Za-z0-9_.]+"))) {
            File(appContext.filesDir, "icon_cache/$packageName.png").delete()
        }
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
