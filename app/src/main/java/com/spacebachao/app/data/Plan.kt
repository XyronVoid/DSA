package com.spacebachao.app.data

import android.content.Context
import com.spacebachao.app.BuildConfig
import com.spacebachao.app.billing.Coupons
import com.spacebachao.app.security.Guard

/** The plan in use right now, worked out the same way everywhere in the app. */
object Plan {
    data class Resolved(val tier: Tier, val coupon: CouponGrant?, val trusted: Boolean)

    /**
     * Paid plan or coupon, whichever is higher. A modified copy of the app runs on the free plan only;
     * test builds use the plan picked in "Preview as".
     */
    fun resolve(context: Context, prefs: Prefs, paidTier: Tier = prefs.paidTier): Resolved {
        val nowMs = System.currentTimeMillis()
        val trusted = Guard.trusted(context)
        // A code removed in an update, or past its end date, no longer counts
        val coupon = if (!trusted) null else prefs.coupons()
            .map { it.copy(until = Coupons.clampUntil(it.hash, it.until)) }
            .filter { it.until > nowMs }
            .maxByOrNull { it.tier }
        val tier = when {
            !trusted -> Tier.FREE
            BuildConfig.DEV_PRO -> prefs.previewTier
            else -> maxOf(paidTier, coupon?.tier ?: Tier.FREE)
        }
        return Resolved(tier, coupon, trusted)
    }
}
