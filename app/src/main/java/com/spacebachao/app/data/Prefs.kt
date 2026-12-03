package com.spacebachao.app.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val quota = context.getSharedPreferences("quota", Context.MODE_PRIVATE)

    init {
        // Versions before 1.8 kept the free usage with the other settings
        if (!quota.contains("freeUsed") && sp.contains("freeUsed")) {
            quota.edit().putLong("freeUsed", sp.getLong("freeUsed", 0L)).commit()
        }
    }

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

    /** Developer build only: true = no limit, false = behave like a normal user. */
    var previewUnlimited: Boolean
        get() = sp.getBoolean("previewUnlimited", true)
        set(value) = sp.edit().putBoolean("previewUnlimited", value).apply()

    /** Coupons redeemed on this phone. (Older versions stored "hash|PLAN|until", newer "hash|until".) */
    fun coupons(): List<CouponGrant> = (sp.getStringSet("coupons", emptySet()) ?: emptySet()).mapNotNull { line ->
        val parts = line.split('|')
        if (parts.size < 2) return@mapNotNull null
        val until = parts.last().toLongOrNull() ?: return@mapNotNull null
        CouponGrant(parts[0], until)
    }

    fun addCoupon(grant: CouponGrant) {
        val set = HashSet(sp.getStringSet("coupons", emptySet()) ?: emptySet())
        set.add("${grant.hash}|${grant.until}")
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

    // ----- Free space and bought space -----
    // Kept in their own small file ("quota"), which Android backup may restore after a reinstall.
    // Nothing else of the app is backed up.

    /** Original size of files compressed with the free 5 GB. */
    var freeUsed: Long
        get() = quota.getLong("freeUsed", 0L)
        private set(value) {
            quota.edit().putLong("freeUsed", value).commit()
        }

    /** Bought space left, in bytes (original size of files). */
    var credits: Long
        get() = quota.getLong("credits", 0L)
        private set(value) {
            quota.edit().putLong("credits", value).commit()
        }

    val freeLeft: Long get() = (FREE_LIMIT_BYTES - freeUsed).coerceAtLeast(0)

    /** How much of a file's size came from the free space and how much from bought space. */
    data class Spend(val free: Long, val bought: Long) {
        companion object {
            val NONE = Spend(0, 0)
        }
    }

    /** Uses free space first, then bought space. */
    @Synchronized
    fun spend(bytes: Long): Spend {
        val fromFree = minOf(bytes, freeLeft)
        val fromBought = minOf(bytes - fromFree, credits)
        if (fromFree > 0) freeUsed += fromFree
        if (fromBought > 0) credits -= fromBought
        return Spend(fromFree, fromBought)
    }

    /** Gives back space for a file that was put back as it was. */
    @Synchronized
    fun refund(s: Spend) {
        if (s.free > 0) freeUsed = (freeUsed - s.free).coerceAtLeast(0)
        if (s.bought > 0) credits += s.bought
    }

    /** Adds bought space once per Google Play purchase. false = this purchase was already added. */
    @Synchronized
    fun addCredits(bytes: Long, purchaseToken: String): Boolean {
        val done = quota.getStringSet("tokens", emptySet()) ?: emptySet()
        if (purchaseToken in done) return false
        val newDone = HashSet(done).apply { add(purchaseToken) }
        quota.edit()
            .putLong("credits", credits + bytes)
            .putStringSet("tokens", newDone)
            .commit()
        return true
    }
}
