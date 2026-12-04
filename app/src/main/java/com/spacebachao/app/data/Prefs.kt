package com.spacebachao.app.data

import android.content.Context
import java.time.YearMonth

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mode: Mode
        get() = runCatching { Mode.valueOf(sp.getString("mode", null) ?: Mode.REPLACE.name) }
            .getOrDefault(Mode.REPLACE)
        set(value) = sp.edit().putString("mode", value.name).apply()

    var quality: Quality
        get() = runCatching { Quality.valueOf(sp.getString("quality", null) ?: Quality.BALANCED.name) }
            .getOrDefault(Quality.BALANCED)
        set(value) = sp.edit().putString("quality", value.name).apply()

    /** 0 = Bin off (replace directly). */
    var binDays: Int
        get() = sp.getInt("binDays", 7)
        set(value) = sp.edit().putInt("binDays", value).apply()

    /** Photos are saved as HEIC (same quality, smaller). false = keep JPEG. */
    var heic: Boolean
        get() = sp.getBoolean("heic", true)
        set(value) = sp.edit().putBoolean("heic", value).apply()

    /** Last known paid plan, so it keeps working if Play is briefly unreachable. */
    var paidTier: Tier
        get() = runCatching { Tier.valueOf(sp.getString("paidTier", null) ?: Tier.FREE.name) }.getOrDefault(Tier.FREE)
        set(value) = sp.edit().putString("paidTier", value.name).apply()

    /** Developer build only: which plan the app behaves like. */
    var previewTier: Tier
        get() = runCatching { Tier.valueOf(sp.getString("previewTier", null) ?: Tier.PRO_PLUS.name) }
            .getOrDefault(Tier.PRO_PLUS)
        set(value) = sp.edit().putString("previewTier", value.name).apply()

    /** Coupons redeemed on this phone. */
    fun coupons(): List<CouponGrant> = (sp.getStringSet("coupons", emptySet()) ?: emptySet()).mapNotNull { line ->
        val parts = line.split('|')
        // "hash|PLAN|until", or "hash|until" from version 1.8 (all codes were Pro+)
        val tier = if (parts.size == 2) Tier.PRO_PLUS
        else runCatching { Tier.valueOf(parts.getOrNull(1) ?: "") }.getOrNull() ?: return@mapNotNull null
        if (parts.size !in 2..3) return@mapNotNull null
        val until = parts.last().toLongOrNull() ?: return@mapNotNull null
        CouponGrant(parts[0], tier, until)
    }

    fun addCoupon(grant: CouponGrant) {
        val set = HashSet(sp.getStringSet("coupons", emptySet()) ?: emptySet())
        set.add("${grant.hash}|${grant.tier.name}|${grant.until}")
        sp.edit().putStringSet("coupons", set).apply()
    }

    /** Total bytes saved since install. */
    var totalSaved: Long
        get() = sp.getLong("totalSaved", 0L)
        set(value) = sp.edit().putLong("totalSaved", value).apply()

    // ---------- Files already handled ----------

    /** Every file that was compressed or checked (never offered again). */
    @Synchronized
    fun processed(): MutableSet<String> = HashSet(sp.getStringSet("processed", emptySet()) ?: emptySet())

    /** Only files that were actually compressed. */
    @Synchronized
    fun saved(): MutableSet<String> = HashSet(sp.getStringSet("saved", emptySet()) ?: emptySet())

    @Synchronized
    fun markProcessed(keys: Collection<String>) = addTo("processed", keys)

    @Synchronized
    fun markSaved(keys: Collection<String>) {
        addTo("processed", keys)
        addTo("saved", keys)
    }

    @Synchronized
    fun unmark(key: String) {
        for (name in arrayOf("processed", "saved")) {
            val set = HashSet(sp.getStringSet(name, emptySet()) ?: emptySet())
            if (set.remove(key)) sp.edit().putStringSet(name, set).apply()
        }
    }

    private fun addTo(name: String, keys: Collection<String>) {
        if (keys.isEmpty()) return
        val set = HashSet(sp.getStringSet(name, emptySet()) ?: emptySet())
        set.addAll(keys)
        sp.edit().putStringSet(name, set).apply()
    }

    /** Original size of all files compressed on the free plan (limit: 1 GB, or 6 GB with the trial). */
    var freeUsed: Long
        get() = sp.getLong("freeUsed", 0L)
        set(value) = sp.edit().putLong("freeUsed", value).apply()

    /** Original size of files compressed on Pro in the current calendar month (limit: 50 GB). */
    var monthUsed: Long
        get() = if (sp.getString("monthKey", null) == thisMonth()) sp.getLong("monthUsed", 0L) else 0L
        set(value) = sp.edit().putString("monthKey", thisMonth()).putLong("monthUsed", value).apply()

    /** Usage counted against this plan's limit. */
    fun usedFor(tier: Tier): Long = when (tier) {
        Tier.FREE, Tier.TRIAL -> freeUsed
        Tier.PRO -> monthUsed
        Tier.PRO_PLUS -> 0L
    }

    fun addUsed(tier: Tier, bytes: Long) {
        when (tier) {
            Tier.FREE, Tier.TRIAL -> freeUsed = (freeUsed + bytes).coerceAtLeast(0)
            Tier.PRO -> monthUsed = (monthUsed + bytes).coerceAtLeast(0)
            Tier.PRO_PLUS -> Unit
        }
    }

    private fun thisMonth(): String = YearMonth.now().toString()
}
