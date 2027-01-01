package com.example.flip3dlauncher.nativepreview

import android.content.res.Resources
import android.graphics.*
import kotlin.math.*

/** Bounded, deterministic tilt response; no timer participates in the eclipse colour. */
internal object FantasyMotion {
    private fun finite(v:Float)=if(v.isFinite())v.coerceIn(-1f,1f) else 0f
    private fun smooth(v:Float):Float{val t=v.coerceIn(0f,1f);return t*t*(3f-2f*t)}
    private fun magnitude(x:Float,y:Float)=sqrt(finite(x)*finite(x)+finite(y)*finite(y)).coerceAtMost(1f)
    fun moonRed(y:Float)=smooth(finite(y))
    fun spearGlow(x:Float,y:Float)=smooth(magnitude(x,y))
    fun flowStrength(x:Float,y:Float)=.46f+.54f*smooth(magnitude(x,y))
    fun flowPhase(timeMs:Long,x:Float,y:Float,period:Long):Float{
        val value=(timeMs%period).toFloat()/period+finite(y)*.42f+finite(x)*.14f
        return value-floor(value)
    }
}

/** Cached art-registered masks; independent background/hero transforms follow the real layers. */
internal class FantasyEffects(private val resources:Resources,private val wall:Wall){
    private fun bitmap(id:Int)=BitmapFactory.decodeResource(resources,id)?.also{it.prepareToDraw()}
    private val spear=if(wall==Wall.ASTRAL_SENTINEL)bitmap(R.drawable.fantasy_knight_spear) else null
    private val moon=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_moon) else null
    private val lava=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_lava) else null
    private val blade=if(wall==Wall.EMBER_SOVEREIGN)bitmap(R.drawable.fantasy_demon_blade) else null
    private val occlusion=when(wall){
        Wall.ASTRAL_SENTINEL->bitmap(R.drawable.fantasy_knight_occlusion)
        Wall.EMBER_SOVEREIGN->bitmap(R.drawable.fantasy_demon_occlusion)
        else->null
    }
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst=RectF();private val src=Rect()
    // Same portrait cover/registration as WallArt's 480×900 raster canvas.
    private val cover=900f*941f/1672f/480f
    private val offset=(1f-cover)/2f
    private fun px(target:RectF,x:Float)=target.left+(offset+x/941f*cover)*target.width()
    private fun py(target:RectF,y:Float)=target.top+y/1672f*target.height()
    private fun region(target:RectF,l:Float,t:Float,r:Float,b:Float){dst.set(px(target,l),py(target,t),px(target,r),py(target,b))}
    private fun overlay(c:Canvas,b:Bitmap?,target:RectF,l:Float,t:Float,r:Float,bot:Float,alpha:Float){
        if(b==null||alpha<=.001f)return
        region(target,l,t,r,bot);paint.shader=null;paint.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
        c.drawBitmap(b,null,dst,paint);paint.alpha=255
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
        render(a,(1-fraction)*strength);render((a+1)%4,fraction*strength);paint.alpha=255
    }
    fun drawBackground(c:Canvas,target:RectF,x:Float,y:Float,time:Long){
        if(wall!=Wall.EMBER_SOVEREIGN)return
        overlay(c,moon,target,605f,20f,875f,300f,FantasyMotion.moonRed(y))
        if(time!=0L||abs(x)+abs(y)>.001f)
            atlas(c,lava,target,570f,350f,941f,1480f,FantasyMotion.flowPhase(time,x,y,1600L),FantasyMotion.flowStrength(x,y))
    }
    fun drawHero(c:Canvas,target:RectF,x:Float,y:Float,time:Long){
        when(wall){
            Wall.ASTRAL_SENTINEL->overlay(c,spear,target,0f,0f,941f,1672f,FantasyMotion.spearGlow(x,y))
            Wall.EMBER_SOVEREIGN->if(time!=0L||abs(x)+abs(y)>.001f){
                val phase=FantasyMotion.flowPhase(time,x,y,1070L);val power=FantasyMotion.flowStrength(x,y)
                atlas(c,blade,target,720f,910f,941f,1672f,phase,power)
                for(i in 0 until 8){
                    val timePart=(phase+i*.173f)%1f
                    val ex=810f+i*5f+sin(timePart*6.28f+i)*11f+x*12f
                    val ey=1500f-i*53f-timePart*68f
                    val alpha=((1f-timePart)*power*175).roundToInt().coerceIn(0,255)
                    paint.color=Color.argb(alpha,255,105+(i%3)*35,24)
                    c.drawCircle(px(target,ex),py(target,ey),target.width()*(.0017f+(i%3)*.0007f),paint)
                    paint.color=Color.argb(alpha/2,255,220,105)
                    c.drawCircle(px(target,ex),py(target,ey),target.width()*.0008f,paint)
                }
                paint.alpha=255
            }
            else->Unit
        }
    }
    fun drawOcclusion(c:Canvas,backgroundTarget:RectF){
        // Architecture stays on the background transform, covering the hero
        // correctly without two separately moving copies of the same rock.
        when(wall){
            Wall.ASTRAL_SENTINEL->overlay(c,occlusion,backgroundTarget,0f,1060f,941f,1672f,1f)
            Wall.EMBER_SOVEREIGN->overlay(c,occlusion,backgroundTarget,0f,1250f,941f,1672f,1f)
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
