package com.example.flip3dlauncher.nativepreview

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.widget.*
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity:Activity(){
    private lateinit var deck:Deck
    private lateinit var root:FrameLayout
    private lateinit var clock:TextView
    private lateinit var dateLabel:TextView
    private lateinit var prefs:android.content.SharedPreferences
    private val workspace=Workspace()
    private val main=Handler(Looper.getMainLooper())
    private val loader=Executors.newSingleThreadExecutor()
    private val metricsThread=HandlerThread("frame-metrics")
    private var registered=false
    private var running=false
    private var direction=1
    private var started=0L
    @Volatile private var stats:Stats?=null
    private var catalog=emptyMap<String,AppInfo>()
    private var effect=8;private var palette=0;private var reduced=false
    private var ready=false;private var refreshPending=false
    private var dialog:android.app.Dialog?=null
    private var lastCatalogRefresh=0L
    private var catalogReceiverRegistered=false
    private val catalogReceiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){
        lastCatalogRefresh=0L
        if(ready&&!isFinishing&&hasWindowFocus())refreshApps()
    }}
    private val metricListener=Window.OnFrameMetricsAvailableListener{_,m,missed->stats?.add(m.getMetric(FrameMetrics.TOTAL_DURATION),missed)}
    private val stopBenchmark=Runnable{finishBenchmark(false)}
    private val tick=object:Runnable{override fun run(){if(!isDestroyed&&::clock.isInitialized){val now=Date();dateLabel.text=SimpleDateFormat("EEE, d MMMM",Locale("ru")).format(now).replaceFirstChar{it.uppercase()};clock.text=SimpleDateFormat("HH:mm",Locale("ru")).format(now);main.postDelayed(this,60000-System.currentTimeMillis()%60000)}}}
    private fun dp(v:Float)=(v*resources.displayMetrics.density).roundToInt()
    private fun glass(radius:Float=20f)=GradientDrawable().apply{setColor(0x35FFFFFF);cornerRadius=dp(radius).toFloat();setStroke(dp(1f),0x40FFFFFF)}
    private fun txt(s:String,size:Float=14f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.WHITE);includeFontPadding=false;gravity=Gravity.CENTER}
    private fun button(s:String,action:()->Unit)=txt(s,12f).apply{background=glass(18f);setPadding(dp(13f),dp(11f),dp(13f),dp(11f));setOnClickListener{action()}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        prefs=getSharedPreferences("launcher_prefs",MODE_PRIVATE)
        effect=prefs.getInt("native_effect",8).coerceIn(effects.indices);palette=prefs.getInt("native_palette",0).coerceIn(palettes.indices);reduced=prefs.getBoolean("native_reduced_motion",false)
        window.statusBarColor=0xff101218.toInt();window.navigationBarColor=0xff101218.toInt()
        root=FrameLayout(this);setContentView(root)
        deck=Deck(this).apply{model=workspace;onOpen={launch(it)};onChanged={if(ready&&!running)save()};onDrawer={showDrawer()};onRename={rename(it)};onAdd={addToFolder(it)};setAppearance(effect,palette,reduced)}
        root.addView(deck,FrameLayout.LayoutParams(-1,-1))
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        val timeColumn=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;gravity=Gravity.START}
        dateLabel=txt("",11f).apply{gravity=Gravity.START;setSingleLine(true);ellipsize=android.text.TextUtils.TruncateAt.END;alpha=.82f}
        clock=txt("",29f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);letterSpacing=-.04f}
        timeColumn.addView(dateLabel,LinearLayout.LayoutParams(-1,-2));timeColumn.addView(clock,LinearLayout.LayoutParams(-1,-2))
        header.addView(timeColumn,LinearLayout.LayoutParams(0,-2,1f))
        header.addView(button("▦ Приложения"){showDrawer()})
        header.addView(button("◐ Темы"){showThemes()},LinearLayout.LayoutParams(-2,-2).apply{marginStart=dp(5f)})
        root.addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply {topMargin=dp(12f);leftMargin=dp(15f);rightMargin=dp(15f)})
        val filter=IntentFilter().apply{addAction(Intent.ACTION_PACKAGE_ADDED);addAction(Intent.ACTION_PACKAGE_REMOVED);addAction(Intent.ACTION_PACKAGE_CHANGED);addDataScheme("package")}
        catalogReceiverRegistered=runCatching{if(Build.VERSION.SDK_INT>=33)registerReceiver(catalogReceiver,filter,Context.RECEIVER_NOT_EXPORTED)else @Suppress("DEPRECATION") registerReceiver(catalogReceiver,filter)}.isSuccess
        metricsThread.start();root.post{if(!isDestroyed)registered=runCatching{window.addOnFrameMetricsAvailableListener(metricListener,Handler(metricsThread.looper))}.isSuccess}
        refreshApps()
    }
    private fun icon(drawable:Drawable?):Bitmap?=runCatching{
        if(drawable==null)return null
        val size=dp(56f).coerceIn(64,160);Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888).also{b->val c=Canvas(b);val old=Rect(drawable.bounds);drawable.setBounds(0,0,size,size);drawable.draw(c);drawable.bounds=old}
    }.getOrNull()
    @Suppress("DEPRECATION")
    private fun loadCatalog():Pair<Map<String,AppInfo>,List<String>>{
        val pm=packageManager
        val apps=linkedMapOf<String,AppInfo>();val defaults=mutableListOf<String>()
        val mainIntent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos=pm.queryIntentActivities(mainIntent,0).filter{it.activityInfo.enabled&&it.activityInfo.exported&&it.activityInfo.packageName!=packageName}
        fun categorize(pkg:String,label:String)=when{listOf("com.android.","com.samsung.","com.sec.","com.miui.","com.xiaomi.","com.oneplus.","com.oplus.","com.coloros.","com.huawei.","com.honor.").any{pkg.startsWith(it)}->0;pkg.startsWith("com.google.")->1;label.lowercase().let{it.contains("game")||it.contains("игр")}->2;else->3}
        val normal=infos.distinctBy{it.activityInfo.packageName}.sortedWith(compareBy({categorize(it.activityInfo.packageName,it.loadLabel(pm).toString())},{it.loadLabel(pm).toString().lowercase(Locale.ROOT)}))
        val selected=runCatching{getSystemService(TelecomManager::class.java)?.defaultDialerPackage}.getOrNull()
        val requests=listOf(Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),Intent(Intent.ACTION_DIAL))
        val phone=(requests.map{Intent(it).setPackage(selected)}+requests).firstNotNullOfOrNull{intent->pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)?.takeIf{it.activityInfo.packageName !in listOf("android",packageName) && (selected==null||it.activityInfo.packageName==selected)}}
        if(phone!=null||selected!=null||pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)){
            val d=phone?.takeUnless{it.loadLabel(pm).toString().lowercase().let{n->n.contains("contact")||n.contains("контакт")}}?.let{runCatching{it.loadIcon(pm)}.getOrNull()}
            apps[PHONE]=AppInfo(PHONE,"Телефон",icon(d),Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),"☎");defaults.add(PHONE)
        }
        fun defaultSlot(intent:Intent){
            val info=(listOfNotNull(pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY))+pm.queryIntentActivities(intent,0)).firstOrNull{it.activityInfo.packageName !in listOf("android",packageName)&& it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.packageName !in apps}?:return
            val pkg=info.activityInfo.packageName
            apps[pkg]=AppInfo(pkg,info.loadLabel(pm).toString(),icon(runCatching{info.loadIcon(pm)}.getOrNull()),pm.getLaunchIntentForPackage(pkg)?:Intent(intent).setPackage(pkg));defaults.add(pkg)
        }
        defaultSlot(Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")));defaultSlot(Intent("android.media.action.STILL_IMAGE_CAMERA"))
        normal.forEach{ri->runCatching{val pkg=ri.activityInfo.packageName;if(pkg !in apps)apps[pkg]=AppInfo(pkg,ri.loadLabel(pm).toString(),icon(ri.loadIcon(pm)),pm.getLaunchIntentForPackage(pkg)?:Intent(mainIntent).setComponent(ComponentName(pkg,ri.activityInfo.name)))}}
        return apps to defaults
    }
    private fun refreshApps(){
        if(refreshPending||isFinishing)return
        refreshPending=true;loader.execute {
            val result=runCatching{loadCatalog()};main.post{
                refreshPending=false;if(isDestroyed||isFinishing)return@post
                result.onSuccess{(apps,defaults)->
                    if(apps.isEmpty()&&ready)return@onSuccess
                    val saved=if(ready)workspace.json() else prefs.getString("workspace_layout_v1",null)
                    catalog=apps;deck.closeFolder();workspace.reconcile(apps.keys,defaults,saved);deck.catalog=apps;deck.resetData();ready=true;lastCatalogRefresh=SystemClock.elapsedRealtime();save()
                }.onFailure{toast("Не удалось обновить приложения")}
            }
        }
    }
    private fun save(){if(ready)prefs.edit().putString("workspace_layout_v1",workspace.json()).apply()}
    private fun launch(id:String){
        if(running)return
        if(id==PHONE){
            val selected=runCatching{getSystemService(TelecomManager::class.java)?.defaultDialerPackage}.getOrNull()
            val requests=listOf(Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),Intent(Intent.ACTION_DIAL))
            val options=(if(selected!=null)requests.map{Intent(it).setPackage(selected)}else emptyList())+requests
            for(intent in options){if(runCatching{startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.isSuccess)return}
            toast("Не удалось открыть Телефон");return
        }
        val app=catalog[id]?:return;runCatching{startActivity(Intent(app.intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))}.onFailure{toast("Не удалось открыть ${app.label}")}
    }
    private fun appInfo(id:String){val pkg=if(id==PHONE)runCatching{getSystemService(TelecomManager::class.java)?.defaultDialerPackage}.getOrNull() else id;if(pkg==null)return
        runCatching{startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:$pkg")))}.onFailure{toast("Не удалось открыть настройки")}}
    private fun homeSettings(){runCatching{startActivity(Intent(Settings.ACTION_HOME_SETTINGS))}.onFailure{toast("Выбери лаунчер в системных настройках")}}
    @Suppress("DEPRECATION")
    private fun isHome():Boolean=packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName==packageName
    private fun showDrawer(){
        if(!ready||running)return
        dialog?.dismiss()
        val drawer=android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar)
        drawer.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val bg=0xff10141c.toInt()
        fun shape(color:Int,r:Float=15f)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();setStroke(dp(1f),0xff384457.toInt())}
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg);setPadding(dp(18f),dp(18f),dp(18f),dp(12f))}
        val titleRow=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        val title=txt("Приложения",25f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
        titleRow.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        val close=txt("×",26f).apply{background=shape(0xff1b2433.toInt(),14f);setOnClickListener{drawer.dismiss()}}
        titleRow.addView(close,LinearLayout.LayoutParams(dp(40f),dp(40f)));box.addView(titleRow)
        val searchBox=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL;background=shape(0xff202836.toInt());setPadding(dp(12f),dp(4f),dp(12f),dp(4f))}
        searchBox.addView(txt("⌕",22f),LinearLayout.LayoutParams(dp(28f),dp(40f)))
        val search=EditText(this).apply{hint="Поиск приложений";isSingleLine=true;setTextColor(Color.WHITE);setHintTextColor(0xffa0aec0.toInt());background=null;textSize=15f;setPadding(dp(5f),0,0,0)}
        searchBox.addView(search,LinearLayout.LayoutParams(0,dp(44f),1f))
        box.addView(searchBox,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12f);bottomMargin=dp(12f)})
        val count=txt("",12f).apply{gravity=Gravity.START;setTextColor(0xffa0aec0.toInt())}
        box.addView(count)
        val list=ListView(this).apply{divider=android.graphics.drawable.ColorDrawable(0x0dFFFFFF);dividerHeight=dp(1f);setBackgroundColor(bg)}
        box.addView(list,LinearLayout.LayoutParams(-1,0,1f).apply{topMargin=dp(5f)})
        val footer=LinearLayout(this).apply{gravity=Gravity.CENTER}
        val theme=txt("Оформление",12f).apply{background=shape(0xff263247.toInt(),13f);setOnClickListener{drawer.dismiss();showThemes()}}
        val home=txt(if(isHome())"Лаунчер по умолчанию ✓" else "Выбрать лаунчер",12f).apply{background=shape(0xff263247.toInt(),13f);setOnClickListener{drawer.dismiss();homeSettings()}}
        footer.addView(theme,LinearLayout.LayoutParams(0,dp(46f),1f).apply{marginEnd=dp(5f)})
        footer.addView(home,LinearLayout.LayoutParams(0,dp(46f),1f).apply{marginStart=dp(5f)})
        box.addView(footer,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12f)})
        var filtered=catalog.values.sortedBy{it.label.lowercase(Locale("ru"))}
        val adapter=object:BaseAdapter(){
            override fun getCount()=filtered.size
            override fun getItem(i:Int)=filtered[i]
            override fun getItemId(i:Int)=i.toLong()
            override fun getView(i:Int,convert:View?,parent:ViewGroup):View{
                val app=filtered[i]
                val row=LinearLayout(this@MainActivity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(2f),dp(8f),0,dp(8f))}
                val iconFrame=FrameLayout(this@MainActivity).apply{background=shape(0xff263449.toInt(),11f);clipToOutline=true}
                if(app.icon!=null)iconFrame.addView(ImageView(this@MainActivity).apply{setImageBitmap(app.icon);scaleType=ImageView.ScaleType.FIT_CENTER},FrameLayout.LayoutParams(-1,-1))
                else iconFrame.addView(txt(app.glyph,21f),FrameLayout.LayoutParams(-1,-1))
                row.addView(iconFrame,LinearLayout.LayoutParams(dp(38f),dp(38f)))
                val name=txt(app.label,14f).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;setPadding(dp(12f),0,dp(4f),0)}
                row.addView(name,LinearLayout.LayoutParams(0,dp(42f),1f))
                val details=txt("ⓘ",20f).apply{setTextColor(0xffaab8cf.toInt());contentDescription="О приложении ${app.label}";setOnClickListener{appInfo(app.id)}}
                row.addView(details,LinearLayout.LayoutParams(dp(42f),dp(42f)))
                val open={drawer.dismiss();launch(app.id)}
                name.setOnClickListener{open()};iconFrame.setOnClickListener{open()};row.setOnClickListener{open()};return row
            }
        }
        list.adapter=adapter;count.text="Всего: ${filtered.size}"
        search.addTextChangedListener(object:TextWatcher{
            override fun beforeTextChanged(s:CharSequence?,start:Int,count:Int,after:Int){}
            override fun onTextChanged(s:CharSequence?,start:Int,before:Int,countN:Int){
                val q=s.toString().trim().lowercase(Locale.ROOT)
                filtered=catalog.values.filter{it.label.lowercase(Locale.ROOT).contains(q)||it.id.lowercase(Locale.ROOT).contains(q)||(it.id==PHONE&&"телефон звонки звонилка набор номера dialer phone".contains(q))}.sortedBy{it.label.lowercase(Locale("ru"))}
                count.text=if(q.isEmpty())"Всего: ${filtered.size}" else if(filtered.isEmpty())"Ничего не найдено" else "Найдено: ${filtered.size}"
                adapter.notifyDataSetChanged()
            }
            override fun afterTextChanged(s:Editable?) {}
        })
        drawer.setContentView(box);dialog=drawer;drawer.show()
        drawer.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        drawer.window?.statusBarColor=bg;drawer.window?.navigationBarColor=bg
        drawer.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    private fun rename(slot:Slot){
        val f=workspace.get(slot) as? Item.Folder ?: return
        val edit=EditText(this).apply{setText(f.title);setSingleLine();filters=arrayOf(android.text.InputFilter.LengthFilter(24))}
        AlertDialog.Builder(this).setTitle("Название папки").setView(edit).setNegativeButton("Отмена",null).setPositiveButton("Сохранить"){_,_->if(workspace.rename(slot,edit.text.toString())){deck.resetData();save()}else toast("Этот номер папки уже занят")}.show()
    }
    private fun addToFolder(slot:Slot){
        val f=workspace.get(slot) as? Item.Folder ?: return
        val apps=catalog.values.filter{it.id !in f.apps&&workspace.locate(it.id)?.let{s->s.page>=0&&s.child<0}==true}.sortedBy{it.label.lowercase()}
        if(apps.isEmpty()){toast("Нет доступных приложений");return}
        AlertDialog.Builder(this).setTitle("Добавить в папку").setItems(apps.map{it.label}.toTypedArray()){_,i->
            val src=workspace.locate(apps[i].id);if(src!=null&&workspace.move(src,slot)){deck.closeFolder();deck.resetData();save()}}.setNegativeButton("Отмена",null).show()
    }
    private fun showThemes(){
        if(running)return
        dialog?.dismiss()
        dialog=Appearance(this,effect,palette,reduced,catalog,
            onApply={e,p,r->
                effect=e;palette=p;reduced=r
                prefs.edit().putInt("native_effect",e).putInt("native_palette",p).putBoolean("native_reduced_motion",r).apply()
                deck.setAppearance(e,p,r);toast("Оформление применено")
            },
            onHome={homeSettings()},onTest={beginBenchmark()})
        dialog?.show()
    }
    @Suppress("DEPRECATION")
    private fun hz()=windowManager.defaultDisplay.refreshRate.coerceAtLeast(1f)
    private fun beginBenchmark(){
        if(!ready||running)return
        if(workspace.pages.size<2){toast("Для теста нужно два экрана");return}
        if(reduced){toast("Отключи «Меньше движения» для теста");return}
        if(!registered){toast("Метрики кадров недоступны");return}
        running=true;deck.inputEnabled=false;stats=Stats();started=SystemClock.elapsedRealtime();main.postDelayed(stopBenchmark,10000);stepBenchmark()
    }
    private fun stepBenchmark(){if(!running)return;val i=deck.current;if(i>=deck.count-1)direction=-1;if(i<=0)direction=1;deck.goTo(i+direction){main.post{stepBenchmark()}}}
    private fun finishBenchmark(cancelled:Boolean){
        if(!running)return;running=false;main.removeCallbacks(stopBenchmark);val s=stats;stats=null;deck.settle();deck.inputEnabled=true;save()
        if(!cancelled&&s!=null)AlertDialog.Builder(this).setTitle(effects[effect].title+" · Native").setMessage(s.report(hz(),(SystemClock.elapsedRealtime()-started)/1000.0)+"\n\nFrameMetrics.TOTAL_DURATION — время обработки кадра, не гарантия фактических FPS.").setPositiveButton("ОК",null).show()
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);dialog?.dismiss();if(running)finishBenchmark(true);if(::deck.isInitialized)deck.home()}
    override fun onResume(){super.onResume();main.removeCallbacks(tick);main.post(tick);if(ready && (lastCatalogRefresh==0L || SystemClock.elapsedRealtime()-lastCatalogRefresh>60000))refreshApps()}
    override fun onPause(){main.removeCallbacks(tick);if(running)finishBenchmark(true);if(::deck.isInitialized)deck.settle();save();super.onPause()}
    @Deprecated("Native Back handling")
    override fun onBackPressed(){if(running){finishBenchmark(true);return};if(deck.closeFolder())return;deck.home()}
    override fun onDestroy(){if(catalogReceiverRegistered)unregisterReceiver(catalogReceiver);main.removeCallbacksAndMessages(null);stats=null;if(registered)window.removeOnFrameMetricsAvailableListener(metricListener);metricsThread.quitSafely();loader.shutdownNow();super.onDestroy()}
    private class Stats{
        private val values=ArrayList<Double>();private var missed=0
        @Synchronized fun add(ns:Long,miss:Int){missed+=miss;if(ns>0)values.add(ns/1e6)}
        @Synchronized fun report(hz:Float,seconds:Double):String{if(values.isEmpty())return "Нет метрик кадра";val s=values.sorted()
            fun q(x:Double)=s[((s.size-1)*x).roundToInt()]
            return String.format(Locale.US,"%.0f Гц · P50 %.1f мс · P95 %.1f мс\nВ бюджете %.0f%% · отчётов %d за %.1f с · пропущено отчётов %d",hz,q(.5),q(.95),100.0*s.count{it<=1000/hz}/s.size,s.size,seconds,missed)}
    }
}
