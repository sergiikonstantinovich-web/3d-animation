package com.example.flip3dlauncher.nativepreview

import kotlin.math.*

internal data class Effect(val id:String,val title:String,val colors:IntArray)
internal fun colors(vararg hex:String)=hex.map{(0xff000000L or it.toLong(16)).toInt()}.toIntArray()
internal val effects=listOf(
    Effect("cube","3D Куб",colors("0b1020","171530","102428","1f1124")),
    Effect("depth","Погружение",colors("0a0e1a","0f1f3a","00f0ff")),
    Effect("platforms","Платформы",colors("1a0f0a","3d1a0a","ff7a45")),
    Effect("stack","Изумруд",colors("021a0f","052e16","10b981")),
    Effect("arc","Полукруг",colors("0f0520","2e1065","8b5cf6")),
    Effect("flip","Переворот",colors("001428","00305a","0ea5e9")),
    Effect("zoom","Приближение",colors("1a0208","4a0415","e11d48")),
    Effect("fan","Веер",colors("1a0f00","422006","f59e0b")),
    Effect("carousel","Карусель",colors("071a22","155e75","071a22")),
    Effect("origami","Оригами",colors("25151f","773658","25151f")),
    Effect("spiral","Спираль",colors("18132d","5b3f83","18132d")),
    Effect("elevator","Лифт",colors("101f1c","34695b","101f1c"))
)
internal val paletteNames=listOf("Цвет эффекта","Графит","Океан","Аметист","Лес","Закат")
internal val palettes=listOf<IntArray?>(null,colors("10141c","292f3e","10141c"),colors("071c32","184a79","071c32"),
 colors("19142d","513c78","19142d"),colors("0b2321","275a49","0b2321"),colors("2a1427","854b47","2a1427"))
internal data class Pose(var x:Float=0f,var y:Float=0f,var z:Float=0f,var scale:Float=1f,var rx:Float=0f,var ry:Float=0f,var rz:Float=0f,var alpha:Float=1f,var px:Float=.5f,var py:Float=.5f)
internal fun pose(id:String,d:Float,w:Float,h:Float,dp:Float,p:Pose){
    val a=abs(d); val g=max(-d,0f);val pos=max(d,0f);val active=a<.5f
    p.x=0f;p.y=0f;p.z=0f;p.scale=1f;p.rx=0f;p.ry=0f;p.rz=0f;p.alpha=1f;p.px=.5f;p.py=.5f
    when(id){
        "cube"->{ val v=(d*90).coerceIn(-90f,90f);val rad=v*PI/180;p.x=(sin(rad)*w*.5).toFloat();p.z=((cos(rad)-1)*w*.5).toFloat();p.ry=v;p.alpha=(1-a*.75f).coerceAtLeast(.25f);if(a>=1)p.alpha=0f }
        "depth"->{p.z=if(d>0)-min(d,2f)*320*dp else g*140*dp;p.y=g*90*dp;p.scale=if(d>0)1-min(d,2f)*.1f else 1+g*.1f;p.alpha=if(d>0).45f-(d-1)*.15f else 1-g*1.5f}
        "platforms"->{p.y=(-pos*120+g*200)*dp;p.z=(-pos*200+g*140)*dp;p.scale=if(active)1f else max(.75f,1-a*.1f);p.alpha=if(d<0)1-g*1.6f else if(active)1f else .55f-a*.18f}
        "stack"->{
            // A distant, softly blurred stack, not several full-size icon grids.
            p.x=pos*w*.19f-g*w*.85f;p.y=(pos*33+g*35)*dp
            p.z=-pos*250*dp;p.rz=-pos*3-g*12
            p.scale=1-min(pos,2f)*.21f;p.alpha=if(d<0)1-g*1.65f else 1-min(pos,1f)*.66f
            if(pos>1f)p.alpha*=max(0f,1-(pos-1)*1.8f)
        }
        "arc"->{val rad=(d*35).coerceIn(-80f,80f)*PI/180;val radius=min(w,h)*.55f;p.x=(sin(rad)*radius).toFloat();p.y=((1-cos(rad))*radius).toFloat();p.z=-a*200*dp;p.scale=1-min(a,2f)*.08f;p.alpha=if(active)1f else .55f-a*.2f}
        "flip"->{
            // A true 90-degree projection can become singular on mobile GPU drivers.
            // Retain a visible, narrow rear face without crossing the camera plane.
            p.rx=d.coerceIn(-1f,1f)*78f;p.y=d*h*.27f;p.z=-a*200*dp;p.scale=1-min(a,2f)*.12f
            p.py=if(d>0)0f else 1f;p.alpha=if(active)1f else .58f-a*.30f
        }
        "zoom"->{p.scale=if(d>0)max(.72f,1-d*.22f) else min(1.28f,1+g*.18f);p.alpha=if(d>0).6f-d*.35f else 1-g*1.4f}
        "fan"->{
            // Fan leaves more air between the front desktop and its rear neighbors.
            p.x=d*w*.24f;p.y=-a*12*dp;p.z=-a*115*dp;p.rz=d*9f;p.py=1f
            p.scale=1-min(a,2f)*.17f;p.alpha=if(active)1f else .48f-a*.15f
        }
        "carousel"->{p.x=d*w*.78f;p.z=-a*170*dp;p.ry=-d*48;p.scale=1-min(a,1.4f)*.08f;p.alpha=1-a*.68f}
        "origami"->{p.x=d*w*.72f;p.z=-a*95*dp;p.scale=1-min(a,1f)*.12f;p.alpha=1-a*.72f}
        "spiral"->{p.x=d*w*.47f;p.y=a*80*dp;p.z=-a*240*dp;p.rz=d*34;p.scale=1-min(a,1.5f)*.27f;p.alpha=1-a*.68f}
        "elevator"->{p.y=d*h*.82f;p.z=-a*130*dp;p.scale=1-min(a,1.4f)*.06f;p.alpha=1-a*.68f}
    }
    p.alpha=p.alpha.coerceIn(0f,1f);p.scale=p.scale.coerceAtLeast(.2f)
}

/** Compression and alternating crease rise of a four-panel paper fold. */
internal fun origamiCompression(distance:Float)=cos(min(abs(distance),1f)*1.05f).coerceIn(.48f,1f)
internal fun origamiCrease(distance:Float,height:Float)=sin(min(abs(distance),1f)*1.05f)*height*.065f
internal fun usesSoftStack(distance:Float)=distance>.47f

internal fun legacyEffect(id:String?):Int {
    val mapped=when(id){"cube3d"->"cube";"mint"->"stack";else->id}
    return effects.indexOfFirst{it.id==mapped}.takeIf{it>=0}?:8
}
