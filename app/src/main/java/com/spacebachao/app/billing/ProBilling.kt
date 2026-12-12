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
import com.spacebachao.app.BuildConfig
import com.spacebachao.app.data.Tier
import com.spacebachao.app.security.PurchaseCheck

/** Something the user can buy. There is one: Pro, a yearly subscription. */
data class ProPlan(
    val productId: String,
    /** Plan the user gets. */
    val tier: Tier,
    /** Price as Google Play shows it, e.g. "₹249.00" */
    val price: String,
    val priceMicros: Long,
    val currency: String,
    /** true = subscription (renews until cancelled). */
    val renews: Boolean,
    /** "a year", "a month"… for showing next to the price. */
    val periodLabel: String,
    /** Needed to start a subscription purchase. */
    val offerToken: String? = null,
    /** Free trial days offered to this Google account (0 = none). Set up in Play Console as an offer. */
    val trialDays: Int = 0,
)

/** The plan this Google account has bought. */
data class Owned(val tier: Tier)

/**
 * Google Play payments. The payment screen is shown by the Play Store app itself; this app never sees card or
 * UPI details.
 *
 * Play Console setup (Monetize with Play > Products > Subscriptions):
 *  - "storage_pro_yearly", base plan auto-renewing every 1 year, ₹249  → Pro (no limit)
 * Older products (storage_pro_monthly, storage_pro_lifetime, storage_pro_plus_lifetime) still count as Pro
 * for anyone who owns them, but aren't sold any more.
 */
class ProBilling(
    context: Context,
    /** owned = null means "unknown right now" (keep the cached value). plans = null means unchanged. */
    private val onUpdate: (owned: Owned?, plans: List<ProPlan>?) -> Unit,
) : PurchasesUpdatedListener {

    companion object {
        const val PRO_YEARLY_ID = "storage_pro_yearly"
        private val OLD_PRO_IDS = setOf("storage_pro_monthly", "storage_pro_lifetime", "storage_pro_plus_lifetime")

        /** Plan given by a set of owned products. */
        fun tierOf(products: Collection<String>): Tier = when {
            PRO_YEARLY_ID in products || products.any { it in OLD_PRO_IDS } -> Tier.PRO
            else -> Tier.FREE
        }

        /** Google Play page where the user can cancel Pro. */
        fun manageUrl(packageName: String) =
            "https://play.google.com/store/account/subscriptions?sku=$PRO_YEARLY_ID&package=$packageName"
    }

    private val client: BillingClient = BillingClient.newBuilder(context.applicationContext)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    private val details = HashMap<String, ProductDetails>()
    private var oneTimePlans: List<ProPlan> = emptyList()
    private var monthlyPlans: List<ProPlan> = emptyList()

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
        queryProducts(BillingClient.ProductType.SUBS, listOf(PRO_YEARLY_ID))
        queryOwned()
    }

    private fun queryProducts(type: String, ids: List<String>) {
        val products = ids.map {
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(it)
                .setProductType(type)
                .build()
        }
        val params = QueryProductDetailsParams.newBuilder().setProductList(products).build()
        client.queryProductDetailsAsync(params) { billingResult, queryResult ->
            if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                val list = queryResult.productDetailsList
                val plans: List<ProPlan>
                synchronized(details) {
                    list.forEach { details[it.productId] = it }
                    if (type == BillingClient.ProductType.SUBS) {
                        monthlyPlans = list.mapNotNull { subscriptionPlanOf(it) }
                    } else {
                        oneTimePlans = list.mapNotNull { oneTimePlanOf(it) }
                    }
                    plans = monthlyPlans + oneTimePlans
                }
                onUpdate(null, plans)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun oneTimePlanOf(d: ProductDetails): ProPlan? {
        val offer = d.oneTimePurchaseOfferDetails ?: return null
        return ProPlan(
            productId = d.productId,
            tier = Tier.PRO,
            price = offer.formattedPrice,
            priceMicros = offer.priceAmountMicros,
            currency = offer.priceCurrencyCode,
            renews = false,
            periodLabel = "one-time",
        )
    }

    private fun subscriptionPlanOf(d: ProductDetails): ProPlan? {
        if (d.productId != PRO_YEARLY_ID) return null
        val offers = d.subscriptionOfferDetails ?: return null
        // The base plan (no special offer) is the plain yearly price
        val offer = offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() ?: return null
        val phase = offer.pricingPhases.pricingPhaseList.lastOrNull() ?: return null
        // A free-trial offer, if Play Console has one and this account can still use it (Play decides)
        val trial = offers.firstOrNull { o ->
            o.offerId != null && o.pricingPhases.pricingPhaseList.firstOrNull()?.priceAmountMicros == 0L
        }
        val trialDays = trial?.pricingPhases?.pricingPhaseList?.firstOrNull()?.billingPeriod?.let(::periodDays) ?: 0
        return ProPlan(
            productId = d.productId,
            tier = Tier.PRO,
            price = phase.formattedPrice,
            priceMicros = phase.priceAmountMicros,
            currency = phase.priceCurrencyCode,
            renews = true,
            periodLabel = when (phase.billingPeriod) {
                "P1M" -> "a month"
                "P1W" -> "a week"
                "P3M" -> "every 3 months"
                "P6M" -> "every 6 months"
                else -> "a year"
            },
            offerToken = if (trial != null && trialDays > 0) trial.offerToken else offer.offerToken,
            trialDays = trialDays,
        )
    }

    /** "P3D" → 3, "P1W" → 7, "P1M" → 30 (ISO-8601 periods used by Google Play). */
    private fun periodDays(period: String): Int {
        val m = Regex("""P(\d+)([DWM])""").matchEntire(period) ?: return 0
        val n = m.groupValues[1].toIntOrNull() ?: return 0
        return when (m.groupValues[2]) {
            "D" -> n
            "W" -> n * 7
            else -> n * 30
        }
    }

    /** Reads one-time purchases and active subscriptions, then reports the plan they give. */
    private fun queryOwned() {
        val inapp = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.INAPP).build()
        client.queryPurchasesAsync(inapp) { r1, oneTime ->
            if (r1.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
            val subs = QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()
            client.queryPurchasesAsync(subs) { r2, monthly ->
                if (r2.responseCode != BillingClient.BillingResponseCode.OK) return@queryPurchasesAsync
                onUpdate(Owned(tierOf(handle(oneTime) + handle(monthly))), null)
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
     * Products from completed, genuine purchases. Pending payments (e.g. UPI not finished yet) give nothing
     * until they complete. Purchases without a valid Google Play signature are ignored. New purchases are
     * acknowledged, otherwise Google refunds them after 3 days.
     */
    private fun handle(purchases: List<Purchase>): Set<String> {
        val owned = HashSet<String>()
        for (p in purchases) {
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (!PurchaseCheck.valid(BuildConfig.PLAY_LICENSE_KEY, p.originalJson, p.signature)) continue
            owned += p.products
            if (!p.isAcknowledged) {
                val ack = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()
                client.acknowledgePurchase(ack) { }
            }
        }
        return owned
    }

    /** Starts Google Play's payment sheet. false = can't buy right now (e.g. app not installed from Google Play). */
    fun buy(activity: Activity, plan: ProPlan): Boolean {
        val d = synchronized(details) { details[plan.productId] } ?: return false
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(d)
            .apply { plan.offerToken?.let { setOfferToken(it) } }
            .build()
        val params = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams)).build()
        return client.launchBillingFlow(activity, params).responseCode == BillingClient.BillingResponseCode.OK
    }
}
