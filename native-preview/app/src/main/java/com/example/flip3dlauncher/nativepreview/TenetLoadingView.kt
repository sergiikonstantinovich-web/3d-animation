package com.example.flip3dlauncher.nativepreview

import android.content.Context
import android.graphics.*
import android.os.SystemClock
import android.view.View
import kotlin.math.*

/** Initial catalog loading only; never delays startup, no animation work while hidden. */
internal class TenetLoadingView(context:Context,private val reduced:Boolean,private val message:String="Загрузка приложений"):View(context){
    private val logo=BitmapFactory.decodeResource(resources,R.drawable.tenet_loading)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val wavePaint=Paint(Paint.ANTI_ALIAS_FLAG).apply{xfermode=PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)}
    private val label=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=0xffd5dbea.toInt();textAlign=Paint.Align.CENTER;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
    private val bounds=RectF()
    private val matrix=Matrix()
    private var glow:RadialGradient?=null
    private var wave:LinearGradient?=null
    private var started=0L
    private val dp=resources.displayMetrics.density
    init{isClickable=true;importantForAccessibility=IMPORTANT_FOR_ACCESSIBILITY_YES;setBackgroundColor(Color.BLACK)}
    override fun onSizeChanged(w:Int,h:Int,ow:Int,oh:Int){
        super.onSizeChanged(w,h,ow,oh)
        val logoW=min(w*.62f,248f*dp).coerceAtLeast(1f)
        val logoH=logoW*logo.height/logo.width
        val cx=w/2f;val cy=h*.46f
        bounds.set(cx-logoW/2f,cy-logoH/2f,cx+logoW/2f,cy+logoH/2f)
        glow=RadialGradient(cx,cy,logoW*.78f,intArrayOf(0x572c41da,0x30247aa8,0x18792cff,0x00000000),floatArrayOf(0f,.35f,.7f,1f),Shader.TileMode.CLAMP)
        wave=LinearGradient(0f,-logoH*.18f,logoW*.42f,logoH*.18f,intArrayOf(0x0000faff,0x9817e9ff.toInt(),0xf2ffffff.toInt(),0xbd9a38ff.toInt(),0x00ff28b8),floatArrayOf(0f,.3f,.5f,.72f,1f),Shader.TileMode.CLAMP)
        label.textSize=13f*dp
    }
    override fun onVisibilityChanged(changedView:View,visibility:Int){
        super.onVisibilityChanged(changedView,visibility)
        if(visibility==VISIBLE){started=0L;invalidate()}
    }
    override fun onDraw(canvas:Canvas){
        super.onDraw(canvas);canvas.drawColor(Color.BLACK)
        if(bounds.isEmpty)return
        val now=SystemClock.uptimeMillis();if(started==0L)started=now
        val phase=if(reduced).5f else ((now-started)%1900L)/1900f
        // Subtle ambient light behind the original mark.
        paint.shader=glow;paint.alpha=if(reduced)150 else (125+80*sin(phase*2f*PI).toFloat()).roundToInt().coerceIn(0,255)
        canvas.drawCircle(bounds.centerX(),bounds.centerY(),bounds.width()*.78f,paint)
        paint.shader=null;paint.alpha=255
        // A diagonal cyan-to-violet wave is clipped by the actual logo alpha.
        val save=canvas.saveLayer(bounds,null)
        canvas.drawBitmap(logo,null,bounds,paint)
        if(!reduced){
            matrix.reset();matrix.setTranslate(bounds.left-bounds.width()*.65f+phase*bounds.width()*1.95f,bounds.top+bounds.height()*.5f)
            wave?.setLocalMatrix(matrix);wavePaint.shader=wave
            canvas.drawRect(bounds,wavePaint)
        }
        canvas.restoreToCount(save)
        canvas.drawText(message,bounds.centerX(),bounds.bottom+46f*dp,label)
        for(i in 0..2){
            val a=if(reduced)180 else (70+185*(.5f+.5f*sin(phase*2f*PI-i*.95f))).roundToInt()
            paint.color=if(i==2)0xffa752ff.toInt() else 0xff27e6ff.toInt();paint.alpha=a.coerceIn(0,255)
            canvas.drawCircle(bounds.centerX()+(i-1)*12f*dp,bounds.bottom+63f*dp,2.4f*dp,paint)
        }
        paint.alpha=255
        if(!reduced&&isShown&&windowVisibility==VISIBLE)postInvalidateDelayed(33L)
    }
}
