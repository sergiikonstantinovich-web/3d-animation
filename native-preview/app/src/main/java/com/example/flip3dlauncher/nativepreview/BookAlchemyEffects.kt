package com.example.flip3dlauncher.nativepreview

import android.content.res.Resources
import android.graphics.*
import kotlin.math.*

/** Narrowly registered illumination only. Every original portrait pixel has
 * the same fixed transform; movement is represented by tiny independent
 * particles along the painted magic and above the potion surface. */
internal object BookAlchemyMotion {
    private fun finite(v:Float)=if(v.isFinite())v.coerceIn(-1f,1f) else 0f
    private fun smooth(v:Float):Float{val t=v.coerceIn(0f,1f);return t*t*(3f-2f*t)}
    fun tiltPower(x:Float,y:Float)=smooth(hypot(finite(x),finite(y)))
    fun phase(time:Long,period:Long,offset:Float=0f):Float{
        val base=((time%period+period)%period).toFloat()/period+offset
        return base-floor(base)
    }
    fun envelope(phase:Float)=sin(PI.toFloat()*phase.coerceIn(0f,1f)).coerceIn(0f,1f)
    fun glow(x:Float,y:Float,time:Long):Float{
        if(time==0L&&abs(x)+abs(y)<.001f)return 0f
        val pulse=if(time==0L)0f else .08f*(.5f+.5f*sin(2f*PI.toFloat()*phase(time,4600L)))
        return (.17f+.69f*tiltPower(x,y)+pulse).coerceIn(0f,.94f)
    }
}

internal class BookAlchemyEffects(res:Resources,private val mage:Boolean){
    private val mask=BitmapFactory.decodeResource(res,if(mage)R.drawable.fantasy_mage_glow else R.drawable.fantasy_bear_glow)?.also{it.prepareToDraw()}
    private val ink=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val add=PorterDuffXfermode(PorterDuff.Mode.ADD)
    private val region=if(mage)RectF(470f,640f,850f,1000f) else RectF(470f,480f,920f,995f)
    private val point=FloatArray(2)
    private val swirl=PathMeasure(Path().apply{
        moveTo(565f,936f);cubicTo(531f,897f,520f,865f,560f,830f)
        cubicTo(602f,797f,685f,773f,704f,824f)
        cubicTo(725f,867f,616f,910f,565f,936f)
    },false)
    private val rising=PathMeasure(Path().apply{
        moveTo(565f,936f);cubicTo(603f,887f,702f,850f,754f,816f)
        cubicTo(798f,784f,766f,742f,711f,709f)
        cubicTo(666f,680f,615f,679f,595f,712f)
    },false)
    fun draw(c:Canvas,target:RectF,x:Float,y:Float,time:Long){
        val power=BookAlchemyMotion.glow(x,y,time)
        if(power<=.001f)return
        c.save();c.translate(target.left,target.top);c.scale(target.width()/941f,target.height()/1672f)
        ink.style=Paint.Style.FILL;ink.shader=null;ink.xfermode=add
        ink.alpha=(power*255).roundToInt().coerceIn(0,255)
        mask?.let{c.drawBitmap(it,null,region,ink)}
        ink.alpha=255
        if(time!=0L){
            if(mage){
                // Glints follow the already painted arcs; the book never moves.
                for(i in 0 until 7){
                    val path=if(i%3==0)rising else swirl
                    val phase=BookAlchemyMotion.phase(time,if(i%3==0)5200L else 3300L,i*.143f)
                    if(path.getPosTan(path.length*phase,point,null)){
                        val a=(BookAlchemyMotion.envelope(phase)*(90f+power*120f)).roundToInt()
                        val radius=1.4f+(i%3)*.55f
                        ink.style=Paint.Style.FILL
                        ink.color=Color.argb(a/4,180,139,255);c.drawCircle(point[0],point[1],radius*3.5f,ink)
                        ink.color=Color.argb(a,255,236,209);c.drawCircle(point[0],point[1],radius,ink)
                        ink.strokeWidth=.8f;ink.strokeCap=Paint.Cap.ROUND
                        c.drawLine(point[0]-radius*2.1f,point[1],point[0]+radius*2.1f,point[1],ink)
                        c.drawLine(point[0],point[1]-radius*2.1f,point[0],point[1]+radius*2.1f,ink)
                    }
                }
            }else{
                // Bubbles originate just above the real cauldron rim, rise
                // through its existing yellow plume and softly disappear.
                for(i in 0 until 7){
                    val phase=BookAlchemyMotion.phase(time,3600L+i*190L,i*.137f)
                    val xx=739f+i*21f+sin((phase+i*.11f)*PI.toFloat()*2f)*(8f+power*8f)
                    val yy=962f-phase*(95f+i%3*12f)
                    val alpha=(BookAlchemyMotion.envelope(phase)*(100f+power*90f)).roundToInt()
                    val radius=(4.5f+(i%3)*2f)*(1f+phase*.32f)
                    ink.style=Paint.Style.FILL;ink.color=Color.argb(alpha/7,177,238,78)
                    c.drawCircle(xx,yy,radius*1.7f,ink)
                    ink.style=Paint.Style.STROKE;ink.strokeWidth=1.15f;ink.color=Color.argb(alpha,212,244,128)
                    c.drawCircle(xx,yy,radius,ink)
                    ink.style=Paint.Style.FILL;ink.color=Color.argb(alpha,255,246,185)
                    c.drawCircle(xx-radius*.30f,yy-radius*.28f,max(.7f,radius*.20f),ink)
                }
            }
        }
        ink.style=Paint.Style.FILL;ink.xfermode=null;ink.alpha=255;c.restore()
    }
}
