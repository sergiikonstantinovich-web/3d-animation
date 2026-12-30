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
    initial:Wall,
    private val reduced:Boolean,
    private val modeFor:(Wall)->WallMotionMode,
    private val applyWall:(Wall,WallMotionMode)->Unit
):Dialog(host,android.R.style.Theme_Material_NoActionBar){
    private var selected=initial
    private val modes=mutableMapOf<Wall,WallMotionMode>()
    private var mode=modeFor(initial)
    private lateinit var motionButton:TextView
    private var modePopup:Dialog?=null
    private var collection=WallpaperCollection.of(initial)
    private val lastSelection=mutableMapOf(collection to initial)
    private val tabs=linkedMapOf<WallpaperCollection,TextView>()
    private lateinit var preview:Preview
    private lateinit var description:TextView
    private lateinit var title:TextView
    private lateinit var subtitle:TextView
    private val chips=linkedMapOf<Wall,TextView>()
    private val motion=WallpaperMotion(host){x,y->if(::preview.isInitialized&&mode==WallMotionMode.TILT){preview.xTilt=x;preview.yTilt=y;preview.postInvalidateOnAnimation()}}
    private fun dp(v:Float)=(v*host.resources.displayMetrics.density).roundToInt()
    private fun shape(color:Int,rad:Float=18f,stroke:Int=0)=GradientDrawable().apply{setColor(color);cornerRadius=dp(rad).toFloat();if(stroke!=0)setStroke(dp(1f),stroke)}
    private fun text(s:String,size:Float=14f,color:Int=Color.WHITE)=TextView(host).apply{text=s;textSize=size;setTextColor(color);gravity=Gravity.CENTER;includeFontPadding=false}
    private fun action(s:String,run:()->Unit)=text(s,14f).apply{typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL);background=shape(0xff26344d.toInt());setPadding(dp(10f),dp(10f),dp(10f),dp(10f));setOnClickListener{run()}}
    private inner class Preview:View(host){
        var art:WallArt?=null
        var xTilt=0f;var yTilt=0f
        private var pan=0f;private var touchX=0f
        init{contentDescription="Живой предпросмотр обоев";background=shape(0xff15263a.toInt(),22f);clipToOutline=true}
        override fun onDraw(canvas:Canvas){
            super.onDraw(canvas)
            if(selected==Wall.MOON_MAIDEN){
                // Preserve phone-shaped framing in the shorter gallery preview.
                val w=minOf(width.toFloat(),height*.56f)
                canvas.save();canvas.translate((width-w)/2f,0f);canvas.clipRect(0f,0f,w,height.toFloat())
                art?.draw(canvas,w,height.toFloat(),if(reduced)0f else xTilt,if(reduced)0f else yTilt,false,swipe=if(reduced)0f else pan,mode=if(reduced)WallMotionMode.TILT else mode);canvas.restore()
            }else art?.draw(canvas,width.toFloat(),height.toFloat(),if(reduced)0f else xTilt,if(reduced)0f else yTilt,false,swipe=if(reduced)0f else pan,mode=if(reduced)WallMotionMode.TILT else mode)
        }
        override fun onTouchEvent(event:MotionEvent):Boolean{
            if(selected==Wall.NONE||mode==WallMotionMode.TILT||reduced)return super.onTouchEvent(event)
            when(event.actionMasked){
                MotionEvent.ACTION_DOWN->{touchX=event.x;return true}
                MotionEvent.ACTION_MOVE->{pan=(pan+(event.x-touchX)/width.coerceAtLeast(1)*1.8f).coerceIn(-1f,1f);touchX=event.x;invalidate();return true}
                MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->{performClick();return true}
            }
            return true
        }
        override fun performClick():Boolean{super.performClick();return true}
        fun select(w:Wall){pan=0f;xTilt=0f;yTilt=0f;art=if(w==Wall.NONE)null else WallArt(resources,w,480);invalidate()}
        fun resetMotion(){pan=0f;xTilt=0f;yTilt=0f;invalidate()}
    }
    override fun onCreate(state:android.os.Bundle?){
        super.onCreate(state)
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        val root=LinearLayout(host).apply{orientation=LinearLayout.VERTICAL;setBackgroundColor(0xff10141c.toInt());setPadding(dp(17f),dp(14f),dp(17f),dp(10f))}
        val row=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        row.addView(text("Живые обои",25f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)},LinearLayout.LayoutParams(0,dp(44f),1f))
        row.addView(action("×"){dismiss()},LinearLayout.LayoutParams(dp(42f),dp(42f)));root.addView(row)
        subtitle=text("10 ЖИВЫХ ОБОЕВ  ·  НАКЛОНИТЕ ТЕЛЕФОН",11f,0xffaebcd1.toInt()).apply{gravity=Gravity.START}
        root.addView(subtitle,LinearLayout.LayoutParams(-1,dp(28f)))
        val collections=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        lateinit var switchCollection:(WallpaperCollection)->Unit
        WallpaperCollection.entries.forEach{group->
            val tab=action(group.title){switchCollection(group)}.apply{textSize=12f;setPadding(dp(4f),dp(10f),dp(4f),dp(10f))}
            tabs[group]=tab
            collections.addView(tab,LinearLayout.LayoutParams(0,dp(40f),1f).apply{marginEnd=if(group!=WallpaperCollection.SWIPE)dp(6f) else 0})
        }
        root.addView(collections,LinearLayout.LayoutParams(-1,dp(47f)))
        preview=Preview();root.addView(preview,LinearLayout.LayoutParams(-1,0,1f).apply{bottomMargin=dp(10f)})
        val scroller=HorizontalScrollView(host).apply{isHorizontalScrollBarEnabled=false}
        val options=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        scroller.addView(options)
        // Keep navigation affordances visible even when the last chip is fully clipped.
        val navigation=LinearLayout(host).apply{gravity=Gravity.CENTER_VERTICAL}
        fun scrollOptions(direction:Int) {
            scroller.smoothScrollBy(direction*maxOf(dp(80f),scroller.width-dp(36f)),0)
        }
        fun chevron(direction:Int,description:String):View=object:View(host){
            private val ink=Paint(Paint.ANTI_ALIAS_FLAG).apply{
                color=0xffd7e4f4.toInt();strokeWidth=dp(2.4f).toFloat();strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;style=Paint.Style.STROKE
            }
            private val line=Path()
            init{
                contentDescription=description;isClickable=true;isFocusable=true
                if(android.os.Build.VERSION.SDK_INT>=26)defaultFocusHighlightEnabled=false
                setOnClickListener{scrollOptions(direction)}
            }
            override fun onDraw(canvas:Canvas){
                super.onDraw(canvas)
                val x=width/2f;val y=height/2f;val size=dp(7f).toFloat()
                line.reset();line.moveTo(x-direction*size*.48f,y-size);line.lineTo(x+direction*size*.48f,y);line.lineTo(x-direction*size*.48f,y+size)
                ink.alpha=if(isPressed)190 else 255
                canvas.drawPath(line,ink)
            }
            override fun drawableStateChanged(){super.drawableStateChanged();invalidate()}
        }
        val previous=chevron(-1,"Предыдущие обои")
        val next=chevron(1,"Следующие обои")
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
        fun rebuildOptions(){
            options.removeAllViews();chips.clear()
            collection.walls().forEach{w->
                val chip=action(w.title){selected=w;mode=modes[w]?:modeFor(w);lastSelection[collection]=w;preview.select(w);update()}
                chips[w]=chip;options.addView(chip,LinearLayout.LayoutParams(-2,dp(43f)).apply{marginEnd=dp(6f)})
            }
            scroller.scrollTo(0,0)
            scroller.post{
                chips[selected]?.let{scroller.scrollTo(it.left-dp(8f),0)}
                updateArrows()
            }
        }
        switchCollection={group->
            if(group!=collection){
                lastSelection[collection]=selected
                collection=group
                selected=lastSelection[group]?:group.walls().first{it!=Wall.NONE}
                mode=modes[selected]?:modeFor(selected)
                rebuildOptions();preview.select(selected);update()
            }
        }
        title=text("",19f).apply{gravity=Gravity.START;typeface=Typeface.create("sans-serif-medium",Typeface.NORMAL)}
        description=text("",12f,0xffacb9ce.toInt()).apply{gravity=Gravity.START}
        root.addView(title,LinearLayout.LayoutParams(-1,dp(30f)));root.addView(description,LinearLayout.LayoutParams(-1,dp(30f)))
        motionButton=action("Движение"){showMotionModes()}
        root.addView(motionButton,LinearLayout.LayoutParams(-1,dp(38f)).apply{topMargin=dp(4f)})
        val apply=action("Применить"){applyWall(selected,mode);dismiss()}.apply{
            background=shape(0xff3d637e.toInt())
        }
        root.addView(apply,LinearLayout.LayoutParams(-1,dp(47f)).apply{topMargin=dp(8f)})
        setContentView(root)
        window?.setLayout(-1,-1);window?.statusBarColor=0xff10141c.toInt();window?.navigationBarColor=0xff10141c.toInt()
        rebuildOptions();preview.select(selected);update()
    }
    private fun showMotionModes(){
        if(selected==Wall.NONE)return
        val popup=Dialog(host);modePopup=popup
        popup.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val panel=LinearLayout(host).apply{orientation=LinearLayout.VERTICAL;background=shape(0xff171e2b.toInt(),24f,0xff52647d.toInt());setPadding(dp(15f),dp(15f),dp(15f),dp(15f))}
        panel.addView(text("Направление движения",19f),LinearLayout.LayoutParams(-1,dp(36f)))
        panel.addView(text("Не меняет жест перелистывания",12f,0xffb7c8df.toInt()),LinearLayout.LayoutParams(-1,dp(32f)))
        WallMotionMode.entries.forEach{item->
            val entry=action(item.title+(if(item==mode)"   ✓" else "")){
                mode=item;modes[selected]=item;preview.resetMotion();popup.dismiss();update()
            }
            if(item==mode)entry.background=shape(0xff45617e.toInt(),18f,0xff91b7d9.toInt())
            panel.addView(entry,LinearLayout.LayoutParams(-1,dp(44f)).apply{topMargin=dp(6f)})
        }
        popup.setContentView(panel)
        popup.setOnDismissListener{if(modePopup===popup)modePopup=null}
        popup.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        popup.show();popup.window?.setLayout(minOf(host.resources.displayMetrics.widthPixels-dp(40f),dp(360f)),-2)
    }
    private fun update(){
        subtitle.text=if(mode!=WallMotionMode.TILT)"11 ЖИВЫХ ОБОЕВ  ·  СВАЙПНИТЕ ПО ПРЕДПРОСМОТРУ" else "11 ЖИВЫХ ОБОЕВ  ·  НАКЛОНИТЕ ТЕЛЕФОН"
        motionButton.text="Движение: "+mode.title+"  ›"
        motionButton.isEnabled=selected!=Wall.NONE;motionButton.alpha=if(motionButton.isEnabled)1f else .4f
        tabs.forEach{(group,tab)->
            tab.background=shape(if(group==collection)0xff45617e.toInt() else 0xff26344d.toInt(),18f,if(group==collection)0xff91b7d9.toInt() else 0)
            tab.isSelected=group==collection
        }
        title.text=selected.title
        description.text=selected.description
        chips.forEach{(w,t)->t.background=shape(if(w==selected)0xff45617e.toInt() else 0xff26344d.toInt(),18f,if(w==selected)0xff91b7d9.toInt() else 0)}
    }
    override fun onStart(){super.onStart();if(!reduced)motion.start()}
    override fun onStop(){motion.stop();super.onStop()}
    override fun dismiss(){modePopup?.dismiss();motion.stop();super.dismiss()}
}
