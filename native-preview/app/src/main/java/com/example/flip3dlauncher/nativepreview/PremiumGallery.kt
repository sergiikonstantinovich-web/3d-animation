package com.example.flip3dlauncher.nativepreview

import android.app.Activity
import android.app.Dialog
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import kotlin.math.roundToInt

internal class PremiumGallery(
    private val host:Activity,
    initial:Wall,
    private val payments:PremiumPayment,
    private val reduced:Boolean,
    private val applyWall:(Wall)->Unit,
    private val entitlementChanged:()->Unit
):Dialog(host,android.R.style.Theme_Material_NoActionBar){
    private var selected=initial
    private var unlocked=payments.entitled
    private var busy=false
    private var quote:String?=null
    private var closed=false
    private lateinit var preview:Preview
    private lateinit var priceText:TextView
    private lateinit var description:TextView
    private lateinit var title:TextView
    private lateinit var buy:TextView
    private lateinit var apply:TextView
    private lateinit var restore:TextView
    private lateinit var status:TextView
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
        val sub=text("8 ЖИВЫХ ОБОЕВ  ·  НАКЛОНИТЕ ТЕЛЕФОН",11f,0xffaebcd1.toInt()).apply{gravity=Gravity.START}
        root.addView(sub,LinearLayout.LayoutParams(-1,dp(28f)))
        preview=Preview();root.addView(preview,LinearLayout.LayoutParams(-1,0,1f).apply{bottomMargin=dp(10f)})
        val scroller=HorizontalScrollView(host).apply{isHorizontalScrollBarEnabled=false}
        val options=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        Wall.entries.forEach{w->val chip=action(w.title+(if(w.paid)" ◆" else "")){selected=w;preview.select(w);update()}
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
        priceText=text("",12f,0xfff0cc8b.toInt()).apply{gravity=Gravity.START}
        root.addView(priceText)
        apply=action("Применить"){if(allowedWallpaper(selected,unlocked)){applyWall(selected);dismiss()}else status.text="Для этих обоев нужен Premium"}
        buy=action("Premium"){purchase(false)}
        val buttons=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        buttons.addView(apply,LinearLayout.LayoutParams(0,dp(47f),1f).apply{marginEnd=dp(4f)})
        buttons.addView(buy,LinearLayout.LayoutParams(0,dp(47f),1f).apply{marginStart=dp(4f)})
        root.addView(buttons,LinearLayout.LayoutParams(-1,-2).apply{topMargin=dp(8f)})
        restore=text("Восстановить покупку",12f,0xffb3c5e1.toInt()).apply{setOnClickListener{purchase(true)}}
        root.addView(restore,LinearLayout.LayoutParams(-1,dp(32f)))
        status=text("",11f,0xffb6c3d6.toInt())
        root.addView(status,LinearLayout.LayoutParams(-1,dp(26f)))
        setContentView(root)
        window?.setLayout(-1,-1);window?.statusBarColor=0xff10141c.toInt();window?.navigationBarColor=0xff10141c.toInt()
        preview.select(selected);update()
        payments.price{p->if(!closed){quote=p;update()}}
    }
    private fun update(){
        title.text=selected.title
        description.text=selected.description
        priceText.text=when{unlocked->"◆ Premium активен · все обои";payments.testMode->"◆ Premium навсегда · 149 ₽ · тест без списания";payments.sandboxMode->"◆ Проверяйте отметку «Тестовая покупка» в RuStore";!payments.configured->"◆ Premium · подключение RuStore ожидается";quote!=null->"◆ Premium навсегда · $quote";else->"◆ Premium · цена уточняется в RuStore"}
        val canApply=allowedWallpaper(selected,unlocked)
        apply.isEnabled=canApply&&!busy;apply.alpha=if(apply.isEnabled)1f else .45f
        apply.background=shape(if(canApply)0xff3d637e.toInt() else 0xff26344d.toInt())
        apply.text=if(canApply)"Применить" else "🔒 Premium"
        buy.text=when{unlocked->"Куплено";busy->"Проверяем…";payments.testMode->"Тест покупки";payments.sandboxMode->"Тест RuStore";quote!=null->"Купить $quote";else->"Premium"}
        buy.isEnabled=!unlocked&&!busy&&payments.configured&&quote!=null;buy.alpha=if(buy.isEnabled)1f else .5f
        restore.isEnabled=payments.configured&&!busy
        chips.forEach{(w,t)->t.background=shape(if(w==selected)0xff45617e.toInt() else 0xff26344d.toInt(),18f,if(w==selected)0xff91b7d9.toInt() else 0)}
    }
    private fun purchase(recover:Boolean){
        if(busy||!payments.configured||(!recover&&quote==null))return
        busy=true;status.text=if(recover)"Проверяем покупки…" else if(payments.sandboxMode&&!payments.testMode)"Без отметки «Тестовая покупка» отмените оплату" else "Ожидаем подтверждение…";update()
        val finished:(Result<Boolean>)->Unit={r->
            entitlementChanged()
            if(!closed){
                busy=false;unlocked=payments.entitled
                status.text=r.fold({if(it)"Premium активирован" else "Покупка не найдена"},{if(payments.testMode)"Ошибка теста" else "Не удалось подтвердить покупку. Можно восстановить позже."})
                update()
            }
        }
        if(recover)payments.restore(finished) else payments.buy(finished)
    }
    override fun onStart(){super.onStart();if(!reduced)motion.start()}
    override fun onStop(){motion.stop();super.onStop()}
    override fun dismiss(){closed=true;motion.stop();super.dismiss()}
}
