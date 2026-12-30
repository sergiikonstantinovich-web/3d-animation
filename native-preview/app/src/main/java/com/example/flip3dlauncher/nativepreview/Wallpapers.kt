package com.example.flip3dlauncher.nativepreview

import android.content.Context
import android.content.res.Resources
import android.graphics.*
import android.hardware.*
import android.view.*
import kotlin.math.*
import kotlin.random.Random

internal enum class Wall(val title:String,val description:String){
    NONE("Цвет темы","Обычный фон лаунчера"),
    AURORA("Аврора","Северное сияние над горами"),
    NEON("Неоновый город","Глубина ночного мегаполиса"),
    ORBIT("Орбита","Кольца планеты и звёзды"),
    SAKURA("Сакура","Авторская аниме-героиня и цветущая ночь"),
    MOON_MAIDEN("Лунная героиня","Авторская аниме-иллюстрация · три слоя"),
    ABYSS("Глубина","Светящиеся медузы и морские глубины"),
    DUNES("Дюны","Закат над пустыней"),
    FOREST("Зачарованный лес","Лунный лес, река и светлячки"),
    CRYSTAL("Кристалл Premium","Золотой кристалл · демо-покупка");
    companion object{fun from(value:String?)=entries.firstOrNull{it.name==value}?:NONE}
}

/** Calibrate at the first event; clamp and smooth motion before requesting frames. */
internal class TiltFilter {
    private var baseX:Float?=null;private var baseY=0f
    var x=0f;private set
    var y=0f;private set
    fun reset(){baseX=null;x=0f;y=0f}
    fun sample(gx:Float,gy:Float):Boolean{
        if(!gx.isFinite()||!gy.isFinite())return false
        if(baseX==null){baseX=gx;baseY=gy}
        val nx=((gx-baseX!!)/5f).coerceIn(-1f,1f)
        val ny=((gy-baseY)/5f).coerceIn(-1f,1f)
        val oldX=x;val oldY=y
        x+=(nx-x)*.18f;y+=(ny-y)*.18f
        return abs(x-oldX)+abs(y-oldY)>.002f
    }
}
internal class WallpaperMotion(private val context:Context,private val changed:(Float,Float)->Unit):SensorEventListener{
    private val manager=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor=manager.getDefaultSensor(Sensor.TYPE_GRAVITY)?:manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val filter=TiltFilter()
    private var active=false
    fun start(){if(active||sensor==null)return;filter.reset();changed(0f,0f);active=manager.registerListener(this,sensor,33000)}
    fun stop(){if(active)manager.unregisterListener(this);active=false}
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
    @Suppress("DEPRECATION")
    override fun onSensorChanged(event:SensorEvent){
        if(!active||event.values.size<2)return
        val x=event.values[0];val y=event.values[1]
        val rotation=(context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val (gx,gy)=when(rotation){Surface.ROTATION_90->-y to x;Surface.ROTATION_180->-x to -y;Surface.ROTATION_270->y to -x;else->x to y}
        if(filter.sample(gx,gy))changed(filter.x,filter.y)
    }
}

/** Rasterize the original artwork into three layers once; per frame only bitmap transforms. */
internal class WallArt(private val resources:Resources,private val wall:Wall,private val quality:Int=600){
    private val layers=ArrayList<Bitmap>(3)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val target=RectF()
    private val depths=floatArrayOf(.012f,.033f,.061f)
    private val width=480f;private val height=900f
    private fun color(s:String)=Color.parseColor(s)
    private fun solid(s:String){paint.shader=null;paint.color=color(s);paint.style=Paint.Style.FILL}
    private fun grad(x:Float,y:Float,x2:Float,y2:Float,vararg s:String){paint.color=Color.WHITE;paint.style=Paint.Style.FILL;paint.shader=LinearGradient(x,y,x2,y2,s.map(::color).toIntArray(),null,Shader.TileMode.CLAMP)}
    private fun rect(c:Canvas,x:Float,y:Float,w:Float,h:Float,s:String){solid(s);c.drawRect(x,y,x+w,y+h,paint)}
    private fun circle(c:Canvas,x:Float,y:Float,r:Float,s:String){solid(s);c.drawCircle(x,y,r,paint)}
    private fun oval(c:Canvas,l:Float,t:Float,r:Float,b:Float,s:String){solid(s);c.drawOval(l,t,r,b,paint)}
    private fun poly(c:Canvas,s:String,vararg xy:Float){val p=Path();p.moveTo(xy[0],xy[1]);for(i in 2 until xy.size step 2)p.lineTo(xy[i],xy[i+1]);p.close();solid(s);c.drawPath(p,paint)}
    private fun line(c:Canvas,s:String,w:Float,vararg xy:Float){solid(s);paint.strokeWidth=w;paint.strokeCap=Paint.Cap.ROUND;for(i in 2 until xy.size step 2)c.drawLine(xy[i-2],xy[i-1],xy[i],xy[i+1],paint)}
    private fun shape(c:Canvas,s:String,draw:Path.()->Unit){val p=Path().apply(draw);solid(s);c.drawPath(p,paint)}
    private fun stars(c:Canvas,seed:Int,count:Int,bottom:Float){val r=Random(seed);repeat(count){val x=r.nextFloat()*480;val y=r.nextFloat()*bottom;circle(c,x,y,.35f+r.nextFloat()*1.75f,if(it%9==0)"#e7eaff" else "#8a9db7d2")}}
    private fun layer(draw:(Canvas)->Unit){
        val b=Bitmap.createBitmap(quality,(quality*height/width).roundToInt(),Bitmap.Config.ARGB_8888)
        Canvas(b).apply{scale(b.width/this@WallArt.width,b.height/this@WallArt.height);draw(this)}
        b.prepareToDraw();layers.add(b)
    }
    // Raster art is decoded only during layer construction, never on motion frames.
    private fun illustration(c:Canvas,id:Int,r:RectF){
        val b=BitmapFactory.decodeResource(resources,id)
        if(b!=null){
            paint.shader=null;paint.alpha=255;paint.style=Paint.Style.FILL
            c.drawBitmap(b,null,r,paint)
            b.recycle()
        }
    }
    private fun moonMaiden(){
        layer{c->
            // Background: sunset mountain town, no character in this layer.
            solid("#172143");c.drawRect(0f,0f,width,height,paint)
            illustration(c,R.drawable.anime_moon_bg,RectF(-60f,0f,540f,900f))
        }
        layer{c->
            // Transparent illustrated adult heroine moves on her own depth plane.
            illustration(c,R.drawable.anime_moon_hero,RectF(-4f,162f,484f,894f))
        }
        layer{c->
            // Petals and glints nearest the viewer move faster than the character.
            val r=Random(290)
            repeat(24){i->
                val x=r.nextFloat()*width
                val y=r.nextFloat()*height
                if(x in 108f..370f&&y in 190f..640f)return@repeat
                val size=2f+r.nextFloat()*5f
                c.save();c.rotate(r.nextFloat()*180f,x,y)
                oval(c,x-size*.72f,y-size*1.2f,x+size*.72f,y+size*.75f,if(i%3==0)"#b9ffd4e3" else "#8cda89b9")
                c.restore()
            }
            for(i in 0..5){
                val x=if(i%2==0)35f+i*7 else 440f-i*6
                val y=280f+i*100
                circle(c,x,y,2.6f,"#c5c5e4ff")
                line(c,"#88bdd9fe",.8f,x-5,y,x+5,y);line(c,"#88bdd9fe",.8f,x,y-5,x,y+5)
            }
        }
    }
    private fun build(){
        if(layers.isNotEmpty())return
        if(buildExtraWall(wall.name,::layer))return
        when(wall){
            Wall.MOON_MAIDEN->moonMaiden()
            Wall.ABYSS,Wall.DUNES,Wall.FOREST->Unit // rendered by buildExtraWall above
            Wall.CRYSTAL->{
                layer{c->grad(0f,0f,480f,900f,"#070b1f","#28234e","#321f35");c.drawRect(0f,0f,480f,900f,paint);stars(c,82,125,900f)
                    paint.shader=RadialGradient(240f,430f,300f,intArrayOf(color("#a55d5279"),color("#006c6eac")),null,Shader.TileMode.CLAMP);c.drawCircle(240f,430f,300f,paint)}
                layer{c->
                    poly(c,"#b58ce1",240f,160f,380f,415f,240f,670f,100f,415f)
                    poly(c,"#efcc8d",240f,160f,100f,415f,240f,405f)
                    poly(c,"#754d94",240f,160f,380f,415f,240f,405f)
                    poly(c,"#b176aa",100f,415f,240f,405f,240f,670f)
                    poly(c,"#412d65",240f,405f,380f,415f,240f,670f)
                    line(c,"#f6dfb4",2f,240f,160f,100f,415f,240f,670f,380f,415f,240f,160f)
                    line(c,"#ffedcb",1.4f,100f,415f,240f,405f,380f,415f);line(c,"#ddbae1",1.4f,240f,160f,240f,670f)
                }
                layer{c->val r=Random(43);repeat(30){val x=r.nextFloat()*480;val y=r.nextFloat()*900;circle(c,x,y,1f+r.nextFloat()*2.5f,"#bbedcfaa")}
                    for(i in 0..5){val x=35f+i*82f;val y=720f+(i%2)*62f;line(c,"#beefca91",1f,x-8,y,x+8,y);line(c,"#beefca91",1f,x,y-8,x,y+8)}}
            }
            Wall.NONE->return
            Wall.AURORA->{
                layer{c->grad(0f,0f,440f,900f,"#06142d","#12365a","#28625e");c.drawRect(0f,0f,480f,900f,paint);stars(c,22,125,630f)
                    for(i in 0..10){val k=i*12f;shape(c,"#161ad8b3"){moveTo(-100f,320f+k);cubicTo(80f,20f+k,210f,475f+k,580f,60f+k);lineTo(580f,115f+k);cubicTo(230f,520f+k,110f,100f+k,-100f,380f+k);close()}}}
                layer{c->poly(c,"#294b68",-10f,650f,62f,459f,108f,526f,172f,408f,222f,529f,299f,462f,400f,573f,510f,477f,510f,900f,-10f,900f)
                    poly(c,"#829eb3",172f,408f,132f,483f,166f,469f,180f,489f,213f,513f)
                    poly(c,"#a3b7c1",62f,459f,39f,531f,67f,506f,86f,515f)
                    poly(c,"#16354f",-20f,652f,60f,575f,142f,637f,246f,538f,331f,642f,458f,560f,510f,620f,510f,900f,-20f,900f)}
                layer{c->grad(0f,620f,0f,900f,"#16354f","#06121e");c.drawRect(0f,735f,480f,900f,paint)
                    poly(c,"#081825",-20f,770f,72f,681f,148f,724f,235f,782f,350f,690f,400f,737f,520f,679f,520f,900f,-20f,900f)
                    val r=Random(87);repeat(17){val x=r.nextFloat()*480;val y=730+r.nextFloat()*130;val h=40+r.nextFloat()*125;line(c,"#071522",4f,x,y,x,y-h);for(k in 0..3){val top=y-h+k*h*.18f;poly(c,"#071522",x,top,x-h*.18f*(1+k*.18f),top+h*.39f,x+h*.18f*(1+k*.18f),top+h*.39f)}}}
            }
            Wall.NEON->{
                layer{c->grad(0f,0f,480f,900f,"#0a0c29","#391b52","#d14473","#251234");c.drawRect(0f,0f,480f,900f,paint);stars(c,17,75,430f)
                    paint.shader=RadialGradient(350f,280f,220f,intArrayOf(color("#eaf75a87"),color("#00fc467e")),null,Shader.TileMode.CLAMP);c.drawCircle(350f,280f,220f,paint)
                    circle(c,350f,280f,94f,"#ee799b");for(i in 0..6){rect(c,250f,310f+i*8f,200f,3f+i,"#542559")}}
                layer{c->val r=Random(73);var x=-10f;while(x<490f){val w=24+r.nextFloat()*51;val top=300+r.nextFloat()*290;rect(c,x,top,w,900-top,"#201f42")
                        rect(c,x+3,top,w-6,2f,"#96578a");for(y in top.toInt()+14..780 step 22)for(j in 1 until (w/11).toInt())if(r.nextFloat()>.38)rect(c,x+j*10,y.toFloat(),3f,7f,if(r.nextBoolean())"#7cdaff" else "#ad6c9e");x+=w+3}}
                layer{c->poly(c,"#101025",0f,656f,200f,608f,279f,608f,480f,663f,480f,900f,0f,900f)
                    poly(c,"#35184f",0f,900f,210f,636f,270f,636f,480f,900f)
                    line(c,"#b84baf",2.5f,82f,900f,220f,643f);line(c,"#4be3f0",2.5f,398f,900f,260f,643f)
                    for(i in 0..8){val y=650f+i*i*4.4f;line(c,"#664681",1.3f,0f,y,480f,y)}
                    for(i in 0..5){val x=i*94f-28;rect(c,x,466f+i%2*65,52f,401f,"#12162e");rect(c,x+4,489f+i%2*65,5f,154f,"#3d9ec2");rect(c,x+41,540f+i%2*65,2f,140f,"#ae488f")}}
            }
            Wall.ORBIT->{
                layer{c->grad(0f,0f,480f,900f,"#060a21","#1c2550","#301c45");c.drawRect(0f,0f,480f,900f,paint);stars(c,97,195,900f)
                    paint.shader=RadialGradient(390f,650f,300f,intArrayOf(color("#405f6cbb"),color("#006c6eac")),null,Shader.TileMode.CLAMP);c.drawCircle(390f,650f,300f,paint)}
                layer{c->c.save();c.rotate(-24f,250f,405f)
                    oval(c,-80f,315f,580f,495f,"#8cb9d0e7");oval(c,-50f,334f,550f,477f,"#25344a");oval(c,-20f,346f,520f,464f,"#c49b78c9");oval(c,5f,355f,495f,454f,"#282444");c.restore()
                    val path=Path().apply{addCircle(250f,405f,142f,Path.Direction.CW)};c.save();c.clipPath(path);grad(120f,320f,395f,535f,"#eec7ae","#c48592","#51446f","#21263d");c.drawCircle(250f,405f,142f,paint)
                    for(i in 0..8)shape(c,"#2affe0c9"){moveTo(90f,325f+i*25f);cubicTo(160f,303f+i*25f,330f,360f+i*25f,405f,339f+i*25f);lineTo(410f,360f+i*25f);cubicTo(290f,372f+i*25f,150f,335f+i*25f,90f,350f+i*25f);close()};c.restore()
                    c.save();c.rotate(-24f,250f,405f);c.clipRect(-80f,405f,580f,500f);oval(c,-80f,315f,580f,495f,"#55b9d0e7");solid("#c2a8b6d5");paint.style=Paint.Style.STROKE;paint.strokeWidth=10f;c.drawOval(-40f,334f,540f,477f,paint);paint.strokeWidth=5f;c.drawOval(-3f,354f,503f,457f,paint);paint.style=Paint.Style.FILL;c.restore()}
                layer{c->circle(c,82f,710f,46f,"#9facc6");circle(c,93f,704f,46f,"#1d2846");val r=Random(1);repeat(28){circle(c,r.nextFloat()*480,r.nextFloat()*900,.6f+r.nextFloat()*1.8f,"#bde3efff")}}
            }
            Wall.SAKURA->{
                layer{c->grad(0f,0f,480f,900f,"#16162f","#3d2852","#b45c83","#241f39");c.drawRect(0f,0f,480f,900f,paint);stars(c,30,90,560f);circle(c,350f,156f,86f,"#ffd1ca")
                    poly(c,"#302b4d",-10f,611f,140f,318f,222f,460f,306f,385f,510f,620f,510f,900f,-10f,900f)}
                layer{c->val r=Random(15);line(c,"#251b34",16f,-15f,370f,145f,250f,265f,203f,495f,136f);line(c,"#251b34",8f,120f,270f,170f,151f,225f,70f)
                    repeat(65){val x=r.nextFloat()*500;val y=90+r.nextFloat()*235;if(y<290-x*.17f){val rad=4+r.nextFloat()*12;circle(c,x,y,rad,if(it%3==0)"#f2a9bf" else "#ad658a");circle(c,x-2,y-2,rad*.45f,"#ffd2d4")}}
                    // Original, fully clothed adult anime-inspired explorer, designed as a graphic silhouette.
                    shape(c,"#15182d"){moveTo(143f,420f);cubicTo(115f,293f,180f,236f,244f,237f);cubicTo(340f,236f,370f,320f,344f,480f);lineTo(382f,655f);lineTo(98f,670f);close()}
                    shape(c,"#aeb1dc"){moveTo(118f,824f);lineTo(134f,590f);cubicTo(136f,528f,189f,511f,218f,508f);lineTo(268f,508f);cubicTo(325f,519f,351f,549f,369f,610f);lineTo(400f,900f);lineTo(75f,900f);close()}
                    poly(c,"#34334f",130f,580f,215f,516f,242f,569f,267f,516f,355f,574f,318f,900f,155f,900f)
                    poly(c,"#d28ba4",205f,516f,242f,569f,282f,519f,255f,613f,242f,636f)
                    shape(c,"#efbcb2"){moveTo(210f,473f);lineTo(208f,520f);quadTo(242f,548f,277f,519f);lineTo(275f,473f);close()}
                    shape(c,"#f7cfbd"){moveTo(168f,337f);quadTo(230f,280f,311f,336f);lineTo(312f,404f);quadTo(301f,460f,245f,491f);quadTo(186f,470f,168f,411f);close()}
                    shape(c,"#302d52"){moveTo(155f,361f);cubicTo(138f,269f,199f,240f,245f,244f);cubicTo(312f,246f,346f,297f,330f,378f);quadTo(288f,320f,272f,301f);quadTo(245f,350f,214f,359f);lineTo(227f,319f);quadTo(192f,369f,155f,389f);close()}
                    for(x in listOf(203f,280f)){oval(c,x-18,382f,x+20,402f,"#f7e0dd");oval(c,x-5,382f,x+10,404f,"#79588a");oval(c,x,387f,x+6,403f,"#282843");circle(c,x+3,387f,3f,"#ffffff");line(c,"#483d57",2.5f,x-20,384f,x+17,381f);line(c,"#6e5368",2f,x-19,368f,x+16,367f)}
                    line(c,"#c28288",1.8f,239f,416f,235f,429f,243f,430f);line(c,"#b97584",2.2f,232f,448f,244f,451f,255f,448f)
                    for(x in listOf(163f,328f)){circle(c,x,442f,5f,"#ffcf95");line(c,"#ffcf95",2f,x,442f,x,467f)}
                }
                layer{c->val r=Random(23);repeat(28){val x=r.nextFloat()*480;val y=r.nextFloat()*900;c.save();c.rotate(r.nextFloat()*180,x,y);oval(c,x-3f,y-7f,x+5f,y+4f,if(it%3==0)"#f7c0d0" else "#b8e4a0b7");c.restore()}
                    shape(c,"#723b59"){moveTo(145f,351f);quadTo(139f,410f,168f,464f);quadTo(194f,502f,138f,575f);quadTo(119f,523f,134f,468f);close()}
                    shape(c,"#723b59"){moveTo(326f,347f);quadTo(346f,419f,313f,468f);quadTo(294f,503f,360f,573f);quadTo(380f,502f,343f,454f);close()}}
            }
        }
        paint.shader=null
    }
    fun draw(c:Canvas,w:Float,h:Float,x:Float,y:Float,shade:Boolean){
        if(w<=0||h<=0||wall==Wall.NONE)return
        build()
        layers.forEachIndexed{i,b->
            val scale=max(w/b.width,h/b.height)*1.20f
            val bw=b.width*scale;val bh=b.height*scale
            val depth=depths[i]
            val dx=x.coerceIn(-1f,1f)*w*depth;val dy=y.coerceIn(-1f,1f)*h*depth
            target.set((w-bw)/2+dx,(h-bh)/2+dy,(w+bw)/2+dx,(h+bh)/2+dy)
            paint.shader=null;paint.alpha=255;c.drawBitmap(b,null,target,paint)
        }
        if(shade){solid("#58000000");c.drawRect(0f,0f,w,h,paint)}
    }
}
