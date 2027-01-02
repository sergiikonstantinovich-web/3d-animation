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
    SKY_ISLANDS("Парящие острова","Пиксельная панорама · свайп для движения"),
    CRYSTAL_CAVERN("Хрустальная пещера","Пиксельная панорама · свайп для движения"),
    NEON_RODS("Неон · в глубину","Многоцветные стержни, приближение"),
    NEON_RODS_OUT("Неон · из глубины","Многоцветные стержни, отдаление"),
    LIGHT_ELEVATOR("Световой лифт","Вертикальный параллакс · холодный неон"),
    HOLO_RIBBONS("Голографические ленты","Диагональное движение · световые волны"),
    ASTRAL_DISC("Астральный диск","Вращающийся послойный световой узор"),
    ASTRAL_SENTINEL("Астральный страж","Рыцарь и сияющий кристалл · параллакс"),
    EMBER_SOVEREIGN("Владыка пламени","Огненный клинок, лава и затмение · параллакс"),
    DAWN_HERALD("Вестница рассвета","Крылатая героиня · послойный параллакс"),
    BETWEEN_STATIONS("Между станциями","Кинематографический портрет"),
    CITY_HURRIES("Пока город спешит","Уличный музыкант · фотореалистичный портрет"),
    EMERALD_SORCERESS("Изумрудная чародейка","Сфера света, золотое сияние крыльев и тихие водопады"),
    STAR_MAGE("Звёздная ученица","Магия и мерцающие звёзды над раскрытой книгой"),
    MISCHIEVOUS_ALCHEMIST("Хитрый алхимик","Светящееся зелье, пузырьки и волшебный дым"),
    CITY_SKETCH("Город карандашом","Художница на крыше · статичный портрет"),
    AFTER_ROUND("После раунда","Боксёр и красные перчатки · статичный портрет"),
    NIGHT_TRAIN("Ночной поезд","Пассажирка у окна · статичный портрет"),
    WEIGHT_OF_SILENCE("Вес тишины","Становая тяга · статичный портрет");
    val fantasyArt:Boolean get()=this==MOON_MAIDEN||this==ASTRAL_SENTINEL||this==EMBER_SOVEREIGN||this==DAWN_HERALD||this==EMERALD_SORCERESS||this==STAR_MAGE||this==MISCHIEVOUS_ALCHEMIST
    val layeredFantasy:Boolean get()=fantasyArt&&this!=MOON_MAIDEN
    val photorealArt:Boolean get()=this==BETWEEN_STATIONS||this==CITY_HURRIES||this==CITY_SKETCH||this==AFTER_ROUND||this==NIGHT_TRAIN||this==WEIGHT_OF_SILENCE
    val angularArt:Boolean get()=layeredFantasy
    val liveFantasyEffects:Boolean get()=this==EMBER_SOVEREIGN||this==EMERALD_SORCERESS||this==STAR_MAGE||this==MISCHIEVOUS_ALCHEMIST
    val pixelPanorama:Boolean get()=this==SKY_ISLANDS||this==CRYSTAL_CAVERN
    val swipeOnly:Boolean get()=pixelPanorama||this==NEON_RODS||this==NEON_RODS_OUT||this==LIGHT_ELEVATOR||this==HOLO_RIBBONS||this==ASTRAL_DISC
    companion object{fun from(value:String?)=entries.firstOrNull{it.name==value}?:NONE}
}

/** Continuous bounded horizontal pan; zero on a single desktop. */
internal fun swipeParallax(progress:Float,pageCount:Int):Float {
    if(pageCount<=1||!progress.isFinite())return 0f
    return (1f-2f*progress.coerceIn(0f,(pageCount-1).toFloat())/(pageCount-1)).coerceIn(-1f,1f)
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
internal class WallpaperMotion(private val context:Context,private val changed:(Float,Float,Float)->Unit):SensorEventListener{
    private val manager=context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor=manager.getDefaultSensor(Sensor.TYPE_GRAVITY)?:manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val filter=TiltFilter()
    private val angular=AngularTiltFilter()
    private var useAngular=false
    private var trackMoon=false
    private var lastRotation:Int?=null
    private var active=false
    /** Switching a fantasy scene establishes a fresh neutral pose. Legacy paths are unchanged. */
    fun configureAngular(enabled:Boolean,neutral:FloatArray?=null,moonEnabled:Boolean=false){
        if(useAngular==enabled&&!enabled)return
        useAngular=enabled;trackMoon=moonEnabled;filter.reset();angular.reset();if(enabled&&neutral!=null)angular.seed(neutral);lastRotation=null;changed(0f,0f,0f)
    }
    fun neutralPose():FloatArray?=if(useAngular)angular.neutralPose() else null
    fun start(){if(active||sensor==null)return;filter.reset();if(!useAngular){angular.reset();lastRotation=null;changed(0f,0f,0f)};active=manager.registerListener(this,sensor,33000)}
    fun stop(){if(active)manager.unregisterListener(this);active=false}
    override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int){}
    @Suppress("DEPRECATION")
    override fun onSensorChanged(event:SensorEvent){
        if(!active||event.values.size<2)return
        val x=event.values[0];val y=event.values[1]
        val rotation=(context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
        val (gx,gy)=when(rotation){Surface.ROTATION_90->-y to x;Surface.ROTATION_180->-x to -y;Surface.ROTATION_270->y to -x;else->x to y}
        if(useAngular){
            if(event.values.size<3)return
            if(lastRotation!=null&&lastRotation!=rotation){angular.reset();changed(0f,0f,0f)}
            lastRotation=rotation
            if(angular.sample(gx,gy,event.values[2],trackMoon))changed(angular.x,angular.y,angular.moon)
        }else if(filter.sample(gx,gy))changed(filter.x,filter.y,0f)
    }
}

/** Rasterize the original artwork into three layers once; per frame only bitmap transforms. */
internal class WallArt(private val resources:Resources,private val wall:Wall,private val quality:Int=600){
    private val layers=ArrayList<Bitmap>(3)
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val target=RectF()
    private var fantasyEffects:FantasyEffects?=null
    private var emeraldEffects:EmeraldEffects?=null
    private var bookAlchemyEffects:BookAlchemyEffects?=null
    private val depths=when(wall){
        Wall.ASTRAL_SENTINEL,Wall.EMBER_SOVEREIGN->floatArrayOf(.012f,0f,.006f) // far scenery only; grounded near plane stays fixed
        Wall.DAWN_HERALD->floatArrayOf(.006f,.018f,.010f)
        Wall.BETWEEN_STATIONS,Wall.CITY_HURRIES,Wall.CITY_SKETCH,Wall.AFTER_ROUND,Wall.NIGHT_TRAIN,Wall.WEIGHT_OF_SILENCE,Wall.EMERALD_SORCERESS,Wall.STAR_MAGE,Wall.MISCHIEVOUS_ALCHEMIST->floatArrayOf(0f)
        else->floatArrayOf(.012f,.033f,.061f)
    }
    private val width=if(wall.swipeOnly&&wall!=Wall.LIGHT_ELEVATOR&&wall!=Wall.ASTRAL_DISC)960f else 480f;private val height=when{wall.angularArt||wall.photorealArt->480f*1672f/941f;wall==Wall.LIGHT_ELEVATOR->1800f;else->900f}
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
        val bitmapWidth=when{wall.pixelPanorama->320;wall==Wall.LIGHT_ELEVATOR->min(quality,420);wall==Wall.NEON_RODS||wall==Wall.NEON_RODS_OUT||wall==Wall.HOLO_RIBBONS->quality*3/2;else->quality}
        val b=Bitmap.createBitmap(bitmapWidth,(bitmapWidth*height/width).roundToInt(),Bitmap.Config.ARGB_8888)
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
    private fun fantasyArtwork(background:Int,hero:Int){
        // All approved portraits share their registered full canvas; cover without distortion.
        val art=RectF(0f,0f,width,height)
        layer{c->illustration(c,background,art)}
        layer{c->illustration(c,hero,art)}
        layer{c->FantasyEffects.foreground(c,wall,width,height)}
        fantasyEffects=FantasyEffects(resources,wall)
    }
    private fun build(){
        if(layers.isNotEmpty())return
        if(buildExtraWall(wall.name,::layer))return
        when(wall){
            Wall.MOON_MAIDEN->moonMaiden()
            Wall.ASTRAL_SENTINEL->fantasyArtwork(R.drawable.fantasy_knight_bg,R.drawable.fantasy_knight_hero)
            Wall.EMBER_SOVEREIGN->fantasyArtwork(R.drawable.fantasy_demon_bg,R.drawable.fantasy_demon_hero)
            Wall.DAWN_HERALD->fantasyArtwork(R.drawable.fantasy_angel_bg,R.drawable.fantasy_angel_hero)
            Wall.EMERALD_SORCERESS->{
                // Single stationary, connected portrait; light masks use this exact raster.
                layer{c->illustration(c,R.drawable.fantasy_emerald_sorceress,RectF(0f,0f,width,height))}
                emeraldEffects=EmeraldEffects(layers.single())
            }
            // Photorealism is intentionally a single, original still plane.
            Wall.BETWEEN_STATIONS->layer{c->illustration(c,R.drawable.photo_subway_still,RectF(0f,0f,width,height))}
            Wall.CITY_HURRIES->layer{c->illustration(c,R.drawable.photo_nevsky_musician,RectF(0f,0f,width,height))}
            Wall.CITY_SKETCH->layer{c->illustration(c,R.drawable.photo_city_sketch,RectF(0f,0f,width,height))}
            Wall.AFTER_ROUND->layer{c->illustration(c,R.drawable.photo_after_round,RectF(0f,0f,width,height))}
            Wall.NIGHT_TRAIN->layer{c->illustration(c,R.drawable.photo_night_train,RectF(0f,0f,width,height))}
            Wall.WEIGHT_OF_SILENCE->layer{c->illustration(c,R.drawable.photo_weight_of_silence,RectF(0f,0f,width,height))}
            Wall.STAR_MAGE,Wall.MISCHIEVOUS_ALCHEMIST->{
                val id=if(wall==Wall.STAR_MAGE)R.drawable.fantasy_starmage else R.drawable.fantasy_alchemist
                layer{c->illustration(c,id,RectF(0f,0f,width,height))}
                bookAlchemyEffects=BookAlchemyEffects(resources,wall==Wall.STAR_MAGE)
            }
            Wall.ABYSS,Wall.DUNES,Wall.FOREST->Unit // rendered by buildExtraWall above
            Wall.SKY_ISLANDS->{
                paint.isAntiAlias=false
                layer{c->grad(0f,0f,0f,height,"#102840","#427f91","#f1b58b");c.drawRect(0f,0f,width,height,paint)
                    rect(c,702f,138f,108f,105f,"#fff0c8")
                    val r=Random(620);repeat(42){val x=(r.nextInt(320)*3).toFloat();val y=(r.nextInt(90)*3+135).toFloat();val w=24+r.nextInt(24)*3f;rect(c,x,y,w,12f,"#b5d4ce");rect(c,x+9,y-9,w*.65f,9f,"#d4e5cf")}
                    for(i in 0..8){val x=i*120f-30f;val y=410f+((i*73)%126);poly(c,"#426879",x-55,y+110,x+33,y-95,x+110,y+108);poly(c,"#648b95",x+33,y-95,x+10,y-40,x+60,y-45)}
                }
                layer{c->val r=Random(201)
                    for(i in 0..5){val x=20f+i*190f;val y=280f+(i%3)*108f;val w=105f+r.nextInt(45)*3f
                        poly(c,"#293e51",x,y,x+w,y,x+w*.75f,y+65,x+w*.55f,y+150,x+w*.32f,y+105)
                        poly(c,"#536477",x,y,x+w*.5f,y+4,x+w*.55f,y+150,x+w*.2f,y+72)
                        rect(c,x-3,y-9,w+6,15f,"#729c73");rect(c,x+15,y-15,w-30,6f,"#d4c77c")
                        for(k in 0..4){val sx=x+12+k*w*.17f;val h=18+r.nextInt(11)*3f;rect(c,sx,y-9-h,6f,h,"#40584b");rect(c,sx-9,y-12-h,24f,9f,"#477b6b");rect(c,sx-3,y-21-h,12f,12f,"#77a17a")}
                        if(i%2==0){rect(c,x+w*.64f,y+6,9f,210f,"#9fdee0");rect(c,x+w*.64f+9,y+15,3f,180f,"#d6f5e1")}
                        val bx=x+w*.40f;rect(c,bx,y-51,24f,42f,"#e8c19c");poly(c,"#744c59",bx-9,y-51,bx+12,y-72,bx+33,y-51);rect(c,bx+9,y-27,6f,18f,"#233b50")
                    }
                }
                layer{c->val r=Random(322)
                    for(i in 0..4){val x=i*270f-60;val y=780f+(i%2)*30
                        poly(c,"#172b39",x-30,y,x+30,y-66,x+180,y-66,x+252,y+20,x+210,y+180,x-22,y+180)
                        rect(c,x+18,y-72,174f,12f,"#57836d");rect(c,x+37,y-78,118f,6f,"#d8bc75")
                        for(k in 0..6){val tx=x+24+k*25f;val h=60+r.nextInt(22)*3f;rect(c,tx,y-70-h,6f,h,"#253d40");rect(c,tx-18,y-82-h,42f,18f,"#305d55");rect(c,tx-9,y-100-h,24f,18f,"#54866b")}
                    }
                    repeat(34){val x=(r.nextInt(320)*3).toFloat();val y=(r.nextInt(210)*3+100).toFloat();rect(c,x,y,3f,3f,"#e7e1b8")}
                }
                paint.isAntiAlias=true
            }
            Wall.CRYSTAL_CAVERN->{
                paint.isAntiAlias=false
                layer{c->grad(0f,0f,0f,height,"#070b24","#1f344b","#256263");c.drawRect(0f,0f,width,height,paint)
                    val r=Random(82);repeat(38){val x=r.nextInt(320)*3f;val y=190f+r.nextInt(160)*3f;val h=30+r.nextInt(35)*3f
                        poly(c,"#2e4d68",x-12,y+h,x,y-24,x+18,y,x+21,y+h);poly(c,"#547e8a",x,y-24,x+18,y,x+6,y+h,x-3,y+h)}
                    for(i in 0..7){val x=i*138f-35;val h=90f+(i%3)*45;poly(c,"#142c3c",x-80,0f,x+70,0f,x+22,h,x+3,h+36);poly(c,"#183747",x-70,900f,x+88,900f,x+18,650f,x-3,720f)}
                }
                layer{c->val r=Random(735)
                    for(i in 0..7){val x=i*141f-25;val y=580f+(i%3)*42f;val h=105+r.nextInt(45)*3f
                        val shade=if(i%2==0)"#317f8c" else "#7259a6";val light=if(i%2==0)"#a0f4e3" else "#d2b7ff"
                        poly(c,shade,x-37,y,x-30,y-h*.72f,x,y-h,x+33,y-h*.77f,x+48,y+8)
                        poly(c,light,x,y-h,x+33,y-h*.77f,x+14,y-h*.44f,x-2,y-h*.65f)
                        poly(c,"#2b425f",x-30,y-h*.72f,x-2,y-h*.65f,x+14,y-h*.44f,x+48,y+8,x-37,y)
                        rect(c,x-12,y-h*.65f,3f,h*.48f,light)
                        val low=y+36;poly(c,"#24394d",x-90,low+20,x-36,low-15,x+36,low-12,x+85,low+30,x+85,900f,x-90,900f)
                    }
                    rect(c,0f,765f,960f,135f,"#17434a");repeat(76){val x=r.nextInt(320)*3f;val y=770+r.nextInt(40)*3f;rect(c,x,y,9f+r.nextInt(12)*3f,3f,"#34777a")}
                }
                layer{c->val r=Random(91)
                    for(i in 0..5){val x=i*205f-75;val top=if(i%2==0)0f else 900f;val sign=if(top==0f)1f else -1f
                        poly(c,"#091828",x-90,top,x+150,top,x+70,top+sign*210,x+38,top+sign*275,x+3,top+sign*156)
                        poly(c,"#16303f",x+38,top+sign*275,x+70,top+sign*210,x+80,top,x+42,top)
                    }
                    repeat(58){val x=r.nextInt(320)*3f;val y=(r.nextInt(260)*3+60).toFloat();rect(c,x,y,3f,3f,if(it%4==0)"#d6faf0" else "#7799c2")}
                }
                paint.isAntiAlias=true
            }
            Wall.NEON_RODS,Wall.NEON_RODS_OUT->{
                // Render glow once into three independent transparent planes. No blur per frame.
                val palette=intArrayOf(0xff00f5ff.toInt(),0xfff800ff.toInt(),0xff78f900.toInt(),0xff4488ff.toInt(),0xffff7b22.toInt(),0xffffe04a.toInt())
                val rod=Paint(Paint.ANTI_ALIAS_FLAG).apply{strokeCap=Paint.Cap.ROUND;style=Paint.Style.STROKE}
                fun rods(c:Canvas,seed:Int,count:Int,size:Float,opacity:Int){
                    val r=Random(seed+if(wall==Wall.NEON_RODS_OUT)131 else 0)
                    repeat(count){i->
                        val x=r.nextFloat()*width;val y=r.nextFloat()*height
                        val length=(32f+r.nextFloat()*88f)*size
                        val angle=(-.95f+r.nextFloat()*1.9f)
                        val ex=x+sin(angle)*length;val ey=y+cos(angle)*length
                        val tint=palette[(i+seed)%palette.size];val thick=2.2f*size
                        rod.color=tint;rod.alpha=opacity/9;rod.strokeWidth=thick*5f;c.drawLine(x,y,ex,ey,rod)
                        rod.alpha=opacity/4;rod.strokeWidth=thick*2.7f;c.drawLine(x,y,ex,ey,rod)
                        rod.alpha=opacity;rod.strokeWidth=thick;c.drawLine(x,y,ex,ey,rod)
                        rod.color=0xfff2fbff.toInt();rod.alpha=opacity*3/5;rod.strokeWidth=thick*.3f;c.drawLine(x,y,ex,ey,rod)
                    }
                }
                layer{c->c.drawColor(Color.BLACK);rods(c,71,55,.48f,145)}
                layer{c->rods(c,92,28,.88f,210)}
                layer{c->rods(c,117,15,1.5f,255)}
            }
            Wall.LIGHT_ELEVATOR->{
                layer{c->grad(0f,0f,width,height,"#02050d","#09162b","#050608");c.drawRect(0f,0f,width,height,paint)
                    for(x in 0..8){val xf=x*60f;line(c,"#172a43",.8f,xf,0f,xf,height)}
                    for(i in 0..20){val y=i*90f;line(c,"#142c45",1f,0f,y,width,y)}
                    for(i in 0..9){val y=i*180f+35f;rect(c,178f,y,124f,4f,"#32566a");rect(c,200f,y+14f,80f,2f,"#25364a")}
                }
                layer{c->
                    for(i in 0..12){val y=i*150f-30f;val tint=if(i%3==0)"#cc966dff" else "#a84cdfee"
                        line(c,"#332b9ff9",17f,40f,y,135f,y+30f,345f,y+30f,440f,y)
                        line(c,tint,3f,40f,y,135f,y+30f,345f,y+30f,440f,y)
                        line(c,"#e6e5faff",1f,135f,y+30f,345f,y+30f)
                        rect(c,56f,y+52,14f,32f,"#243c56");rect(c,410f,y+52,14f,32f,"#38284e")
                    }
                }
                layer{c->rect(c,0f,0f,23f,height,"#080b12");rect(c,457f,0f,23f,height,"#080b12")
                    for(i in 0..10){val y=i*180f;line(c,"#625bf6ff",6f,19f,y,19f,y+95);line(c,"#85b286ff",6f,461f,y+45,461f,y+140)
                        for(j in 0..4){rect(c,26f,y+j*12f,12f,2f,"#436481");rect(c,442f,y+j*12f,12f,2f,"#55416f")}}
                }
            }
            Wall.HOLO_RIBBONS->{
                layer{c->grad(0f,0f,width,height,"#02030a","#101027","#02030a");c.drawRect(0f,0f,width,height,paint)
                    val r=Random(91);repeat(160){circle(c,r.nextFloat()*width,r.nextFloat()*height,.6f+r.nextFloat()*1.1f,"#526d7d9e")}}
                fun ribbons(c:Canvas,seed:Int,count:Int,thickness:Float,alpha:Int){
                    val r=Random(seed);val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeCap=Paint.Cap.ROUND}
                    val tones=intArrayOf(0xff24e6e7.toInt(),0xff9a52ff.toInt(),0xfff454a6.toInt(),0xff4779f2.toInt())
                    repeat(count){i->val y=-170f+i*(height+340f)/count+r.nextFloat()*90f
                        val path=Path().apply{moveTo(-160f,y+210f);cubicTo(150f,y-190f,390f,y+330f,620f,y-45f);quadTo(840f,y-280f,1120f,y+60f)}
                        ink.color=tones[i%tones.size];ink.alpha=alpha/5;ink.strokeWidth=thickness*4f;c.drawPath(path,ink)
                        ink.alpha=alpha;ink.strokeWidth=thickness;c.drawPath(path,ink)
                        ink.color=Color.WHITE;ink.alpha=alpha/2;ink.strokeWidth=thickness*.18f;c.drawPath(path,ink)
                    }
                }
                layer{c->ribbons(c,81,7,3f,125)}
                layer{c->ribbons(c,17,5,7f,200)}
            }
            Wall.ASTRAL_DISC->{
                layer{c->grad(0f,0f,width,height,"#050710","#0e1028","#07070d");c.drawRect(0f,0f,width,height,paint);stars(c,131,160,height)}
                fun rings(c:Canvas,start:Float,count:Int,step:Float,inks:IntArray){
                    val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{style=Paint.Style.STROKE;strokeWidth=1.6f;strokeCap=Paint.Cap.ROUND}
                    repeat(count){i->val radius=start+i*step;val cx=width/2f;val cy=height/2f
                        p.color=inks[i%inks.size];p.alpha=150;c.drawCircle(cx,cy,radius,p)
                        val bounds=RectF(cx-radius,cy-radius,cx+radius,cy+radius)
                        p.strokeWidth=5f;p.alpha=220
                        c.drawArc(bounds,(i*41f)%360f,48f+i%3*12f,false,p);c.drawArc(bounds,(i*41f+180)%360f,30f,false,p)
                        p.strokeWidth=1.6f
                    }
                }
                layer{c->rings(c,48f,7,34f,intArrayOf(0xff5fe0f9.toInt(),0xff806dff.toInt()))}
                layer{c->rings(c,91f,5,52f,intArrayOf(0xffd5a5ff.toInt(),0xff2cdce8.toInt(),0xffffb0ef.toInt()))
                    val rr=Random(16);repeat(25){val angle=rr.nextFloat()*2f*PI.toFloat();val r=75f+rr.nextFloat()*180f;circle(c,width/2f+cos(angle)*r,height/2f+sin(angle)*r,2f,"#b7d5e6ff")}}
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
    fun draw(c:Canvas,w:Float,h:Float,x:Float,y:Float,shade:Boolean,swipe:Float=0f,mode:WallMotionMode=WallMotionMode.defaultFor(wall),animationTime:Long=0L,moonTilt:Float=0f){
        if(w<=0||h<=0||wall==Wall.NONE)return
        build()
        layers.forEachIndexed{i,b->
            val angle=layerRotation(mode,swipe,i)
            val maxAngle=abs(layerRotation(mode,1f,i))*PI/180
            val coverW=if(mode==WallMotionMode.ROTATE)(w*cos(maxAngle)+h*sin(maxAngle)).toFloat() else w
            val coverH=if(mode==WallMotionMode.ROTATE)(h*cos(maxAngle)+w*sin(maxAngle)).toFloat() else h
            val scale=max(coverW/b.width,coverH/b.height)*(if(wall.photorealArt||wall==Wall.EMERALD_SORCERESS||wall==Wall.STAR_MAGE||wall==Wall.MISCHIEVOUS_ALCHEMIST)1f else if(wall.layeredFantasy)1.05f else 1.20f)*layerZoom(mode,swipe,i)
            val bw=b.width*scale;val bh=b.height*scale
            val depth=depths[i]
            val dx=when(mode){
                WallMotionMode.TILT->x.coerceIn(-1f,1f)*w*depth
                WallMotionMode.HORIZONTAL,WallMotionMode.DIAGONAL->layerPan(swipe,bw-w,i)
                else->0f
            }
            val dy=when(mode){
                WallMotionMode.TILT->y.coerceIn(-1f,1f)*h*depth
                WallMotionMode.VERTICAL->layerPan(swipe,bh-h,i)
                WallMotionMode.DIAGONAL->layerPan(-swipe,bh-h,i)
                else->0f
            }
            // New portrait framing is source-ratio, with only 5% overscan. Bias
            // demon slightly toward the right-hand eclipse/sword when there is safe slack.
            val frameX=if(wall==Wall.EMBER_SOVEREIGN)-min(w*.055f,max(0f,(bw-w)/2f-w*.013f)) else 0f
            val frameY=if(wall==Wall.EMBER_SOVEREIGN)min(h*.018f,max(0f,(bh-h)/2f-h*.013f)) else 0f
            target.set((w-bw)/2+dx+frameX,(h-bh)/2+dy+frameY,(w+bw)/2+dx+frameX,(h+bh)/2+dy+frameY)
            if(i==1&&wall==Wall.DAWN_HERALD){
                // An angel may float; her figure is another 9% farther away.
                val cx=target.centerX();val cy=target.centerY();val halfW=target.width()*.455f;val halfH=target.height()*.455f
                target.set(cx-halfW,cy-halfH,cx+halfW,cy+halfH)
            }else if(i==1&&wall==Wall.EMBER_SOVEREIGN){
                // Retreat the entire connected character + ground as one bottom-
                // anchored plane, only as far as it still covers the viewport width.
                val factor=max(.9f,((w+2*abs(frameX))/bw).coerceAtMost(1f))
                val cx=target.centerX();val bottom=target.bottom;val half=target.width()*factor/2f
                target.set(cx-half,bottom-target.height()*factor,cx+half,bottom)
            }
            paint.shader=null;paint.alpha=255;paint.isFilterBitmap=!wall.pixelPanorama
            if(angle!=0f){c.save();c.rotate(angle,w/2f,h/2f)}
            c.drawBitmap(b,null,target,paint)
            if(angle!=0f)c.restore()
            fantasyEffects?.let{fx->
                if(i==0)fx.drawBackground(c,target,x,y,animationTime,moonTilt)
                else if(i==1)fx.drawHero(c,target,x,y,animationTime)
            }
            if(i==0&&wall==Wall.EMERALD_SORCERESS)emeraldEffects?.draw(c,target,x,y,animationTime)
            if(i==0&&(wall==Wall.STAR_MAGE||wall==Wall.MISCHIEVOUS_ALCHEMIST))bookAlchemyEffects?.draw(c,target,x,y,animationTime)
            paint.isFilterBitmap=true
        }
        if(shade){solid("#58000000");c.drawRect(0f,0f,w,h,paint)}
    }
}
