package com.spacebachao.app.billing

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
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.spacebachao.app.data.GB
import com.spacebachao.app.data.GB_PACKS

/** A GB pack the user can buy, with its Google Play price. */
data class GbPack(
    val productId: String,
    val gb: Int,
    /** Price as Google Play shows it, e.g. "₹70.00" */
    val price: String,
    val priceMicros: Long,
    val currency: String,
)

/**
 * Pay per GB through Google Play. Each size is a consumable product "gb_<size>", so it can be bought again
 * whenever the user needs more space. The payment screen is the Play Store's own; this app never sees card
 * or UPI details.
 *
 * Play Console setup (Monetize with Play > Products > One-time products): gb_5 ₹35, gb_10 ₹70, … gb_200 ₹1,400.
 */
class ProBilling(
    context: Context,
    /** Prices from Google Play. */
    private val onPacks: (List<GbPack>) -> Unit,
    /** A completed purchase: add this much space once per token. Returns false if it was already added. */
    private val onBought: (bytes: Long, gb: Int, purchaseToken: String) -> Boolean,
    /** A payment that isn't finished yet (e.g. UPI waiting for approval). */
    private val onPending: () -> Unit,
) : PurchasesUpdatedListener {

    companion object {
        fun productId(gb: Int) = "gb_$gb"

        fun gbOf(productId: String): Int? =
            productId.removePrefix("gb_").toIntOrNull()?.takeIf { productId.startsWith("gb_") && it in GB_PACKS }
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private val details = HashMap<String, ProductDetails>()

    fun connect() {
        if (client.isReady) {
            refresh()
            return
        }
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) refresh()
                }

                override fun onBillingServiceDisconnected() {
                    // Library reconnects automatically.
                }
            })
        } catch (e: Exception) {
            // Play Store missing or too old: the free 5 GB still works.
        }
    }

    fun refresh() {
        if (!client.isReady) return
        queryProducts()
        queryUnfinished()
    }

    private fun queryProducts() {
        val products = GB_PACKS.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(productId(it))
                .setProductType(BillingClient.ProductType.INAPP)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        client.queryProductDetailsAsync(params) { billingResult, queryResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val list = queryResult.productDetailsList
                synchronized(details) {
                    details.clear()
                    list.forEach { details[it.productId] = it }
                }
                onPacks(list.mapNotNull { packOf(it) }.sortedBy { it.gb })
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun packOf(d: ProductDetails): GbPack? {
        val offer = d.oneTimePurchaseOfferDetails ?: return null
        val gb = gbOf(d.productId) ?: return null
        return GbPack(d.productId, gb, offer.formattedPrice, offer.priceAmountMicros, offer.priceCurrencyCode)
    }

    /** Purchases that were paid but not added yet (app closed early, or a UPI payment completed later). */
    private fun queryUnfinished() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) handle(purchases, justBought = false)
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> if (purchases != null) handle(purchases, justBought = true)
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> queryUnfinished()
            else -> Unit
        }
    }

    /**
     * Adds the space for each paid purchase (once, by purchase token), then consumes it so the same size can
     * be bought again. Consuming also confirms the purchase to Google (otherwise it is refunded).
     */
    private fun handle(purchases: List<Purchase>, justBought: Boolean) {
        for (p in purchases) {
            when (p.purchaseState) {
                Purchase.PurchaseState.PURCHASED -> {
                    val gb = p.products.mapNotNull { gbOf(it) }.sum() * p.quantity.coerceAtLeast(1)
                    if (gb <= 0) continue
                    onBought(gb * GB, gb, p.purchaseToken)
                    val consume = ConsumeParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                    client.consumeAsync(consume) { _, _ -> }
                }
                Purchase.PurchaseState.PENDING -> if (justBought) onPending()
                else -> Unit
            }
        }
    }

    /** Starts Google Play's payment sheet. false = can't buy right now (e.g. app not installed from Google Play). */
    fun buy(activity: Activity, gb: Int): Boolean {
        val d = synchronized(details) { details[productId(gb)] } ?: return false
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(d)
            .build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams)).build()
        return client.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }
}
