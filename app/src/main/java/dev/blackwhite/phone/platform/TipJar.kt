/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/. */

package dev.blackwhite.phone.platform

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.BillingClient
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
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Optional tips through Google Play. A tip unlocks nothing, so each one is consumed as soon as it is
 * paid and can be given again. Without Google Play, or before the tip products exist there, [tips] is empty.
 */
class TipJar(context: Context, private val onThanks: () -> Unit) {
    class Tip internal constructor(val name: String, val price: String, internal val details: ProductDetails)

    private val client = BillingClient.newBuilder(context.applicationContext)
        .setListener { result, purchases -> if (result.ok) purchases?.forEach { finish(it, thank = true) } }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    /** The tips Google Play offers, cheapest first. */
    suspend fun tips(): List<Tip> {
        if (!connect()) return emptyList()
        // A tip that was paid while the app was closed, such as a delayed payment, is finished here.
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()) { result, purchases ->
            if (result.ok) purchases.forEach { finish(it, thank = false) }
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(PRODUCTS.map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }).build()
        return suspendCancellableCoroutine { continuation ->
            client.queryProductDetailsAsync(params) { result, found ->
                val tips = if (!result.ok) emptyList() else found.productDetailsList
                    .mapNotNull { details -> details.oneTimePurchaseOfferDetails?.let { it.priceAmountMicros to Tip(details.name, it.formattedPrice, details) } }
                    .sortedBy { it.first }.map { it.second }
                if (continuation.isActive) continuation.resume(tips)
            }
        }
    }

    /** Opens Google Play's payment sheet. False when it could not be opened. */
    fun give(activity: Activity, tip: Tip): Boolean {
        val product = BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(tip.details)
        tip.details.oneTimePurchaseOfferDetails?.offerToken?.let(product::setOfferToken)
        return client.launchBillingFlow(activity,
            BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(product.build())).build()).ok
    }

    fun close() = client.endConnection()

    private suspend fun connect(): Boolean = client.isReady || suspendCancellableCoroutine { continuation ->
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                if (continuation.isActive) continuation.resume(result.ok)
            }
            override fun onBillingServiceDisconnected() = Unit
        })
    }

    private fun finish(purchase: Purchase, thank: Boolean) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { result, _ ->
            if (thank && result.ok) onThanks()
        }
    }

    private val BillingResult.ok: Boolean get() = responseCode == BillingClient.BillingResponseCode.OK

    private companion object {
        /** One-time products to create in Play Console. App Store Connect uses the same ids for its consumables. */
        val PRODUCTS = listOf("tip_small", "tip_medium", "tip_large")
    }
}
