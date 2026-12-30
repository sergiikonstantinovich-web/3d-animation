package com.example.flip3dlauncher.nativepreview

import android.app.WallpaperManager
import android.content.Context
import android.graphics.*
import kotlin.math.*

/** A static wallpaper snapshot for the system HOME and optionally the lock screen. */
internal object SystemWallpaperSync {
    fun dimensions(displayWidth:Int,displayHeight:Int):Pair<Int,Int>{
        val w=displayWidth.coerceAtLeast(1);val h=displayHeight.coerceAtLeast(1)
        val scale=min(1f,1440f/max(w,h))
        return Pair((w*scale).roundToInt().coerceAtLeast(1),(h*scale).roundToInt().coerceAtLeast(1))
    }
    fun set(context:Context,wall:Wall,colors:IntArray,displayWidth:Int,displayHeight:Int,phase:Float,mode:WallMotionMode,includeLock:Boolean=false,isCurrent:()->Boolean):Boolean {
        val manager=WallpaperManager.getInstance(context)
        if(!manager.isWallpaperSupported||!manager.isSetWallpaperAllowed||!isCurrent())return false
        val (w,h)=dimensions(displayWidth,displayHeight)
        val bitmap=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
        return try{
            val canvas=Canvas(bitmap)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply{shader=LinearGradient(0f,0f,w.toFloat(),h.toFloat(),colors,null,Shader.TileMode.CLAMP)}
            canvas.drawRect(0f,0f,w.toFloat(),h.toFloat(),paint)
            if(wall!=Wall.NONE)WallArt(context.resources,wall).draw(canvas,w.toFloat(),h.toFloat(),0f,0f,true,swipe=phase,mode=mode)
            if(!isCurrent())false
            else manager.setBitmap(bitmap,null,true,WallpaperManager.FLAG_SYSTEM or (if(includeLock) WallpaperManager.FLAG_LOCK else 0))>0
        }finally{bitmap.recycle()}
    }
}
