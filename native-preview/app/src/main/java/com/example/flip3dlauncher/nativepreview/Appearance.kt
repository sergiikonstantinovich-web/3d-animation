package com.example.flip3dlauncher.nativepreview

import android.app.Dialog
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.*
import kotlin.math.*

private val BG=Color.parseColor("#101218")
private val SURFACE=Color.parseColor("#1a1f28")
private val INK=Color.parseColor("#e6eaf0")
private val MUTED=Color.parseColor("#a5aebc")
private val LINE=Color.parseColor("#303744")
private val CHOICE=Color.parseColor("#8eb8ec")
private val CHOSEN=Color.parseColor("#25364b")
private val descriptions=listOf("Грани объёмного куба","Экраны уходят в глубину","Парящие уровни","Стопка экранов","Движение по дуге","Вертикальный поворот","Плавное увеличение","Раскрытие веером","Боковое вращение экранов","Складывающиеся грани","Поворот и уход в глубину","Вертикальное скольжение")
private val accents=colors("38bdf8","00f0ff","ff7a45","10b981","8b5cf6","0ea5e9","e11d48","f59e0b","22d3ee","f9a8d4","c4b5fd","86efac")
private fun Context.d(v:Float)=(v*resources.displayMetrics.density).roundToInt()
private fun Context.rounded(color:Int,r:Float=20f,stroke:Int=LINE)=GradientDrawable().apply{setColor(color);cornerRadius=d(r).toFloat();setStroke(d(1f),stroke)}
private fun Context.gradient(c:IntArray,r:Float=14f)=GradientDrawable(GradientDrawable.Orientation.TL_BR,c).apply{cornerRadius=d(r).toFloat()}
private fun Context.caption(s:String,size:Float,color:Int=INK,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size;setTextColor(color);includeFontPadding=false;if(bold)typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
private fun Context.action(s:String,fill:Int=Color.parseColor("#202733"),color:Int=CHOICE,click:()->Unit)=caption(s,13f,color,true).apply{gravity=Gravity.CENTER;minHeight=d(42f);setPadding(d(12f),d(8f),d(12f),d(8f));background=rounded(fill,15f);isClickable=true;setOnClickListener{click()}}
private fun LinearLayout.space(n:Int){addView(View(context),LinearLayout.LayoutParams(1,context.d(n.toFloat())))}

/** Native appearance screen mirroring the original dark WebView design.
 * Settings selection is staged until Apply, and preview never mutates the workspace. */
internal class Appearance(
    private val ctx:Context, initialEffect:Int, initialPalette:Int, initialReduced:Boolean,
    private val apps:Map<String,AppInfo>, private val onApply:(Int,Int,Boolean)->Unit,
    private val onHome:()->Unit, private val onTest:()->Unit
):Dialog(ctx,android.R.style.Theme_Material_NoActionBar){
    private var effect=initialEffect
    private var palette=initialPalette
    private var reduced=initialReduced
    private var appliedEffect=initialEffect
    private var appliedPalette=initialPalette
    private var appliedReduced=initialReduced
    private lateinit var preview:Deck
    private lateinit var choiceName:TextView
    private lateinit var active:TextView
    private lateinit var summary:TextView
    private lateinit var paletteName:TextView
    private lateinit var apply:TextView
    private val cards=mutableListOf<LinearLayout>()
    private val marks=mutableListOf<TextView>()
    private val swatches=mutableListOf<FrameLayout>()
    override fun onCreate(savedInstanceState:android.os.Bundle?){
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(BG)}
        val scroll=ScrollView(ctx).apply{isFillViewport=false;clipToPadding=false}
        val content=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL;setPadding(ctx.d(18f),ctx.d(14f),ctx.d(18f),ctx.d(18f))}
        scroll.addView(content,FrameLayout.LayoutParams(-1,-2))
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val nav=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL}
        nav.addView(ctx.action("‹  Рабочий стол"){dismiss()},LinearLayout.LayoutParams(-2,-2))
        nav.addView(View(ctx),LinearLayout.LayoutParams(0,1,1f))
        nav.addView(ctx.action("⌂  По умолчанию"){dismiss();onHome()},LinearLayout.LayoutParams(-2,-2))
        content.addView(nav);content.space(16)
        content.addView(ctx.caption("Оформление",31f,INK,true));content.space(16)

        val previewCard=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL;background=ctx.rounded(SURFACE,26f);setPadding(ctx.d(13f),ctx.d(13f),ctx.d(13f),ctx.d(12f))}
        val top=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL}
        val namebox=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL}
        namebox.addView(ctx.caption("Предпросмотр",11f,MUTED,true));namebox.space(4)
        choiceName=ctx.caption("",21f,INK,true);namebox.addView(choiceName)
        top.addView(namebox,LinearLayout.LayoutParams(0,-2,1f))
        active=ctx.caption("● Применено",11f,Color.parseColor("#add9bb"),true).apply{background=ctx.rounded(Color.parseColor("#23392f"),10f,Color.TRANSPARENT);setPadding(ctx.d(8f),ctx.d(6f),ctx.d(8f),ctx.d(6f))}
        top.addView(active);previewCard.addView(top);previewCard.space(12)
        val frame=FrameLayout(ctx).apply{background=ctx.rounded(BG,20f);clipToOutline=true}
        preview=Deck(ctx).apply{
            previewMode=true
            model=Workspace().apply{
                repeat(2){pages.add(blank())}
                val ids=apps.keys.toList()
                for(i in pages.indices)for(j in 0 until min(12,ids.size))pages[i][j]=Item.App(ids[(i*12+j)%ids.size])
            }
            catalog=apps;setAppearance(effect,palette,reduced)
        }
        frame.addView(preview,FrameLayout.LayoutParams(-1,-1))
        val prev=ctx.action("‹",Color.parseColor("#A0101720"),Color.WHITE){preview.goTo(preview.current-1)}.apply{textSize=23f;setPadding(0,0,0,0)}
        val next=ctx.action("›",Color.parseColor("#A0101720"),Color.WHITE){preview.goTo(preview.current+1)}.apply{textSize=23f;setPadding(0,0,0,0)}
        frame.addView(prev,FrameLayout.LayoutParams(ctx.d(28f),ctx.d(40f),Gravity.START or Gravity.CENTER_VERTICAL).apply{marginStart=ctx.d(5f)})
        frame.addView(next,FrameLayout.LayoutParams(ctx.d(28f),ctx.d(40f),Gravity.END or Gravity.CENTER_VERTICAL).apply{marginEnd=ctx.d(5f)})
        previewCard.addView(frame,LinearLayout.LayoutParams(-1,ctx.d(248f)));previewCard.space(10)
        previewCard.addView(ctx.caption("Листайте влево или вправо, чтобы увидеть эффект",11f,MUTED).apply{gravity=Gravity.CENTER})
        content.addView(previewCard);content.space(23)

        val paletteHead=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL}
        paletteHead.addView(ctx.caption("Фон",18f,INK,true),LinearLayout.LayoutParams(0,-2,1f))
        paletteName=ctx.caption("",12f,MUTED);paletteHead.addView(paletteName)
        content.addView(paletteHead);content.space(10)
        val paletteRow=LinearLayout(ctx).apply{gravity=Gravity.CENTER;background=ctx.rounded(SURFACE,20f);setPadding(ctx.d(6f),ctx.d(10f),ctx.d(6f),ctx.d(10f))}
        for(i in palettes.indices){
            val swatch=FrameLayout(ctx).apply{isClickable=true;contentDescription=paletteNames[i];setOnClickListener{palette=i;update()}}
            val inside=View(ctx).apply{background=ctx.gradient(palettes[i]?:effects[effect].colors,100f)}
            swatch.addView(inside,FrameLayout.LayoutParams(ctx.d(34f),ctx.d(34f),Gravity.CENTER))
            swatches.add(swatch)
            paletteRow.addView(swatch,LinearLayout.LayoutParams(0,ctx.d(48f),1f).apply{marginStart=ctx.d(2f);marginEnd=ctx.d(2f)})
        }
        content.addView(paletteRow);content.space(23)
        val effectsHead=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL}
        effectsHead.addView(ctx.caption("Эффекты перехода",18f,INK,true),LinearLayout.LayoutParams(0,-2,1f))
        effectsHead.addView(ctx.caption("12 вариантов",12f,MUTED));content.addView(effectsHead);content.space(11)
        for(i in effects.indices step 2){
            val row=LinearLayout(ctx)
            for(j in i..i+1){
                val card=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL;setPadding(ctx.d(6f),ctx.d(6f),ctx.d(6f),ctx.d(8f));isClickable=true;contentDescription=effects[j].title+", "+descriptions[j];setOnClickListener{effect=j;update()}}
                val graphic=EffectGraphic(ctx,j)
                card.addView(graphic,LinearLayout.LayoutParams(-1,ctx.d(89f)))
                card.space(8)
                val labels=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL;setPadding(ctx.d(4f),0,ctx.d(4f),0)}
                val info=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL}
                info.addView(ctx.caption(effects[j].title,13f,INK,true));info.space(4)
                info.addView(ctx.caption(descriptions[j],10.5f,MUTED))
                labels.addView(info,LinearLayout.LayoutParams(0,-2,1f))
                val mark=ctx.caption("",12f,Color.parseColor("#0e2135"),true).apply{gravity=Gravity.CENTER}
                labels.addView(mark,LinearLayout.LayoutParams(ctx.d(18f),ctx.d(18f)).apply{marginStart=ctx.d(4f)})
                card.addView(labels);cards.add(card);marks.add(mark)
                row.addView(card,LinearLayout.LayoutParams(0,-1,1f).apply{if(j%2==0)marginEnd=ctx.d(5f)else marginStart=ctx.d(5f)})
            }
            content.addView(row,LinearLayout.LayoutParams(-1,-2));content.space(11)
        }
        content.space(12)
        val motion=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL;background=ctx.rounded(SURFACE,20f);setPadding(ctx.d(15f),ctx.d(12f),ctx.d(15f),ctx.d(12f))}
        val motionText=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL}
        motionText.addView(ctx.caption("Меньше движения",15f,INK,true));motionText.space(4)
        motionText.addView(ctx.caption("Мгновенный переход вместо анимации",11.5f,MUTED))
        motion.addView(motionText,LinearLayout.LayoutParams(0,-2,1f))
        val toggle=Switch(ctx).apply{isChecked=reduced;contentDescription="Меньше движения";setOnCheckedChangeListener{_,checked->reduced=checked;update()}}
        motion.addView(toggle);content.addView(motion);content.space(14)
        content.addView(ctx.action("Тест 10 с"){dismiss();onTest()})
        val footer=LinearLayout(ctx).apply{gravity=Gravity.CENTER_VERTICAL;background=ctx.rounded(Color.parseColor("#202631"),23f,Color.parseColor("#3b4454"));setPadding(ctx.d(14f),ctx.d(9f),ctx.d(10f),ctx.d(9f))}
        val footerText=LinearLayout(ctx).apply{orientation=LinearLayout.VERTICAL}
        footerText.addView(ctx.caption("Выбранный эффект",10.5f,MUTED));footerText.space(4)
        summary=ctx.caption("",14f,INK,true);footerText.addView(summary)
        footer.addView(footerText,LinearLayout.LayoutParams(0,-2,1f))
        apply=ctx.action("Применить",CHOICE,Color.parseColor("#0e2135")){
            onApply(effect,palette,reduced);appliedEffect=effect;appliedPalette=palette;appliedReduced=reduced;update()
        }
        footer.addView(apply,LinearLayout.LayoutParams(-2,ctx.d(44f)))
        root.addView(footer,LinearLayout.LayoutParams(-1,-2).apply{setMargins(ctx.d(12f),ctx.d(5f),ctx.d(12f),ctx.d(9f))})
        setContentView(root)
        window?.statusBarColor=BG;window?.navigationBarColor=BG
        window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT,ViewGroup.LayoutParams.MATCH_PARENT)
        update()
    }
    private fun update(){
        if(!::apply.isInitialized)return
        val title=effects[effect].title;choiceName.text=title;summary.text=title;paletteName.text=paletteNames[palette]
        preview.setAppearance(effect,palette,reduced)
        val same=effect==appliedEffect&&palette==appliedPalette&&reduced==appliedReduced
        active.visibility=if(same)View.VISIBLE else View.INVISIBLE
        apply.isEnabled=!same;apply.alpha=if(same).45f else 1f
        for(i in cards.indices){cards[i].background=ctx.rounded(if(i==effect)CHOSEN else SURFACE,20f,if(i==effect)CHOICE else LINE);cards[i].isSelected=i==effect;marks[i].text=if(i==effect)"✓" else "";marks[i].background=ctx.rounded(if(i==effect)CHOICE else Color.TRANSPARENT,6f,if(i==effect)CHOICE else Color.parseColor("#586472"))}
        for(i in swatches.indices){swatches[i].background=ctx.rounded(Color.TRANSPARENT,100f,if(i==palette)CHOICE else Color.TRANSPARENT);swatches[i].isSelected=i==palette}
        swatches.firstOrNull()?.getChildAt(0)?.background=ctx.gradient(effects[effect].colors,100f)
    }
}

/** Lightweight native effect-card illustration, no WebView or animation loop. */
private class EffectGraphic(context:Context,private val index:Int):View(context){
    private val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    private val camera=Camera();private val matrix=Matrix();private val p=Pose()
    init{background=context.gradient(effects[index].colors);clipToOutline=true}
    override fun onDraw(canvas:Canvas){
        val size=min(width*.40f,height*.68f)
        val faceW=size*.93f;val faceH=size
        val density=resources.displayMetrics.density*.22f
        for(d in listOf(1f,-1f,0f)){
            pose(effects[index].id,d,width*.55f,height*.6f,density,p)
            val alpha=if(d==0f)255 else max(95,(p.alpha*255).toInt())
            canvas.save();canvas.translate(width/2f+p.x*.72f,height/2f+p.y*.63f);camera.save();camera.rotateX(p.rx*.7f);camera.rotateY(p.ry*.75f);camera.rotateZ(p.rz*.9f);camera.getMatrix(matrix);camera.restore();canvas.concat(matrix);canvas.scale(p.scale,p.scale)
            val rect=RectF(-faceW/2,-faceH/2,faceW/2,faceH/2)
            paint.color=Color.parseColor("#ad121b28");paint.alpha=alpha;paint.style=Paint.Style.FILL;canvas.drawRoundRect(rect,context.d(9f).toFloat(),context.d(9f).toFloat(),paint)
            paint.color=accents[index];paint.alpha=alpha;paint.style=Paint.Style.STROKE;paint.strokeWidth=context.d(1f).toFloat();canvas.drawRoundRect(rect,context.d(9f).toFloat(),context.d(9f).toFloat(),paint);paint.style=Paint.Style.FILL
            val sq=faceW*.19f;val gap=faceW*.06f;val start=-(3*sq+2*gap)/2
            for(i in 0 until 9){val x=start+(i%3)*(sq+gap);val y=start+(i/3)*(sq+gap);paint.color=accents[index];paint.alpha=(alpha*.72f).toInt();canvas.drawRoundRect(x,y,x+sq,y+sq,context.d(2.5f).toFloat(),context.d(2.5f).toFloat(),paint)}
            canvas.restore()
        }
    }
}
