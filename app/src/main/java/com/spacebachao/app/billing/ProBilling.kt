package com.spacebachao.app.billing

import android.app.Activity
import android.content.Context
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.spacebachao.app.data.Tier

/** One thing the user can buy once (lifetime). */
data class ProPlan(
    val productId: String,
    /** Plan the user gets. */
    val tier: Tier,
    /** Price as Google Play shows it, e.g. "₹249.00" */
    val price: String,
    val priceMicros: Long,
    val currency: String,
    /** true = the Pro → Pro+ upgrade (only for people who already own Pro). */
    val upgrade: Boolean,
)

/** The plan this Google account has bought. */
data class Owned(val tier: Tier)

/**
 * Lifetime Pro and Pro+ through Google Play (one-time purchases, nothing renews).
 * The payment screen is shown by the Play Store app itself; this app never sees card or UPI details.
 *
 * Play Console setup (Monetize with Play > Products > One-time products):
 *  - "storage_trial_5gb"          ₹1    → Trial: 5 GB more, one time (or the lowest price Play allows)
 *  - "storage_pro_lifetime"       ₹249  → Pro
 *  - "storage_pro_plus_lifetime"  ₹499  → Pro+
 *  - "storage_pro_plus_upgrade"   ₹250  → Pro+ for people who already own Pro
 */
class ProBilling(
    context: Context,
    /** owned = null means "unknown right now" (keep the cached value). plans = null means unchanged. */
    private val onUpdate: (owned: Owned?, plans: List<ProPlan>?) -> Unit,
) : PurchasesUpdatedListener {

    companion object {
        const val TRIAL_ID = "storage_trial_5gb"
        const val PRO_ID = "storage_pro_lifetime"
        const val PRO_PLUS_ID = "storage_pro_plus_lifetime"
        const val UPGRADE_ID = "storage_pro_plus_upgrade"
        private val ALL = listOf(TRIAL_ID, PRO_ID, PRO_PLUS_ID, UPGRADE_ID)

        /** Plan given by a set of owned products. */
        fun tierOf(products: Collection<String>): Tier = when {
            PRO_PLUS_ID in products -> Tier.PRO_PLUS
            UPGRADE_ID in products && PRO_ID in products -> Tier.PRO_PLUS
            PRO_ID in products || UPGRADE_ID in products -> Tier.PRO
            TRIAL_ID in products -> Tier.TRIAL
            else -> Tier.FREE
        }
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
            // Play Store missing or too old: app keeps working on the free plan.
        }
    }

    fun refresh() {
        if (!client.isReady) return
        queryProducts()
        queryOwned()
    }

    private fun queryProducts() {
        val products = ALL.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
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
                onUpdate(null, list.mapNotNull { planOf(it) })
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun planOf(d: ProductDetails): ProPlan? {
        val offer = d.oneTimePurchaseOfferDetails ?: return null
        val tier = when (d.productId) {
            TRIAL_ID -> Tier.TRIAL
            PRO_ID -> Tier.PRO
            PRO_PLUS_ID, UPGRADE_ID -> Tier.PRO_PLUS
            else -> return null
        }
        return ProPlan(
            productId = d.productId,
            tier = tier,
            price = offer.formattedPrice,
            priceMicros = offer.priceAmountMicros,
            currency = offer.priceCurrencyCode,
            upgrade = d.productId == UPGRADE_ID,
        )
    }

    private fun queryOwned() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.INAPP)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                onUpdate(handle(purchases), null)
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            // A purchase finished (or a UPI payment is pending): read the full list again
            BillingClient.BillingResponseCode.OK,
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                if (purchases != null) handle(purchases)
                queryOwned()
            }
            else -> Unit
        }
    }

    /**
     * Plan from all completed purchases. Pending payments (e.g. UPI not finished yet) give nothing until
     * they complete. New purchases are acknowledged, otherwise Google refunds them after 3 days.
     * Lifetime products are never consumed.
     */
    private fun handle(purchases: List<Purchase>): Owned {
        val owned = HashSet<String>()
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            owned += p.products
            if (!p.isAcknowledged) {
                val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                client.acknowledgePurchase(ack) { }
            }
        }
        return Owned(tierOf(owned))
    }

    /** Starts Google Play's payment sheet. false = can't buy right now (e.g. app not installed from Google Play). */
    fun buy(activity: Activity, plan: ProPlan): Boolean {
        val d = synchronized(details) { details[plan.productId] } ?: return false
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(d)
            .build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams)).build()
        return client.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }
}
