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

/** One subscription option (a plan + monthly or yearly). */
data class ProPlan(
    val productId: String,
    val tier: Tier,
    val basePlanId: String,
    /** Price as Google Play shows it, e.g. "₹99.00" */
    val price: String,
    val priceMicros: Long,
    val currency: String,
    /** ISO-8601 period from Google Play, e.g. P1M, P1Y */
    val period: String,
    val offerToken: String,
    /** Free trial period if the offer has one, e.g. P3D */
    val trialPeriod: String?,
) {
    val yearly: Boolean get() = period == "P1Y"
    val periodLabel: String get() = periodText(period, short = true)
    val trialLabel: String? get() = trialPeriod?.let { "${periodText(it, short = false)} free" }

    companion object {
        fun periodText(iso: String, short: Boolean): String {
            val m = Regex("""P(\d+)([DWMY])""").find(iso) ?: return iso
            val n = m.groupValues[1].toIntOrNull() ?: 1
            val unit = when (m.groupValues[2]) {
                "D" -> "day"
                "W" -> "week"
                "M" -> if (short) "mo" else "month"
                else -> if (short) "yr" else "year"
            }
            return if (n == 1 && short) unit else "$n $unit${if (n > 1) "s" else ""}"
        }
    }
}

/** The plan this Google account pays for right now. */
data class Owned(val tier: Tier, val purchaseToken: String?)

/**
 * Pro and Pro+ subscriptions through Google Play.
 * The payment screen is shown by the Play Store app itself; this app never sees card or UPI details.
 *
 * Play Console setup (Monetize with Play > Products > Subscriptions):
 *  - "storage_pro"      base plans "monthly" (₹99) and "yearly" (₹799)
 *  - "storage_pro_plus" base plans "monthly" (₹199) and "yearly" (₹1,599)
 */
class ProBilling(
    context: Context,
    /** owned = null means "unknown right now" (keep the cached value). plans = null means unchanged. */
    private val onUpdate: (owned: Owned?, plans: List<ProPlan>?) -> Unit,
) : PurchasesUpdatedListener {

    companion object {
        const val PRO_ID = "storage_pro"
        const val PRO_PLUS_ID = "storage_pro_plus"

        fun tierOf(productId: String): Tier? = when (productId) {
            PRO_ID -> Tier.PRO
            PRO_PLUS_ID -> Tier.PRO_PLUS
            else -> null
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
        val products = listOf(PRO_ID, PRO_PLUS_ID).map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(BillingClient.ProductType.SUBS)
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
                onUpdate(null, list.flatMap { plansOf(it) })
            }
        }
    }

    /** One plan per base plan; if a free-trial offer exists, that one is used. */
    private fun plansOf(d: ProductDetails): List<ProPlan> {
        val tier = tierOf(d.productId) ?: return emptyList()
        val offers = d.subscriptionOfferDetails ?: return emptyList()
        val plans = offers.mapNotNull { offer ->
            val phases = offer.pricingPhases.pricingPhaseList
            val recurring = phases.lastOrNull() ?: return@mapNotNull null
            val trial = phases.firstOrNull { it.priceAmountMicros == 0L }
            ProPlan(
                productId = d.productId,
                tier = tier,
                basePlanId = offer.basePlanId,
                price = recurring.formattedPrice,
                priceMicros = recurring.priceAmountMicros,
                currency = recurring.priceCurrencyCode,
                period = recurring.billingPeriod,
                offerToken = offer.offerToken,
                trialPeriod = trial?.billingPeriod,
            )
        }
        return plans
            .groupBy { it.basePlanId }
            .map { (_, list) -> list.firstOrNull { it.trialPeriod != null } ?: list.first() }
    }

    private fun queryOwned() {
        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()
        client.queryPurchasesAsync(params) { billingResult, purchases ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                onUpdate(handle(purchases), null)
            }
        }
    }

    override fun onPurchasesUpdated(billingResult: BillingResult, purchases: MutableList<Purchase>?) {
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                if (purchases != null) {
                    val owned = handle(purchases)
                    if (owned.tier != Tier.FREE) onUpdate(owned, null)
                }
                // An upgrade replaces the old purchase: ask Play for the full current list
                queryOwned()
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> queryOwned()
            else -> Unit
        }
    }

    /** Highest active plan. Acknowledges new purchases (otherwise Google refunds them). */
    private fun handle(purchases: List<Purchase>): Owned {
        var best = Owned(Tier.FREE, null)
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            val tier = p.products.mapNotNull { tierOf(it) }.maxOrNull() ?: continue
            if (!p.isAcknowledged) {
                val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                client.acknowledgePurchase(ack) { }
            }
            if (tier > best.tier) best = Owned(tier, p.purchaseToken)
        }
        return best
    }

    /**
     * Starts Google Play's payment sheet. When the user already pays for a plan, it is changed:
     * upgrade now (pay only the difference), downgrade at the next renewal.
     * false = can't subscribe right now (e.g. app not installed from Google Play).
     */
    fun buy(activity: Activity, plan: ProPlan, current: Owned?): Boolean {
        val d = synchronized(details) { details[plan.productId] } ?: return false
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(d)
            .setOfferToken(plan.offerToken)
            .build()
        val builder = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams))
        val oldToken = current?.purchaseToken
        if (current != null && oldToken != null && current.tier != Tier.FREE) {
            val mode = when {
                plan.tier > current.tier -> BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.CHARGE_PRORATED_PRICE
                plan.tier < current.tier -> BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.DEFERRED
                else -> BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.WITH_TIME_PRORATION
            }
            builder.setSubscriptionUpdateParams(
                BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                    .setOldPurchaseToken(oldToken)
                    .setSubscriptionReplacementMode(mode)
                    .build()
            )
        }
        return client.launchBillingFlow(activity, builder.build()).responseCode == BillingClient.BillingResponseCode.OK
    }
}
