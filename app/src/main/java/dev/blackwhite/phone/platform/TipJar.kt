/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClient.BillingResponseCode
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

private val tipIds = listOf("tip_small", "tip_medium", "tip_large")

internal class Tip(val id: String, val name: String, val price: String, val launch: (Activity) -> Int)

internal enum class TipResult { PAID, PENDING, FAILED, UNCONFIRMED }

/** Google Play delivers the same purchase through the checkout listener and the resume query. */
internal class TipCheckout(
    private val consume: (String, (Boolean) -> Unit) -> Unit,
    private val onPaidTip: () -> Unit,
    private val onResult: (TipResult) -> Unit
) {
    private val consuming = mutableSetOf<String>()
    private val selected = MutableStateFlow<String?>(null)
    val selection = selected.asStateFlow()

    fun start(id: String, launch: () -> Int) {
        if (id !in tipIds || selected.value != null) return
        selected.value = id
        val code = launch()
        if (code != BillingResponseCode.OK) update(code, emptyList())
    }

    fun update(code: Int, purchases: List<Purchase>) {
        when (code) {
            BillingResponseCode.USER_CANCELED -> selected.value = null
            BillingResponseCode.OK -> {
                if (purchases.none { it.tipId != null }) complete(TipResult.FAILED)
                else purchases.forEach(::process)
            }
            else -> complete(TipResult.FAILED)
        }
    }

    private val Purchase.tipId: String?
        get() = productsList.singleOrNull()?.productId?.takeIf { it in tipIds }

    fun process(purchase: Purchase) {
        val id = purchase.tipId ?: return
        val token = purchase.purchaseToken
        if (purchase.purchaseState == Purchase.PurchaseState.PENDING) {
            if (selected.value == id) complete(TipResult.PENDING)
            return
        }
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED || token.isBlank()) {
            if (selected.value == id) complete(TipResult.FAILED)
            return
        }
        if (!consuming.add(token)) return
        // Play confirmed payment, even on recovery. Consumption may need a retry.
        onPaidTip()
        consume(token) { success ->
            consuming.remove(token)
            if (selected.value == id) complete(if (success) TipResult.PAID else TipResult.UNCONFIRMED)
        }
    }

    private fun complete(result: TipResult) {
        if (selected.value == null) return
        selected.value = null
        onResult(result)
    }
}

/** Tips unlock nothing. Consume each paid tip so the same amount can be given again. */
internal class TipJar(context: Context, onPaidTip: () -> Unit, onResult: (TipResult) -> Unit) {
    private val checkout = TipCheckout(::consume, onPaidTip, onResult)
    val selection = checkout.selection
    private var connecting: CompletableDeferred<Boolean>? = null
    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> checkout.update(result.responseCode, purchases.orEmpty()) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** A delayed payment can finish even if Support is never opened again. */
    suspend fun recover() {
        if (!connect()) return
        val query = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(query) { result, purchases ->
            if (result.ok) purchases.forEach(checkout::process)
        }
    }

    /** Fetch fresh offers for each visit and launch the exact offer whose price was displayed. */
    suspend fun tips(): List<Tip> {
        if (!connect()) return emptyList()
        val params = QueryProductDetailsParams.newBuilder().setProductList(tipIds.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }).build()
        return suspendCancellableCoroutine { continuation ->
            client.queryProductDetailsAsync(params) { result, found ->
                val tips = if (!result.ok) emptyList() else found.productDetailsList
                    .filter { it.productId in tipIds }
                    .mapNotNull { details -> details.oneTimePurchaseOfferDetails?.let { offer ->
                        offer.priceAmountMicros to Tip(details.productId, details.name, offer.formattedPrice) { activity ->
                            launch(activity, details, offer)
                        }
                    } }
                    .sortedBy { it.first }.map { it.second }
                if (continuation.isActive) continuation.resume(tips)
            }
        }
    }

    fun give(activity: Activity, tip: Tip) {
        if (activity.isFinishing || activity.isDestroyed) return
        checkout.start(tip.id) { tip.launch(activity) }
    }

    private fun launch(activity: Activity, details: ProductDetails, offer: ProductDetails.OneTimePurchaseOfferDetails): Int {
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(details)
        offer.offerToken?.let(product::setOfferToken)
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product.build())).build()
        return client.launchBillingFlow(activity, params).responseCode
    }

    fun close() {
        connecting?.complete(false)
        client.endConnection()
    }

    // Opening Support while the resume query is connecting should share that connection.
    private suspend fun connect(): Boolean {
        if (client.isReady) return true
        connecting?.let { if (!it.isCompleted) return it.await() }
        val ready = CompletableDeferred<Boolean>()
        connecting = ready
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) { ready.complete(result.ok) }
            override fun onBillingServiceDisconnected() = Unit
        })
        return ready.await()
    }

    private fun consume(token: String, done: (Boolean) -> Unit) {
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(token).build()) { result, _ -> done(result.ok) }
    }

    private val BillingResult.ok: Boolean get() = responseCode == BillingResponseCode.OK
}
