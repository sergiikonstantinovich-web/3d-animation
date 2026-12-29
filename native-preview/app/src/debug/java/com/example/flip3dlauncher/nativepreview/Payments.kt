package com.example.flip3dlauncher.nativepreview
import android.app.Activity
import android.content.Intent
internal fun createPayments(activity:Activity):PremiumPayment=object:PremiumPayment{
    private val prefs=activity.getSharedPreferences("premium_preview",0)
    override val entitled get()=prefs.getBoolean("demo_unlocked",false)
    override val configured=true
    override val testMode=true
    override fun price(done:(String?)->Unit)=done("149 ₽")
    override fun buy(done:(Result<Boolean>)->Unit){done(runCatching{check(prefs.edit().putBoolean("demo_unlocked",true).commit());true})}
    override fun restore(done:(Result<Boolean>)->Unit)=done(Result.success(entitled))
    override fun handleIntent(intent:Intent)=false
}
