package com.example.flip3dlauncher.nativepreview

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator

/** Visual down/up state; never consumes touch events or changes click/scroll semantics. */
internal fun View.installPressFeedback(){
    fun motion(scale:Float,time:Long)=AnimatorSet().apply{
        playTogether(ObjectAnimator.ofFloat(this@installPressFeedback,View.SCALE_X,scale),
            ObjectAnimator.ofFloat(this@installPressFeedback,View.SCALE_Y,scale))
        duration=time;interpolator=DecelerateInterpolator()
    }
    stateListAnimator=StateListAnimator().apply{
        addState(intArrayOf(android.R.attr.state_enabled,android.R.attr.state_pressed),motion(.93f,70L))
        addState(intArrayOf(),motion(1f,145L))
    }
}
internal fun View.onPress(click:(View)->Unit){
    installPressFeedback()
    setOnClickListener{click(it)}
}
