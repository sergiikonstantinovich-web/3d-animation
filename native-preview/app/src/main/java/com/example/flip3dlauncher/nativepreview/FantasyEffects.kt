package com.example.flip3dlauncher.nativepreview

import android.content.res.Resources
import android.graphics.*
import kotlin.math.*

/** Bounded, deterministic tilt response; no timer participates in the eclipse colour. */
internal object FantasyMotion {
    private fun finite(v:Float)=if(v.isFinite())v.coerceIn(-1f,1f) else 0f
    private fun smooth(v:Float):Float{val t=v.coerceIn(0f,1f);return t*t*(3f-2f*t)}
    private fun magnitude(x:Float,y:Float)=sqrt(finite(x)*finite(x)+finite(y)*finite(y)).coerceAtMost(1f)
    fun moonRed(pitch45:Float)=smooth(finite(pitch45))
    const val MOON_FEATHER=.35f
    fun moonFront(phase:Float)=1f-(1f+MOON_FEATHER)*phase.coerceIn(0f,1f)
    fun moonWipeAlpha(phase:Float,horizontal:Float)=((horizontal-moonFront(phase))/MOON_FEATHER).coerceIn(0f,1f)
    fun spearGlow(x:Float,y:Float)=smooth(magnitude(x,y)*1.4f)
    fun capeSheen(x:Float,y:Float)=spearGlow(x,y)
    fun capePhase(x:Float,y:Float):Float{val value=.5f+finite(x)*.34f+finite(y)*.22f;return (value-floor(value)).coerceIn(0f,.999f)}
    fun flowStrength(x:Float,y:Float)=.72f+.28f*smooth(magnitude(x,y)*1.25f)
    fun flowPhase(timeMs:Long,x:Float,y:Float,period:Long):Float{
        val value=(timeMs%period).toFloat()/period+finite(y)*.42f+finite(x)*.14f
        return value-floor(value)
    }
}

/** Cached art-registered masks; independent background/hero transforms follow the real layers. */
internal class FantasyEffects(private val resources:Resources,private val wall:Wall){
    private fun bitmap(id:Int)=BitmapFactory.decodeResource(resources,id)?.also{it.prepareToDraw()}
    private val spear=if(wall==Wall.ASTRAL_SENTINEL)bitmap(R.drawable.fantasy_knight_spear) else null
    private val cape=if(wall==Wall.ASTRAL_SENTINEL)bitmap(R.drawable.fantasy_knight_cape) else null
    private val moon=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_moon) else null
    private val lava=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_lava) else null
    private val blade=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_blade) else null
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst=RectF();private val src=Rect()
    private val additive=PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val flamePath=Path()
    // The cached gradient is shifted over the small eclipse crop; no new bitmap,
    // shader, or full-screen buffer is allocated on motion frames.
    private val moonGradient=LinearGradient(0f,0f,1f,0f,Color.TRANSPARENT,Color.WHITE,Shader.TileMode.CLAMP)
    private val moonMatrix=Matrix()
    private val moonMaskPaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=moonGradient;xfermode=PorterDuffXfermode(PorterDuff.Mode.DST_IN)}
    // Same portrait cover/registration as WallArt's 480×900 raster canvas.
    private fun px(target:RectF,x:Float)=target.left+x/941f*target.width()
    private fun py(target:RectF,y:Float)=target.top+y/1672f*target.height()
    private fun region(target:RectF,l:Float,t:Float,r:Float,b:Float){dst.set(px(target,l),py(target,t),px(target,r),py(target,b))}
    private fun overlay(c:Canvas,b:Bitmap?,target:RectF,l:Float,t:Float,r:Float,bot:Float,alpha:Float,light:Boolean=false){
        if(b==null||alpha<=.001f)return
        region(target,l,t,r,bot);paint.shader=null;paint.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
        paint.xfermode=if(light)additive else null;c.drawBitmap(b,null,dst,paint);paint.xfermode=null;paint.alpha=255
    }
    /** Four pre-masked frames, cross-faded without per-frame bitmap creation or blur. */
    private fun atlas(c:Canvas,b:Bitmap?,target:RectF,l:Float,t:Float,r:Float,bot:Float,phase:Float,strength:Float){
        if(b==null)return
        region(target,l,t,r,bot)
        val frameWidth=b.width/4;val step=phase*4f
        val a=step.toInt().coerceIn(0,3);val fraction=step-a
        fun render(index:Int,alpha:Float){
            if(alpha<=.001f)return
            src.set(index*frameWidth,0,(index+1)*frameWidth,b.height)
            paint.shader=null;paint.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
            c.drawBitmap(b,src,dst,paint)
        }
        paint.xfermode=additive;render(a,(1-fraction)*strength);render((a+1)%4,fraction*strength);paint.xfermode=null;paint.alpha=255
    }
    private fun drawMoon(c:Canvas,target:RectF,moonTilt:Float){
        val bitmap=moon?:return
        val phase=FantasyMotion.moonRed(moonTilt)
        if(phase<=.001f)return
        if(phase>=.999f){overlay(c,bitmap,target,605f,20f,875f,300f,1f);return}
        region(target,605f,20f,875f,300f)
        val width=dst.width();val left=dst.left;val top=dst.top
        val start=left+width*FantasyMotion.moonFront(phase)
        moonMatrix.reset();moonMatrix.setScale(width*FantasyMotion.MOON_FEATHER,1f);moonMatrix.postTranslate(start,top)
        moonGradient.setLocalMatrix(moonMatrix)
        val layer=c.saveLayer(dst,null)
        paint.shader=null;paint.xfermode=null;paint.alpha=255;c.drawBitmap(bitmap,null,dst,paint)
        c.drawRect(dst,moonMaskPaint);c.restoreToCount(layer)
    }
    fun drawBackground(c:Canvas,target:RectF,x:Float,y:Float,time:Long,moonTilt:Float){
        if(wall!=Wall.EMBER_SOVEREIGN)return
        drawMoon(c,target,moonTilt)
        if(time!=0L||abs(x)+abs(y)>.001f)
            atlas(c,lava,target,570f,350f,941f,1480f,FantasyMotion.flowPhase(time,x,y,960L),FantasyMotion.flowStrength(x,y))
    }
    fun drawHero(c:Canvas,target:RectF,x:Float,y:Float,time:Long){
        when(wall){
            Wall.ASTRAL_SENTINEL->{
                overlay(c,spear,target,0f,0f,941f,1672f,FantasyMotion.spearGlow(x,y),light=true)
                // Localized blue/silver fabric sheen, swept by tilt; the cape geometry,
                // armor, spear, feet and ground remain one stationary silhouette.
                atlas(c,cape,target,0f,470f,420f,1260f,FantasyMotion.capePhase(x,y),FantasyMotion.capeSheen(x,y))
            }
            Wall.EMBER_SOVEREIGN->if(time!=0L||abs(x)+abs(y)>.001f){
                val phase=FantasyMotion.flowPhase(time,x,y,740L);val power=FantasyMotion.flowStrength(x,y)
                atlas(c,blade,target,720f,910f,941f,1672f,phase,power)
                paint.xfermode=additive
                for(i in 0 until 10){
                    val timePart=(phase+i*.173f)%1f
                    val ex=810f+i*5f+sin(timePart*6.28f+i)*11f+x*12f
                    val ey=1500f-i*53f-timePart*68f
                    val alpha=((1f-timePart)*power*225).roundToInt().coerceIn(0,255)
                    paint.color=Color.argb(alpha,255,105+(i%3)*35,24)
                    c.drawCircle(px(target,ex),py(target,ey),target.width()*(.0025f+(i%3)*.001f),paint)
                    paint.color=Color.argb(alpha/2,255,220,105)
                    c.drawCircle(px(target,ex),py(target,ey),target.width()*.0008f,paint)
                }
                // Short flame tongues rise directly from the glowing blade, not from a screen-fixed overlay.
                for(i in 0 until 8){
                    val t=(phase+i*.137f)%1f;val sy=1050f+i*72f;val sx=810f+(sy-950f)*.043f
                    val bx=px(target,sx);val by=py(target,sy);val ww=target.width()*(.004f+t*.004f);val hh=target.height()*(.012f+t*.015f)
                    flamePath.reset();flamePath.moveTo(bx-ww,by);flamePath.cubicTo(bx-ww*1.6f,by-hh*.42f,bx+ww*sin(t*6.28f+i),by-hh*.7f,bx+ww*.3f,by-hh);flamePath.cubicTo(bx+ww*1.8f,by-hh*.45f,bx+ww,by-hh*.1f,bx+ww,by);flamePath.close()
                    paint.color=Color.argb((150*power*(1-t*.45f)).roundToInt(),255,78,10);c.drawPath(flamePath,paint)
                    paint.color=Color.argb((130*power).roundToInt(),255,190,42);c.drawCircle(bx,by-hh*.22f,ww*.55f,paint)
                }
                paint.xfermode=null;paint.alpha=255
            }
            else->Unit
        }
    }
    companion object{
        /** Independently shifted near-view atmospheric plane, rasterized once. */
        fun foreground(c:Canvas,wall:Wall,w:Float,h:Float){
            val p=Paint(Paint.ANTI_ALIAS_FLAG)
            val positions=when(wall){
                Wall.ASTRAL_SENTINEL->listOf(.07f to .78f,.88f to .34f,.93f to .68f,.22f to .94f,.79f to .87f,.12f to .15f)
                Wall.EMBER_SOVEREIGN->listOf(.05f to .52f,.12f to .77f,.23f to .90f,.89f to .82f,.94f to .91f,.44f to .96f)
                Wall.DAWN_HERALD->listOf(.07f to .79f,.18f to .91f,.91f to .73f,.83f to .92f,.07f to .62f,.91f to .45f)
                else->emptyList()
            }
            positions.forEachIndexed{i,(nx,ny)->
                val x=nx*w;val y=ny*h;val r=1f+(i%3)*.7f
                p.color=when(wall){Wall.EMBER_SOVEREIGN->Color.argb(125,255,105,28);Wall.DAWN_HERALD->Color.argb(120,255,232,180);else->Color.argb(140,135,208,255)}
                c.drawCircle(x,y,r*2.2f,p)
                p.color=Color.argb(190,255,247,220);c.drawCircle(x,y,r*.65f,p)
            }
        }
    }
}
