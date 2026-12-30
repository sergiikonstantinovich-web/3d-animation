package com.example.flip3dlauncher.nativepreview

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

internal class WallpaperGallery(
    private val host:Activity,
    private val initial:Wall,
    private val reduced:Boolean,
    private val applyWall:(Wall)->Unit
):Dialog(host,android.R.style.Theme_Material_NoActionBar){
    private val purchasePrefs=host.getSharedPreferences("robokassa_demo",Activity.MODE_PRIVATE)
    private val demo=RobokassaDemo({purchasePrefs.getBoolean("unlocked",false)},{purchasePrefs.edit().putBoolean("unlocked",true).commit()})
    private var selected=if(initial==Wall.CRYSTAL&&!demo.entitled)Wall.NONE else initial
    private lateinit var apply:TextView
    private fun locked()=selected==Wall.CRYSTAL&&!demo.entitled
    private fun message(text:String)=Toast.makeText(host,text,Toast.LENGTH_SHORT).show()
    private fun checkout(){
        val orderId=java.util.UUID.randomUUID().toString()
        if(!demo.begin(orderId))return
        val pay=Dialog(host)
        pay.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel=LinearLayout(host).apply{orientation=LinearLayout.VERTICAL;background=shape(0xff171e2b.toInt(),24f,0xff52647d.toInt());setPadding(dp(18f),dp(20f),dp(18f),dp(16f))}
        panel.addView(text("Robokassa · ТЕСТ",20f),LinearLayout.LayoutParams(-1,dp(38f)))
        panel.addView(text("149 ₽",34f).apply{typeface=Typeface.DEFAULT_BOLD},LinearLayout.LayoutParams(-1,dp(55f)))
        panel.addView(text("Premium навсегда\nЛокальная имитация. Деньги не списываются.",14f,0xffb7c8df.toInt()),LinearLayout.LayoutParams(-1,dp(66f)))
        fun finish(outcome:RobokassaDemo.Outcome){
            val success=demo.complete(orderId,RobokassaDemo.PRICE_KOPECKS,outcome)
            if(success)message("Тестовое Premium открыто") else if(outcome==RobokassaDemo.Outcome.REJECTED)message("Платёж отклонён")
            pay.dismiss();update()
        }
        panel.addView(action("Успешная оплата (тест)"){finish(RobokassaDemo.Outcome.SUCCESS)}.apply{background=shape(0xff3d637e.toInt())},LinearLayout.LayoutParams(-1,dp(48f)).apply{topMargin=dp(8f)})
        panel.addView(action("Отклонить платёж"){finish(RobokassaDemo.Outcome.REJECTED)},LinearLayout.LayoutParams(-1,dp(44f)).apply{topMargin=dp(8f)})
        panel.addView(action("Отмена"){finish(RobokassaDemo.Outcome.CANCELLED)},LinearLayout.LayoutParams(-1,dp(44f)).apply{topMargin=dp(8f)})
        pay.setContentView(panel)
        pay.setOnCancelListener{demo.complete(orderId,RobokassaDemo.PRICE_KOPECKS,RobokassaDemo.Outcome.CANCELLED);update()}
        pay.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        pay.show()
        pay.window?.setLayout(minOf(host.resources.displayMetrics.widthPixels-dp(40f),dp(360f)),-2)
    }
    private lateinit var preview:Preview
    private lateinit var description:TextView
    private lateinit var title:TextView
    private val chips=linkedMapOf<Wall,TextView>()
    private val motion=WallpaperMotion(host){x,y->if(::preview.isInitialized){preview.xTilt=x;preview.yTilt=y;preview.postInvalidateOnAnimation()}}
    private fun dp(v:Float)=(v*host.resources.displayMetrics.density).roundToInt()
    private fun shape(color:Int,rad:Float=18f,stroke:Int=0)=GradientDrawable().apply{setColor(color);cornerRadius=dp(rad).toFloat();if(stroke!=0)setStroke(dp(1f),stroke)}
    private fun text(s:String,size:Float=14f,color:Int=Color.WHITE)=TextView(host).apply{text=s;textSize=size;setTextColor(color);gravity=Gravity.CENTER;includeFontPadding=false}
    private fun action(s:String,run:()->Unit)=text(s,14f).apply{typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);background=shape(0xff26344d.toInt());setPadding(dp(10f),dp(10f),dp(10f),dp(10f));setOnClickListener{run()}}
    private inner class Preview:View(host){
        var art:WallArt?=null
        var xTilt=0f;var yTilt=0f
        init{contentDescription="Живой предпросмотр обоев";background=shape(0xff15263a.toInt(),22f);clipToOutline=true}
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            if(selected==Wall.MOON_MAIDEN){
                // Preserve phone-shaped framing in the shorter gallery preview.
                val w=minOf(width.toFloat(),height*.56f)
                canvas.save();canvas.translate((width-w)/2f,0f);canvas.clipRect(0f,0f,w,height.toFloat())
                art?.draw(canvas,w,height.toFloat(),xTilt,yTilt,false);canvas.restore()
            }else art?.draw(canvas,width.toFloat(),height.toFloat(),xTilt,yTilt,false)
        }
        fun select(w:Wall){art=if(w==Wall.NONE)null else WallArt(resources,w,480);invalidate()}
    }
    override fun onCreate(state:android.os.Bundle?){
        super.onCreate(state)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=LinearLayout(host).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(0xff10141c.toInt());setPadding(dp(17f),dp(14f),dp(17f),dp(10f))}
        val row=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        row.addView(text("Живые обои",25f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)},LinearLayout.LayoutParams(0,dp(44f),1f))
        row.addView(action("×"){dismiss()},LinearLayout.LayoutParams(dp(42f),dp(42f)));root.addView(row)
        val sub=text("8 БЕСПЛАТНЫХ ОБОЕВ  ·  1 ДЕМО PREMIUM",11f,0xffaebcd1.toInt()).apply{gravity=Gravity.START}
        root.addView(sub,LinearLayout.LayoutParams(-1,dp(28f)))
        preview=Preview();root.addView(preview,LinearLayout.LayoutParams(-1,0,1f).apply{bottomMargin=dp(10f)})
        val scroller=HorizontalScrollView(host).apply{isHorizontalScrollBarEnabled=false}
        val options=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        Wall.entries.forEach{w->val chip=action(w.title){selected=w;preview.select(w);update()}
            chips[w]=chip;options.addView(chip,LinearLayout.LayoutParams(-2,dp(43f)).apply{marginEnd=dp(6f)})}
        scroller.addView(options)
        // Keep navigation affordances visible even when the last chip is fully clipped.
        val navigation=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        fun scrollOptions(direction:Int) {
            scroller.smoothScrollBy(direction*maxOf(dp(80f),scroller.width-dp(36f)),0)
        }
        val previous=action("‹"){scrollOptions(-1)}.apply{
            textSize=26f;contentDescription="Предыдущие обои"
        }
        val next=action("›"){scrollOptions(1)}.apply{
            textSize=26f;contentDescription="Следующие обои"
        }
        navigation.addView(previous,LinearLayout.LayoutParams(dp(44f),dp(48f)).apply{marginEnd=dp(5f)})
        navigation.addView(scroller,LinearLayout.LayoutParams(0,dp(48f),1f))
        navigation.addView(next,LinearLayout.LayoutParams(dp(44f),dp(48f)).apply{marginStart=dp(5f)})
        root.addView(navigation,LinearLayout.LayoutParams(-1,dp(48f)))
        fun updateArrows(){
            previous.isEnabled=scroller.canScrollHorizontally(-1)
            next.isEnabled=scroller.canScrollHorizontally(1)
            previous.alpha=if(previous.isEnabled)1f else .35f
            next.alpha=if(next.isEnabled)1f else .35f
        }
        scroller.setOnScrollChangeListener{_,_,_,_,_->updateArrows()}
        scroller.addOnLayoutChangeListener{_,_,_,_,_,_,_,_,_->updateArrows()}
        scroller.post{
            chips[selected]?.let{scroller.scrollTo(it.left-dp(8f),0)}
            updateArrows()
        }
        title=text("",19f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
        description=text("",12f,0xffacb9ce.toInt()).apply{gravity=Gravity.START}
        root.addView(title,LinearLayout.LayoutParams(-1,dp(30f)));root.addView(description,LinearLayout.LayoutParams(-1,dp(30f)))
        apply=action("Применить"){if(locked())checkout() else {applyWall(selected);dismiss()}}.apply{
            background=shape(0xff3d637e.toInt())
        }
        root.addView(apply,LinearLayout.LayoutParams(-1,dp(47f)).apply{topMargin=dp(8f)})
        val restoreRow=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        restoreRow.addView(action("Восстановить тестовую покупку"){
            message(if(demo.restore())"Тестовое Premium восстановлено" else "Тестовых покупок нет");update()
        },LinearLayout.LayoutParams(0,dp(43f),1f).apply{marginEnd=dp(6f)})
        restoreRow.addView(action("Сброс теста"){
            if(purchasePrefs.edit().clear().commit()){
                if(initial==Wall.CRYSTAL)applyWall(Wall.NONE)
                message("Тестовый доступ сброшен");update()
            }
        },LinearLayout.LayoutParams(-2,dp(43f)))
        root.addView(restoreRow,LinearLayout.LayoutParams(-1,dp(47f)).apply{topMargin=dp(6f)})
        setContentView(root)
        window?.setLayout(-1,-1);window?.statusBarColor=0xff10141c.toInt();window?.navigationBarColor=0xff10141c.toInt()
        preview.select(selected);update()
    }
    private fun update(){
        title.text=selected.title
        description.text=if(locked())"ТЕСТ · разовая покупка · без списания" else selected.description
        apply.text=if(locked())"Купить за 149 ₽ (ТЕСТ)" else "Применить"
        chips.forEach{(w,t)->t.background=shape(if(w==selected)0xff45617e.toInt() else 0xff26344d.toInt(),18f,if(w==selected)0xff91b7d9.toInt() else 0)}
    }
    override fun onStart(){super.onStart();if(!reduced)motion.start()}
    override fun onStop(){motion.stop();super.onStop()}
    override fun dismiss(){motion.stop();super.dismiss()}
}
