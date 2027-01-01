package com.example.flip3dlauncher.nativepreview

import android.graphics.*
import kotlin.math.*

/** Only light and a distant masked forest patch respond to tilt.
 * The approved character, wings geometry, dress, rock and foreground are one
 * fixed opaque portrait. All effect coordinates use its registered 941×1672 grid.
 */
internal object EmeraldMotion{
    private fun finite(v:Float)=if(v.isFinite())v.coerceIn(-1f,1f) else 0f
    fun smooth(v:Float):Float{val t=v.coerceIn(0f,1f);return t*t*(3f-2f*t)}
    fun power(x:Float,y:Float)=smooth(hypot(finite(x),finite(y))*1.10f)
    fun forestX(x:Float)=finite(x)*.0035f
    fun forestY(y:Float)=finite(y)*.0025f
    fun wingPhase(x:Float,y:Float)=(.5f+.33f*finite(x)+.17f*finite(y)).coerceIn(0f,.9999f)
    fun flowPhase(time:Long,period:Long):Float{
        if(period<=0)return 0f
        return ((time%period+period)%period).toFloat()/period
    }
}

/** Small cached original-pixel/effect textures. No bitmap extraction, color
 * classification or shader creation runs during an animation frame.
 */
internal class EmeraldEffects(base:Bitmap){
    private data class Box(val l:Int,val t:Int,val r:Int,val b:Int){
        val w:Int get()=r-l
        val h:Int get()=b-t
    }
    private data class Texture(val bitmap:Bitmap,val box:Box,val frameWidth:Int,val frames:Int)
    private val brush=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst=RectF()
    private val src=Rect()
    private val additive=PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val halo=RadialGradient(0f,0f,1f,intArrayOf(0x705bff91.toInt(),0x4053fb82,Color.TRANSPARENT),
        floatArrayOf(0f,.36f,1f),Shader.TileMode.CLAMP)
    private val haloMatrix=Matrix()
    private val wingPolygons=arrayOf(
        floatArrayOf(20f,535f,78f,546f,137f,575f,203f,620f,261f,675f,309f,748f,270f,748f,200f,750f,145f,716f,110f,677f,75f,616f,51f,569f),
        floatArrayOf(184f,577f,223f,575f,258f,596f,286f,628f,307f,676f,332f,752f,310f,748f,280f,686f,244f,632f),
        floatArrayOf(0f,778f,34f,761f,88f,758f,142f,766f,205f,778f,266f,783f,300f,790f,251f,814f,207f,829f,168f,858f,127f,853f,75f,829f,19f,804f,0f,794f),
        floatArrayOf(94f,954f,112f,917f,153f,878f,196f,852f,224f,823f,264f,811f,229f,850f,190f,884f,150f,919f,125f,949f)
    )
    private val fallsPolygons=arrayOf(
        // Three registered water curtains. Mask feathering stops highlights at rock edges.
        floatArrayOf(785f,770f,829f,775f,837f,799f,835f,848f,820f,860f,792f,854f,786f,820f),
        floatArrayOf(754f,872f,798f,864f,813f,871f,804f,899f,798f,949f,788f,1007f,759f,1004f,747f,973f),
        floatArrayOf(838f,1065f,901f,1067f,941f,1057f,941f,1167f,925f,1179f,880f,1176f,858f,1140f),
        floatArrayOf(767f,1025f,834f,1021f,919f,1032f,941f,1052f,941f,1067f,870f,1065f,829f,1045f,775f,1040f)
    )
    private val poolPolygons=arrayOf(
        // Open water and reflections only: do not shade or shift the bank, lilies or foreground flowers.
        floatArrayOf(554f,1345f,638f,1327f,732f,1312f,827f,1316f,941f,1297f,941f,1429f,845f,1440f,770f,1454f,744f,1494f,777f,1544f,941f,1554f,941f,1672f,587f,1672f,575f,1615f,530f,1543f,489f,1475f,456f,1407f)
    )
    private val forest:Texture
    private val sphere:Texture
    private val wings:Texture
    private val falls:Texture
    private val pool:Texture

    init{
        // The original raster is supplied by WallArt; it is already decoded at display
        // quality. Release the temporary pixel sample after constructing cropped masks.
        val raw=IntArray(base.width*base.height)
        base.getPixels(raw,0,base.width,0,0,base.width,base.height)
        val bw=base.width;val bh=base.height
        forest=texture(raw,bw,bh,Box(399,82,931,596),1,360,
            mask={x,y,_-> val radius=hypot((x-678f)/258f,(y-339f)/250f)
                (1f-EmeraldMotion.smooth((radius-.52f)/.47f))*.88f },
            shade={_,_,argb,a,_->Color.argb((a*255).roundToInt(),Color.red(argb),Color.green(argb),Color.blue(argb))})
        sphere=texture(raw,bw,bh,Box(518,616,696,757),1,220,
            mask={x,y,argb->
                val p=hypot(x-606f,y-692f)
                val core=1f-EmeraldMotion.smooth((p-18f)/29f)
                val rings=(1f-EmeraldMotion.smooth((p-40f)/41f))*.32f
                val r=Color.red(argb).toFloat();val g=Color.green(argb).toFloat();val b=Color.blue(argb).toFloat()
                val bright=EmeraldMotion.smooth((g-108f)/128f)
                val tint=if(g>=r*.79f&&g>=b*.93f)1f else 0f
                min(1f,core+rings)*bright*tint*.62f
            },shade={_,_,_,a,_->Color.argb((a*255).roundToInt(),220,255,225)})
        wings=texture(raw,bw,bh,Box(0,526,342,976),4,330,
            mask={x,y,argb->
                val region=polygonFeather(x,y,wingPolygons,3.5f)
                val r=Color.red(argb).toFloat();val g=Color.green(argb).toFloat();val b=Color.blue(argb).toFloat()
                val warm=if(r>=g*.86f&&r>b+14f&&g>b+6f)EmeraldMotion.smooth((min(r,g)-b-5f)/67f) else 0f
                val bright=EmeraldMotion.smooth((min(r,g)-96f)/130f)
                region*warm*bright*.86f
            },shade={x,y,_,a,phase->
                val band=.30f+.70f*wave(x/258f+y/580f-phase)
                Color.argb((a*band*255).roundToInt(),255,214,106)
            })
        falls=texture(raw,bw,bh,Box(727,760,941,1186),4,320,
            mask={x,y,argb->
                val region=polygonFeather(x,y,fallsPolygons,5f)
                val r=Color.red(argb).toFloat();val g=Color.green(argb).toFloat();val b=Color.blue(argb).toFloat()
                val wet=if(g>=r*.98f&&b>=r*.92f)EmeraldMotion.smooth((min(g,b)-89f)/126f) else 0f
                region*wet*.48f
            },shade={x,y,_,a,phase->
                // Thin streaks brighten sequentially down the real curtain, never moving its silhouette.
                val band=.14f+.86f*wave(y/105f+x/180f-phase)
                Color.argb((a*band*255).roundToInt(),173,245,239)
            })
        pool=texture(raw,bw,bh,Box(451,1293,941,1672),4,310,
            mask={x,y,argb->
                val region=polygonFeather(x,y,poolPolygons,12f)
                val r=Color.red(argb).toFloat();val g=Color.green(argb).toFloat();val b=Color.blue(argb).toFloat()
                val wet=if(g>=r*.96f&&b>=r*.75f)EmeraldMotion.smooth((max(g,b)-95f)/145f) else 0f
                region*wet*.28f
            },shade={x,y,_,a,phase->
                val band=.10f+.90f*wave(y/46f+x/380f-phase)
                Color.argb((a*band*255).roundToInt(),181,245,231)
            })
    }

    /** Positive smooth periodic band, continuity guaranteed across atlas boundaries. */
    private fun wave(phase:Float):Float{val a=(.5f+.5f*cos(2f*PI.toFloat()*phase));return a*a}
    private fun polygonFeather(x:Float,y:Float,polygons:Array<FloatArray>,feather:Float):Float{
        var strength=0f
        for(poly in polygons){
            var inside=false
            var d=Float.MAX_VALUE
            var j=poly.size-2
            for(i in poly.indices step 2){
                val ax=poly[j];val ay=poly[j+1];val bx=poly[i];val by=poly[i+1]
                if((ay>y)!=(by>y)&&x<(bx-ax)*(y-ay)/(by-ay)+ax)inside=!inside
                val dx=bx-ax;val dy=by-ay
                val t=((x-ax)*dx+(y-ay)*dy)/(dx*dx+dy*dy).coerceAtLeast(.0001f)
                val q=t.coerceIn(0f,1f);val ex=x-(ax+dx*q);val ey=y-(ay+dy*q)
                d=min(d,ex*ex+ey*ey);j=i
            }
            if(inside)strength=max(strength,EmeraldMotion.smooth(sqrt(d)/feather))
        }
        return strength
    }
    private inline fun texture(raw:IntArray,bw:Int,bh:Int,box:Box,frames:Int,maxEdge:Int,
        mask:(Float,Float,Int)->Float,shade:(Float,Float,Int,Float,Float)->Int):Texture{
        val nw=box.w*bw/941f;val nh=box.h*bh/1672f
        val scale=min(1f,maxEdge/max(nw,nh).coerceAtLeast(1f))
        val w=(nw*scale).roundToInt().coerceAtLeast(1);val h=(nh*scale).roundToInt().coerceAtLeast(1)
        val stride=w*frames
        val out=IntArray(stride*h)
        for(y in 0 until h){
            val oy=box.t+(y+.5f)*box.h/h
            val row=(oy/1672f*bh).toInt().coerceIn(0,bh-1)*bw
            for(x in 0 until w){
                val ox=box.l+(x+.5f)*box.w/w
                val argb=raw[row+(ox/941f*bw).toInt().coerceIn(0,bw-1)]
                val a=mask(ox,oy,argb).coerceIn(0f,1f)
                if(a<=.001f)continue
                for(frame in 0 until frames)out[y*stride+x+frame*w]=shade(ox,oy,argb,a,frame.toFloat()/frames)
            }
        }
        val bitmap=Bitmap.createBitmap(out,stride,h,Bitmap.Config.ARGB_8888)
        bitmap.prepareToDraw()
        return Texture(bitmap,box,w,frames)
    }
    private fun px(target:RectF,x:Float)=target.left+x/941f*target.width()
    private fun py(target:RectF,y:Float)=target.top+y/1672f*target.height()
    private fun region(target:RectF,box:Box,dx:Float=0f,dy:Float=0f){
        dst.set(px(target,box.l.toFloat())+dx,py(target,box.t.toFloat())+dy,px(target,box.r.toFloat())+dx,py(target,box.b.toFloat())+dy)
    }
    private fun drawTexture(c:Canvas,t:Texture,target:RectF,alpha:Float,light:Boolean,dx:Float=0f,dy:Float=0f){
        if(alpha<=.001f)return
        region(target,t.box,dx,dy);brush.shader=null;brush.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
        brush.xfermode=if(light)additive else null
        c.drawBitmap(t.bitmap,null,dst,brush)
        brush.xfermode=null;brush.alpha=255
    }
    /** Crossfade neighbors without allocating frames or changing their registered geometry. */
    private fun drawAtlas(c:Canvas,t:Texture,target:RectF,phase:Float,strength:Float){
        if(strength<=.001f)return
        region(target,t.box);brush.shader=null;brush.xfermode=additive
        val n=phase*t.frames;val step=n.toInt().coerceIn(0,t.frames-1);val fraction=(n-step).coerceIn(0f,1f)
        fun frame(i:Int,alpha:Float){
            if(alpha<=.001f)return
            src.set(i*t.frameWidth,0,(i+1)*t.frameWidth,t.bitmap.height)
            brush.alpha=(alpha.coerceIn(0f,1f)*255).roundToInt()
            c.drawBitmap(t.bitmap,src,dst,brush)
        }
        frame(step,(1f-fraction)*strength);frame((step+1)%t.frames,fraction*strength)
        brush.xfermode=null;brush.alpha=255
    }
    fun draw(c:Canvas,target:RectF,x:Float,y:Float,time:Long){
        val power=EmeraldMotion.power(x,y)
        // Under 0.35% horizontal / 0.25% vertical travel, entirely above the fairy.
        // No hero or rock pixels are sampled into this deliberately soft far plane.
        if(power>.001f)drawTexture(c,forest,target,(power*2.5f).coerceAtMost(1f),false,
            EmeraldMotion.forestX(x)*target.width(),EmeraldMotion.forestY(y)*target.height())
        if(time>0L){
            drawAtlas(c,falls,target,EmeraldMotion.flowPhase(time,1900L),.72f)
            drawAtlas(c,pool,target,EmeraldMotion.flowPhase(time,3100L),.60f)
        }
        if(power>.001f){
            val cx=px(target,606f);val cy=py(target,692f)
            val rx=target.width()*48f/941f;val ry=target.height()*48f/1672f
            haloMatrix.reset();haloMatrix.setScale(rx,ry);haloMatrix.postTranslate(cx,cy)
            halo.setLocalMatrix(haloMatrix)
            brush.color=Color.WHITE;brush.alpha=(power*170f).roundToInt();brush.shader=halo;brush.xfermode=additive
            c.drawOval(cx-rx,cy-ry,cx+rx,cy+ry,brush)
            brush.shader=null;brush.xfermode=null;brush.alpha=255
            drawTexture(c,sphere,target,power,true)
            drawAtlas(c,wings,target,EmeraldMotion.wingPhase(x,y),power)
        }
    }
}
