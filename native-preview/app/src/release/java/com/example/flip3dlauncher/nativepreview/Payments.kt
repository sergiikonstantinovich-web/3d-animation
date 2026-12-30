package com.example.flip3dlauncher.nativepreview

import android.app.Activity
import android.content.Intent
import android.util.AtomicFile
import java.io.File
import ru.rustore.sdk.pay.RuStorePayClient
import ru.rustore.sdk.pay.model.*

/** Only the store-confirmed, exact non-consumable unlock can grant Premium. */
internal fun createPayments(activity:Activity):PremiumPayment=StorePayments(activity)
private class StorePayments(private val activity:Activity):PremiumPayment {
    private val product=ProductId(PREMIUM_ID)
    private val allowSandbox=activity.getString(R.string.RUSTORE_SANDBOX)=="true"
    private val consoleId=activity.getString(R.string.CONSOLE_APPLICATION_ID).toLongOrNull()?.takeIf{it>0}
    override val configured=consoleId!=null
    // Never import v1: it did not distinguish sandbox and actual ownership.
    private val unlock=AtomicFile(File(activity.noBackupFilesDir,premiumCacheName(consoleId ?: 0L,allowSandbox)))
    override val testMode=false
    override val sandboxMode=allowSandbox
    private var owned=configured&&runCatching{unlock.openRead().use{it.read()==1}}.getOrDefault(false)
    override val entitled get()=owned
    private fun store(value:Boolean):Boolean{
        val out=unlock.startWrite()
        try{out.write(if(value)1 else 0);unlock.finishWrite(out);owned=value;return value}
        catch(e:Exception){unlock.failWrite(out);throw e}
    }
    private fun valid(p:Purchase):Boolean=p is ProductPurchase&&p.productId==product&&
        p.productType==ProductType.NON_CONSUMABLE_PRODUCT&&p.status==ProductPurchaseStatus.CONFIRMED&&matchesPremiumEnvironment(p.sandbox,allowSandbox)
    private fun finish(done:(Result<Boolean>)->Unit,block:()->Boolean){activity.runOnUiThread{done(runCatching(block))}}
    override fun price(done:(String?)->Unit){
        if(!configured){done(null);return}
        runCatching{RuStorePayClient.instance.getProductInteractor().getProducts(listOf(product))
            .addOnSuccessListener{list->activity.runOnUiThread{done(list.firstOrNull{it.productId==product&&it.type==ProductType.NON_CONSUMABLE_PRODUCT}?.amountLabel?.value)}}
            .addOnFailureListener{activity.runOnUiThread{done(null)}}}.onFailure{done(null)}
    }
    override fun restore(done:(Result<Boolean>)->Unit){
        if(!configured){done(Result.failure(IllegalStateException("RuStore не настроен")));return}
        runCatching{RuStorePayClient.instance.getPurchaseInteractor().getPurchases(productType=ProductType.NON_CONSUMABLE_PRODUCT,purchaseStatus=ProductPurchaseStatus.CONFIRMED)
            .addOnSuccessListener{list->finish(done){store(list.any(::valid))}}
            .addOnFailureListener{activity.runOnUiThread{done(Result.failure(it))}}}.onFailure{done(Result.failure(it))}
    }
    override fun buy(done:(Result<Boolean>)->Unit){
        if(!configured){done(Result.failure(IllegalStateException("RuStore не настроен")));return}
        runCatching{
            val purchases=RuStorePayClient.instance.getPurchaseInteractor()
            purchases.purchase(ProductPurchaseParams(productId=product),preferredPurchaseType=PreferredPurchaseType.ONE_STEP,sdkTheme=SdkTheme.DARK)
                .addOnSuccessListener{result->
                    purchases.getPurchase(result.purchaseId)
                        .addOnSuccessListener{item->finish(done){check(valid(item)){"Платёж ещё не подтверждён"};store(true)}}
                        .addOnFailureListener{activity.runOnUiThread{done(Result.failure(it))}}
                }.addOnFailureListener{activity.runOnUiThread{done(Result.failure(it))}}
        }.onFailure{done(Result.failure(it))}
    }
    override fun handleIntent(intent:Intent):Boolean{
        if(!configured||intent.action!=Intent.ACTION_VIEW||intent.data?.scheme!="com.example.flip3dlauncher.rustore.pay")return false
        runCatching{RuStorePayClient.instance.getIntentInteractor().proceedIntent(intent,sdkTheme=SdkTheme.DARK)}
        return true
    }
}
