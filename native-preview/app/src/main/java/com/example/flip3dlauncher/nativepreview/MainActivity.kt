package com.example.flip3dlauncher.nativepreview

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.FrameMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.Window
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

private fun Context.dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()
private fun glass(context: Context, corner: Float = 24f) = GradientDrawable().apply {
    setColor(0x36FFFFFF)
    cornerRadius = context.dp(corner).toFloat()
    setStroke(context.dp(1f), 0x44FFFFFF)
}
private data class Entry(val label: String, val icon: Drawable?, val intent: Intent?, val glyph: String = "✦")

/** Standalone performance experiment; never reads or updates the released launcher. */
class MainActivity : Activity() {
    private lateinit var deck: CarouselDeck
    private lateinit var dock: LinearLayout
    private lateinit var clock: TextView
    private lateinit var dots: LinearLayout
    private lateinit var testButton: TextView
    private lateinit var status: TextView
    private val loader = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val metricsThread = HandlerThread("frame-metrics")
    private var installed = emptyList<Entry>()
    private var ready = false
    private var runningTest = false
    private var metricsRegistered = false
    private var direction = 1
    private var testStart = 0L
    @Volatile private var stats: FrameStats? = null

    private val metricListener = Window.OnFrameMetricsAvailableListener { _, frame, missed ->
        stats?.add(frame.getMetric(FrameMetrics.TOTAL_DURATION), missed)
    }
    private val endTest = Runnable { finishTest(false) }
    private val updateClock = object : Runnable {
        override fun run() {
            if (isDestroyed) return
            clock.text = SimpleDateFormat("EEE, d MMMM\nHH:mm", Locale("ru")).format(Date())
            main.postDelayed(this, 60000L - System.currentTimeMillis() % 60000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xff10141c.toInt()
        window.navigationBarColor = 0xff10141c.toInt()
        metricsThread.start()

        val root = FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xff08252b.toInt(), 0xff155e75.toInt()))
            clipChildren = true
        }
        setContentView(root)
        // Register after the decor exists; an OEM that rejects metrics must not
        // prevent the preview screen from launching.
        root.post {
            if (!isDestroyed) {
                metricsRegistered = runCatching {
                    window.addOnFrameMetricsAvailableListener(metricListener, Handler(metricsThread.looper))
                }.isSuccess
            }
        }

        deck = CarouselDeck(this) { entry -> open(entry) }.apply {
            onPageChanged = { index -> highlightDot(index) }
        }
        root.addView(deck, FrameLayout.LayoutParams(-1, -1).apply {
            topMargin = dp(84f)
            bottomMargin = dp(138f)
        })

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        clock = text("", 19f).apply { typeface = Typeface.DEFAULT_BOLD }
        header.addView(clock, LinearLayout.LayoutParams(0, -2, 1f))
        val apps = pill("Приложения") { showApps() }
        testButton = pill("Тест 10 с") { if (runningTest) finishTest(true) else beginTest() }
        header.addView(apps)
        header.addView(testButton, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(5f) })
        root.addView(header, FrameLayout.LayoutParams(-1, -2, Gravity.TOP).apply {
            topMargin = dp(12f); leftMargin = dp(14f); rightMargin = dp(14f)
        })

        status = text("Загрузка приложений…", 11f).apply {
            gravity = Gravity.CENTER
            setTextColor(0xdcFFFFFF.toInt())
        }
        root.addView(status, FrameLayout.LayoutParams(-1, dp(29f), Gravity.BOTTOM).apply {
            bottomMargin = dp(4f); leftMargin = dp(8f); rightMargin = dp(8f)
        })
        dots = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        root.addView(dots, FrameLayout.LayoutParams(-2, dp(24f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(32f)
        })
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = glass(this@MainActivity)
            setPadding(dp(9f), dp(7f), dp(9f), dp(6f))
        }
        root.addView(dock, FrameLayout.LayoutParams(-2, dp(77f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(57f)
        })

        loader.execute {
            val snapshot = runCatching { loadEntries() }.getOrElse { Pair(emptyList(), emptyList()) }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                installed = snapshot.first
                // At least three populated surfaces for meaningful animation tests on sparse devices.
                val items = installed.toMutableList()
                while (items.size < 49) {
                    val n = items.size + 1
                    items.add(Entry("Демо $n", null, null, ('A' + (n % 26)).toString()))
                }
                deck.setEntries(items)
                val cellWidth = min(dp(65f), (resources.displayMetrics.widthPixels - dp(30f)) / 5)
                snapshot.second.forEach { entry ->
                    dock.addView(IconTile(this, entry) { open(entry) }, LinearLayout.LayoutParams(cellWidth, -1))
                }
                dock.visibility = if (snapshot.second.isEmpty()) View.INVISIBLE else View.VISIBLE
                renderDots()
                ready = true
                status.text = "Карусель · нативно · ${refreshHz().roundToInt()} Гц"
            }
        }
    }

    private fun text(value: String, size: Float) = TextView(this).apply {
        text = value; textSize = size; setTextColor(Color.WHITE)
        includeFontPadding = false
    }

    private fun pill(label: String, click: () -> Unit) = text(label, 12f).apply {
        gravity = Gravity.CENTER
        background = glass(this@MainActivity, 18f)
        setPadding(dp(10f), dp(12f), dp(10f), dp(12f))
        setOnClickListener { click() }
    }

    @Suppress("DEPRECATION")
    private fun loadEntries(): Pair<List<Entry>, List<Entry>> {
        val pm = packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(mainIntent, 0)
            .filter { it.activityInfo.enabled && it.activityInfo.packageName != packageName }
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { r ->
                runCatching {
                    val component = android.content.ComponentName(r.activityInfo.packageName, r.activityInfo.name)
                    Entry(r.loadLabel(pm).toString(), r.loadIcon(pm), Intent(mainIntent).setComponent(component))
                }.getOrNull()
            }
            .sortedBy { it.label.lowercase(Locale.ROOT) }
            .take(240)

        val dockItems = ArrayList<Entry>()
        val excluded = HashSet<String>()
        fun addDock(label: String, request: Intent, glyph: String, preservePackage: Boolean = false) {
            val resolved = pm.resolveActivity(request, PackageManager.MATCH_DEFAULT_ONLY)
            if (resolved == null || resolved.activityInfo.packageName == "android" ||
                resolved.activityInfo.packageName == packageName) return
            val pkg = resolved.activityInfo.packageName
            val icon = if (preservePackage && resolved.loadLabel(pm).toString().lowercase(Locale.ROOT)
                    .let { it.contains("контакт") || it.contains("contact") }) null
                else runCatching { resolved.loadIcon(pm) }.getOrNull()
            dockItems.add(Entry(label, icon, request, glyph))
            if (!preservePackage) excluded.add(pkg)
        }
        // Dialing opens the keypad; it never initiates a call.
        addDock("Телефон", Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), "☎", true)
        if (dockItems.isEmpty()) addDock("Телефон", Intent(Intent.ACTION_DIAL), "☎", true)
        addDock("Сообщения", Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), "✉")
        addDock("Камера", Intent("android.media.action.STILL_IMAGE_CAMERA"), "◉")
        return Pair(apps.filterNot { entry ->
            val pkg = entry.intent?.component?.packageName
            pkg != null && pkg in excluded
        }, dockItems)
    }

    private fun open(entry: Entry) {
        if (runningTest || entry.intent == null) return
        try { startActivity(Intent(entry.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: Exception) { Toast.makeText(this, "Не удалось открыть ${entry.label}", Toast.LENGTH_SHORT).show() }
    }

    private fun showApps() {
        if (!ready || runningTest) return
        if (installed.isEmpty()) { Toast.makeText(this, "Нет доступных приложений", Toast.LENGTH_SHORT).show(); return }
        AlertDialog.Builder(this).setTitle("Приложения")
            .setItems(installed.map { it.label }.toTypedArray()) { _, i -> open(installed[i]) }
            .setNegativeButton("Закрыть", null).show()
    }

    private fun renderDots() {
        dots.removeAllViews()
        repeat(deck.pageCount) { index ->
            dots.addView(View(this).apply {
                setOnClickListener { if (!runningTest) deck.goTo(index) }
                contentDescription = "Экран ${index+1}"
            }, LinearLayout.LayoutParams(dp(19f), dp(9f)).apply { marginStart = dp(2f); marginEnd = dp(2f) })
        }
        highlightDot(deck.currentIndex)
    }

    private fun highlightDot(index: Int) {
        for (i in 0 until dots.childCount) {
            dots.getChildAt(i).background = GradientDrawable().apply {
                cornerRadius = dp(8f).toFloat()
                setColor(if (i == index) Color.WHITE else 0x55FFFFFF)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun refreshHz(): Float = windowManager.defaultDisplay.refreshRate.coerceAtLeast(1f)

    private fun beginTest() {
        if (!ready || deck.pageCount < 2 || runningTest) return
        runningTest = true
        deck.inputEnabled = false
        testButton.text = "Стоп"
        status.text = "Тест: автоматическое перелистывание…"
        testStart = SystemClock.elapsedRealtime()
        stats = FrameStats()
        main.postDelayed(endTest, 10000L)
        nextTestMotion()
    }

    private fun nextTestMotion() {
        if (!runningTest) return
        val current = deck.currentIndex
        if (current >= deck.pageCount - 1) direction = -1
        if (current <= 0) direction = 1
        deck.goTo(current + direction) {
            // Prevent recursive calls when system animations are disabled.
            main.post { nextTestMotion() }
        }
    }

    private fun finishTest(cancelled: Boolean) {
        if (!runningTest) return
        runningTest = false
        main.removeCallbacks(endTest)
        val sample = stats
        stats = null
        deck.stopAndSettle()
        deck.inputEnabled = true
        testButton.text = "Тест 10 с"
        if (cancelled || sample == null) {
            status.text = "Тест остановлен"
            return
        }
        val hz = refreshHz()
        val result = sample.report(hz, (SystemClock.elapsedRealtime() - testStart) / 1000.0)
        status.text = result
        AlertDialog.Builder(this).setTitle("Карусель · Native")
            .setMessage(result + "\n\nВремя кадра — FrameMetrics.TOTAL_DURATION; это не гарантия FPS. Потерянные отчёты отмечены отдельно. Сравни с GPU-профилем WebView на том же устройстве.")
            .setPositiveButton("ОК", null).show()
    }

    override fun onResume() {
        super.onResume()
        main.removeCallbacks(updateClock)
        if (::clock.isInitialized) main.post(updateClock)
    }
    override fun onPause() {
        main.removeCallbacks(updateClock)
        if (runningTest) finishTest(true)
        if (::deck.isInitialized) deck.stopAndSettle()
        super.onPause()
    }
    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        stats = null
        if (metricsRegistered) window.removeOnFrameMetricsAvailableListener(metricListener)
        metricsThread.quitSafely()
        loader.shutdownNow()
        super.onDestroy()
    }
}

/** FrameMetrics is copied immediately on its listener thread; no logging per frame. */
private class FrameStats {
    private val durations = ArrayList<Double>()
    private var missedReports = 0
    @Synchronized fun add(ns: Long, missed: Int) {
        missedReports += missed
        if (ns > 0) durations.add(ns / 1e6)
    }
    @Synchronized fun report(hz: Float, seconds: Double): String {
        if (durations.isEmpty()) return "Нет метрик кадра. Повтори тест."
        val sorted = durations.sorted()
        fun percentile(q: Double) = sorted[((sorted.size - 1) * q).roundToInt()]
        val budget = 1000.0 / hz
        val within = 100.0 * durations.count { it <= budget } / durations.size
        return String.format(Locale.US, "%.0f Гц · P50 %.1f мс · P95 %.1f мс\nВ бюджете %.0f%% · отчётов %d за %.1f с · пропущено отчётов %d",
            hz, percentile(.50), percentile(.95), within, sorted.size, seconds, missedReports)
    }
}

private class IconTile(context: Context, entry: Entry, click: () -> Unit) : ViewGroup(context) {
    private val icon = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        setImageDrawable(entry.icon)
        background = glass(context, 15f)
    }
    private val glyph = TextView(context).apply {
        gravity = Gravity.CENTER
        text = if (entry.icon == null) entry.glyph else ""
        textSize = 25f
        setTextColor(Color.WHITE)
    }
    private val label = TextView(context).apply {
        text = entry.label
        textSize = 10f
        gravity = Gravity.CENTER
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(Color.WHITE)
        includeFontPadding = false
    }
    init {
        listOf(icon, glyph, label).forEach { addView(it, LayoutParams(-2, -2)) }
        contentDescription = entry.label
        setOnClickListener { click() }
    }
    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val height = MeasureSpec.getSize(h)
        setMeasuredDimension(width, height)
        val cap = min(context.dp(24f), height / 3)
        val size = min(context.dp(53f), min(width - context.dp(5f), height - cap - context.dp(4f))).coerceAtLeast(0)
        icon.measure(exact(size), exact(size))
        glyph.measure(exact(size), exact(size))
        label.measure(exact(width), exact(cap))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val size = icon.measuredWidth
        val textH = label.measuredHeight
        val x = (width-size)/2
        val y = ((height-size-textH-context.dp(4f))/2).coerceAtLeast(0)
        icon.layout(x,y,x+size,y+size)
        glyph.layout(x,y,x+size,y+size)
        label.layout(0,y+size+context.dp(4f),width,y+size+context.dp(4f)+textH)
    }
    private fun exact(n: Int) = MeasureSpec.makeMeasureSpec(n, MeasureSpec.EXACTLY)
}

/** A static 4x6 native page. Layout takes place only when measured, not per animation frame. */
private class GridPage(context: Context, entries: List<Entry>, open: (Entry)->Unit): ViewGroup(context) {
    init {
        clipChildren = false
        entries.forEach { entry -> addView(IconTile(context, entry) { open(entry) }, LayoutParams(-2,-2)) }
    }
    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w)
        val height = MeasureSpec.getSize(h)
        setMeasuredDimension(width,height)
        val usable = (width - context.dp(28f)).coerceAtLeast(0)
        for (i in 0 until childCount) {
            val col = i%4; val row = i/4
            val cw = usable*(col+1)/4 - usable*col/4
            val ch = height*(row+1)/6 - height*row/6
            getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw,MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(ch,MeasureSpec.EXACTLY))
        }
    }
    override fun onLayout(changed:Boolean,l:Int,t:Int,r:Int,b:Int) {
        val side = context.dp(14f)
        val usable = (width - 2*side).coerceAtLeast(0)
        for(i in 0 until childCount) {
            val x=side+usable*(i%4)/4; val y=height*(i/4)/6
            val child=getChildAt(i)
            child.layout(x,y,x+child.measuredWidth,y+child.measuredHeight)
        }
    }
}

/** Hardware-accelerated native transforms approximate the existing WebView Carousel:
 * same horizontal distance, rotation, scale and alpha. CSS depth is approximated
 * with a perspective scale and native Z order; neighboring surfaces stay visible. */
private class CarouselDeck(context: Context, private val open: (Entry)->Unit): FrameLayout(context) {
    private val surfaces = ArrayList<GridPage>()
    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var startProgress = 0f
    private var dragging = false
    private var activeIndex = -1
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    var inputEnabled = true
    var onPageChanged: ((Int)->Unit)? = null
    val pageCount get() = surfaces.size
    val currentIndex get() = progress.roundToInt().coerceIn(0, (pageCount-1).coerceAtLeast(0))

    init { clipChildren=false; clipToPadding=false; isClickable=true }
    fun setEntries(entries: List<Entry>) {
        animator?.cancel()
        removeAllViews(); surfaces.clear()
        entries.chunked(24).forEachIndexed { i, group ->
            val page=GridPage(context, group) { entry ->
                if (!dragging && inputEnabled && abs(progress-i)<0.02f) open(entry)
            }
            page.cameraDistance=context.dp(1100f).toFloat()
            surfaces.add(page)
            addView(page, LayoutParams(-1,-1))
        }
        progress=0f;activeIndex=-1;applyProgress()
    }
    override fun onSizeChanged(w:Int,h:Int,oldw:Int,oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        applyProgress()
    }
    private fun applyProgress(){
        if(pageCount==0)return
        for(i in surfaces.indices){
            val p=surfaces[i];val d=i-progress;val a=abs(d)
            val visible=a<=1.35f
            val wanted=if(visible) View.VISIBLE else View.INVISIBLE
            if(p.visibility!=wanted)p.visibility=wanted
            if(!visible)continue
            val perspective=1100f/(1100f+a*170f)
            p.translationX=d*width*.78f*perspective
            p.rotationY=-d*48f
            val scale=(1f-min(a,1.4f)*.08f)*perspective
            p.scaleX=scale;p.scaleY=scale
            p.alpha=(1f-a*.68f).coerceAtLeast(0f)
            p.translationZ=-a*context.dp(170f)
            // Only the active page exposes its controls to accessibility.
            val access=if(i==currentIndex) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            if(p.importantForAccessibility!=access)p.importantForAccessibility=access
        }
        if(currentIndex!=activeIndex){activeIndex=currentIndex;onPageChanged?.invoke(activeIndex)}
    }
    fun goTo(index:Int, finished:(()->Unit)?=null){
        if(pageCount==0)return
        animator?.cancel()
        var cancelled=false
        val target=index.coerceIn(0,pageCount-1).toFloat()
        animator=ValueAnimator.ofFloat(progress,target).apply {
            duration=360L
            interpolator=DecelerateInterpolator(1.25f)
            addUpdateListener { value ->
                progress=value.animatedValue as Float
                applyProgress()
            }
            addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationCancel(animation:Animator){cancelled=true}
                override fun onAnimationEnd(animation:Animator){
                    if(!cancelled){progress=target;applyProgress();finished?.invoke()}
                }
            })
            start()
        }
    }
    fun stopAndSettle(){
        animator?.cancel();animator=null;dragging=false
        progress=currentIndex.toFloat();applyProgress()
    }
    override fun onInterceptTouchEvent(event:MotionEvent):Boolean {
        if(!inputEnabled)return true
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN -> {downX=event.x;downY=event.y;startProgress=progress;dragging=false}
            MotionEvent.ACTION_MOVE -> {
                val dx=event.x-downX
                if(abs(dx)>slop && abs(dx)>abs(event.y-downY)){
                    animator?.cancel();startProgress=progress;dragging=true;return true
                }
            }
        }
        return false
    }
    override fun onTouchEvent(event:MotionEvent):Boolean{
        if(!inputEnabled || pageCount==0)return true
        when(event.actionMasked){
            MotionEvent.ACTION_DOWN -> {downX=event.x;downY=event.y;startProgress=progress;return true}
            MotionEvent.ACTION_MOVE -> {
                val dx=event.x-downX
                if(!dragging && abs(dx)>slop){animator?.cancel();startProgress=progress;dragging=true}
                if(dragging){
                    progress=(startProgress-dx/(width.coerceAtLeast(1)*.78f)).coerceIn(0f,(pageCount-1).toFloat())
                    applyProgress()
                }
                return true
            }
            MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL -> {
                if(dragging){
                    val dx=event.x-downX
                    val target=if(event.actionMasked==MotionEvent.ACTION_UP && abs(dx)>width*.20f)
                        startProgress.roundToInt() + if(dx<0) 1 else -1
                    else currentIndex
                    dragging=false;goTo(target)
                } else if(event.actionMasked==MotionEvent.ACTION_UP)performClick()
                return true
            }
        }
        return true
    }
    override fun performClick():Boolean {super.performClick();return true}
}
