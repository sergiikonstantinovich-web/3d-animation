package com.example.flip3dlauncher.nativepreview

/** Owns the destination while fractional page animation is running. */
internal class DragPageTurn {
    data class Drop(val x:Float,val y:Float)
    var target:Int?=null;private set
    var pendingDrop:Drop?=null;private set
    val inFlight get()=target!=null
    fun begin(page:Int):Boolean {
        if(inFlight || pendingDrop!=null)return false
        target=page;return true
    }
    fun deferDrop(x:Float,y:Float):Boolean {
        if(!inFlight)return false
        pendingDrop=Drop(x,y);return true
    }
    fun complete():Drop? {
        val drop=pendingDrop
        reset()
        return drop
    }
    fun reset(){target=null;pendingDrop=null}
}
