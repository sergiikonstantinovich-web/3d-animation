package com.example.flip3dlauncher.nativepreview

import android.content.Intent

internal const val PREMIUM_ID="premium_lifetime"
internal interface PremiumPayment {
    val entitled:Boolean
    val configured:Boolean
    val testMode:Boolean
    val sandboxMode:Boolean get()=false
    fun price(done:(String?)->Unit)
    fun buy(done:(Result<Boolean>)->Unit)
    fun restore(done:(Result<Boolean>)->Unit)
    fun handleIntent(intent:Intent):Boolean
}
