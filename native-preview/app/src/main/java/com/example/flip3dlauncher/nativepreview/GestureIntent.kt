package com.example.flip3dlauncher.nativepreview

import kotlin.math.abs
import kotlin.math.min

/** One gesture has one axis; a diagonal or reversal cannot open the drawer accidentally. */
internal enum class GestureAxis { UNDECIDED, HORIZONTAL, VERTICAL }
internal object GestureIntent {
    fun choose(current:GestureAxis,dx:Float,dy:Float,slop:Float):GestureAxis {
        if(current!=GestureAxis.UNDECIDED)return current
        if(abs(dx)>slop&&abs(dx)>abs(dy)*1.15f)return GestureAxis.HORIZONTAL
        if(abs(dy)>slop&&abs(dy)>abs(dx)*1.45f)return GestureAxis.VERTICAL
        return GestureAxis.UNDECIDED
    }
    fun opensDrawer(axis:GestureAxis,dx:Float,dy:Float,minimum:Float)=
        axis==GestureAxis.VERTICAL&&abs(dy)>minimum&&abs(dy)>abs(dx)*1.45f

    /** Hysteresis: enter on a wider band, leave only farther inside. Dwell is owned by Deck. */
    fun edge(x:Float,left:Float,right:Float,previous:Int,enter:Float,leave:Float):Int {
        val maxBand=(right-left)/3f
        val activation=min(enter,maxBand)
        val exit=min(leave,maxBand)
        if(previous<0&&x<left+exit)return -1
        if(previous>0&&x>right-exit)return 1
        return when{
            x<left+activation->-1
            x>right-activation->1
            else->0
        }
    }
}
