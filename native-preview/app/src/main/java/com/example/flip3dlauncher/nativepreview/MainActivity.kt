package com.example.flip3dlauncher.nativepreview

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.content.pm.PackageManager
import android.content.pm.ApplicationInfo
import android.content.res.Resources
import android.graphics.drawable.BitmapDrawable
import android.util.TypedValue
import android.content.pm.ResolveInfo
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest
import org.json.JSONArray
import org.json.JSONObject
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.telecom.TelecomManager
import android.text.Editable
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import java.util.*
import java.util.concurrent.Executors
import kotlin.math.*

class MainActivity:Activity(){
    private lateinit var deck:Deck
    private lateinit var root:FrameLayout
    private lateinit var prefs:android.content.SharedPreferences
    private val workspace=Workspace()
    private val main=Handler(Looper.getMainLooper())
    private val loader=Executors.newSingleThreadExecutor()
    private val wallpaperWriter=Executors.newSingleThreadExecutor()
    private val wallpaperRequest=java.util.concurrent.atomic.AtomicInteger(0)
    private var waitingForUnlock=false;private var unlockReceiverRegistered=false
    private var homeNeedsRedraw=false
    private val redrawRetry=Runnable{restoreVisibleHome()}
    private val unlockRetry=object:Runnable{override fun run(){
        if(!waitingForUnlock||!resumed||isDestroyed||isFinishing)return
        resumeAfterUnlock()
        if(waitingForUnlock)main.postDelayed(this,350L)
    }}
    private val unlockReceiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){
        when(intent.action){
            Intent.ACTION_SCREEN_OFF->{homeNeedsRedraw=true;if(::wallpaperMotion.isInitialized)wallpaperMotion.stop()}
            Intent.ACTION_USER_UNLOCKED,Intent.ACTION_USER_PRESENT,Intent.ACTION_SCREEN_ON->{
                resumeAfterUnlock();if(resumed&&hasWindowFocus())restoreVisibleHome()
            }
        }
    }}
    private var catalog=emptyMap<String,AppInfo>()
    private var effect=8;private var palette=0;private var reduced=false
    private lateinit var wallpaperMotion:WallpaperMotion
    private var wallpaper=Wall.NONE
    private var wallMode=WallMotionMode.TILT
    private var resumed=false
    private var wallpaperReady=false
    private var wallMotionReported=false
    private var ready=false;private var refreshPending=false;private var refreshAgain=false
    private var drawerRefresh:(()->Unit)?=null
    private var dialog:android.app.Dialog?=null
    private data class FolderEditor(val slot:Slot,val folder:Item.Folder,val overlay:FrameLayout,val field:EditText)
    private var folderEditor:FolderEditor?=null
    private var lastCatalogRefresh=0L
    private val sortUndoKey="smart_sort_undo_v1"
    private val sortStateKey="smart_sort_state_v2"
    private val sortUndoStateKey="smart_sort_undo_state_v2"
    private val sortUndoAppliedKey="smart_sort_undo_applied_v1"
    private var catalogReceiverRegistered=false
    private val catalogReceiver=object:BroadcastReceiver(){override fun onReceive(context:Context,intent:Intent){
        lastCatalogRefresh=0L
        if(refreshPending)refreshAgain=true
        else if(ready&&!isFinishing&&hasWindowFocus())refreshApps()
    }}
    private fun dp(v:Float)=(v*resources.displayMetrics.density).roundToInt()
    private fun glass(radius:Float=20f)=GradientDrawable().apply{setColor(0x35FFFFFF);cornerRadius=dp(radius).toFloat();setStroke(dp(1f),0x40FFFFFF)}
    private fun txt(s:String,size:Float=14f)=TextView(this).apply{text=s;textSize=size;setTextColor(Color.WHITE);includeFontPadding=false;gravity=Gravity.CENTER}
    private fun button(s:String,action:()->Unit)=txt(s,12f).apply{background=glass(18f);setPadding(dp(13f),dp(11f),dp(13f),dp(11f));onPress{action()}}
    private fun toast(s:String)=Toast.makeText(this,s,Toast.LENGTH_SHORT).show()
    private fun userUnlocked()=getSystemService(UserManager::class.java)?.isUserUnlocked==true
    private fun resumeAfterUnlock(){
        if(waitingForUnlock&&userUnlocked()&&!isFinishing&&!isDestroyed){
            // Do not wait on Activity.recreate() while the window is behind keyguard.
            // Switch the existing content in-place, exactly once, after storage unlock.
            waitingForUnlock=false
            main.removeCallbacks(unlockRetry)
            initializeHome()
            updateWallpaperMotion()
        }
    }
    private fun showBeforeUnlock(){
        waitingForUnlock=true
        // Nothing private is read before unlock. Show only the system wallpaper, no splash or prompt.
        window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.statusBarColor=Color.TRANSPARENT;window.navigationBarColor=Color.TRANSPARENT
        setContentView(FrameLayout(this))
        resumeAfterUnlock()
    }
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val filter=IntentFilter().apply{addAction(Intent.ACTION_USER_UNLOCKED);addAction(Intent.ACTION_USER_PRESENT);addAction(Intent.ACTION_SCREEN_ON);addAction(Intent.ACTION_SCREEN_OFF)}
        unlockReceiverRegistered=runCatching{if(Build.VERSION.SDK_INT>=33)registerReceiver(unlockReceiver,filter,Context.RECEIVER_NOT_EXPORTED)else @Suppress("DEPRECATION") registerReceiver(unlockReceiver,filter)}.isSuccess
        if(!userUnlocked()){showBeforeUnlock();return}
        initializeHome()
    }
    private fun initializeHome(){
        window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        window.setBackgroundDrawable(ColorDrawable(0xff101218.toInt()))
        prefs=getSharedPreferences("launcher_prefs",MODE_PRIVATE)
        wallpaper=Wall.from(prefs.getString("native_wallpaper",null))
        wallMode=WallMotionMode.defaultFor(wallpaper)
        val oldEffect=legacyEffect(prefs.getString("theme_id",null))
        effect=prefs.getInt("native_effect",oldEffect).coerceIn(effects.indices);palette=prefs.getInt("native_palette",0).coerceIn(palettes.indices);reduced=prefs.getBoolean("native_reduced_motion",false)
        window.statusBarColor=0xff101218.toInt();window.navigationBarColor=0xff101218.toInt()
        root=FrameLayout(this);setContentView(root)
        deck=Deck(this).apply{model=workspace;onOpen={launch(it)};onChanged={if(ready)save()};onLayoutChanged={if(ready)save(true)};onManualEdit={apps,folders->recordManualSortEdit(apps,folders)};onRename={rename(it)};onAdd={addToFolder(it)};setAppearance(this@MainActivity.effect,this@MainActivity.palette,this@MainActivity.reduced)}
        root.addView(deck,FrameLayout.LayoutParams(-1,-1))
        wallpaperMotion=WallpaperMotion(this){x,y,moon->
            deck.setWallpaperTilt(x,y,moon)
            if(wallpaperReady&&!wallMotionReported&&abs(x)+abs(y)+abs(moon)>.03f&&(applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE)!=0){
                wallMotionReported=true;android.util.Log.d("LauncherWallMotion","visible tilt wall=${wallpaper.name}")
            }
        }.apply{configureAngular(wallpaper.angularArt,moonEnabled=wallpaper==Wall.EMBER_SOVEREIGN)}
        if(wallpaper!=Wall.NONE)root.post{if(!isDestroyed){deck.setWallpaper(wallpaper,wallMode);wallpaperReady=true;updateWallpaperMotion()}} else wallpaperReady=true
        val header=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.START or Gravity.CENTER_VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_LTR}
        val sortButton=ImageView(this).apply{
            background=glass(18f);setImageDrawable(SortGlyph());scaleType=ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(11f),dp(8f),dp(11f),dp(8f));contentDescription="Умная сортировка"
            isClickable=true;isFocusable=true
            if(reduced)setOnClickListener{showSmartActions()} else onPress{showSmartActions()}
        }
        val labels=listOf(button("▦ Приложения"){showDrawer()},button("◐ Темы"){showThemes()},button("◇ Обои"){showWallpapers()})
        val nominalSizes=labels.map{it.textSize}
        val naturalText=labels.map{it.paint.measureText(it.text.toString())}
        val gap=dp(5f)
        val buttonHeight=max(dp(38f),labels.maxOf{(it.paint.fontMetrics.bottom-it.paint.fontMetrics.top).roundToInt()+dp(22f)})
        header.addView(sortButton,LinearLayout.LayoutParams(dp(44f),buttonHeight))
        labels.forEach{view->
            view.isSingleLine=true;view.setHorizontallyScrolling(false)
            header.addView(view,LinearLayout.LayoutParams(0,buttonHeight).apply{marginStart=gap})
        }
        root.addView(header,FrameLayout.LayoutParams(-1,-2,Gravity.TOP).apply{topMargin=dp(12f)})
        fun alignHeader(){
            val width=root.width;val height=root.height
            if(width<=0||height<=0)return
            val inset=HomeGridMetrics.headerInset(width,height,resources.displayMetrics.density)
            val lp=header.layoutParams as FrameLayout.LayoutParams
            if(lp.leftMargin!=inset||lp.rightMargin!=inset){lp.leftMargin=inset;lp.rightMargin=inset;header.layoutParams=lp}
            val widths=HomeGridMetrics.buttonWidths(width-2*inset,gap,dp(44f),naturalText.map{ceil(it+dp(26f)).toInt()})
            (listOf<View>(sortButton)+labels).forEachIndexed{i,view->
                val child=view.layoutParams as LinearLayout.LayoutParams
                if(child.width!=widths[i]){child.width=widths[i];view.layoutParams=child}
            }
            labels.forEachIndexed{i,view->
                val available=widths[i+1]
                val pad=min(dp(13f),max(dp(4f),((available-naturalText[i])/2f).toInt()))
                val px=nominalSizes[i]*((available-2f*pad-2f)/naturalText[i].coerceAtLeast(1f)).coerceIn(.5f,1f)
                if(abs(view.textSize-px)>.05f)view.setTextSize(TypedValue.COMPLEX_UNIT_PX,px)
                if(view.paddingLeft!=pad||view.paddingRight!=pad)view.setPadding(pad,dp(11f),pad,dp(11f))
            }
        }
        root.addOnLayoutChangeListener{_,l,t,r,b,ol,ot,or,ob->if(r-l!=or-ol||b-t!=ob-ot)alignHeader()}
        root.post{alignHeader()}
        val filter=IntentFilter().apply{addAction(Intent.ACTION_PACKAGE_ADDED);addAction(Intent.ACTION_PACKAGE_REMOVED);addAction(Intent.ACTION_PACKAGE_CHANGED);addDataScheme("package")}
        catalogReceiverRegistered=runCatching{if(Build.VERSION.SDK_INT>=33)registerReceiver(catalogReceiver,filter,Context.RECEIVER_NOT_EXPORTED)else @Suppress("DEPRECATION") registerReceiver(catalogReceiver,filter)}.isSuccess
        refreshApps()
    }
    private fun icon(drawable:Drawable?):Bitmap?=runCatching{
        if(drawable==null)return null
        val size=dp(56f).coerceIn(64,160)
        val raw=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888)
        try{
            val old=Rect(drawable.bounds)
            try{drawable.setBounds(0,0,size,size);drawable.draw(Canvas(raw))}finally{drawable.bounds=old}
            // Rasterize the launcher-owned shape once, not on animation frames.
            // Preserve all source colors and transparency; no themed border or tint.
            Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888).also{rounded->
                val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply{
                    shader=BitmapShader(raw,Shader.TileMode.CLAMP,Shader.TileMode.CLAMP)
                }
                val edge=size.toFloat();val radius=edge*.24f
                Canvas(rounded).drawRoundRect(0f,0f,edge,edge,radius,radius,brush)
            }
        }finally{raw.recycle()}
    }.getOrNull()
    private data class CatalogEntry(val app:AppInfo,val source:ResolveInfo?)
    private data class CatalogLoad(val entries:Map<String,CatalogEntry>,val defaults:List<String>)
    // Do not call OEM getDrawable for the primary path. Decode raster bytes or
    // inflate drawable XML against a plain Android Resources object.
    @Suppress("DEPRECATION")
    private fun directIcon(res:Resources,id:Int):Bitmap?=runCatching{
        val plain=Resources(res.assets,resources.displayMetrics,resources.configuration)
        val value=TypedValue()
        plain.getValue(id,value,true)
        val path=value.string?.toString()?.lowercase(Locale.ROOT).orEmpty()
        if(path.endsWith(".xml")){
            plain.getXml(id).use{parser->icon(Drawable.createFromXml(plain,parser,null))}
        }else if(path.endsWith(".png")||path.endsWith(".webp")||path.endsWith(".jpg")||path.endsWith(".jpeg")){
            val bitmap=plain.openRawResource(id).use{input->BitmapFactory.decodeStream(input)}?:return@runCatching null
            try{icon(BitmapDrawable(plain,bitmap))}finally{bitmap.recycle()}
        }else null
    }.getOrNull()
    private fun originalIcon(info:ResolveInfo):Bitmap?{
        val activity=info.activityInfo
        val id=info.iconResource
        val resId=if(id!=0) id else activity.applicationInfo.icon
        // A fresh public ApplicationInfo describes only the APK's resource paths.
        // Do not copy installed ApplicationInfo's OEM/RRO overlay metadata.
        val installed=activity.applicationInfo
        val original=ApplicationInfo().apply{
            packageName=installed.packageName
            uid=installed.uid
            sourceDir=installed.sourceDir
            publicSourceDir=installed.publicSourceDir?:installed.sourceDir
            splitSourceDirs=installed.splitSourceDirs
            splitPublicSourceDirs=installed.splitPublicSourceDirs?:installed.splitSourceDirs
            sharedLibraryFiles=installed.sharedLibraryFiles
            flags=installed.flags
            targetSdkVersion=installed.targetSdkVersion
            icon=installed.icon
        }
        val candidates=listOf(resId,activity.icon,installed.icon).filter{it!=0}.distinct()
        // AOSP resolves the supplied public paths; OEM firmware may still customize
        // some preinstalled apps. Use the normal resource path if unavailable.
        val sources=listOf(original,installed).mapNotNull{source->runCatching{packageManager.getResourcesForApplication(source)}.getOrNull()}
        for(res in sources)for(candidate in candidates)directIcon(res,candidate)?.let{return it}
        // Retain a usable icon if an OEM or an unusual package disallows raw resources.
        for(res in sources)for(candidate in candidates){
            val raw=runCatching{res.getDrawableForDensity(candidate,resources.displayMetrics.densityDpi,null)}.getOrNull()
            icon(raw)?.let{return it}
        }
        return null
    }
    private fun iconCacheName(info:ResolveInfo):String{
        val ai=info.activityInfo.applicationInfo
        val config=resources.configuration
        // The APK path changes on update; resource ID/config changes invalidate cached renders.
        val identity=listOf("direct-rounded-v4",ai.packageName,ai.sourceDir,ai.publicSourceDir,ai.splitPublicSourceDirs?.joinToString(","),info.iconResource,ai.icon,
            resources.displayMetrics.densityDpi,config.uiMode,config.locales.toLanguageTags(),Build.VERSION.SDK_INT).joinToString("|")
        return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString(""){"%02x".format(it)}+".png"
    }
    private fun cachedIcon(info:ResolveInfo?,pending:MutableList<Pair<AtomicFile,Bitmap>>):Bitmap?{
        if(info==null)return null
        val file=AtomicFile(File(File(cacheDir,"original-icons-v1"),iconCacheName(info)))
        runCatching{file.openRead().use{BitmapFactory.decodeStream(it)}}.getOrNull()?.let{return it}
        // Fall back to the platform icon only if the original resource is inaccessible.
        val bitmap=originalIcon(info)?:return icon(runCatching{info.loadIcon(packageManager)}.getOrNull())
        pending.add(file to bitmap)
        return bitmap
    }
    private fun persistIcons(pending:List<Pair<AtomicFile,Bitmap>>){
        if(pending.isEmpty())return
        // Cache writes and PNG compression never delay the first usable screen.
        val dir=File(cacheDir,"original-icons-v1")
        runCatching{dir.mkdirs()}
        for((file,bitmap) in pending){
            if(Thread.currentThread().isInterrupted)return
            runCatching{
                val out=file.startWrite()
                try{if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))throw java.io.IOException("icon encode");file.finishWrite(out)}
                catch(e:Exception){file.failWrite(out)}
            }
        }
        // Bound disposable cache storage. A missing entry is simply regenerated.
        runCatching{
            val files=dir.listFiles()?.filter{it.extension=="png"}.orEmpty().sortedByDescending{it.lastModified()}
            var total=0L
            files.forEach{total+=it.length();if(total>32L*1024*1024)it.delete()}
        }
    }
    // The catalog cache is only a disposable, post-unlock first-frame hint.
    // The live PackageManager scan remains authoritative and always follows.
    private fun catalogCacheFile()=AtomicFile(File(cacheDir,"launcher-catalog-v1.json"))
    private fun catalogCacheConfig():String{
        val config=resources.configuration
        return listOf("direct-rounded-v4",resources.displayMetrics.densityDpi,config.uiMode,config.locales.toLanguageTags(),Build.VERSION.SDK_INT).joinToString("|")
    }
    private fun readStartupCatalog(saved:String?):Map<String,AppInfo>?=runCatching{
        if(saved.isNullOrBlank())return@runCatching null
        val document=catalogCacheFile().openRead().use{
            if(it.available()>2*1024*1024)return@runCatching null
            JSONObject(it.readBytes().toString(Charsets.UTF_8))
        }
        if(document.optInt("version")!=1||document.optString("config")!=catalogCacheConfig())return@runCatching null
        val rows=document.getJSONArray("apps")
        if(rows.length()==0||rows.length()>5000)return@runCatching null
        val apps=linkedMapOf<String,AppInfo>()
        val icons=mutableMapOf<String,String>()
        for(i in 0 until rows.length()){
            val row=rows.getJSONObject(i);val id=row.getString("id")
            val intent=Intent.parseUri(row.getString("intent"),Intent.URI_INTENT_SCHEME)
            val name=row.optString("icon")
            apps[id]=AppInfo(id,row.getString("label"),null,intent,row.optString("glyph","✦"),loadingIcon=name.isNotBlank(),smartCategory=row.optInt("category",-1),systemApp=row.optBoolean("systemApp",false))
            icons[id]=name
        }
        val layout=Workspace().apply{reconcile(apps.keys,emptyList(),saved)}
        // Never show a stale catalog that would prune or rearrange the saved workspace.
        if(layout.json()!=saved)return@runCatching null
        // Show the cached layout immediately; at most a small initial set of pixels
        // is decoded here. The authoritative background load fills the rest in batches.
        for(id in layout.startupIds().take(24)){
            val app=apps[id]?:continue
            val name=icons[id].orEmpty()
            if(!name.matches(Regex("[a-f0-9]{64}\\.png")))continue
            val bitmap=runCatching{AtomicFile(File(File(cacheDir,"original-icons-v1"),name)).openRead().use{BitmapFactory.decodeStream(it)}}.getOrNull()
            if(bitmap!=null)apps[id]=app.copy(icon=bitmap,loadingIcon=false)
        }
        apps
    }.getOrNull()
    private fun writeStartupCatalog(entries:Map<String,CatalogEntry>){
        runCatching{
            val rows=JSONArray()
            entries.values.forEach{entry->
                val app=entry.app
                rows.put(JSONObject().put("id",app.id).put("label",app.label)
                    .put("intent",app.intent.toUri(Intent.URI_INTENT_SCHEME)).put("glyph",app.glyph).put("category",app.smartCategory).put("systemApp",app.systemApp)
                    .put("icon",entry.source?.let{iconCacheName(it)}.orEmpty()))
            }
            val file=catalogCacheFile()
            val out=file.startWrite()
            try{out.write(JSONObject().put("version",1).put("config",catalogCacheConfig()).put("apps",rows).toString().toByteArray(Charsets.UTF_8));file.finishWrite(out)}
            catch(e:Exception){file.failWrite(out)}
        }
    }
    @Suppress("DEPRECATION")
    private fun smartCategory(info:ResolveInfo?):Int{
        val application=info?.activityInfo?.applicationInfo?:return -1
        val hint=if(Build.VERSION.SDK_INT>=26)application.category else -1
        return if(hint<0 && (application.flags and ApplicationInfo.FLAG_IS_GAME)!=0)0 else hint
    }
    private fun isSystemApp(info:ResolveInfo?):Boolean{
        val flags=info?.activityInfo?.applicationInfo?.flags?:return false
        return (flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP))!=0
    }
    @Suppress("DEPRECATION")
    private fun loadCatalog():CatalogLoad{
        val pm=packageManager
        val apps=linkedMapOf<String,CatalogEntry>();val defaults=mutableListOf<String>()
        val mainIntent=Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val infos=pm.queryIntentActivities(mainIntent,0).filter{it.activityInfo.enabled&&it.activityInfo.exported&&it.activityInfo.packageName!=packageName}
        fun categorize(pkg:String,label:String)=when{listOf("com.android.","com.samsung.","com.sec.","com.miui.","com.xiaomi.","com.oneplus.","com.oplus.","com.coloros.","com.huawei.","com.honor.").any{pkg.startsWith(it)}->0;pkg.startsWith("com.google.")->1;label.lowercase().let{it.contains("game")||it.contains("игр")}->2;else->3}
        val normal=infos.distinctBy{it.activityInfo.packageName}.map{it to runCatching{it.loadLabel(pm).toString()}.getOrDefault(it.activityInfo.packageName)}
            .sortedWith(compareBy({categorize(it.first.activityInfo.packageName,it.second)},{it.second.lowercase(Locale.ROOT)}))
        val selected=runCatching{getSystemService(TelecomManager::class.java)?.defaultDialerPackage}.getOrNull()
        val requests=listOf(Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),Intent(Intent.ACTION_DIAL))
        val phone=(requests.map{Intent(it).setPackage(selected)}+requests).firstNotNullOfOrNull{intent->pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY)?.takeIf{it.activityInfo.packageName !in listOf("android",packageName) && (selected==null||it.activityInfo.packageName==selected)}}
        if(phone!=null||selected!=null||pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)){
            val d=phone?.takeUnless{it.loadLabel(pm).toString().lowercase().let{n->n.contains("contact")||n.contains("контакт")}}
            apps[PHONE]=CatalogEntry(AppInfo(PHONE,"Телефон",null,Intent(Intent.ACTION_DIAL,Uri.parse("tel:")),"☎"),d);defaults.add(PHONE)
        }
        fun defaultSlot(intent:Intent){
            val info=(listOfNotNull(pm.resolveActivity(intent,PackageManager.MATCH_DEFAULT_ONLY))+pm.queryIntentActivities(intent,0)).firstOrNull{it.activityInfo.packageName !in listOf("android",packageName)&& it.activityInfo.exported && it.activityInfo.enabled && it.activityInfo.packageName !in apps}?:return
            val pkg=info.activityInfo.packageName
            apps[pkg]=CatalogEntry(AppInfo(pkg,info.loadLabel(pm).toString(),null,pm.getLaunchIntentForPackage(pkg)?:Intent(intent).setPackage(pkg),smartCategory=smartCategory(info),systemApp=isSystemApp(info)),info);defaults.add(pkg)
        }
        defaultSlot(Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")));defaultSlot(Intent("android.media.action.STILL_IMAGE_CAMERA"))
        normal.forEach{(ri,label)->runCatching{val pkg=ri.activityInfo.packageName;if(pkg !in apps)apps[pkg]=CatalogEntry(AppInfo(pkg,label,null,pm.getLaunchIntentForPackage(pkg)?:Intent(mainIntent).setComponent(ComponentName(pkg,ri.activityInfo.name)),smartCategory=smartCategory(ri),systemApp=isSystemApp(ri)),ri)}}
        return CatalogLoad(apps,defaults)
    }
    private fun applyCatalog(apps:Map<String,AppInfo>,defaults:List<String>){
        val changed=!ready||catalog.keys!=apps.keys
        if(changed){
            val saved=if(ready)workspace.json() else prefs.getString("workspace_layout_v1",null)
            catalog=apps
            finishFolderRename(false);deck.closeFolder();workspace.reconcile(apps.keys,defaults,saved);deck.replaceCatalog(apps);deck.resetData();ready=true;save()
        }else{catalog=apps;deck.updateCatalog(apps)}
        drawerRefresh?.invoke()
    }
    // Only the startup path publishes batches. Preserve already visible cached
    // pixels until the authoritative decode for that icon completes.
    private fun publishStartupProgress(apps:Map<String,AppInfo>,defaults:List<String>){
        val snapshot=LinkedHashMap(apps)
        main.post{
            if(isDestroyed||isFinishing)return@post
            val merged=snapshot.mapValuesTo(linkedMapOf()){(id,app)->
                val cached=catalog[id]?.icon
                if(app.loadingIcon&&cached!=null)app.copy(icon=cached,loadingIcon=false) else app
            }
            applyCatalog(merged,defaults)
        }
    }
    private fun refreshApps(){
        if(refreshPending||isFinishing||isDestroyed)return
        refreshPending=true
        val first=!ready
        val saved=if(ready)workspace.json() else prefs.getString("workspace_layout_v1",null)
        loader.execute {
            val pending=mutableListOf<Pair<AtomicFile,Bitmap>>()
            if(first){
                readStartupCatalog(saved)?.let{cached->main.post{if(!isDestroyed&&!isFinishing&&!ready)applyCatalog(cached,emptyList())}}
            }
            var freshEntries:Map<String,CatalogEntry>?=null
            val result=runCatching{
                val (entries,defaults)=loadCatalog()
                check(entries.isNotEmpty())
                freshEntries=entries
                val apps=entries.mapValuesTo(linkedMapOf()){it.value.app.copy(loadingIcon=it.value.source!=null)}
                val layout=Workspace().apply{reconcile(entries.keys,defaults,saved)}
                val priority=layout.startupIds()
                fun addIcon(id:String){val entry=entries[id]?:return;apps[id]=entry.app.copy(icon=runCatching{cachedIcon(entry.source,pending)}.getOrNull(),loadingIcon=false)}
                if(first){
                    // The layout is visible before any Fresh icon decode. Fill the dock
                    // and visible page in small groups; defer the rest until afterward.
                    publishStartupProgress(apps,defaults)
                    priority.chunked(6).forEach{batch->
                        batch.forEach(::addIcon)
                        publishStartupProgress(apps,defaults)
                    }
                    // Store the useful first-screen cache before the other pages finish.
                    persistIcons(pending);pending.clear()
                    if(!Thread.currentThread().isInterrupted)writeStartupCatalog(entries)
                }
                val remaining=if(first)entries.keys-priority.toSet() else entries.keys
                remaining.forEach(::addIcon)
                apps to defaults
            }
            main.post{
                refreshPending=false;if(isDestroyed||isFinishing)return@post
                result.onSuccess{(apps,defaults)->
                    applyCatalog(apps,defaults);lastCatalogRefresh=SystemClock.elapsedRealtime()
                }.onFailure{toast("Не удалось обновить приложения")}
                if(refreshAgain){refreshAgain=false;refreshApps()}
            }
            persistIcons(pending)
            if(result.isSuccess&&!Thread.currentThread().isInterrupted)freshEntries?.let(::writeStartupCatalog)
        }
    }
    private fun save(durable:Boolean=false){
        if(!ready)return
        val editor=prefs.edit().putString("workspace_layout_v1",workspace.json())
        if(durable){if(!editor.commit())toast("Не удалось сохранить рабочий стол")}else editor.apply()
    }
    private fun launch(id:String){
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
        if(!ready)return
        dialog?.dismiss()
        val drawer=android.app.Dialog(this,android.R.style.Theme_Material_NoActionBar)
        drawer.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val bg=0xff10141c.toInt()
        fun shape(color:Int,r:Float=15f)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();setStroke(dp(1f),0xff384457.toInt())}
        val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(bg);setPadding(dp(18f),dp(18f),dp(18f),dp(12f))}
        val titleRow=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
        val title=txt("Приложения",25f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
        titleRow.addView(title,LinearLayout.LayoutParams(0,-2,1f))
        val close=txt("×",26f).apply{background=shape(0xff1b2433.toInt(),14f);onPress{drawer.dismiss()}}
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
        val theme=txt("Оформление",12f).apply{background=shape(0xff263247.toInt(),13f);onPress{drawer.dismiss();showThemes()}}
        val home=txt(if(isHome())"Лаунчер по умолчанию ✓" else "Выбрать лаунчер",12f).apply{background=shape(0xff263247.toInt(),13f);onPress{drawer.dismiss();homeSettings()}}
        footer.addView(theme,LinearLayout.LayoutParams(0,dp(46f),1f).apply{marginEnd=dp(5f)})
        footer.addView(home,LinearLayout.LayoutParams(0,dp(46f),1f).apply{marginStart=dp(5f)})
        box.addView(footer,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12f)})
        var filtered=catalog.values.sortedBy{it.label.lowercase(Locale("ru"))}
        val adapter=object:BaseAdapter(){
            override fun getCount()=filtered.size
            override fun getItem(i:Int)=filtered[i]
            override fun getItemId(i:Int)=i.toLong()
            override fun getView(i:Int,convert:View?,parent:ViewGroup):View{
                val app=catalog[filtered[i].id]?:filtered[i]
                val row=LinearLayout(this@MainActivity).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;setPadding(dp(2f),dp(8f),0,dp(8f))}
                val iconFrame=FrameLayout(this@MainActivity).apply{background=shape(0xff263449.toInt(),11f);clipToOutline=true}
                if(app.icon!=null)iconFrame.addView(ImageView(this@MainActivity).apply{setImageBitmap(app.icon);scaleType=ImageView.ScaleType.FIT_CENTER},FrameLayout.LayoutParams(-1,-1))
                else iconFrame.addView(txt(app.glyph,21f),FrameLayout.LayoutParams(-1,-1))
                row.addView(iconFrame,LinearLayout.LayoutParams(dp(38f),dp(38f)))
                val name=txt(app.label,14f).apply{gravity=Gravity.START or Gravity.CENTER_VERTICAL;setPadding(dp(12f),0,dp(4f),0)}
                row.addView(name,LinearLayout.LayoutParams(0,dp(42f),1f))
                val details=txt("ⓘ",20f).apply{setTextColor(0xffaab8cf.toInt());contentDescription="О приложении ${app.label}";onPress{appInfo(app.id)}}
                row.addView(details,LinearLayout.LayoutParams(dp(42f),dp(42f)))
                val open={drawer.dismiss();launch(app.id)}
                name.onPress{open()};iconFrame.onPress{open()};row.onPress{open()};return row
            }
        }
        list.adapter=adapter;count.text="Всего: ${filtered.size}"
        drawerRefresh={adapter.notifyDataSetChanged()}
        drawer.setOnDismissListener{drawerRefresh=null}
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
    private fun smartSortReady():Boolean{
        if(::deck.isInitialized&&deck.isSmartSorting())return false
        if(!ready||refreshPending||lastCatalogRefresh==0L){
            if(!refreshPending)refreshApps()
            toast("Дождитесь обновления списка приложений");return false
        }
        return true
    }
    /** Theme-independent vector: three decreasing bars and a downward arrow. */
    private inner class SortGlyph:Drawable(){
        private val brush=Paint(Paint.ANTI_ALIAS_FLAG).apply{
            color=Color.WHITE;strokeWidth=1.8f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;style=Paint.Style.STROKE
        }
        override fun getIntrinsicWidth()=dp(24f)
        override fun getIntrinsicHeight()=dp(24f)
        override fun draw(canvas:Canvas){
            val d=bounds;val size=min(d.width(),d.height()).toFloat()
            if(size<=0f)return
            canvas.save();canvas.translate(d.exactCenterX()-size/2,d.exactCenterY()-size/2);canvas.scale(size/24f,size/24f)
            canvas.drawLine(3f,6f,15f,6f,brush)
            canvas.drawLine(3f,12f,12f,12f,brush)
            canvas.drawLine(3f,18f,9f,18f,brush)
            canvas.drawLine(19f,6f,19f,18f,brush)
            canvas.drawLine(15.5f,14.5f,19f,18f,brush);canvas.drawLine(19f,18f,22.5f,14.5f,brush)
            canvas.restore()
        }
        override fun setAlpha(alpha:Int){brush.alpha=alpha;invalidateSelf()}
        override fun setColorFilter(colorFilter:ColorFilter?){brush.colorFilter=colorFilter;invalidateSelf()}
        @Suppress("DEPRECATION") override fun getOpacity()=PixelFormat.TRANSLUCENT
    }
    private fun cardSurface(color:Int,radius:Float,stroke:Int=0x26FFFFFF)=GradientDrawable().apply{
        setColor(color);cornerRadius=dp(radius).toFloat();setStroke(dp(1f),stroke)
    }
    private fun cardText(value:String,size:Float,color:Int=Color.WHITE)=TextView(this).apply{
        text=value;textSize=size;setTextColor(color);gravity=Gravity.START;includeFontPadding=false
    }
    /** Launcher dialogs use the same dark rounded card, independent of OEM theme. */
    private fun showLauncherCard(title:String,message:String,build:(android.app.Dialog,LinearLayout)->Unit):android.app.Dialog{
        dialog?.dismiss()
        val card=android.app.Dialog(this);card.requestWindowFeature(Window.FEATURE_NO_TITLE)
        card.setCancelable(true);card.setCanceledOnTouchOutside(true)
        val box=LinearLayout(this).apply{
            orientation=LinearLayout.VERTICAL;background=cardSurface(0xff222d3e.toInt(),24f)
            setPadding(dp(18f),dp(16f),dp(18f),dp(16f))
        }
        val heading=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
        heading.addView(cardText(title,19f).apply{typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)},LinearLayout.LayoutParams(0,-2,1f))
        heading.addView(txt("×",24f).apply{
            contentDescription="Закрыть";background=cardSurface(0xff344054.toInt(),12f);setOnClickListener{card.dismiss()}
        },LinearLayout.LayoutParams(dp(36f),dp(36f)))
        box.addView(heading,LinearLayout.LayoutParams(-1,-2))
        box.addView(cardText(message,13f,0xffbdc9da.toInt()).apply{setLineSpacing(dp(3f).toFloat(),1f)},LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(12f);bottomMargin=dp(16f)})
        build(card,box)
        card.setContentView(box)
        card.window?.apply{
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT));addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(.55f)
        }
        card.setOnDismissListener{if(dialog===card)dialog=null}
        dialog=card;card.show()
        card.window?.setLayout(min(dp(340f),resources.displayMetrics.widthPixels-dp(32f)).coerceAtLeast(dp(200f)),-2)
        return card
    }
    private fun cardAction(box:LinearLayout,label:String,primary:Boolean=false,available:Boolean=true,action:()->Unit){
        val item=txt(label,14f).apply{
            typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)
            background=cardSurface(if(primary)0xff405d78.toInt() else 0xff303d51.toInt(),14f)
            setPadding(dp(8f),dp(12f),dp(8f),dp(12f));minHeight=dp(46f)
            isEnabled=available;isFocusable=available
            if(available){if(reduced)setOnClickListener{action()} else onPress{action()}}else{
                setTextColor(0xff8895a8.toInt());alpha=.70f;contentDescription="$label. Нет сохранённой раскладки"
            }
        }
        box.addView(item,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7f)})
    }
    private fun recordManualSortEdit(apps:Set<String>,folders:Set<String>,renamed:Set<String> = emptySet()){
        if(!ready||(apps.isEmpty()&&folders.isEmpty()&&renamed.isEmpty()))return
        val json=runCatching{JSONObject(prefs.getString(sortStateKey,null)?:return)}.getOrNull()?:return
        val previous=json.optJSONObject("overrides")
        val overrides=previous?.let{obj->obj.keys().asSequence().associateWith{obj.optString(it)}}.orEmpty()
        json.put("overrides",JSONObject(SmartSorter.recordManualEdit(workspace,overrides,apps,folders,renamed)))
        // The manual decision and the resulting layout are committed together.
        // Legacy state retains its migration marker until the next automatic sort.
        if(!prefs.edit().putString(sortStateKey,json.toString()).putString("workspace_layout_v1",workspace.json()).commit())
            toast("Не удалось сохранить ручное изменение")
    }
    private fun showSmartActions(){
        if(!smartSortReady())return
        val canUndo=prefs.contains(sortUndoKey)
        showLauncherCard("Умная сортировка","Приложения Google, Яндекса и Microsoft объединятся в свои папки, штатные инструменты — в «Штатные», остальные — по назначению. Ваши папки, ручные исправления и нижняя панель сохранятся. Неопределённые приложения останутся на столе."){card,box->
            cardAction(box,"Сортировать приложения",primary=true){card.dismiss();openSmartSort()}
            cardAction(box,"Разобрать папки"){card.dismiss();openSmartFlatten()}
            cardAction(box,"Отменить сортировку",available=canUndo){card.dismiss();openSmartUndo()}
            if(!canUndo)box.addView(cardText("Нет сохранённой раскладки",11f,0xffa4b0c2.toInt()),LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(7f)})
        }
    }
    private fun openSmartSort(){
        if(!smartSortReady())return
        // Capture detached state before background classification; the planner cannot alter the live layout.
        val snapshot=Workspace().also{SmartSorter.replace(it,workspace)}
        val apps=catalog.values.map{SmartApp(it.id,it.label,it.smartCategory,it.systemApp)}
        val oldState=runCatching{JSONObject(prefs.getString(sortStateKey,null)?: "")}.getOrNull()
        val previous=oldState?.optString("layout")?.takeIf{it.isNotBlank()}
        val overrideJson=oldState?.optJSONObject("overrides")
        val overrides=overrideJson?.let{json->json.keys().asSequence().associateWith{json.optString(it)}}.orEmpty()
        val manualTracking=oldState?.optInt("manualTracking",0)==1
        val progress=showLauncherCard("Умная сортировка","Подбираем категории приложений…"){card,box->
            cardAction(box,"Отмена"){card.dismiss()}
        }
        loader.execute{
            val plan=runCatching{SmartSorter.plan(snapshot,apps,previous,overrides,manualTracking)}.getOrNull()
            main.post{
                if(isDestroyed||isFinishing||dialog!==progress||!progress.isShowing)return@post
                if(!resumed){progress.dismiss();return@post}
                if(plan==null){progress.dismiss();toast("Нет приложений для сортировки или раскладка изменилась");return@post}
                if(!smartSortReady()){
                    progress.dismiss();return@post
                }
                // The explicit action in the menu already authorizes the operation. Still
                // validate the exact current layout + catalog before the atomic undo/write.
                val target=SmartSorter.apply(plan,workspace,catalog.keys)
                if(target==null){progress.dismiss();toast("Раскладка изменилась. Откройте сортировку снова");return@post}
                val nextState=JSONObject().put("layout",plan.after).put("overrides",JSONObject(plan.manualOverrides)).put("manualTracking",1).toString()
                if(SmartSorter.samePlacement(snapshot,target)){
                    // A repeat that changes nothing must not replace the saved undo
                    // with the already sorted layout.
                    val persisted=prefs.edit().putString(sortStateKey,nextState).commit()
                    progress.dismiss()
                    if(persisted)toast(if(prefs.contains(sortUndoKey))"Уже отсортировано. Отменить сортировку можно в меню" else "Уже отсортировано")
                    else toast("Не удалось сохранить состояние сортировки")
                    return@post
                }
                if(installSmartLayout(target,plan.before,nextState)){
                    progress.dismiss();deck.animateSmartSort(snapshot,target);toast("Готово. В меню доступна «Отменить сортировку»")
                }else progress.dismiss()
            }
        }
    }
    private fun openSmartFlatten(){
        if(!smartSortReady())return
        showLauncherCard("Разобрать папки?","Все папки на рабочих столах, включая созданные вручную, будут разобраны. Приложения расположатся по ближайшим экранам слева направо. Нижняя панель, обои и настройки останутся как есть. Действие можно отменить."){card,box->
            cardAction(box,"Разобрать папки",primary=true){
                // A package refresh may begin while the confirmation is open.
                // Accept the user's decision once, wait for the authoritative
                // catalog in the cancellable progress card, then take a fresh snapshot.
                card.dismiss()
                val progress=showLauncherCard("Разбор папок","Раскладываем приложения по рабочим столам…"){wait,actions->
                    cardAction(actions,"Отмена"){wait.dismiss()}
                }
                val deadline=SystemClock.elapsedRealtime()+12000L
                fun proceed(){
                    if(isDestroyed||isFinishing||dialog!==progress||!progress.isShowing)return
                    if(!resumed){progress.dismiss();return}
                    if(!ready||refreshPending||lastCatalogRefresh==0L){
                        if(SystemClock.elapsedRealtime()>=deadline){
                            progress.dismiss();toast("Не удалось обновить список приложений. Попробуйте снова");return
                        }
                        if(!refreshPending)refreshApps()
                        main.postDelayed({proceed()},250L)
                        return
                    }
                    val snapshot=Workspace().also{SmartSorter.replace(it,workspace)}
                    val ids=catalog.keys.toSet()
                    loader.execute{
                        val plan=runCatching{SmartSorter.flatten(snapshot,ids)}.getOrNull()
                        main.post{
                            if(isDestroyed||isFinishing||dialog!==progress||!progress.isShowing)return@post
                            if(!resumed){progress.dismiss();return@post}
                            if(refreshPending||lastCatalogRefresh==0L){proceed();return@post}
                            if(plan==null){progress.dismiss();toast("Раскладка изменилась. Попробуйте снова");return@post}
                            val target=SmartSorter.apply(plan,workspace,catalog.keys)
                            if(target==null){progress.dismiss();toast("Раскладка изменилась. Попробуйте снова");return@post}
                            if(SmartSorter.samePlacement(snapshot,target)&&!prefs.contains(sortStateKey)){
                                progress.dismiss();toast("Приложения уже разложены");return@post
                            }
                            // Flattening is a fresh layout, NOT a sequence of manual
                            // ungroupings. Undo stores and restores all learned state.
                            if(installSmartLayout(target,plan.before,null)){
                                progress.dismiss();deck.animateSmartSort(snapshot,target);toast("Готово. Можно отменить или сортировать заново")
                            }else progress.dismiss()
                        }
                    }
                }
                proceed()
            }
            cardAction(box,"Отмена"){card.dismiss()}
        }
    }
    private fun openSmartUndo(){
        if(!smartSortReady())return
        val backup=prefs.getString(sortUndoKey,null)?:return
        val atPrompt=workspace.json()
        val applied=prefs.getString(sortUndoAppliedKey,null)
        val changed=applied==null||!SmartSorter.sameSnapshotPlacement(applied,atPrompt)
        val message=if(changed)"После сортировки или разбора папок раскладка могла измениться. Если вернуть предыдущую раскладку, более поздние ручные перемещения будут заменены. Новые приложения не исчезнут." else "Вернётся раскладка до последней сортировки или разбора папок. Нижняя панель восстановится вместе с раскладкой, обои и настройки не изменятся."
        showLauncherCard("Отменить сортировку?",message){card,box->
            cardAction(box,"Вернуть раскладку",primary=true){
                if(!smartSortReady())return@cardAction
                if(prefs.getString(sortUndoKey,null)!=backup||!SmartSorter.sameSnapshotPlacement(atPrompt,workspace.json())){card.dismiss();toast("Раскладка изменилась. Откройте отмену снова");return@cardAction}
                val restored=SmartSorter.undo(backup,catalog.keys)
                if(restored==null){card.dismiss();toast("Не удалось восстановить раскладку");return@cardAction}
                if(installSmartLayout(restored,null,prefs.getString(sortUndoStateKey,null))){card.dismiss();toast("Предыдущая раскладка восстановлена")}
            }
            cardAction(box,"Отмена"){card.dismiss()}
        }
    }
    private fun installSmartLayout(target:Workspace,backup:String?,newState:String?):Boolean{
        // The layout and its undo are one durable preference transaction. Never mutate the
        // live workspace on failed persistence. No other user preferences are changed.
        if(!SmartSorter.hasExactInventory(target,catalog.keys)){toast("Не удалось проверить все приложения. Раскладка сохранена");return false}
        val editor=prefs.edit().putString("workspace_layout_v1",target.json())
        if(backup!=null){
            editor.putString(sortUndoKey,backup).putString(sortUndoAppliedKey,target.json())
            val priorState=prefs.getString(sortStateKey,null)
            if(priorState!=null)editor.putString(sortUndoStateKey,priorState) else editor.remove(sortUndoStateKey)
        }else{editor.remove(sortUndoKey);editor.remove(sortUndoStateKey);editor.remove(sortUndoAppliedKey)}
        if(newState!=null)editor.putString(sortStateKey,newState) else editor.remove(sortStateKey)
        if(!editor.commit()){toast("Не удалось сохранить раскладку");return false}
        finishFolderRename(false);deck.closeFolder()
        SmartSorter.replace(workspace,target)
        deck.resetData()
        return true
    }
    private fun rename(slot:Slot){
        if(folderEditor!=null)return
        val f=workspace.get(slot) as? Item.Folder ?: return
        if(deck.folderTitleBounds(slot)==null)return
        val overlay=FrameLayout(this).apply{setOnClickListener{finishFolderRename(true)}}
        val pill=LinearLayout(this).apply{
            orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL;isClickable=true
            background=GradientDrawable().apply{setColor(0xFF363636.toInt());cornerRadius=dp(22f).toFloat()}
            setPadding(dp(13f),0,dp(6f),0)
        }
        val edit=EditText(this).apply{
            setSingleLine();inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions=EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            filters=arrayOf(android.text.InputFilter.LengthFilter(24))
            setTextColor(Color.WHITE);textSize=22f;gravity=Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL
            background=null;includeFontPadding=false;setPadding(0,0,0,0)
            highlightColor=0xff786653.toInt();setSelectAllOnFocus(true)
            contentDescription="Название папки";setText(f.title)
            setOnEditorActionListener{_,action,event->
                if(action==EditorInfo.IME_ACTION_DONE || (event?.keyCode==KeyEvent.KEYCODE_ENTER && event.action==KeyEvent.ACTION_UP)){
                    finishFolderRename(true);true
                }else false
            }
        }
        val cancel=txt("×",30f).apply{contentDescription="Отменить переименование";onPress{finishFolderRename(false)}}
        pill.addView(edit,LinearLayout.LayoutParams(0,-1,1f))
        pill.addView(cancel,LinearLayout.LayoutParams(dp(42f),-1))
        overlay.addView(pill,FrameLayout.LayoutParams(dp(160f),dp(44f)))
        val state=FolderEditor(slot,f,overlay,edit);folderEditor=state
        deck.setFolderTitleEditing(true)
        fun position(){
            if(folderEditor!==state)return
            val bounds=deck.folderTitleBounds(slot)?:return
            val cap=min(dp(280f),(bounds.width()-dp(20f)).roundToInt()).coerceAtLeast(dp(100f))
            val fieldWidth=(edit.paint.measureText(f.title)+dp(66f)).roundToInt().coerceIn(min(dp(160f),cap),cap)
            val lp=pill.layoutParams as FrameLayout.LayoutParams
            val x=(bounds.centerX()-fieldWidth/2).roundToInt()
            val y=(bounds.centerY()-dp(22f)).roundToInt()
            if(lp.width!=fieldWidth || lp.leftMargin!=x || lp.topMargin!=y){
                lp.width=fieldWidth;lp.leftMargin=x;lp.topMargin=y;pill.layoutParams=lp
            }
        }
        overlay.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->position()}
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        root.addView(overlay,FrameLayout.LayoutParams(-1,-1))
        position()
        edit.requestFocus();edit.selectAll()
        edit.post{
            if(folderEditor===state)getSystemService(InputMethodManager::class.java)?.showSoftInput(edit,InputMethodManager.SHOW_IMPLICIT)
        }
    }
    private fun finishFolderRename(apply:Boolean):Boolean{
        val state=folderEditor?:return false
        if(apply && workspace.get(state.slot)===state.folder){
            val previousTitle=state.folder.title
            if(!workspace.rename(state.slot,state.field.text.toString())){
                toast("Этот номер папки уже занят");state.field.selectAll();return true
            }
            if(state.folder.title!=previousTitle)recordManualSortEdit(emptySet(),emptySet(),setOf(state.folder.id))
            deck.resetData();save(true)
        }
        folderEditor=null
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(state.field.windowToken,0)
        root.removeView(state.overlay)
        deck.setFolderTitleEditing(false)
        deck.requestFocus()
        return true
    }
    private fun addToFolder(slot:Slot){
        val f=workspace.get(slot) as? Item.Folder ?: return
        val apps=catalog.values.filter{it.id !in f.apps&&workspace.locate(it.id)?.let{s->s.page>=0&&s.child<0}==true}.sortedBy{it.label.lowercase()}
        if(apps.isEmpty()){toast("Нет доступных приложений");return}
        showLauncherCard("Добавить в папку","Выберите приложение для папки «${f.title}»."){card,box->
            val list=ListView(this).apply{
                divider=ColorDrawable(0x18FFFFFF);dividerHeight=dp(1f)
                setSelector(ColorDrawable(0x24FFFFFF));setBackgroundColor(Color.TRANSPARENT)
            }
            list.adapter=object:BaseAdapter(){
                override fun getCount()=apps.size
                override fun getItem(i:Int)=apps[i]
                override fun getItemId(i:Int)=i.toLong()
                override fun getView(i:Int,convert:View?,parent:ViewGroup):View{
                    val app=catalog[apps[i].id]?:apps[i]
                    val label=(convert as? TextView)?:cardText("",14f).apply{
                        gravity=Gravity.CENTER_VERTICAL;minHeight=dp(48f)
                        setPadding(dp(6f),dp(7f),dp(6f),dp(7f))
                        compoundDrawablePadding=dp(12f)
                    }
                    label.text=app.label
                    val icon=app.icon?.let{BitmapDrawable(resources,it).apply{setBounds(0,0,dp(32f),dp(32f))}}
                    label.setCompoundDrawablesRelative(icon,null,null,null)
                    return label
                }
            }
            list.setOnItemClickListener{_,_,i,_->
                // The list is a snapshot. Recheck both the folder and the app's
                // current source so a package refresh cannot move the wrong item.
                if(workspace.get(slot)!==f){card.dismiss();toast("Папка изменилась");return@setOnItemClickListener}
                val src=workspace.locate(apps[i].id)
                if(src!=null&&src.page>=0&&src.child<0&&workspace.get(src) is Item.App&&workspace.move(src,slot)){
                    recordManualSortEdit(setOf(apps[i].id),emptySet());card.dismiss();deck.closeFolder();deck.resetData();save(true)
                }else{card.dismiss();toast("Приложение уже недоступно для добавления")}
            }
            val listHeight=min(dp(310f),min(resources.displayMetrics.heightPixels/3,dp(49f*apps.size))).coerceAtLeast(dp(49f))
            box.addView(list,LinearLayout.LayoutParams(-1,listHeight))
            cardAction(box,"Отмена"){card.dismiss()}
        }
    }
    private fun showThemes(){
        dialog?.dismiss()
        dialog=Appearance(this,effect,palette,reduced,catalog,
            onApply=applyTheme@{e,p,r->
                if(!prefs.edit().putInt("native_effect",e).putInt("native_palette",p).putBoolean("native_reduced_motion",r).commit()){toast("Не удалось сохранить оформление");return@applyTheme}
                effect=e;palette=p;reduced=r
                deck.setAppearance(e,p,r);updateWallpaperMotion();toast("Оформление применено")
                if(wallpaper==Wall.NONE&&prefs.getBoolean("native_system_wallpaper_sync",false))syncSystemWallpaper(Wall.NONE)
            },
            onHome={homeSettings()})
        dialog?.show()
    }
    private fun updateWallpaperMotion(){
        if(!::wallpaperMotion.isInitialized)return
        if(wallpaperReady&&resumed&&hasWindowFocus()&&getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked!=true&&wallpaper!=Wall.NONE&&!wallpaper.photorealArt&&wallMode==WallMotionMode.TILT&&!reduced)wallpaperMotion.start() else wallpaperMotion.stop()
    }
    private fun applyWallpaper(wall:Wall,neutral:FloatArray?=null){
        val mode=WallMotionMode.defaultFor(wall)
        wallpaper=wall;wallMode=mode;wallMotionReported=false
        prefs.edit().putString("native_wallpaper",wall.name).putBoolean("native_system_wallpaper_sync",true).apply()
        wallpaperMotion.configureAngular(wall.angularArt,neutral,wall==Wall.EMBER_SOVEREIGN)
        deck.setWallpaper(wall,mode);wallpaperReady=true;updateWallpaperMotion()
        syncSystemWallpaper(wall,includeLock=true)
    }
    private fun syncSystemWallpaper(wall:Wall,includeLock:Boolean=false){
        if(!userUnlocked()||!::deck.isInitialized)return
        val colors=(palettes[palette]?:effects[effect].colors).clone()
        val phase=if(reduced)0f else swipeParallax(deck.progress,deck.count)
        val mode=if(reduced)WallMotionMode.TILT else WallMotionMode.defaultFor(wall)
        val dims=if(Build.VERSION.SDK_INT>=30)windowManager.currentWindowMetrics.bounds else Rect(0,0,resources.displayMetrics.widthPixels,resources.displayMetrics.heightPixels)
        val app=applicationContext
        val token=wallpaperRequest.incrementAndGet()
        wallpaperWriter.execute{
            if(token!=wallpaperRequest.get())return@execute
            val result=runCatching{SystemWallpaperSync.set(app,wall,colors,dims.width(),dims.height(),phase,mode,includeLock){token==wallpaperRequest.get()}}
            main.post{
                if(!isDestroyed&&!isFinishing&&token==wallpaperRequest.get()){
                    if(result.getOrDefault(false))toast(if(includeLock)"Обои рабочего стола и блокировки обновлены" else "Системный фон обновлён")
                    else toast("Лаунчер обновлён; системный фон изменить не удалось")
                }
            }
        }
    }
    private fun showWallpapers(){
        finishFolderRename(false);dialog?.dismiss()
        dialog=WallpaperGallery(this,wallpaper,reduced,applyWall={wall,neutral->applyWallpaper(wall,neutral)})
        dialog?.show()
    }
    private fun restoreVisibleHome(){
        if(waitingForUnlock||!::deck.isInitialized||!resumed||!hasWindowFocus())return
        if(homeNeedsRedraw){
            // SCREEN_ON may precede the actual keyguard dismissal. Keep the
            // refresh pending until the launcher is genuinely visible.
            if(getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked==true){
                main.removeCallbacks(redrawRetry);main.postDelayed(redrawRetry,350L);return
            }
            main.removeCallbacks(redrawRetry)
            homeNeedsRedraw=false
            // Surface and render caches can be invalidated while the screen is off.
            // Keep the model and catalog, rebuilding only drawing state on return.
            deck.resetData();root.requestLayout()
            fun redraw(view:View){view.invalidate();if(view is ViewGroup)for(i in 0 until view.childCount)redraw(view.getChildAt(i))}
            redraw(root);deck.postInvalidateOnAnimation()
            if(::wallpaperMotion.isInitialized){wallMotionReported=false;wallpaperMotion.stop();updateWallpaperMotion()}
        }
        if(!ready&&!refreshPending)refreshApps()
    }
    override fun onWindowFocusChanged(focus:Boolean){super.onWindowFocusChanged(focus);if(focus){resumeAfterUnlock();restoreVisibleHome()};updateWallpaperMotion()}
    override fun onNewIntent(intent:Intent){
        super.onNewIntent(intent);setIntent(intent)
        if(waitingForUnlock){resumeAfterUnlock();return}
        finishFolderRename(false);dialog?.dismiss();if(::deck.isInitialized)deck.home()
    }
    override fun onResume(){
        super.onResume();resumed=true
        if(waitingForUnlock){main.removeCallbacks(unlockRetry);unlockRetry.run();if(waitingForUnlock)return}
        restoreVisibleHome();updateWallpaperMotion()
        if(!ready || lastCatalogRefresh==0L || SystemClock.elapsedRealtime()-lastCatalogRefresh>60000)refreshApps()
    }
    override fun onPause(){resumed=false;homeNeedsRedraw=true;main.removeCallbacks(unlockRetry);main.removeCallbacks(redrawRetry);if(waitingForUnlock){super.onPause();return};updateWallpaperMotion();finishFolderRename(false);if(::deck.isInitialized)deck.settle();save(true);super.onPause()}
    @Deprecated("Native Back handling")
    override fun onBackPressed(){if(waitingForUnlock||!::deck.isInitialized)return;if(finishFolderRename(false)||deck.closeFolder(true))return;deck.home()}
    override fun onDestroy(){if(unlockReceiverRegistered)unregisterReceiver(unlockReceiver);wallpaperWriter.shutdown();if(::wallpaperMotion.isInitialized)wallpaperMotion.stop();dialog?.dismiss();if(catalogReceiverRegistered)unregisterReceiver(catalogReceiver);main.removeCallbacksAndMessages(null);loader.shutdownNow();super.onDestroy()}
}
