package com.example.flip3dlauncher.nativepreview

/** Pure local simulator. Never communicates with Robokassa or handles real money. */
internal class RobokassaDemo(private val saved:()->Boolean,private val save:()->Boolean){
    companion object { const val PRICE_KOPECKS=14900; const val PRICE_LABEL="149 ₽" }
    enum class Outcome { SUCCESS, CANCELLED, REJECTED }
    private var pending:String?=null
    val entitled get()=saved()
    fun begin(orderId:String):Boolean{
        if(entitled || pending!=null || orderId.isBlank())return false
        pending=orderId;return true
    }
    fun complete(orderId:String,amount:Int,outcome:Outcome):Boolean{
        if(pending!=orderId)return false
        pending=null
        if(amount!=PRICE_KOPECKS || outcome!=Outcome.SUCCESS)return false
        return save() && entitled
    }
    /** Demo restores local access after process death. Real purchases require a server account. */
    fun restore()=entitled
}
