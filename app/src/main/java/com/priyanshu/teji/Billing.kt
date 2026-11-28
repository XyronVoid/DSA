package com.priyanshu.teji

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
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
import org.json.JSONArray
import org.json.JSONObject

/**
 * Google Play subscriptions for Teji.
 *
 * Products (create these in Play Console → Monetize → Subscriptions):
 *   teji_pro       base plans: monthly, yearly
 *   teji_pro_plus  base plans: monthly, yearly
 * A free-trial offer on a base plan is picked up automatically.
 */
class Billing(private val activity: Activity, private val emit: (JSONObject) -> Unit) : PurchasesUpdatedListener {

    companion object {
        const val PRO = "teji_pro"
        const val PRO_PLUS = "teji_pro_plus"
        private const val PREFS = "teji_plan"

        /** Last known plan, so the app opens unlocked even before Google Play answers. */
        fun cachedPlan(ctx: Context): String =
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("plan", "free") ?: "free"
    }

    private val ctx: Context = activity.applicationContext
    private val debug = (ctx.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    private val details = HashMap<String, ProductDetails>()
    @Volatile private var offersJson: String = JSONObject().put("ready", false).toString()
    @Volatile private var activeToken: String? = null
    @Volatile private var activeProduct: String? = null
    @Volatile private var ready = false
    @Volatile private var connecting = false

    private val client: BillingClient = BillingClient.newBuilder(ctx)
        .setListener(this)
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .build()

    fun isDebug() = debug

    /** Debug builds (sideloaded test APKs) have every feature unlocked. */
    fun plan(): String = if (debug) "max" else cachedPlan(ctx)

    fun offers(): String = offersJson

    fun start() {
        if (client.isReady) {
            refresh(false)
            return
        }
        if (connecting) return
        connecting = true
        try {
            client.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(result: BillingResult) {
                    connecting = false
                    if (result.responseCode == BillingClient.BillingResponseCode.OK) {
                        ready = true
                        loadOffers()
                        refresh(false)
                    }
                }

                override fun onBillingServiceDisconnected() {
                    ready = false
                    connecting = false
                }
            })
        } catch (e: Exception) {
            connecting = false
            // Google Play is not available on this device
        }
    }

    fun end() {
        try {
            client.endConnection()
        } catch (e: Exception) {
        }
    }

    private fun loadOffers() {
        val products = listOf(PRO, PRO_PLUS).map {
            QueryProductDetailsParams.Product.newBuilder().setProductId(it).setProductType(BillingClient.ProductType.SUBS).build()
        }
        client.queryProductDetailsAsync(QueryProductDetailsParams.newBuilder().setProductList(products).build()) { result, res ->
            if (result.responseCode != BillingClient.BillingResponseCode.OK) return@queryProductDetailsAsync
            val items = JSONArray()
            for (pd in res.productDetailsList) {
                details[pd.productId] = pd
                val offers = pd.subscriptionOfferDetails ?: continue
                for (base in offers.map { it.basePlanId }.distinct()) {
                    val pick = pickOffer(offers.filter { it.basePlanId == base }) ?: continue
                    val phases = pick.pricingPhases.pricingPhaseList
                    val full = phases.lastOrNull() ?: continue
                    val trial = phases.firstOrNull { it.priceAmountMicros == 0L }
                    items.put(
                        JSONObject()
                            .put("product", pd.productId)
                            .put("base", base)
                            .put("price", full.formattedPrice)
                            .put("micros", full.priceAmountMicros)
                            .put("period", full.billingPeriod)
                            .put("trial", trial?.billingPeriod ?: JSONObject.NULL)
                    )
                }
            }
            offersJson = JSONObject().put("ready", true).put("items", items).toString()
            emit(JSONObject().put("type", "offers"))
        }
    }

    /** Prefer a special offer (free trial or intro price) the user is eligible for, else the base plan. */
    private fun pickOffer(list: List<ProductDetails.SubscriptionOfferDetails>): ProductDetails.SubscriptionOfferDetails? =
        list.firstOrNull { it.offerId != null } ?: list.firstOrNull()

    fun buy(product: String, base: String) {
        if (!ready || !client.isReady) {
            start()
            emit(JSONObject().put("type", "error").put("msg", "Connecting to Google Play. Try again in a moment."))
            return
        }
        val pd = details[product]
        val offer = pd?.subscriptionOfferDetails?.filter { it.basePlanId == base }?.let { pickOffer(it) }
        if (pd == null || offer == null) {
            emit(JSONObject().put("type", "error").put("msg", "This plan is not available yet. Please try again later."))
            return
        }
        val builder = BillingFlowParams.newBuilder().setProductDetailsParamsList(
            listOf(BillingFlowParams.ProductDetailsParams.newBuilder().setProductDetails(pd).setOfferToken(offer.offerToken).build())
        )
        val old = activeToken
        if (old != null && activeProduct != null) {
            // switching between Pro and Pro+, or monthly and yearly
            builder.setSubscriptionUpdateParams(
                BillingFlowParams.SubscriptionUpdateParams.newBuilder()
                    .setOldPurchaseToken(old)
                    .setSubscriptionReplacementMode(BillingFlowParams.SubscriptionUpdateParams.ReplacementMode.WITH_TIME_PRORATION)
                    .build()
            )
        }
        activity.runOnUiThread {
            val r = client.launchBillingFlow(activity, builder.build())
            if (r.responseCode != BillingClient.BillingResponseCode.OK && r.responseCode != BillingClient.BillingResponseCode.USER_CANCELED) {
                emit(JSONObject().put("type", "error").put("msg", "Google Play could not start the purchase (${r.responseCode})."))
            }
        }
    }

    /** Re-reads the active subscriptions from Google Play. */
    fun refresh(announce: Boolean) {
        if (!client.isReady) {
            start()
            return
        }
        client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(BillingClient.ProductType.SUBS).build()) { result, purchases ->
            if (result.responseCode == BillingClient.BillingResponseCode.OK) apply(purchases, announce)
        }
    }

    override fun onPurchasesUpdated(result: BillingResult, purchases: MutableList<Purchase>?) {
        when (result.responseCode) {
            BillingClient.BillingResponseCode.OK -> refresh(false)
            BillingClient.BillingResponseCode.USER_CANCELED -> {}
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> refresh(true)
            else -> emit(JSONObject().put("type", "error").put("msg", "The purchase did not go through (${result.responseCode})."))
        }
    }

    private fun apply(purchases: List<Purchase>, announce: Boolean) {
        var plan = "free"
        var token: String? = null
        var product: String? = null
        var pending = false
        for (p in purchases) {
            if (p.purchaseState == Purchase.PurchaseState.PENDING) {
                pending = true
                continue
            }
            if (p.purchaseState != Purchase.PurchaseState.PURCHASED) continue
            if (!p.isAcknowledged) {
                client.acknowledgePurchase(AcknowledgePurchaseParams.newBuilder().setPurchaseToken(p.purchaseToken).build()) { }
            }
            val prods = p.products
            if (PRO_PLUS in prods) {
                plan = "max"; token = p.purchaseToken; product = PRO_PLUS
            } else if (PRO in prods && plan != "max") {
                plan = "pro"; token = p.purchaseToken; product = PRO
            }
        }
        activeToken = token
        activeProduct = product
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("plan", plan).apply()
        if (pending && plan == "free") emit(JSONObject().put("type", "pending"))
        emit(JSONObject().put("type", "plan").put("plan", plan()).put("restored", announce))
    }

    fun manage(product: String) {
        val url = if (product.isEmpty()) "https://play.google.com/store/account/subscriptions"
        else "https://play.google.com/store/account/subscriptions?sku=$product&package=${ctx.packageName}"
        try {
            activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
        }
    }
}
