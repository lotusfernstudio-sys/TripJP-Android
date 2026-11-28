package com.lotusfern.tripjp.pro

import android.app.Activity
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams

/**
 * Google Play Billing for the one-off Pro unlock (non-consumable) and the tip jar (consumables).
 * Product ids must match the in-app products created in Play Console:
 * - [PRO]: "tripjp_pro", US$2.99 base price (Kwong 2026-11-28; was US$1.99)
 * - [TIPS]: "tip_small" / "tip_medium" / "tip_large" (amounts set in Play Console)
 * Everything is checked on the device; there is no server.
 */
class PlayBilling(context: Context) : PurchasesUpdatedListener {
    companion object {
        const val PRO = "tripjp_pro"
        val TIPS = listOf("tip_small", "tip_medium", "tip_large")
    }

    private val appContext = context.applicationContext

    /** Localised price per product id, filled once Play answers; empty when Play isn't reachable. */
    val prices = mutableStateMapOf<String, String>()
    var available by mutableStateOf(false)
        private set
    /** Set after a tip goes through, so the UI can say thanks; the UI clears it. */
    var thanked by mutableStateOf(false)

    private val details = mutableMapOf<String, ProductDetails>()

    private val client: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    fun start() {
        if (client.isReady) { refresh(); return }
        client.startConnection(object : BillingClientStateListener {
            override fun onBillingSetupFinished(result: BillingResult) {
                available = result.responseCode == BillingClient.BillingResponseCode.OK
                if (available) refresh()
            }
            override fun onBillingServiceDisconnected() { available = false }
        })
    }

    fun end() = client.endConnection()

    /** Re-reads products and owned purchases; also serves as "restore purchases". */
    fun refresh() {
        if (!client.isReady) { start(); return }
        val products = (listOf(PRO) + TIPS).map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.INAPP).build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { result, list ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            for (d in list.productDetailsList) {
                details[d.productId] = d
                d.oneTimePurchaseOfferDetails?.formattedPrice?.let { prices[d.productId] = it }
            }
        }
        client.queryPurchasesAsync(
            QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        ) { result, purchases ->
            // Only trust a successful answer: an offline device keeps its cached state.
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val owned = purchases.any { PRO in it.products && it.purchaseState == Purchase.PurchaseState.PURCHASED }
            ProAccess.setPurchased(appContext, owned)
            purchases.forEach(::handle)
        }
    }

    /** Returns false when the product isn't loaded yet (Play unreachable or product not set up). */
    fun buy(activity: Activity, productId: String): Boolean {
        val d = details[productId] ?: run { refresh(); return false }
        val params = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(d).build()))
            .build()
        return client.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        if (result.responseCode == BillingClient.BillingResponseCode.OK) purchases?.forEach(::handle)
        else if (result.responseCode == BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED) refresh()
    }

    private fun handle(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return // pending: wait for the next update
        if (PRO in purchase.products) {
            ProAccess.setPurchased(appContext, true)
            if (!purchase.isAcknowledged) {
                // Unacknowledged purchases are refunded by Play after 3 days.
                client.acknowledgePurchase(
                    AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                ) { }
            }
        }
        if (purchase.products.any { it in TIPS }) {
            client.consumeAsync(ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()) { r, _ ->
                if (r.responseCode == BillingClient.BillingResponseCode.OK) thanked = true
            }
        }
    }
}
