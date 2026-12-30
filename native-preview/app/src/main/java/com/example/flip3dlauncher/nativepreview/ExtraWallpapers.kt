package com.example.flip3dlauncher.nativepreview

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * All paths are prepared once in WallArt's 480x900 coordinate system.
 * Each invocation adds exactly three independent transparent/opaque canvas
 * layers; tilt only needs to translate the resulting cached bitmaps.
 */
internal fun buildExtraWall(wall:String,addLayer:((Canvas)->Unit)->Unit):Boolean {
    val art=ExtraWallPainter(addLayer)
    return when(wall){
        "ABYSS"->{art.abyss();true}
        "DUNES"->{art.dunes();true}
        "FOREST"->{art.forest();true}
        else->false
    }
}

private class ExtraWallPainter(private val layer:((Canvas)->Unit)->Unit){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG)
    private fun col(s:String)=Color.parseColor(s)
    private fun solid(s:String){
        p.shader=null;p.color=col(s);p.style=Paint.Style.FILL
        p.strokeCap=Paint.Cap.ROUND;p.strokeJoin=Paint.Join.ROUND
    }
    private fun gradient(x:Float,y:Float,x2:Float,y2:Float,vararg colors:String){
        solid("#ffffff")
        p.shader=LinearGradient(x,y,x2,y2,colors.map(::col).toIntArray(),null,Shader.TileMode.CLAMP)
    }
    private fun radial(x:Float,y:Float,r:Float,vararg colors:String){
        solid("#ffffff")
        p.shader=RadialGradient(x,y,r,colors.map(::col).toIntArray(),null,Shader.TileMode.CLAMP)
    }
    private fun circle(c:Canvas,x:Float,y:Float,r:Float,s:String){solid(s);c.drawCircle(x,y,r,p)}
    private fun rect(c:Canvas,l:Float,t:Float,r:Float,b:Float,s:String){solid(s);c.drawRect(l,t,r,b,p)}
    private fun shape(c:Canvas,s:String,block:Path.()->Unit){
        solid(s);c.drawPath(Path().apply(block),p)
    }
    private fun path(c:Canvas,block:Path.()->Unit){c.drawPath(Path().apply(block),p)}
    private fun stroke(c:Canvas,s:String,w:Float,block:Path.()->Unit){
        solid(s);p.style=Paint.Style.STROKE;p.strokeWidth=w
        c.drawPath(Path().apply(block),p);p.style=Paint.Style.FILL
    }
    private fun glow(c:Canvas,x:Float,y:Float,r:Float,inner:String,outer:String){
        radial(x,y,r,inner,outer);c.drawCircle(x,y,r,p)
    }

    fun abyss(){
        // Light filters through the surface and disappears into the deep.
        layer{c->
            gradient(0f,0f,350f,900f,"#1a7786","#104053","#091d38","#060c24")
            c.drawRect(0f,0f,480f,900f,p)
            glow(c,160f,-40f,530f,"#8e71e9da","#0068d8d2")
            for(i in 0..8){
                val x=15f+i*63f
                shape(c,"#0864e6d9"){
                    moveTo(x-22f,0f);lineTo(x+7f,0f);lineTo(x+210f,650f);lineTo(x+100f,650f);close()
                }
            }
            val r=Random(82)
            repeat(135){i->
                val x=r.nextFloat()*480;val y=r.nextFloat()*810
                circle(c,x,y,.5f+r.nextFloat()*1.4f,if(i%12==0)"#8be5f5d9" else "#306ec5d1")
            }
            shape(c,"#1726394f"){
                moveTo(0f,585f);cubicTo(120f,505f,151f,664f,255f,565f)
                cubicTo(360f,480f,415f,620f,480f,535f);lineTo(480f,900f);lineTo(0f,900f);close()
            }
            // A far-off shoal, faint enough not to compete with launcher icons.
            repeat(31){i->
                val x=58f+i*11.3f;val y=310f+sin(i*.52f)*20f+r.nextFloat()*30f
                fish(c,x,y,3f+r.nextFloat()*3f,"#3c032c45")
            }
        }
        // Jellyfish hang in the midplane. Gradients are radial for a glassy dome.
        layer{c->
            jelly(c,123f,205f,62f,"#c792f8ec","#2573bcdd")
            jelly(c,355f,377f,88f,"#edf7c4ff","#507bb8dc")
            jelly(c,105f,561f,64f,"#b2a9ffea","#2879c3e1")
            jelly(c,364f,116f,29f,"#9099fff0","#1686c7d4")
            jelly(c,263f,684f,25f,"#7b9bf6d9","#1772bdd7")
            val r=Random(191)
            repeat(40){
                val x=r.nextFloat()*480;val y=280f+r.nextFloat()*490
                fish(c,x,y,2.2f+r.nextFloat()*3.1f,"#355de5db")
            }
        }
        // A narrow coral shelf frames the bottom, moving faster than jellyfish.
        layer{c->
            shape(c,"#062337"){
                moveTo(0f,739f);cubicTo(129f,744f,83f,857f,236f,839f)
                cubicTo(356f,823f,392f,690f,480f,744f);lineTo(480f,900f);lineTo(0f,900f);close()
            }
            gradient(0f,740f,0f,900f,"#163a4b","#061423")
            path(c){moveTo(0f,790f);cubicTo(110f,755f,164f,883f,287f,853f);quadTo(430f,772f,480f,799f);lineTo(480f,900f);lineTo(0f,900f);close()}
            val r=Random(42)
            repeat(19){i->
                val x=if(i<10)r.nextFloat()*116 else 376+r.nextFloat()*104
                val y=844f+r.nextFloat()*54
                val h=44+r.nextFloat()*120
                val bend=(r.nextFloat()-.5f)*90
                stroke(c,if(i%3==0)"#167d7a" else "#0b4656",3.5f+r.nextFloat()*5f){
                    moveTo(x,y);cubicTo(x-30f,y-h*.3f,x+bend,y-h*.62f,x+bend*.5f,y-h)
                }
                for(k in 1..4){
                    val t=k/5f;val yy=y-h*t
                    val xx=x+bend*.45f*t
                    shape(c,if(i%3==0)"#248d86" else "#135660"){
                        moveTo(xx,yy);quadTo(xx-28f,yy-29f,xx-33f,yy-14f);quadTo(xx-20f,yy+1f,xx,yy);close()
                    }
                }
            }
            coral(c,39f,871f,74f,"#ac67b5","#ed99bc",6)
            coral(c,432f,876f,102f,"#297d8d","#83dcbf",7)
            coral(c,119f,900f,43f,"#3f98a0","#b2eed6",8)
            repeat(85){i->
                val x=r.nextFloat()*480;val y=790f+r.nextFloat()*110
                if(r.nextBoolean())circle(c,x,y,1f+r.nextFloat()*3.8f,if(i%7==0)"#6abec5a8" else "#31566b87")
            }
            repeat(16){
                val x=r.nextFloat()*480;val y=700+r.nextFloat()*170
                glow(c,x,y,5f,"#8ae6df96","#00e6df96");circle(c,x,y,1.2f,"#d5f6d9")
            }
        }
    }
    private fun fish(c:Canvas,x:Float,y:Float,s:Float,color:String){
        shape(c,color){
            moveTo(x-s,y);quadTo(x,y-s*.55f,x+s,y);quadTo(x,y+s*.55f,x-s,y)
            lineTo(x-s*1.65f,y-s*.5f);lineTo(x-s*1.65f,y+s*.5f);close()
        }
    }
    private fun jelly(c:Canvas,x:Float,y:Float,r:Float,tint:String,rim:String){
        glow(c,x,y,r*1.6f,"#3462e9ef","#0062e9ef")
        // Trailing arms: outline filaments first, then bright translucent filaments.
        for(i in 0..9){
            val f=i/9f-.5f;val start=x+f*r*1.58f
            val h=r*(1.2f+(i%4)*.24f);val bend=r*.30f*sin(i*1.3f)
            stroke(c,rim,2.2f+r*.015f){
                moveTo(start,y+r*.19f)
                cubicTo(start+bend,y+r*.55f,start-bend,y+h*.75f,start+r*.22f,y+h)
                cubicTo(start+r*.5f,y+h*1.12f,start-r*.12f,y+h*1.27f,start+r*.1f,y+h*1.48f)
            }
            stroke(c,"#65d7fff7",.8f){
                moveTo(start,y+r*.22f)
                cubicTo(start+bend,y+r*.55f,start-bend,y+h*.75f,start+r*.22f,y+h)
            }
        }
        radial(x-r*.22f,y-r*.45f,r*1.25f,tint,"#5987ddeb",rim)
        path(c){
            moveTo(x-r,y+r*.17f);cubicTo(x-r*.98f,y-r*.58f,x-r*.54f,y-r*.84f,x,y-r*.84f)
            cubicTo(x+r*.65f,y-r*.85f,x+r*.98f,y-r*.56f,x+r,y+r*.17f)
            quadTo(x+r*.65f,y+r*.48f,x+r*.29f,y+r*.31f);quadTo(x,y+r*.54f,x-r*.29f,y+r*.31f)
            quadTo(x-r*.65f,y+r*.48f,x-r,y+r*.17f);close()
        }
        stroke(c,tint,1.9f){
            moveTo(x-r,y+r*.17f);cubicTo(x-r*.66f,y+r*.41f,x-r*.33f,y+r*.06f,x,y+r*.30f)
            cubicTo(x+r*.33f,y+r*.06f,x+r*.66f,y+r*.41f,x+r,y+r*.17f)
        }
        for(i in 0..5){
            val f=i/5f-.5f
            stroke(c,"#69ecfffc",.85f){
                moveTo(x+f*r*1.3f,y-r*.65f)
                quadTo(x+f*r*2.2f,y-r*.36f,x+f*r*1.8f,y+r*.10f)
            }
        }
        glow(c,x-r*.30f,y-r*.45f,r*.32f,"#cef3fff8","#00f0fff9")
        circle(c,x-r*.37f,y-r*.49f,r*.043f,"#e8ffff")
    }
    private fun coral(c:Canvas,x:Float,y:Float,h:Float,branch:String,tip:String,seed:Int){
        val r=Random(seed)
        for(i in 0..7){
            val dx=(i-3.5f)*h*.14f;val hh=h*(.60f+r.nextFloat()*.40f)
            val bx=x+dx*.22f;val tx=x+dx;val ty=y-hh
            stroke(c,branch,4f){moveTo(x,y);quadTo(bx,y-hh*.52f,tx,ty)}
            for(k in 1..3){
                val t=k/4f;val sx=x+dx*t;val sy=y-hh*t
                val side=if((k+i)%2==0)-1f else 1f
                stroke(c,branch,2.5f){moveTo(sx,sy);quadTo(sx+side*13f,sy-13f,sx+side*20f,sy-23f)}
                circle(c,sx+side*20f,sy-23f,2f,tip)
            }
            circle(c,tx,ty,2.5f,tip)
        }
    }

    fun dunes(){
        // Vermilion twilight fading to rose-gold dust at the horizon.
        layer{c->
            gradient(0f,0f,130f,900f,"#251c40","#5b3560","#bc6472","#f5a059","#f8c988")
            c.drawRect(0f,0f,480f,900f,p)
            glow(c,274f,428f,251f,"#aaffca84","#00ffc884")
            glow(c,274f,428f,109f,"#fff8d7","#fff0ac","#00ffad70")
            radial(249f,414f,80f,"#fffbe4","#ffe8a8","#ffc178");c.drawCircle(274f,428f,62f,p)
            val r=Random(194)
            repeat(54){
                val x=r.nextFloat()*480;val y=r.nextFloat()*255
                circle(c,x,y,.45f+r.nextFloat()*1.15f,"#9be8cedb")
            }
            for(i in 0..7){
                val y=480+i*10f
                shape(c,"#18ffdeaa"){moveTo(0f,y);cubicTo(96f,y-8f,150f,y+7f,228f,y);cubicTo(332f,y-10f,397f,y+5f,480f,y-2f);lineTo(480f,y+3f);quadTo(255f,y+9f,0f,y+5f);close()}
            }
            shape(c,"#90525467"){
                moveTo(0f,575f);lineTo(29f,531f);lineTo(66f,542f);lineTo(107f,514f);lineTo(178f,555f)
                lineTo(215f,541f);lineTo(269f,558f);lineTo(328f,513f);lineTo(359f,531f)
                lineTo(411f,502f);lineTo(480f,544f);lineTo(480f,900f);lineTo(0f,900f);close()
            }
        }
        // Tall sculpted dunes. The warm edges run into desaturated shadow.
        layer{c->
            gradient(150f,535f,80f,895f,"#e2a16c","#af6065","#623849")
            path(c){moveTo(0f,620f);cubicTo(75f,608f,133f,499f,238f,568f);cubicTo(329f,627f,407f,616f,480f,559f);lineTo(480f,900f);lineTo(0f,900f);close()}
            gradient(430f,555f,130f,870f,"#ffd091","#d98a61","#83445b")
            path(c){moveTo(0f,691f);cubicTo(96f,575f,194f,633f,288f,670f);cubicTo(375f,705f,432f,595f,480f,620f);lineTo(480f,900f);lineTo(0f,900f);close()}
            gradient(0f,630f,310f,900f,"#ab665e","#5c3a56","#533146")
            path(c){moveTo(0f,692f);cubicTo(96f,575f,194f,633f,288f,670f);cubicTo(186f,640f,79f,744f,0f,785f);close()}
            stroke(c,"#baffd6aa",1.45f){moveTo(0f,691f);cubicTo(96f,575f,194f,633f,288f,670f);cubicTo(375f,705f,432f,595f,480f,620f)}
            for(i in 0..11){
                val o=i*8f
                stroke(c,"#27ffcd9d",1f){moveTo(-10f,725f+o);cubicTo(91f,650f+o,119f,737f+o,245f,722f+o);cubicTo(353f,704f+o,404f,736f+o,490f,674f+o)}
            }
        }
        layer{c->
            gradient(20f,731f,430f,900f,"#cd8764","#a76055","#522d47")
            path(c){moveTo(0f,763f);cubicTo(100f,689f,178f,726f,254f,782f);cubicTo(346f,850f,420f,744f,480f,746f);lineTo(480f,900f);lineTo(0f,900f);close()}
            gradient(30f,760f,260f,900f,"#8a4962","#44253d")
            path(c){moveTo(0f,763f);cubicTo(100f,689f,178f,726f,254f,782f);cubicTo(143f,742f,66f,889f,0f,873f);close()}
            stroke(c,"#d9ffd49b",1.9f){moveTo(-5f,761f);cubicTo(100f,689f,178f,726f,254f,782f);cubicTo(346f,850f,420f,744f,480f,746f)}
            // Raked wind patterns are compressed toward the dune crest.
            for(i in 0..14){
                val t=i/14f;val o=t*t*148f
                stroke(c,if(i%3==0)"#58edb28c" else "#2dffb78d",.9f+t*.6f){
                    moveTo(0f,770f+o);cubicTo(120f,720f+o,183f,790f+o,254f,810f+o);quadTo(380f,872f+o,480f,779f+o)
                }
            }
            shape(c,"#39293e"){moveTo(0f,900f);lineTo(0f,842f);quadTo(30f,827f,64f,877f);lineTo(116f,900f);close()}
            shape(c,"#422a3e"){moveTo(370f,900f);lineTo(403f,869f);lineTo(428f,870f);lineTo(440f,852f);lineTo(480f,847f);lineTo(480f,900f);close()}
            val r=Random(78)
            repeat(170){
                val x=r.nextFloat()*480;val y=790f+r.nextFloat()*110
                circle(c,x,y,.3f+r.nextFloat()*.7f,if(r.nextBoolean())"#38ffddad" else "#2e65384b")
            }
            // Sparse, delicate dune grass keeps the foreground uncluttered.
            for(i in 0..8){
                val x=10f+i*8f;val y=884f+r.nextFloat()*25
                stroke(c,"#614049",1.5f){moveTo(x,y);quadTo(x-13f,y-25f,x+4f,y-47f-r.nextFloat()*21f)}
                stroke(c,"#ae7865",.9f){moveTo(x,y);quadTo(x+9f,y-21f,x+20f,y-30f)}
            }
        }
    }

    fun forest(){
        // Indigo canopy with one moonlit clearing; soft light and stars far away.
        layer{c->
            gradient(10f,0f,330f,900f,"#0c1a2d","#173b43","#0b464d","#10353b","#081b2b")
            c.drawRect(0f,0f,480f,900f,p)
            glow(c,245f,268f,232f,"#7b8cd4b7","#008cd4b7")
            glow(c,245f,268f,106f,"#dbd5edd3","#00d5edd3")
            circle(c,245f,268f,40f,"#e3efd4")
            val rr=Random(717)
            repeat(88){
                val x=rr.nextFloat()*480;val y=rr.nextFloat()*530
                circle(c,x,y,.4f+rr.nextFloat()*1.5f,"#54b6e4c8")
            }
            // Far trunks stand beyond the clearing.
            repeat(25){i->
                val x=i*21f-18;val h=245f+rr.nextFloat()*400
                val w=6f+rr.nextFloat()*11
                shape(c,"#78203c45"){
                    moveTo(x-w,665f);quadTo(x+w*.3f,450f,x-5f,665f-h)
                    lineTo(x+w,665f-h);quadTo(x+11f,480f,x+w,665f);close()
                }
                stroke(c,"#60273d49",2f){moveTo(x+2f,665f-h*.48f);quadTo(x-22f,665f-h*.62f,x-28f,665f-h*.70f)}
            }
            shape(c,"#641b343b"){
                moveTo(0f,642f);quadTo(116f,550f,245f,637f);quadTo(360f,563f,480f,650f)
                lineTo(480f,900f);lineTo(0f,900f);close()
            }
        }
        // Middle trees and soft silhouette ferns; a river leads into the clearing.
        layer{c->
            shape(c,"#133a3b"){moveTo(0f,635f);quadTo(115f,563f,204f,671f);quadTo(320f,583f,480f,622f);lineTo(480f,900f);lineTo(0f,900f);close()}
            gradient(240f,640f,170f,900f,"#63878a","#215862","#092b3b")
            path(c){moveTo(214f,631f);quadTo(266f,660f,240f,690f);cubicTo(208f,736f,340f,780f,419f,900f);lineTo(71f,900f);cubicTo(159f,797f,183f,744f,221f,693f);quadTo(242f,654f,214f,631f);close()}
            for(i in 0..11){
                val y=670f+i*i*1.65f;val w=13f+i*8f
                stroke(c,"#6e9ec4b6",.8f){moveTo(232f-w,y);quadTo(235f,y+2f,236f+w,y)}
            }
            tree(c,56f,710f,635f,25f,"#173039","#32645d",66,false)
            tree(c,416f,723f,680f,32f,"#102c36","#2e5b55",77,false)
            tree(c,132f,735f,490f,17f,"#1a423f","#3e7568",88,false)
            tree(c,351f,715f,558f,20f,"#16363c","#386d5f",99,false)
            val r=Random(17)
            repeat(23){i->
                val x=if(i%2==0)r.nextFloat()*178 else 320+r.nextFloat()*160
                fern(c,x,716f+r.nextFloat()*129,28+r.nextFloat()*39,"#286557",32+i)
            }
            repeat(22){
                val x=r.nextFloat()*480;val y=450+r.nextFloat()*315
                glow(c,x,y,10f,"#6396f7bf","#0096f7bf");circle(c,x,y,1.65f,"#c0efc2")
            }
        }
        // Close trees and mushrooms frame the view. The glowing floor is mostly clear.
        layer{c->
            shape(c,"#082b2d"){moveTo(0f,780f);quadTo(72f,772f,153f,867f);quadTo(204f,893f,213f,900f);lineTo(0f,900f);close()}
            shape(c,"#092a30"){moveTo(480f,755f);quadTo(389f,785f,334f,859f);lineTo(275f,900f);lineTo(480f,900f);close()}
            tree(c,3f,902f,935f,58f,"#09272d","#17443d",622,true)
            tree(c,472f,906f,960f,54f,"#09232a","#1e4941",636,true)
            val r=Random(107)
            repeat(16){i->
                val x=if(i<8)r.nextFloat()*97 else 383+r.nextFloat()*97
                fern(c,x,870+r.nextFloat()*42,35+r.nextFloat()*74,"#164e42",11+i)
            }
            mushroom(c,80f,856f,24f);mushroom(c,57f,876f,15f);mushroom(c,104f,879f,12f)
            mushroom(c,410f,870f,28f);mushroom(c,438f,890f,18f);mushroom(c,386f,888f,14f)
            repeat(20){
                val x=r.nextFloat()*480;val y=575+r.nextFloat()*270
                glow(c,x,y,9f,"#8599f5b0","#0097f5b0");circle(c,x,y,1.6f,"#d4ffcc")
            }
        }
    }
    private fun tree(c:Canvas,x:Float,y:Float,h:Float,w:Float,trunk:String,leaf:String,seed:Int,close:Boolean){
        val r=Random(seed);val sway=if(x<240f)24f else -24f
        shape(c,trunk){
            moveTo(x-w,y);cubicTo(x-w*.24f,y-h*.23f,x+sway-w*.2f,y-h*.68f,x+sway-w*.14f,y-h)
            lineTo(x+sway+w*.16f,y-h);cubicTo(x+sway+w*.25f,y-h*.54f,x+w*.29f,y-h*.24f,x+w,y);close()
        }
        stroke(c,leaf,if(close)2f else 1.2f){moveTo(x-w*.26f,y-45f);cubicTo(x-6f,y-h*.38f,x+sway-3f,y-h*.64f,x+sway,y-h+4f)}
        repeat(if(close)5 else 7){i->
            val t=.34f+i*.083f;val by=y-h*t;val bx=x+sway*t;val dir=if(i%2==0)1f else -1f
            val len=(if(close)89f else 40f)+r.nextFloat()*(if(close)60f else 70f)
            val ex=bx+dir*len;val ey=by-70f-r.nextFloat()*48f
            stroke(c,trunk,w*.22f){moveTo(bx,by);quadTo(bx+dir*len*.5f,by-12f,ex,ey)}
            stroke(c,trunk,if(close)5f else 2.3f){moveTo(ex-dir*15f,ey+15f);quadTo(ex+dir*9f,ey-7f,ex+dir*19f,ey-45f)}
            repeat(if(close)12 else 8){
                val lx=ex+(r.nextFloat()-.5f)*79f;val ly=ey+(r.nextFloat()-.5f)*53f
                circle(c,lx,ly,11+r.nextFloat()*21,if(r.nextBoolean())leaf else trunk)
            }
        }
        if(close){
            shape(c,trunk){moveTo(x-w,y-8f);quadTo(x-w*.2f,y-62f,x-7f,y-66f);quadTo(x+w*.8f,y-30f,x+w*2f,y+4f);close()}
        }
    }
    private fun fern(c:Canvas,x:Float,y:Float,s:Float,color:String,seed:Int){
        val r=Random(seed)
        for(i in 0..5){
            val angle=-2.8+i*.51+(r.nextFloat()-.5f)*.13;val length=s*(.65f+r.nextFloat()*.35f)
            val ex=x+cos(angle).toFloat()*length;val ey=y+sin(angle).toFloat()*length
            stroke(c,color,1.6f){moveTo(x,y);quadTo((x+ex)*.5f,y-length*.46f,ex,ey)}
            val dx=ex-x;val dy=ey-y
            for(k in 1..6){
                val t=k/7f;val xx=x+dx*t;val yy=y+dy*t-5f*sin(t*Math.PI).toFloat()
                val ll=length*.22f*(1f-t*.62f)
                val ax=-dy/length*ll;val ay=dx/length*ll
                shape(c,color){moveTo(xx,yy);quadTo(xx+ax*.75f+dx*.22f,yy+ay*.75f+dy*.22f,xx+ax,yy+ay);quadTo(xx+dx*.09f,yy+dy*.09f,xx,yy);close()}
                shape(c,color){moveTo(xx,yy);quadTo(xx-ax*.75f+dx*.22f,yy-ay*.75f+dy*.22f,xx-ax,yy-ay);quadTo(xx+dx*.09f,yy+dy*.09f,xx,yy);close()}
            }
        }
    }
    private fun mushroom(c:Canvas,x:Float,y:Float,s:Float){
        glow(c,x,y-s,s*2.2f,"#7770e5b5","#0070e5b5")
        stroke(c,"#87b4a4",s*.17f){moveTo(x,y);quadTo(x-3f,y-s*.45f,x,y-s)}
        radial(x,y-s*1.2f,s,"#f6ffd2","#7ee3b2","#2b786b")
        path(c){moveTo(x-s*.84f,y-s);quadTo(x-s*.49f,y-s*1.9f,x,y-s*1.77f);quadTo(x+s*.69f,y-s*1.86f,x+s*.91f,y-s);quadTo(x,y-s*.7f,x-s*.84f,y-s);close()}
        stroke(c,"#bab8f4c8",.9f){moveTo(x-s*.84f,y-s);quadTo(x,y-s*.7f,x+s*.91f,y-s)}
        circle(c,x-s*.3f,y-s*1.41f,s*.055f,"#d4ffe1")
        circle(c,x+s*.25f,y-s*1.34f,s*.052f,"#d4ffe1")
    }
}
