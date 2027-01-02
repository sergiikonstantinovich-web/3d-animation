package com.example.flip3dlauncher.nativepreview

import android.animation.ValueAnimator
import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.content.Context
import android.graphics.*
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import kotlin.math.*

internal data class AppInfo(val id:String,val label:String,val icon:Bitmap?,val intent:android.content.Intent,val glyph:String="✦",val loadingIcon:Boolean=false,val smartCategory:Int=-1,val systemApp:Boolean=false)
internal class Deck(context:Context):View(context){
    lateinit var model:Workspace
    var catalog:Map<String,AppInfo> = emptyMap()
    var effect=8;var palette=0;var reduced=false
    var onOpen:(String)->Unit={}
    var onChanged:()->Unit={}
    var onLayoutChanged:()->Unit={}
    var onManualEdit:(Set<String>,Set<String>)->Unit={_,_->}
    var onRename:(Slot)->Unit={}
    var onAdd:(Slot)->Unit={}
    var inputEnabled=true
    var previewMode=false
    var progress=0f;private set
    private val density=resources.displayMetrics.density
    private fun dp(n:Float)=n*density
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val textPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{textAlign=Paint.Align.CENTER;color=Color.WHITE}
    private val rect=RectF();private val mat=Matrix();private val matrixValues=FloatArray(9);private val camera=Camera();private val transform=Pose()
    private val grid=RectF();private val dockRect=RectF();private val folderRect=RectF()
    private var gradient:LinearGradient?=null
    private var wallArt:WallArt?=null
    private var liveWallEffects=false
    private var wallMode=WallMotionMode.TILT
    private var wallTiltX=0f;private var wallTiltY=0f;private var wallMoonTilt=0f
    fun setWallpaper(wall:Wall,mode:WallMotionMode=WallMotionMode.defaultFor(wall)){wallMode=mode;liveWallEffects=wall.liveFantasyEffects;wallArt=if(wall==Wall.NONE)null else WallArt(resources,wall);wallTiltX=0f;wallTiltY=0f;wallMoonTilt=0f;invalidate()}
    fun setWallpaperTilt(x:Float,y:Float,moon:Float){if(wallArt==null||reduced||wallMode!=WallMotionMode.TILT)return;wallTiltX=x;wallTiltY=y;wallMoonTilt=moon;postInvalidateOnAnimation()}
    private var dockWidth=0f;private var dockFrom=0f;private var dockTarget=0f;private var dockStarted=0L
    private data class PageImage(val sharp:Bitmap,var soft:Bitmap?=null)
    private val cache=object:LinkedHashMap<Int,PageImage>(8,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Int,PageImage>?):Boolean = size>cacheLimit()
    }
    private var dockLayer:Bitmap?=null
    private val source=Rect();private val destination=RectF()
    private val pageOrder=IntArray(5)
    private fun cacheLimit():Int {
        val pageBytes=(ceil(grid.width()).toLong()*ceil(grid.height()).toLong()*4).coerceAtLeast(1L)
        val budget=min(48L*1024*1024,Runtime.getRuntime().maxMemory()/5)
        return (budget/pageBytes).toInt().coerceIn(3,12)
    }
    private val handler=Handler(Looper.getMainLooper())
    private var gestureActive=false
    private val prewarm=object:Runnable{
        override fun run(){
            if(!isAttachedToWindow || !::model.isInitialized || width<=0 || height<=0 ||
                gestureActive || drag!=null || folder!=null || anim?.isRunning==true || sortFrame!=null) return
            geometry()
            val nearest=model.pages.indices.sortedBy{abs(it-current)}.take(min(3,cacheLimit()))
            val next=nearest.firstOrNull{!cache.containsKey(it)||(effects[effect].id=="stack"&&cache[it]?.soft==null)}?:return
            // Render one missing grid at rest, not in the animation path.
            val entry=bitmap(next);if(effects[effect].id=="stack")soft(entry)
            handler.postDelayed(this,120)
        }
    }
    private fun schedulePrewarm(){handler.removeCallbacks(prewarm);handler.postDelayed(prewarm,180)}

    private var anim:ValueAnimator?=null
    // Sorting uses a short, separate presentation-only compositor. It never modifies
    // the persisted workspace, page transition effects, folder reveal, or undo.
    private data class SortSprite(val pixels:Bitmap,val bounds:RectF)
    private data class SortPath(val sprite:SortSprite,val toX:Float,val toY:Float,val endScale:Float,val intoFolder:Boolean,val order:Int)
    private class SortFrame(val still:List<SortSprite>,val leaving:List<SortSprite>,val arriving:List<SortSprite>,val paths:List<SortPath>){
        var time=0f
    }
    private var sortFrame:SortFrame?=null
    private var sortAnimator:ValueAnimator?=null
    private val sortPaint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sortDest=RectF()
    fun isSmartSorting()=sortFrame!=null
    private var downX=0f;private var downY=0f;private var lastX=0f;private var lastY=0f
    private var startProgress=0f
    private var drag:Slot?=null;private var pending:Slot?=null
    private var swiping=false;private var moved=false;private var gestureAxis=GestureAxis.UNDECIDED
    private var folder:Slot?=null
    private var folderPage=0;private var folderProgress=0f;private var folderStart=0f
    private var folderSwiping=false;private var folderAnim:ValueAnimator?=null;private var folderInterrupted=false
    private var folderReveal=1f;private var revealAnim:ValueAnimator?=null;private var folderClosing=false
    private val folderAnchor=RectF()
    private val folderDragTurn=DragPageTurn()
    private var folderEdge=0
    private var folderTitleEditing=false;private var folderReferenceHeight=0
    private var temporaryPage=false
    private var edge=0
    private val dragTurn=DragPageTurn()
    private var ignoreTouchUntilUp=false
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val hold=Runnable{
        val p=pending
        if(p!=null && !moved && !previewMode && inputEnabled && model.get(p)!=null){
            drag=p; pending=null; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate()
        }
    }
    private val edgeTurn=object:Runnable{
        override fun run(){
            if(drag==null || edge==0 || dragTurn.inFlight)return
            val direction=edge
            val i=current
            if(direction>0 && i==model.pages.lastIndex && model.pages.size<MAX_PAGES && model.pages[i].any{it!=null}){
                model.pages.add(model.blank());temporaryPage=true
            }
            val next=(i+direction).coerceIn(0,model.pages.lastIndex)
            if(next==i || !dragTurn.begin(next))return
            folder=null
            // Use the ordinary page animator, including the selected effect and reduced-motion mode.
            // Do not save an intermediate desktop / empty provisional page while dragging.
            goTo(next,persist=false){
                val drop=dragTurn.complete()
                if(drop!=null){finishDrag(drop.x,drop.y)}
                else if(drag!=null && edge!=0){
                    handler.removeCallbacks(this)
                    handler.postDelayed(this,if(edge==direction)260L else 550L)
                }
            }
        }
    }
    private val folderEdgeTurn=object:Runnable{
        override fun run(){
            val open=folder?:return
            val src=drag?:return
            if(src.child<0||src.page!=open.page||src.index!=open.index||folderEdge==0||folderDragTurn.inFlight)return
            val f=model.get(open) as? Item.Folder?:return
            val direction=folderEdge
            val next=(folderPage+direction).coerceIn(0,FolderPaging.count(f.apps.size)-1)
            if(next==folderPage||!folderDragTurn.begin(next))return
            goToFolder(next,f.apps.size){
                val drop=folderDragTurn.complete()
                if(drop!=null)finishDrag(drop.x,drop.y)
                else if(drag!=null&&folderEdge!=0){
                    handler.removeCallbacks(this)
                    handler.postDelayed(this,if(folderEdge==direction)320L else 550L)
                }
            }
        }
    }
    val current:Int get()= if(::model.isInitialized)progress.roundToInt().coerceIn(0,model.pages.lastIndex) else 0
    val count:Int get()=if(::model.isInitialized)model.pages.size else 0
    init{isClickable=true;isFocusable=true;contentDescription="Рабочий стол: листайте страницы, удерживайте приложение для переноса"}
    // Coalesce startup batches and avoid rebuilding bitmap layers while a finger is down
    // or a transition runs. Layout changes still use resetData, not this pixel-only path.
    private var pendingCatalog:Map<String,AppInfo>?=null
    private var catalogUpdateScheduled=false
    private val catalogUpdate=object:Runnable{
        override fun run(){
            catalogUpdateScheduled=false
            if(pendingCatalog==null||!isAttachedToWindow)return
            if(gestureActive||drag!=null||dragTurn.inFlight||anim?.isRunning==true||folderAnim?.isRunning==true||revealAnim?.isRunning==true||sortFrame!=null){catalogUpdateScheduled=true;handler.postDelayed(this,100);return}
            val apps=pendingCatalog?:return;pendingCatalog=null
            val changed=apps.keys.filterTo(hashSetOf()){id->
                val old=catalog[id];val fresh=apps[id]
                old==null||fresh==null||old.icon!==fresh.icon||old.loadingIcon!=fresh.loadingIcon||old.label!=fresh.label||old.glyph!=fresh.glyph
            }
            catalog=apps
            if(changed.isEmpty())return
            // Hidden folder members don't affect the cached closed-folder preview.
            if(::model.isInitialized){
                cache.keys.filter{page->page !in model.pages.indices||model.previewIds(model.pages[page]).any{it in changed}}.forEach{cache.remove(it)}
                if(model.previewIds(model.dock).any{it in changed})dockLayer=null
            }
            invalidate();schedulePrewarm()
        }
    }
    fun updateCatalog(apps:Map<String,AppInfo>){
        pendingCatalog=apps
        // Keep the first scheduled flush instead of indefinitely postponing it with every batch.
        if(!catalogUpdateScheduled){catalogUpdateScheduled=true;handler.postDelayed(catalogUpdate,70)}
    }
    fun replaceCatalog(apps:Map<String,AppInfo>){handler.removeCallbacks(catalogUpdate);catalogUpdateScheduled=false;pendingCatalog=null;catalog=apps}
    fun resetData(){stopSmartSortMotion();handler.removeCallbacks(catalogUpdate);catalogUpdateScheduled=false;pendingCatalog?.let{catalog=it};pendingCatalog=null;if(drag!=null||dragTurn.inFlight)cancelDrag();anim?.cancel();cache.clear();dockLayer=null;if(::model.isInitialized)progress=model.active.toFloat();invalidate();schedulePrewarm()}
    fun setAppearance(e:Int,p:Int,r:Boolean){stopSmartSortMotion();effect=e.coerceIn(effects.indices);palette=p.coerceIn(palettes.indices);reduced=r;updateGradient();invalidate();schedulePrewarm()}
    private fun updateGradient(){if(width>0&&height>0)gradient=LinearGradient(0f,0f,width.toFloat(),height.toFloat(),palettes[palette]?:effects[effect].colors,null,Shader.TileMode.CLAMP)}
    override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){super.onSizeChanged(w,h,ow,oh);stopSmartSortMotion();cache.clear();dockLayer=null;dockWidth=0f;dockTarget=0f;updateGradient();schedulePrewarm()}
    private fun geometry(){
        val top=if(previewMode)dp(14f) else HomeGridMetrics.top(density)
        val bottom=if(previewMode)dp(24f) else HomeGridMetrics.bottomPadding(height.toFloat(),density)
        val side=if(previewMode)dp(26f) else HomeGridMetrics.side(density)
        grid.set(side,top,width-side,max(top+6f,height-bottom))
        val n=max(1,model.dock.count{it!=null})
        val target=min(width-dp(24f),dp(22f+n*66f+(n-1)*4f)).coerceAtLeast(1f)
        if(dockWidth<=0f || reduced){dockWidth=target;dockTarget=target}
        else {
            if(dockTarget!=target){dockFrom=dockWidth;dockTarget=target;dockStarted=android.os.SystemClock.uptimeMillis()}
            if(dockWidth!=dockTarget){
                val t=((android.os.SystemClock.uptimeMillis()-dockStarted)/180f).coerceIn(0f,1f)
                dockWidth=if(t>=1f)dockTarget else dockFrom+(dockTarget-dockFrom)*(1-(1-t)*(1-t))
                if(t<1f)postInvalidateOnAnimation()
            }
        }
        val dw=dockWidth
        val dh=min(dp(82f),height*.2f)
        val y=height-dp(12f)-dh
        dockRect.set((width-dw)/2,y,(width+dw)/2,y+dh)
    }
    private fun desktopDotsY()=(grid.bottom+dockRect.top)/2f
    private fun label(item:Item)=when(item){is Item.App->catalog[item.id]?.label?:item.id;is Item.Folder->item.title}
    private fun fill(c:Canvas,r:RectF,rad:Float,color:Int){paint.shader=null;paint.color=color;paint.style=Paint.Style.FILL;c.drawRoundRect(r,rad,rad,paint)}
    private fun glyph(c:Canvas,s:String,x:Float,y:Float,size:Float){textPaint.textSize=size;textPaint.color=Color.WHITE;c.drawText(s,x,y-(textPaint.ascent()+textPaint.descent())/2,textPaint)}
    private fun icon(c:Canvas,item:Item,iconRect:RectF,miniScale:Float=.9f,hiddenMembers:Set<String> = emptySet()){
        fill(c,iconRect,iconRect.width()*.27f,0x32FFFFFF)
        when(item){
            is Item.App->{val info=catalog[item.id];val bmp=info?.icon;if(bmp!=null){paint.alpha=255;paint.shader=null;c.drawBitmap(bmp,null,iconRect,paint)}else if(info?.loadingIcon==true)glyph(c,"···",iconRect.centerX(),iconRect.centerY(),iconRect.width()*.32f) else glyph(c,info?.glyph?:label(item).take(1),iconRect.centerX(),iconRect.centerY(),iconRect.width()*.48f)}
            is Item.Folder->{
                val columns=if(item.apps.size<=4)2 else 3
                val gap=iconRect.width()*(if(columns==2).065f else .055f)
                val n=iconRect.width()*(if(columns==2).324f else .207f)*miniScale
                val span=columns*n+(columns-1)*gap
                val x=iconRect.left+(iconRect.width()-span)/2;val y=iconRect.top+(iconRect.height()-span)/2
                for(i in 0 until min(columns*columns,item.apps.size)){
                    if(item.apps[i] in hiddenMembers)continue
                    val left=x+(i%columns)*(n+gap);val top=y+(i/columns)*(n+gap)
                    val rr=RectF(left,top,left+n,top+n)
                    val info=catalog[item.apps[i]]
                    if(info?.icon!=null){paint.alpha=255;c.drawBitmap(info.icon,null,rr,paint)}
                    else if(info?.loadingIcon==true)fill(c,rr,n*.22f,0x38FFFFFF)
                    else glyph(c,info?.glyph?:"✦",rr.centerX(),rr.centerY(),n*.7f)
                }
            }
        }
    }
    private fun cellIconBounds(cell:RectF,small:Boolean=false,desktop:Boolean=true):RectF{
        val caption=dp(if(small)13f else if(previewMode)20f else 23f)
        val size=when{
            small->HomeGridMetrics.dockIconSize(grid.width()/4f,grid.height()/6f,cell.width(),cell.height(),density)
            previewMode->min(dp(41f),min(cell.width()-dp(6f),cell.height()-caption-dp(5f))).coerceAtLeast(1f)
            desktop->HomeGridMetrics.iconSize(cell.width(),cell.height(),density)
            else->HomeGridMetrics.baseIconSize(cell.width(),cell.height(),density)
        }
        val x=cell.centerX();val y=cell.top+max(0f,(cell.height()-size-caption-dp(3f))/2)
        return RectF(x-size/2,y,x+size/2,y+size)
    }
    private fun drawCell(c:Canvas,item:Item,cell:RectF,small:Boolean=false,desktop:Boolean=true,hiddenMembers:Set<String> = emptySet()){
        val iconBounds=cellIconBounds(cell,small,desktop);val x=iconBounds.centerX();val y=iconBounds.top;val size=iconBounds.width()
        // Desktop shells shrink 20%, but their miniature artwork shrinks only 10% in absolute size.
        icon(c,item,iconBounds,if(desktop&&!previewMode) .81f/.8f else .81f,hiddenMembers)
        textPaint.textSize=dp(if(small||previewMode)9.5f else 11f);textPaint.color=Color.WHITE; textPaint.setShadowLayer(dp(1f),0f,dp(1f),Color.BLACK)
        val maxW=cell.width()-dp(3f)
        val s=label(item);val n=textPaint.breakText(s,true,maxW,null)
        val line1=if(n<s.length&&small)s.take(max(0,n-1))+"…" else s.take(n)
        val base=y+size+dp(12f)
        c.drawText(line1,x,base,textPaint)
        if(!small&&n<s.length && base+dp(11f)<cell.bottom){val rem=s.substring(n).trim();val k=textPaint.breakText(rem,true,maxW,null);c.drawText(if(k<rem.length)rem.take(max(k-1,0))+"…" else rem,x,base+dp(11f),textPaint)}
        textPaint.clearShadowLayer()
    }
    private fun cell(slot:Int):RectF {val cw=grid.width()/4;val ch=grid.height()/(if(previewMode)3 else 6);val col=slot%4;val row=slot/4;return RectF(grid.left+cw*col,grid.top+ch*row,grid.left+cw*(col+1),grid.top+ch*(row+1))}
    private fun bitmap(page:Int):PageImage {
        cache[page]?.let{return it}
        if(cache.size>=cacheLimit() && cache.isNotEmpty())cache.remove(cache.entries.iterator().next().key)
        val b=Bitmap.createBitmap(ceil(grid.width()).toInt().coerceAtLeast(1),ceil(grid.height()).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        val c=Canvas(b);c.translate(-grid.left,-grid.top)
        for(i in 0 until PAGE_SIZE)model.pages[page][i]?.let{drawCell(c,it,cell(i))}
        b.setHasAlpha(true);b.prepareToDraw();return PageImage(b).also{cache[page]=it}
    }
    /** Rasterise blur at reduced resolution once, never use a full-screen blur per frame. */
    private fun soft(entry:PageImage):Bitmap{
        entry.soft?.let{return it}
        val w=max(1,entry.sharp.width/6);val h=max(1,entry.sharp.height/6)
        val b=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        val blurPaint=Paint(Paint.FILTER_BITMAP_FLAG)
        Canvas(b).drawBitmap(entry.sharp,null,Rect(0,0,w,h),blurPaint)
        // Blur premultiplied colours and alpha together, avoiding dark halos.
        val src=IntArray(w*h);val dst=IntArray(w*h);b.getPixels(src,0,w,0,0,w,h)
        for(y in 0 until h)for(x in 0 until w){
            var aa=0;var rr=0;var gg=0;var bb=0;var count=0
            for(dy in -1..1)for(dx in -1..1){
                val v=src[(y+dy).coerceIn(0,h-1)*w+(x+dx).coerceIn(0,w-1)]
                val alpha=Color.alpha(v);aa+=alpha;rr+=Color.red(v)*alpha;gg+=Color.green(v)*alpha;bb+=Color.blue(v)*alpha;count++
            }
            dst[y*w+x]=if(aa==0)0 else Color.argb(aa/count,rr/aa,gg/aa,bb/aa)
        }
        b.setPixels(dst,0,w,0,0,w,h);b.prepareToDraw();entry.soft=b;return b
    }
    private fun drawOrigami(c:Canvas,image:Bitmap,d:Float){
        val compression=origamiCompression(d);val rise=origamiCrease(d,grid.height())
        val foldedW=grid.width()*compression;val stripW=foldedW/4
        val left=grid.centerX()-foldedW/2
        for(k in 0 until 4){
            val x0=left+k*stripW;val y0=if(k%2==0)-rise/2 else rise/2
            val slope=(if(k%2==0)rise else -rise)/stripW.coerceAtLeast(1f)
            source.set(k*image.width/4,0,(k+1)*image.width/4,image.height)
            destination.set(0f,0f,stripW,grid.height())
            c.save();c.translate(x0,grid.top+y0);c.skew(0f,slope)
            c.drawBitmap(image,source,destination,paint);c.restore()
        }
    }
    private fun drawDock(c:Canvas,bounds:RectF,allSlots:Boolean){
        fill(c,bounds,dp(26f),0x32FFFFFF);paint.color=0x44FFFFFF;paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(1f);c.drawRoundRect(bounds,dp(26f),dp(26f),paint);paint.style=Paint.Style.FILL
        val visible=if(allSlots)model.dock.indices.toList() else model.dock.indices.filter{model.dock[it]!=null}
        val dw=(bounds.width()-dp(12f))/max(1,visible.size)
        visible.forEachIndexed{j,i->val r=RectF(bounds.left+dp(6f)+j*dw,bounds.top+dp(4f),bounds.left+dp(6f)+(j+1)*dw,bounds.bottom-dp(4f));val item=model.dock[i];if(item!=null)drawCell(c,item,r,true)else if(allSlots)fill(c,r.apply{inset(dp(6f),dp(12f))},dp(12f),0x29FFFFFF)}
    }
    private fun drawDockLayer(c:Canvas){
        if(drag!=null){
            drawDock(c,dockRect,false)
            // Free dock slots are offered outside the existing pill without stretching it.
            if(lastY in dockRect.top..dockRect.bottom&&model.dock.any{it==null}){
                if(model.dock.none{it!=null})glyph(c,"+",dockRect.centerX(),dockRect.centerY(),dp(20f))
                else for(x in listOf(dockRect.left/2f,(dockRect.right+width)/2f)){
                    val radius=min(dp(11f),min(x,width-x)).coerceAtLeast(dp(3f))
                    paint.color=0x40FFFFFF;c.drawCircle(x,dockRect.centerY(),radius,paint)
                    glyph(c,"+",x,dockRect.centerY(),min(dp(17f),radius*1.35f))
                }
            }
            return
        }
        val w=ceil(dockTarget).toInt().coerceAtLeast(1);val h=ceil(dockRect.height()).toInt().coerceAtLeast(1)
        var layer=dockLayer
        if(layer==null||layer.width!=w||layer.height!=h){
            layer=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
            drawDock(Canvas(layer),RectF(0f,0f,w.toFloat(),h.toFloat()),false)
            layer.prepareToDraw();dockLayer=layer
        }
        paint.alpha=255;paint.shader=null;c.drawBitmap(layer,null,dockRect,paint)
    }
    private fun rasterSort(bounds:RectF,render:(Canvas)->Unit):SortSprite{
        val scale=min(1f,220f/max(bounds.width(),bounds.height()).coerceAtLeast(1f))
        val pixels=Bitmap.createBitmap(ceil(bounds.width()*scale).toInt().coerceAtLeast(1),
            ceil(bounds.height()*scale).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        val c=Canvas(pixels);c.scale(scale,scale);c.translate(-bounds.left,-bounds.top)
        render(c);pixels.prepareToDraw()
        return SortSprite(pixels,RectF(bounds))
    }
    private fun sortCell(item:Item,index:Int,hidden:Set<String> = emptySet()):SortSprite{
        val b=cell(index);return rasterSort(b){drawCell(it,item,b,hiddenMembers=hidden)}
    }
    private fun sortMiniBounds(folder:Item.Folder,slot:Int,child:Int):RectF{
        // Same closed-folder miniature geometry as icon(); only real visible members fly.
        val icon=cellIconBounds(cell(slot))
        val columns=if(folder.apps.size<=4)2 else 3
        val gap=icon.width()*(if(columns==2).065f else .055f)
        val n=icon.width()*(if(columns==2).324f else .207f)*(.81f/.8f)
        val span=columns*n+(columns-1)*gap
        val x=icon.left+(icon.width()-span)/2+(child%columns)*(n+gap)
        val y=icon.top+(icon.height()-span)/2+(child/columns)*(n+gap)
        return RectF(x,y,x+n,y+n)
    }
    private fun sortMini(id:String,bounds:RectF):SortSprite=rasterSort(bounds){c->
        val info=catalog[id];val pixels=info?.icon
        if(pixels!=null){paint.alpha=255;paint.shader=null;c.drawBitmap(pixels,null,bounds,paint)}
        else if(info?.loadingIcon==true)fill(c,bounds,bounds.width()*.22f,0x38FFFFFF)
        else glyph(c,info?.glyph?:"✦",bounds.centerX(),bounds.centerY(),bounds.width()*.7f)
    }
    fun animateSmartSort(before:Workspace,after:Workspace){
        stopSmartSortMotion()
        if(reduced||previewMode||width<=0||height<=0||!isAttachedToWindow||before.json()==after.json())return
        if(android.os.Build.VERSION.SDK_INT>=26&&!ValueAnimator.areAnimatorsEnabled())return
        geometry()
        val frame=runCatching{
            val visual=SortVisualPlanner.plan(before,after)
            val old=before.pages[before.active.coerceIn(0,before.pages.lastIndex)]
            val fresh=after.pages[after.active.coerceIn(0,after.pages.lastIndex)]
            val hidden=visual.flights.filter{it.fromChild>=0}.groupBy{it.from}
                .mapValues{entry->entry.value.mapTo(hashSetOf()){it.id}}
            val still=visual.stationary.mapNotNull{i->old[i]?.let{sortCell(it,i)}}
            val leaving=visual.departures.mapNotNull{i->old[i]?.let{sortCell(it,i,hidden[i].orEmpty())}}
            val arriving=visual.arrivals.mapNotNull{i->fresh[i]?.let{sortCell(it,i)}}
            val paths=visual.flights.mapIndexedNotNull{index,flight->
                val start=old[flight.from]?:return@mapIndexedNotNull null
                val sprite=if(flight.fromChild<0)sortCell(start,flight.from) else{
                    val f=start as? Item.Folder?:return@mapIndexedNotNull null
                    sortMini(flight.id,sortMiniBounds(f,flight.from,flight.fromChild))
                }
                val destCell=cell(flight.to)
                val destIcon=cellIconBounds(destCell)
                val end=if(flight.intoFolder)destIcon else if(flight.fromChild<0)destCell else destIcon
                val endScale=if(flight.intoFolder)(destIcon.width()*.23f/sprite.bounds.width().coerceAtLeast(1f)).coerceIn(.08f,1f)
                    else if(flight.fromChild>=0)(destIcon.width()/sprite.bounds.width().coerceAtLeast(1f)).coerceAtLeast(1f) else 1f
                SortPath(sprite,end.centerX(),end.centerY(),endScale,flight.intoFolder,index)
            }
            if(leaving.isEmpty()&&arriving.isEmpty()&&paths.isEmpty())null else SortFrame(still,leaving,arriving,paths)
        }.getOrNull()?:return
        handler.removeCallbacks(prewarm)
        sortFrame=frame
        sortAnimator=ValueAnimator.ofFloat(0f,1f).apply{
            duration=720L;interpolator=android.view.animation.LinearInterpolator()
            addUpdateListener{frame.time=it.animatedValue as Float;invalidate()}
            addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationEnd(animation:Animator){
                    if(sortFrame===frame){sortFrame=null;sortAnimator=null;invalidate();schedulePrewarm()}
                }
            })
            start()
        }
        invalidate()
    }
    private fun stopSmartSortMotion(){
        val active=sortFrame!=null
        sortFrame=null;sortAnimator?.cancel();sortAnimator=null
        if(active)invalidate()
    }
    private fun drawSortSprite(c:Canvas,sprite:SortSprite,x:Float,y:Float,scale:Float=1f,alpha:Float=1f){
        if(alpha<=.001f)return
        val w=sprite.bounds.width()*scale/2;val h=sprite.bounds.height()*scale/2
        sortDest.set(x-w,y-h,x+w,y+h)
        sortPaint.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
        c.drawBitmap(sprite.pixels,null,sortDest,sortPaint)
    }
    private fun drawSortFrame(c:Canvas,frame:SortFrame){
        val t=frame.time
        c.save();c.clipRect(grid)
        for(sprite in frame.still)drawSortSprite(c,sprite,sprite.bounds.centerX(),sprite.bounds.centerY())
        // Cross-page departures stay at their real source; no fabricated trajectory
        // from an off-screen page to the current one.
        val leave=(t/.36f).coerceIn(0f,1f)
        for(sprite in frame.leaving)drawSortSprite(c,sprite,sprite.bounds.centerX(),sprite.bounds.centerY(),1f-.14f*leave,1f-leave)
        val arrive=((t-.32f)/.44f).coerceIn(0f,1f)
        val eased=arrive*arrive*(3f-2f*arrive)
        for(sprite in frame.arriving)drawSortSprite(c,sprite,sprite.bounds.centerX(),sprite.bounds.centerY(),.78f+.22f*eased,eased)
        for(path in frame.paths){
            val start=(path.order%8)*.014f
            val raw=((t-start)/(.86f-start)).coerceIn(0f,1f)
            val e=raw*raw*(3f-2f*raw)
            val sprite=path.sprite
            val x=sprite.bounds.centerX()+(path.toX-sprite.bounds.centerX())*e
            val y=sprite.bounds.centerY()+(path.toY-sprite.bounds.centerY())*e
            val scale=1f+(path.endScale-1f)*e
            val alpha=if(path.intoFolder)1f-((raw-.70f)/.30f).coerceIn(0f,1f) else 1f
            drawSortSprite(c,sprite,x,y,scale,alpha)
        }
        c.restore()
    }
    override fun onDraw(c:Canvas){
        super.onDraw(c)
        if(!::model.isInitialized || width<=0 || height<=0)return
        geometry()
        paint.shader=gradient;paint.alpha=255;c.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint);paint.shader=null
        wallArt?.draw(c,width.toFloat(),height.toFloat(),if(reduced)0f else wallTiltX,if(reduced)0f else wallTiltY,true,swipe=if(reduced)0f else swipeParallax(progress,model.pages.size),mode=if(reduced)WallMotionMode.TILT else wallMode,animationTime=if(liveWallEffects&&!reduced&&isShown&&hasWindowFocus())android.os.SystemClock.uptimeMillis() else 0L,moonTilt=if(reduced)0f else wallMoonTilt)
        if(liveWallEffects&&!reduced&&isShown&&hasWindowFocus())postInvalidateDelayed(66L)
        val a=current
        val sorting=sortFrame
        if(sorting!=null)drawSortFrame(c,sorting) else{
        // Only nearest 5 surfaces are sampled; no layout or icon decoding on animation frames.
        val id=effects[effect].id
        val radius=when(id){"stack"->1.55f;"fan"->1.6f;"arc"->1.5f;"depth","platforms"->1.45f;"cube","flip","zoom"->1.35f;else->1.25f}
        val lo=max(0,ceil(progress-radius).toInt());val hi=min(model.pages.lastIndex,floor(progress+radius).toInt())
        c.save();c.clipRect(0f,grid.top,width.toFloat(),grid.bottom)
        // Reuse a tiny fixed buffer for far-to-near painting.
        var n=0
        for(i in lo..hi){
            var j=n
            while(j>0 && abs(pageOrder[j-1]-progress)<abs(i-progress)){pageOrder[j]=pageOrder[j-1];j--}
            pageOrder[j]=i;n++
        }
        for(k in 0 until n){
            val i=pageOrder[k];val d=i-progress
            if(reduced && i!=a)continue
            pose(id,d,width.toFloat(),grid.height(),density,transform)
            val p=transform;if(p.alpha<=.01f)continue
            val persp=(dp(1100f)/(dp(1100f)-p.z)).coerceIn(.45f,1.7f)
            val px=width*p.px;val py=grid.top+grid.height()*p.py
            c.save();c.translate(p.x*persp,p.y*persp);c.translate(px,py)
            val scale=p.scale*persp
            // Most effects need only an affine transform. Avoid the expensive
            // perspective-sampling path on the slowest vertical flip/carousel.
            if(id=="flip"){
                c.scale(1f,max(.18f,abs(cos(p.rx*PI/180)).toFloat()))
            }else if(id=="carousel"){
                c.skew(0f,(sin(p.ry*PI/180)*.055).toFloat())
                c.scale(max(.25f,abs(cos(p.ry*PI/180)).toFloat()),1f)
            }else if(p.rx!=0f||p.ry!=0f){
                camera.save();camera.setLocation(0f,0f,-max(10f,width*1.6f/72f));camera.rotateX(p.rx);camera.rotateY(p.ry);camera.rotateZ(p.rz);camera.getMatrix(mat);camera.restore()
                mat.getValues(matrixValues)
                val u=matrixValues[Matrix.MPERSP_0];val v=matrixValues[Matrix.MPERSP_1]
                val minDen=matrixValues[Matrix.MPERSP_2]+min(u*(grid.left-px)*scale,u*(grid.right-px)*scale)+min(v*(grid.top-py)*scale,v*(grid.bottom-py)*scale)
                if(matrixValues.all{it.isFinite()}&&minDen>.08f)c.concat(mat)
                else{c.rotate(p.rz);c.scale(max(.15f,abs(cos(p.ry*PI/180)).toFloat()),max(.15f,abs(cos(p.rx*PI/180)).toFloat()))}
            }else if(p.rz!=0f)c.rotate(p.rz)
            c.scale(scale,scale);c.translate(-px,-py)
            val entry=bitmap(i)
            val image=if(id=="stack"&&usesSoftStack(d))soft(entry) else entry.sharp
            paint.alpha=(p.alpha*255).roundToInt();paint.shader=null
            if(id=="origami"&&abs(d)>.015f)drawOrigami(c,image,d)
            else c.drawBitmap(image,null,grid,paint)
            c.restore()
        }
        c.restore();paint.alpha=255
        }
        if(!previewMode){
            drawDockLayer(c)
        }
        val dotStep=min(dp(13f),(width-dp(20f))/max(1,model.pages.size));val y=if(previewMode)height-dp(6f) else desktopDotsY()
        for(i in model.pages.indices){val x=width/2f+(i-(model.pages.size-1)/2f)*dotStep; val r=if(i==a)min(dp(5f),dotStep*.45f) else min(dp(2.5f),dotStep*.31f);paint.color=if(i==a)Color.WHITE else 0x59FFFFFF;if(i==a)c.drawRoundRect(x-r*1.35f,y-dp(3f),x+r*1.35f,y+dp(3f),dp(5f),dp(5f),paint)else c.drawCircle(x,y,r,paint)}
        if(!previewMode){folder?.let{drawFolder(c,it)};drag?.let{s->model.get(s)?.let{item->
            val dest=if(dragTurn.inFlight||folderDragTurn.inFlight||folderOwnsDrag(lastX,lastY))null else hit(lastX,lastY,false)
            if(dest!=null && dest.page>=0&&dest.child<0)drawTargetOutline(c,cellIconBounds(cell(dest.index)))
            val sz=dp(62f);icon(c,item,RectF(lastX-sz/2,lastY-sz/2,lastX+sz/2,lastY+sz/2))
        }}}
    }
    private fun drawTargetOutline(c:Canvas,target:RectF){
        // Align stroke to the outer icon silhouette; no tile/caption-sized border.
        val outline=RectF(target).apply{inset(dp(.65f),dp(.65f))}
        paint.color=0xC0FFFFFF.toInt();paint.strokeWidth=dp(1.3f);paint.style=Paint.Style.STROKE
        val radius=outline.width()*.27f
        c.drawRoundRect(outline,radius,radius,paint);paint.style=Paint.Style.FILL
    }
    private fun sourceBounds(slot:Slot):RectF{
        if(slot.page>=0)return cellIconBounds(cell(slot.index))
        val visible=model.dock.indices.filter{model.dock[it]!=null}
        val j=visible.indexOf(slot.index).coerceAtLeast(0)
        val dw=(dockRect.width()-dp(12f))/max(1,visible.size)
        return cellIconBounds(RectF(dockRect.left+dp(6f)+j*dw,dockRect.top+dp(4f),dockRect.left+dp(6f)+(j+1)*dw,dockRect.bottom-dp(4f)),true)
    }
    private fun openFolder(slot:Slot){
        folder=slot;folderPage=0;folderProgress=0f;folderSwiping=false;folderClosing=false
        folderAnchor.set(sourceBounds(slot));folderReveal=if(reduced)1f else 0f
        animateReveal(1f)
    }
    private fun animateReveal(target:Float){
        revealAnim?.cancel();revealAnim=null
        if(reduced||abs(folderReveal-target)<.001f){
            folderReveal=target
            if(target==0f)clearFolder() else invalidate()
            return
        }
        var cancelled=false
        revealAnim=ValueAnimator.ofFloat(folderReveal,target).apply{
            duration=if(target==1f)250L else 205L
            interpolator=DecelerateInterpolator(1.35f)
            addUpdateListener{folderReveal=it.animatedValue as Float;invalidate()}
            addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationCancel(animation:Animator){cancelled=true}
                override fun onAnimationEnd(animation:Animator){
                    if(cancelled)return
                    revealAnim=null;folderReveal=target
                    if(target==0f)clearFolder() else invalidate()
                }
            });start()
        }
    }
    private fun setupFolder(f:Item.Folder){
        val rows=FolderPaging.rows(f.apps.size)
        val fw=min(width-dp(40f),dp(380f))
        // Preserve the folder's normal rows when the IME shrinks the window. The
        // lower rows can sit behind the keyboard rather than become tiny icons.
        val availableHeight=if(folderTitleEditing)max(height,folderReferenceHeight) else height
        val fh=min((availableHeight-dp(100f)).coerceAtLeast(dp(110f)),dp(110f+rows*82f))
        val top=if(folderTitleEditing)max(dp(55f),(height-fh)/2) else (height-fh)/2
        folderRect.set((width-fw)/2,top,(width+fw)/2,top+fh)
    }
    fun setFolderTitleEditing(editing:Boolean){
        folderTitleEditing=editing;folderReferenceHeight=if(editing)height else 0
        invalidate()
    }
    fun folderTitleBounds(slot:Slot):RectF?{
        if(folder!=slot)return null
        val f=model.get(slot) as? Item.Folder?:return null
        setupFolder(f)
        return RectF(folderRect.left,folderRect.top,folderRect.right,folderRect.top+dp(55f))
    }
    private fun folderCell(j:Int):RectF {val fw=folderRect.width()/3;val rows=FolderPaging.rows((model.get(folder!!) as? Item.Folder)?.apps?.size?:1);val ch=(folderRect.height()-dp(110f))/rows;val row=j/3;val col=j%3;return RectF(folderRect.left+col*fw,folderRect.top+dp(55f)+row*ch,folderRect.left+(col+1)*fw,folderRect.top+dp(55f)+(row+1)*ch)}
    private fun stopFolderSlide(total:Int){
        val position=folderProgress
        folderAnim?.cancel();folderAnim=null
        folderPage=FolderPaging.clamp(position.roundToInt(),total);folderProgress=folderPage.toFloat()
    }
    private fun goToFolder(page:Int,total:Int,finished:(()->Unit)?=null){
        folderAnim?.cancel();folderAnim=null
        folderPage=FolderPaging.clamp(page,total)
        val target=folderPage.toFloat()
        if(reduced||abs(folderProgress-target)<.001f){folderProgress=target;invalidate();finished?.invoke();return}
        var cancelled=false
        folderAnim=ValueAnimator.ofFloat(folderProgress,target).apply{
            duration=210;interpolator=DecelerateInterpolator()
            addUpdateListener{folderProgress=it.animatedValue as Float;invalidate()}
            addListener(object:AnimatorListenerAdapter(){
                override fun onAnimationCancel(animation:Animator){cancelled=true}
                override fun onAnimationEnd(animation:Animator){
                    if(!cancelled){folderProgress=target;folderAnim=null;invalidate();finished?.invoke()}
                }
            });start()
        }
    }
    private fun drawFolder(c:Canvas,s:Slot){
        val f=model.get(s) as? Item.Folder?:run{closeFolder();return};setupFolder(f)
        val pages=FolderPaging.count(f.apps.size)
        folderPage=FolderPaging.clamp(folderPage,f.apps.size)
        folderProgress=folderProgress.coerceIn(0f,(pages-1).toFloat())
        paint.color=((folderReveal*0x99).roundToInt() shl 24);c.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint)
        // The panel follows the source folder icon, ending at its original exact bounds.
        c.save()
        if(folderReveal<.999f){
            val t=folderReveal.coerceIn(0f,1f)
            val cx=folderAnchor.centerX()+(folderRect.centerX()-folderAnchor.centerX())*t
            val cy=folderAnchor.centerY()+(folderRect.centerY()-folderAnchor.centerY())*t
            val sx=(folderAnchor.width()+(folderRect.width()-folderAnchor.width())*t)/folderRect.width().coerceAtLeast(1f)
            val sy=(folderAnchor.height()+(folderRect.height()-folderAnchor.height())*t)/folderRect.height().coerceAtLeast(1f)
            c.translate(cx,cy);c.scale(sx,sy);c.translate(-folderRect.centerX(),-folderRect.centerY())
        }
        fill(c,folderRect,dp(26f),0xF02B3445.toInt())
        if(!folderTitleEditing)glyph(c,f.title+"  ✎",folderRect.centerX(),folderRect.top+dp(28f),dp(19f))
        // Flat, horizontally sliding content; title, footer and modal remain stationary.
        c.save();c.clipRect(folderRect.left,folderRect.top+dp(55f),folderRect.right,folderRect.bottom-dp(55f))
        for(page in floor(folderProgress).toInt()..ceil(folderProgress).toInt()){
            c.save();c.translate((page-folderProgress)*folderRect.width(),0f)
            for(j in 0 until FolderPaging.visible(page,f.apps.size)){
                val index=FolderPaging.child(page,j,f.apps.size)?:continue
                val child=Slot(s.page,s.index,index);val cell=folderCell(j)
                if(drag!=child)drawCell(c,Item.App(f.apps[index]),cell,desktop=false)
            }
            c.restore()
        }
        c.restore()
        val activeDrag=drag
        if(activeDrag!=null&&activeDrag.child>=0&&activeDrag.page==s.page&&activeDrag.index==s.index&&!folderDragTurn.inFlight){
            folderDrop(lastX,lastY,f)?.let{drawTargetOutline(c,cellIconBounds(folderCell(it.first),desktop=false))}
        }
        glyph(c,"+ Добавить",folderRect.centerX(),folderRect.bottom-dp(18f),dp(16f))
        if(pages>1){
            val step=min(dp(13f),(folderRect.width()-dp(40f))/pages)
            val current=folderProgress.roundToInt()
            val y=folderRect.bottom-dp(44f)
            for(i in 0 until pages){
                val x=folderRect.centerX()+(i-(pages-1)/2f)*step
                paint.color=if(i==current)Color.WHITE else 0x59FFFFFF
                if(i==current)c.drawRoundRect(x-dp(5f).coerceAtMost(step*.4f),y-dp(3f),x+dp(5f).coerceAtMost(step*.4f),y+dp(3f),dp(5f),dp(5f),paint)
                else c.drawCircle(x,y,min(dp(2.5f),step*.3f),paint)
            }
        }
        c.restore()
    }
    private fun folderOwnsDrag(x:Float,y:Float):Boolean{
        val open=folder?:return false
        val f=model.get(open) as? Item.Folder?:return false
        return FolderPaging.ownsDrag(f.apps.size,x>=folderRect.left&&x<folderRect.right,y>=folderRect.top&&y<folderRect.bottom)
    }
    private fun folderDrop(x:Float,y:Float,f:Item.Folder):Pair<Int,FolderPaging.Target>?{
        for(j in 0 until FolderPaging.rows(f.apps.size)*3){
            if(folderCell(j).contains(x,y)){
                return FolderPaging.dropTarget(folderPage,j,f.apps.size)?.let{j to it}
            }
        }
        return null
    }
    private fun hit(x:Float,y:Float,folderHit:Boolean=true):Slot? {
        if(folderHit && folder!=null){
            val s=folder!!;val f=model.get(s) as? Item.Folder?:return null
            for(j in 0 until FolderPaging.visible(folderPage,f.apps.size))if(folderCell(j).contains(x,y)){
                val child=FolderPaging.child(folderPage,j,f.apps.size)?:return null
                return Slot(s.page,s.index,child)
            }
            return null
        }
        if(!previewMode && y in dockRect.top..dockRect.bottom){
            val visible=model.dock.indices.filter{model.dock[it]!=null}
            val empty=model.dock.indexOf(null)
            if(drag!=null&&empty>=0&&(visible.isEmpty()||!dockRect.contains(x,y)))return Slot(-1,empty)
            if(dockRect.contains(x,y)&&visible.isNotEmpty()){
                val i=((x-dockRect.left-dp(6f))/(dockRect.width()-dp(12f)).coerceAtLeast(1f)*visible.size).toInt().coerceIn(0,visible.lastIndex)
                return Slot(-1,visible[i])
            }
        }
        if(grid.contains(x,y)){val col=((x-grid.left)/grid.width()*4).toInt().coerceIn(0,3);val row=((y-grid.top)/grid.height()*6).toInt().coerceIn(0,5);return Slot(current,row*4+col)}
        return null
    }
    fun goTo(index:Int,persist:Boolean=true,finished:(()->Unit)?=null){
        if(count==0)return
        anim?.cancel();val target=index.coerceIn(0,count-1).toFloat()
        handler.removeCallbacks(prewarm)
        if(reduced){progress=target;model.active=current;invalidate();if(persist)onChanged();schedulePrewarm();finished?.invoke();return}
        var cancelled=false
        anim=ValueAnimator.ofFloat(progress,target).apply{duration=340;interpolator=DecelerateInterpolator(1.25f)
            addUpdateListener{progress=it.animatedValue as Float;invalidate()}
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationCancel(animation:Animator){cancelled=true};override fun onAnimationEnd(animation:Animator){if(!cancelled){progress=target;model.active=current;invalidate();if(persist)onChanged();schedulePrewarm();finished?.invoke()}}});start()}
    }
    private fun clearFolder(){
        revealAnim?.cancel();revealAnim=null;folderAnim?.cancel();folderAnim=null
        handler.removeCallbacks(folderEdgeTurn);folderEdge=0;folderDragTurn.reset()
        folder=null;folderSwiping=false;folderClosing=false;folderReveal=1f;folderPage=0;folderProgress=0f
        invalidate();schedulePrewarm()
    }
    fun closeFolder(animated:Boolean=false):Boolean{
        val s=folder?:return false
        if(!animated||reduced||drag!=null||folderClosing){clearFolder();return true}
        (model.get(s) as? Item.Folder)?.let{stopFolderSlide(it.apps.size)}
        folderAnchor.set(sourceBounds(s));folderClosing=true;animateReveal(0f);return true
    }
    fun home(){stopSmartSortMotion();closeFolder();cancelDrag();goTo(0)}
    fun settle(){
        stopSmartSortMotion();ignoreTouchUntilUp=false;gestureActive=false
        if(folderClosing)clearFolder() else{revealAnim?.cancel();revealAnim=null;folderReveal=1f}
        gestureAxis=GestureAxis.UNDECIDED;folderInterrupted=false
        (folder?.let{model.get(it)} as? Item.Folder)?.let{stopFolderSlide(it.apps.size)};folderSwiping=false
        if(drag!=null||dragTurn.inFlight||folderDragTurn.inFlight)cancelDrag()
        anim?.cancel();progress=current.toFloat();if(::model.isInitialized)model.active=current;invalidate();schedulePrewarm()
    }
    private fun cancelDrag(){
        handler.removeCallbacks(hold);handler.removeCallbacks(edgeTurn);handler.removeCallbacks(folderEdgeTurn);edge=0;folderEdge=0
        if(folderDragTurn.inFlight){folderAnim?.cancel();folderAnim=null;folderProgress=folderPage.toFloat()}
        folderDragTurn.reset()
        if(dragTurn.inFlight){anim?.cancel();progress=model.active.toFloat()}
        dragTurn.reset();drag=null;pending=null
        if(temporaryPage){model.prune();progress=model.active.toFloat();cache.clear();temporaryPage=false}
        invalidate()
    }
    private fun finishDrag(x:Float,y:Float){
        val src=drag?:return
        val open=folder
        if(src.child>=0&&open!=null&&src.page==open.page&&src.index==open.index&&folderOwnsDrag(x,y)){
            val f=model.get(open) as? Item.Folder
            val target=f?.let{folderDrop(x,y,it)}?.second
            handler.removeCallbacks(edgeTurn);handler.removeCallbacks(folderEdgeTurn);edge=0;folderEdge=0;dragTurn.reset();folderDragTurn.reset();drag=null;pending=null
            val changed=target!=null&&model.dropFolderChild(src,Slot(open.page,open.index,target.index),target.append)
            if(changed){cache.clear();dockLayer=null;onLayoutChanged()}
            invalidate();schedulePrewarm()
            return
        }
        // The animation is at its exact destination; hit-test only that page.
        val dst=if(folderOwnsDrag(x,y))null else hit(x,y,false)
        handler.removeCallbacks(edgeTurn);handler.removeCallbacks(folderEdgeTurn);edge=0;folderEdge=0;dragTurn.reset();folderDragTurn.reset();drag=null;pending=null
        if(dst!=null){
            val from=model.get(src);val to=model.get(dst)
            model.active=current
            if(model.move(src,dst)){
                val editedApps=mutableSetOf<String>();val editedFolders=mutableSetOf<String>()
                fun record(item:Item?){when(item){is Item.App->editedApps+=item.id;is Item.Folder->editedFolders+=item.id;null->Unit}}
                record(from)
                // A complete desktop swap, a dock swap, or app-to-app folder
                // creation can also move the original destination item.
                if(to!=null&&((from is Item.Folder&&dst.page>=0&&src.child<0)||(dst.page<0&&to !is Item.Folder)||(from is Item.App&&to is Item.App&&dst.page>=0)))record(to)
                onManualEdit(editedApps,editedFolders)
            }
        }
        if(temporaryPage)model.prune()
        temporaryPage=false;clearFolder();resetData();onLayoutChanged()
    }
    private fun trackEdge(x:Float,y:Float){
        val now=if(y in grid.top..grid.bottom)GestureIntent.edge(x,0f,width.toFloat(),edge,dp(30f),dp(38f)) else 0
        if(now!=edge){handler.removeCallbacks(edgeTurn);edge=now;if(edge!=0&&!dragTurn.inFlight)handler.postDelayed(edgeTurn,550)}
    }
    private fun trackFolderEdge(x:Float,y:Float){
        val now=if(y in (folderRect.top+dp(55f))..(folderRect.bottom-dp(55f))){
            GestureIntent.edge(x,folderRect.left,folderRect.right,folderEdge,dp(29f),dp(37f))
        }else 0
        if(now!=folderEdge){
            handler.removeCallbacks(folderEdgeTurn);folderEdge=now
            if(now!=0&&!folderDragTurn.inFlight)handler.postDelayed(folderEdgeTurn,550)
        }
    }
    override fun onTouchEvent(ev:MotionEvent):Boolean{
        if(!inputEnabled||!::model.isInitialized)return true
        if(sortFrame!=null){
            if(ev.actionMasked==MotionEvent.ACTION_DOWN)ignoreTouchUntilUp=true
            if(ev.actionMasked==MotionEvent.ACTION_UP||ev.actionMasked==MotionEvent.ACTION_CANCEL)ignoreTouchUntilUp=false
            return true
        }
        val x=ev.x;val y=ev.y
        // A second touch during a deferred drop cannot interrupt the original gesture.
        if((dragTurn.pendingDrop!=null||folderDragTurn.pendingDrop!=null||revealAnim?.isRunning==true)&&ev.actionMasked==MotionEvent.ACTION_DOWN)ignoreTouchUntilUp=true
        if(ignoreTouchUntilUp){if(ev.actionMasked==MotionEvent.ACTION_UP||ev.actionMasked==MotionEvent.ACTION_CANCEL)ignoreTouchUntilUp=false;return true}
        when(ev.actionMasked){
            MotionEvent.ACTION_DOWN->{gestureActive=true;handler.removeCallbacks(prewarm);anim?.cancel();downX=x;downY=y;lastX=x;lastY=y;startProgress=progress;swiping=false;folderSwiping=false;moved=false;gestureAxis=GestureAxis.UNDECIDED
                folderInterrupted=false
                (folder?.let{model.get(it)} as? Item.Folder)?.let{f->
                    if(folderAnim?.isRunning==true){
                        val position=folderProgress;folderAnim?.cancel();folderAnim=null
                        folderProgress=position.coerceIn(0f,(FolderPaging.count(f.apps.size)-1).toFloat())
                        folderPage=FolderPaging.clamp(folderProgress.roundToInt(),f.apps.size)
                        folderInterrupted=true
                    }else stopFolderSlide(f.apps.size)
                }
                folderStart=folderProgress
                pending=if(previewMode||folderInterrupted)null else hit(x,y)
                if(pending!=null)handler.postDelayed(hold,300)
                return true}
            MotionEvent.ACTION_MOVE->{lastX=x;lastY=y;val dx=x-downX;val dy=y-downY
                if(abs(dx)>slop||abs(dy)>slop){moved=true;handler.removeCallbacks(hold);gestureAxis=GestureIntent.choose(gestureAxis,dx,dy,slop.toFloat())}
                if(drag!=null){
                    if(folder!=null&&!folderOwnsDrag(x,y))closeFolder()
                    if(folder==null)trackEdge(x,y) else {handler.removeCallbacks(edgeTurn);edge=0;trackFolderEdge(x,y)}
                    invalidate();return true
                }
                if(folder!=null){
                    val f=model.get(folder!!) as? Item.Folder
                    if(f!=null&&folderRect.contains(downX,downY)&&(folderSwiping||gestureAxis==GestureAxis.HORIZONTAL)){
                        folderSwiping=true
                        val value=(folderStart-dx/folderRect.width().coerceAtLeast(1f)).coerceIn(0f,(FolderPaging.count(f.apps.size)-1).toFloat())
                        folderProgress=if(reduced)value.roundToInt().toFloat() else value
                        invalidate()
                    }
                    return true
                }
                if(gestureAxis==GestureAxis.HORIZONTAL){swiping=true;progress=(startProgress-dx/(width*.78f).coerceAtLeast(1f)).coerceIn(0f,(count-1).toFloat());if(reduced)progress=progress.roundToInt().toFloat();if((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0&&android.util.Log.isLoggable("LauncherSwipePose",android.util.Log.DEBUG))android.util.Log.d("LauncherSwipePose","start=$startProgress progress=$progress dx=$dx width=$width");invalidate()}
                return true}
            MotionEvent.ACTION_UP->{gestureActive=false;schedulePrewarm();handler.removeCallbacks(hold);handler.removeCallbacks(edgeTurn);handler.removeCallbacks(folderEdgeTurn);edge=0;folderEdge=0
                if(drag!=null){
                    lastX=x;lastY=y
                    if(folderDragTurn.deferDrop(x,y)||dragTurn.deferDrop(x,y)){invalidate();return true}
                    finishDrag(x,y);return true
                }
                if(folder!=null){val loc=folder!!;val f=model.get(loc) as? Item.Folder
                    if(f==null){closeFolder();return true}
                    if(folderSwiping){
                        val dx=x-downX
                        val page=if(abs(dx)>folderRect.width()*.17f)folderStart.roundToInt()+if(dx<0)1 else -1 else folderStart.roundToInt()
                        folderSwiping=false;goToFolder(page,f.apps.size)
                    }else if(folderInterrupted){goToFolder(folderStart.roundToInt(),f.apps.size)}
                    else if(!folderRect.contains(x,y)&&!moved)closeFolder(true)
                    else if(!moved){
                        val pages=FolderPaging.count(f.apps.size)
                        if(y<folderRect.top+dp(55f))onRename(loc)
                        else if(pages>1&&y in (folderRect.bottom-dp(55f))..(folderRect.bottom-dp(32f))){
                            val step=min(dp(13f),(folderRect.width()-dp(40f))/pages)
                            val target=((x-folderRect.centerX())/step+(pages-1)/2f).roundToInt()
                            goToFolder(target,f.apps.size)
                        }else if(y>folderRect.bottom-dp(if(pages>1)32f else 55f))onAdd(loc)
                        else hit(x,y)?.let{(model.get(it) as? Item.App)?.let{app->onOpen(app.id)}}
                    }
                    pending=null;return true
                }
                if(swiping){val dx=x-downX;goTo(if(abs(dx)>width*.18f)startProgress.roundToInt()+if(dx<0)1 else -1 else current)}
                else if(!moved&&!previewMode){if(abs(y-desktopDotsY())<min(dp(10f),(dockRect.top-grid.bottom).coerceAtLeast(1f)*.45f)){val step=min(dp(13f),(width-dp(20f))/max(1,count));goTo(((x-width/2)/step+(count-1)/2f).roundToInt())}
                    else hit(x,y)?.let{s->when(val v=model.get(s)){is Item.App->onOpen(v.id);is Item.Folder->{openFolder(s)};else->{}}}}
                pending=null;performClick();return true}
            MotionEvent.ACTION_CANCEL->{gestureActive=false;ignoreTouchUntilUp=false;cancelDrag();settle();return true}
        };return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDetachedFromWindow(){stopSmartSortMotion();handler.removeCallbacksAndMessages(null);anim?.cancel();folderAnim?.cancel();revealAnim?.cancel();cache.clear();super.onDetachedFromWindow()}
}
