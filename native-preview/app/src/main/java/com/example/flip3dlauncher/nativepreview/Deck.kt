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

internal data class AppInfo(val id:String,val label:String,val icon:Bitmap?,val intent:android.content.Intent,val glyph:String="✦")
internal class Deck(context:Context):View(context){
    lateinit var model:Workspace
    var catalog:Map<String,AppInfo> = emptyMap()
    var effect=8;var palette=0;var reduced=false
    var onOpen:(String)->Unit={}
    var onChanged:()->Unit={}
    var onDrawer:()->Unit={}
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
    private var dockWidth=0f;private var dockFrom=0f;private var dockTarget=0f;private var dockStarted=0L
    private val cache=object:LinkedHashMap<Int,Bitmap>(8,.75f,true){
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<Int,Bitmap>?):Boolean = size>cacheLimit()
    }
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
                gestureActive || drag!=null || anim?.isRunning==true) return
            geometry()
            val nearest=model.pages.indices.sortedBy{abs(it-current)}.take(cacheLimit())
            val next=nearest.firstOrNull{!cache.containsKey(it)}?:return
            // Render one missing grid at rest, not in the animation path.
            bitmap(next)
            if(nearest.any{!cache.containsKey(it)})handler.postDelayed(this,55)
        }
    }
    private fun schedulePrewarm(){handler.removeCallbacks(prewarm);handler.postDelayed(prewarm,65)}

    private var anim:ValueAnimator?=null
    private var downX=0f;private var downY=0f;private var lastX=0f;private var lastY=0f
    private var startProgress=0f
    private var drag:Slot?=null;private var pending:Slot?=null
    private var swiping=false;private var moved=false
    private var folder:Slot?=null;private var folderScroll=0
    private var temporaryPage=false
    private var edge=0
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private val hold=Runnable{
        val p=pending
        if(p!=null && !moved && !previewMode && inputEnabled && model.get(p)!=null){
            drag=p; pending=null; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); invalidate()
        }
    }
    private val edgeTurn=object:Runnable{
        override fun run(){
            if(drag==null || edge==0)return
            val i=current
            if(edge>0 && i==model.pages.lastIndex && model.pages.size<MAX_PAGES && model.pages[i].any{it!=null}){
                model.pages.add(model.blank());temporaryPage=true
            }
            val next=(i+edge).coerceIn(0,model.pages.lastIndex)
            if(next!=i){model.active=next;progress=next.toFloat();folder=null;invalidate()}
            handler.postDelayed(this,600)
        }
    }
    val current:Int get()= if(::model.isInitialized)progress.roundToInt().coerceIn(0,model.pages.lastIndex) else 0
    val count:Int get()=if(::model.isInitialized)model.pages.size else 0
    init{isClickable=true;isFocusable=true;contentDescription="Рабочий стол: листайте страницы, удерживайте приложение для переноса"}
    fun resetData(){anim?.cancel();cache.clear();if(::model.isInitialized)progress=model.active.toFloat();invalidate();schedulePrewarm()}
    fun setAppearance(e:Int,p:Int,r:Boolean){effect=e.coerceIn(effects.indices);palette=p.coerceIn(palettes.indices);reduced=r;updateGradient();invalidate()}
    private fun updateGradient(){if(width>0&&height>0)gradient=LinearGradient(0f,0f,width.toFloat(),height.toFloat(),palettes[palette]?:effects[effect].colors,null,Shader.TileMode.CLAMP)}
    override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){super.onSizeChanged(w,h,ow,oh);cache.clear();dockWidth=0f;dockTarget=0f;updateGradient();schedulePrewarm()}
    private fun geometry(){
        val top=if(previewMode)dp(14f) else dp(if(height/density<580)61f else 83f)
        val bottom=if(previewMode)dp(24f) else dp(if(height/density<580)108f else 130f)
        val side=dp(if(previewMode)26f else 15f)
        grid.set(side,top,width-side,max(top+6f,height-bottom))
        val n=if(drag!=null)5 else max(1,model.dock.count{it!=null})
        val target=min(width-dp(24f),dp(22f+n*66f+(n-1)*4f)).coerceAtLeast(1f)
        if(dockWidth<=0f || reduced || drag!=null){dockWidth=target;dockTarget=target}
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
        val y=height-dp(35f)-dh
        dockRect.set((width-dw)/2,y,(width+dw)/2,y+dh)
    }
    private fun label(item:Item)=when(item){is Item.App->catalog[item.id]?.label?:item.id;is Item.Folder->item.title}
    private fun fill(c:Canvas,r:RectF,rad:Float,color:Int){paint.shader=null;paint.color=color;paint.style=Paint.Style.FILL;c.drawRoundRect(r,rad,rad,paint)}
    private fun glyph(c:Canvas,s:String,x:Float,y:Float,size:Float){textPaint.textSize=size;textPaint.color=Color.WHITE;c.drawText(s,x,y-(textPaint.ascent()+textPaint.descent())/2,textPaint)}
    private fun icon(c:Canvas,item:Item,iconRect:RectF){
        fill(c,iconRect,iconRect.width()*.27f,0x32FFFFFF)
        when(item){
            is Item.App->{val info=catalog[item.id];val bmp=info?.icon;if(bmp!=null){paint.alpha=255;paint.shader=null;c.drawBitmap(bmp,null,iconRect,paint)}else glyph(c,info?.glyph?:label(item).take(1),iconRect.centerX(),iconRect.centerY(),iconRect.width()*.48f)}
            is Item.Folder->{val n=iconRect.width()*.36f;val gap=iconRect.width()*.06f;val x=iconRect.left+(iconRect.width()-2*n-gap)/2;val y=iconRect.top+(iconRect.height()-2*n-gap)/2
                for(i in 0 until min(4,item.apps.size)){val rr=RectF(x+(i%2)*(n+gap),y+(i/2)*(n+gap),x+(i%2)*(n+gap)+n,y+(i/2)*(n+gap)+n);val info=catalog[item.apps[i]];if(info?.icon!=null){paint.alpha=255;c.drawBitmap(info.icon,null,rr,paint)}else glyph(c,info?.glyph?:"✦",rr.centerX(),rr.centerY(),n*.7f)}
            }
        }
    }
    private fun drawCell(c:Canvas,item:Item,cell:RectF,small:Boolean=false){
        val caption=dp(if(small)13f else if(previewMode)20f else 23f)
        val size=min(dp(if(small)51f else if(previewMode)41f else 58f),min(cell.width()-dp(6f),cell.height()-caption-dp(5f))).coerceAtLeast(1f)
        val x=cell.centerX();val y=cell.top+max(0f,(cell.height()-size-caption-dp(3f))/2)
        icon(c,item,RectF(x-size/2,y,x+size/2,y+size))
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
    private fun bitmap(page:Int):Bitmap {
        cache[page]?.let{return it}
        if(cache.size>=cacheLimit() && cache.isNotEmpty())cache.remove(cache.entries.iterator().next().key)
        val b=Bitmap.createBitmap(ceil(grid.width()).toInt().coerceAtLeast(1),ceil(grid.height()).toInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888)
        val c=Canvas(b);c.translate(-grid.left,-grid.top)
        for(i in 0 until PAGE_SIZE)model.pages[page][i]?.let{drawCell(c,it,cell(i))}
        b.setHasAlpha(true);b.prepareToDraw();cache[page]=b;return b
    }
    override fun onDraw(c:Canvas){
        super.onDraw(c)
        if(!::model.isInitialized || width<=0 || height<=0)return
        geometry()
        paint.shader=gradient;paint.alpha=255;c.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint);paint.shader=null
        val a=current
        // Only nearest 5 surfaces are sampled; no layout or icon decoding on animation frames.
        val radius=when(effects[effect].id){"stack"->2.2f;"fan"->2f;"arc"->1.8f;"depth","platforms"->1.6f;"cube","flip","zoom"->1.5f;else->1.35f}
        val lo=max(0,ceil(progress-radius).toInt());val hi=min(model.pages.lastIndex,floor(progress+radius).toInt())
        c.save();c.clipRect(0f,grid.top,width.toFloat(),grid.bottom)
        // Furthest first; active rendered last. Cache stores transparent native pages.
        val order=(lo..hi).sortedByDescending{abs(it-progress)}
        for(i in order) {
            val d=i-progress;pose(effects[effect].id,d,width.toFloat(),if(effects[effect].id=="elevator")grid.height() else height.toFloat(),density,transform)
            val p=transform;if(p.alpha<=.01f || abs(d)>2.2f)continue
            val persp=(dp(1100f)/(dp(1100f)-p.z)).coerceIn(.45f,1.7f)
            val px=width*p.px;val py=height*p.py
            c.save()
            c.translate(p.x*persp,p.y*persp)
            c.translate(px,py)
            camera.save()
            // The screen-height flip needs a distant camera to stay in front
            // of the projection plane even with a top/bottom pivot.
            camera.setLocation(0f,0f,if(effects[effect].id=="flip")-max(12f,height*2.5f/72f) else -8f)
            camera.rotateX(p.rx);camera.rotateY(p.ry);camera.rotateZ(p.rz);camera.getMatrix(mat);camera.restore()
            val scale=p.scale*persp
            mat.getValues(matrixValues)
            val perspectiveX=matrixValues[Matrix.MPERSP_0]
            val perspectiveY=matrixValues[Matrix.MPERSP_1]
            val perspectiveW=matrixValues[Matrix.MPERSP_2]
            // A finite denominator at every grid corner prevents an infinite
            // perspective transform. Keep the same fold as an orthographic fallback.
            val left=(grid.left-px)*scale;val right=(grid.right-px)*scale
            val top=(grid.top-py)*scale;val bottom=(grid.bottom-py)*scale
            val minDen=perspectiveW+min(perspectiveX*left,perspectiveX*right)+min(perspectiveY*top,perspectiveY*bottom)
            if(matrixValues.all{it.isFinite()}&&minDen>.08f)c.concat(mat)
            else {c.rotate(p.rz);c.scale(max(.15f,abs(cos(p.ry*PI/180)).toFloat()),max(.15f,abs(cos(p.rx*PI/180)).toFloat()))}
            c.scale(scale,scale);c.translate(-px,-py)
            val image=bitmap(i);paint.alpha=(p.alpha*255).roundToInt();paint.shader=null;c.drawBitmap(image,grid.left,grid.top,paint)
            c.restore()
        }
        c.restore();paint.alpha=255
        if(!previewMode){
            if(drag!=null) for(i in 0 until PAGE_SIZE)if(model.pages[a][i]==null){val r=cell(i).apply{inset(dp(7f),dp(7f))};paint.color=0x59FFFFFF;paint.strokeWidth=dp(1f);paint.style=Paint.Style.STROKE;c.drawRoundRect(r,dp(12f),dp(12f),paint);paint.style=Paint.Style.FILL}
            fill(c,dockRect,dp(26f),0x32FFFFFF);paint.color=0x44FFFFFF;paint.style=Paint.Style.STROKE;paint.strokeWidth=dp(1f);c.drawRoundRect(dockRect,dp(26f),dp(26f),paint);paint.style=Paint.Style.FILL
            val visible=if(drag!=null)model.dock.indices.toList() else model.dock.indices.filter{model.dock[it]!=null}
            val dw=(dockRect.width()-dp(12f))/max(1,visible.size)
            visible.forEachIndexed{j,i->val r=RectF(dockRect.left+dp(6f)+j*dw,dockRect.top+dp(4f),dockRect.left+dp(6f)+(j+1)*dw,dockRect.bottom-dp(4f)); val item=model.dock[i];if(item!=null)drawCell(c,item,r,true)else if(drag!=null)fill(c,r.apply{inset(dp(6f),dp(12f))},dp(12f),0x29FFFFFF)}
        }
        val dotStep=min(dp(13f),(width-dp(20f))/max(1,model.pages.size));val y=height-dp(if(previewMode)6f else 14f)
        for(i in model.pages.indices){val x=width/2f+(i-(model.pages.size-1)/2f)*dotStep; val r=if(i==a)min(dp(5f),dotStep*.45f) else min(dp(2.5f),dotStep*.31f);paint.color=if(i==a)Color.WHITE else 0x59FFFFFF;if(i==a)c.drawRoundRect(x-r*1.35f,y-dp(3f),x+r*1.35f,y+dp(3f),dp(5f),dp(5f),paint)else c.drawCircle(x,y,r,paint)}
        if(!previewMode){folder?.let{drawFolder(c,it)};drag?.let{s->model.get(s)?.let{item->
            val dest=if(folder!=null&&folderRect.contains(lastX,lastY))null else hit(lastX,lastY,false);if(dest!=null && dest.page>=0&&dest.child<0){val rr=cell(dest.index).apply{inset(dp(3f),dp(3f))};paint.color=0x99FFFFFF.toInt();paint.strokeWidth=dp(2f);paint.style=Paint.Style.STROKE;c.drawRoundRect(rr,dp(12f),dp(12f),paint);paint.style=Paint.Style.FILL}
            val sz=dp(62f);icon(c,item,RectF(lastX-sz/2,lastY-sz/2,lastX+sz/2,lastY+sz/2))
        }}}
    }
    private fun setupFolder(f:Item.Folder){val rows=min(5,max(1,(f.apps.size+2)/3));val fw=min(width-dp(40f),dp(380f));val fh=min(height-dp(100f),dp(110f+rows*82f));folderRect.set((width-fw)/2,(height-fh)/2,(width+fw)/2,(height+fh)/2)}
    private fun folderCell(j:Int):RectF {val fw=folderRect.width()/3;val rows=min(5,max(1,((model.get(folder!!) as? Item.Folder)?.apps?.size?:1)+2)/3);val ch=(folderRect.height()-dp(110f))/rows;val row=j/3;val col=j%3;return RectF(folderRect.left+col*fw,folderRect.top+dp(55f)+row*ch,folderRect.left+(col+1)*fw,folderRect.top+dp(55f)+(row+1)*ch)}
    private fun drawFolder(c:Canvas,s:Slot){val f=model.get(s) as? Item.Folder?:run{folder=null;return};setupFolder(f);paint.color=0x99000000.toInt();c.drawRect(0f,0f,width.toFloat(),height.toFloat(),paint);fill(c,folderRect,dp(26f),0xF02B3445.toInt());glyph(c,f.title+"  ✎",folderRect.centerX(),folderRect.top+dp(28f),dp(19f))
        for(j in 0 until min(15,f.apps.size-folderScroll)){drawCell(c,Item.App(f.apps[folderScroll+j]),folderCell(j))}
        glyph(c,"+ Добавить",folderRect.centerX(),folderRect.bottom-dp(25f),dp(16f));if(f.apps.size>15)glyph(c,"${folderScroll+1}–${min(f.apps.size,folderScroll+15)} / ${f.apps.size}",folderRect.centerX(),folderRect.bottom-dp(48f),dp(10f))
    }
    private fun hit(x:Float,y:Float,folderHit:Boolean=true):Slot? {
        if(folderHit && folder!=null){
            val s=folder!!;val f=model.get(s) as? Item.Folder?:return null
            for(j in 0 until min(15,f.apps.size-folderScroll))if(folderCell(j).contains(x,y))return Slot(s.page,s.index,j+folderScroll)
            return null
        }
        if(!previewMode && dockRect.contains(x,y)){
            val visible=if(drag!=null)model.dock.indices.toList() else model.dock.indices.filter{model.dock[it]!=null}
            if(visible.isEmpty())return null
            val i=((x-dockRect.left-dp(6f))/(dockRect.width()-dp(12f)).coerceAtLeast(1f)*visible.size).toInt().coerceIn(0,visible.lastIndex);return Slot(-1,visible[i])
        }
        if(grid.contains(x,y)){val col=((x-grid.left)/grid.width()*4).toInt().coerceIn(0,3);val row=((y-grid.top)/grid.height()*6).toInt().coerceIn(0,5);return Slot(current,row*4+col)}
        return null
    }
    fun goTo(index:Int,finished:(()->Unit)?=null){
        if(count==0)return
        anim?.cancel();val target=index.coerceIn(0,count-1).toFloat()
        handler.removeCallbacks(prewarm)
        if(reduced){progress=target;model.active=current;invalidate();onChanged();schedulePrewarm();finished?.invoke();return}
        var cancelled=false
        anim=ValueAnimator.ofFloat(progress,target).apply{duration=340;interpolator=DecelerateInterpolator(1.25f)
            addUpdateListener{progress=it.animatedValue as Float;invalidate()}
            addListener(object:AnimatorListenerAdapter(){override fun onAnimationCancel(animation:Animator){cancelled=true};override fun onAnimationEnd(animation:Animator){if(!cancelled){progress=target;model.active=current;invalidate();onChanged();schedulePrewarm();finished?.invoke()}}});start()}
    }
    fun closeFolder():Boolean{if(folder==null)return false;folder=null;invalidate();return true}
    fun home(){closeFolder();cancelDrag();goTo(0)}
    fun settle(){anim?.cancel();progress=current.toFloat();if(::model.isInitialized)model.active=current;invalidate();schedulePrewarm()}
    private fun cancelDrag(){handler.removeCallbacks(hold);handler.removeCallbacks(edgeTurn);edge=0;drag=null;pending=null;if(temporaryPage){model.prune();progress=model.active.toFloat();cache.clear();temporaryPage=false};invalidate()}
    private fun trackEdge(x:Float,y:Float){val now=if(y in grid.top..grid.bottom){if(x<dp(26f))-1 else if(x>width-dp(26f))1 else 0}else 0;if(now!=edge){handler.removeCallbacks(edgeTurn);edge=now;if(edge!=0)handler.postDelayed(edgeTurn,550)}}
    override fun onTouchEvent(ev:MotionEvent):Boolean{
        if(!inputEnabled||!::model.isInitialized)return true
        val x=ev.x;val y=ev.y
        when(ev.actionMasked){
            MotionEvent.ACTION_DOWN->{gestureActive=true;handler.removeCallbacks(prewarm);anim?.cancel();downX=x;downY=y;lastX=x;lastY=y;startProgress=progress;swiping=false;moved=false;pending=if(previewMode)null else hit(x,y);handler.postDelayed(hold,300);return true}
            MotionEvent.ACTION_MOVE->{lastX=x;lastY=y;val dx=x-downX;val dy=y-downY
                if(abs(dx)>slop||abs(dy)>slop){moved=true;handler.removeCallbacks(hold)}
                if(drag!=null){if(folder!=null&&!folderRect.contains(x,y))folder=null;trackEdge(x,y);invalidate();return true}
                if(folder!=null)return true
                if(moved&&abs(dx)>abs(dy)){swiping=true;progress=(startProgress-dx/(width*.78f).coerceAtLeast(1f)).coerceIn(0f,(count-1).toFloat());if(reduced)progress=progress.roundToInt().toFloat();invalidate()}
                return true}
            MotionEvent.ACTION_UP->{gestureActive=false;schedulePrewarm();handler.removeCallbacks(hold);handler.removeCallbacks(edgeTurn);edge=0
                val src=drag
                if(src!=null){val dst=if(folder!=null&&folderRect.contains(x,y))null else hit(x,y,false);drag=null;if(dst!=null){model.active=current;model.move(src,dst)};if(temporaryPage)model.prune();temporaryPage=false;folder=null;resetData();onChanged();return true}
                if(folder!=null){val loc=folder!!;val f=model.get(loc) as? Item.Folder
                    if(!folderRect.contains(x,y))closeFolder()
                    else if(moved && abs(y-downY)>dp(25f)){folderScroll=(folderScroll+if(y<downY)12 else -12).coerceIn(0,max(0,(f?.apps?.size?:0)-15));invalidate()}
                    else if(!moved){if(y<folderRect.top+dp(55f))onRename(loc) else if(y>folderRect.bottom-dp(55f))onAdd(loc) else hit(x,y)?.let{(model.get(it) as? Item.App)?.let{app->onOpen(app.id)}}};return true}
                if(swiping){val dx=x-downX;goTo(if(abs(dx)>width*.18f)startProgress.roundToInt()+if(dx<0)1 else -1 else current)}
                else if(!previewMode&&moved&&abs(y-downY)>dp(45f)&&abs(y-downY)>abs(x-downX))onDrawer()
                else if(!moved&&!previewMode){if(y>height-dp(27f)){val step=min(dp(13f),(width-dp(20f))/max(1,count));goTo(((x-width/2)/step+(count-1)/2f).roundToInt())}
                    else hit(x,y)?.let{s->when(val v=model.get(s)){is Item.App->onOpen(v.id);is Item.Folder->{folder=s;folderScroll=0;invalidate()};else->{}}}}
                pending=null;performClick();return true}
            MotionEvent.ACTION_CANCEL->{gestureActive=false;cancelDrag();settle();return true}
        };return true
    }
    override fun performClick():Boolean{super.performClick();return true}
    override fun onDetachedFromWindow(){handler.removeCallbacksAndMessages(null);anim?.cancel();cache.clear();super.onDetachedFromWindow()}
}
