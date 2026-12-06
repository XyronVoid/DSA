package com.priyanshu.gallery.data

import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("gallery", Context.MODE_PRIVATE)

    var columns: Int
        get() = sp.getInt("columns", 4)
        set(v) = sp.edit().putInt("columns", v).apply()

    /** 0 = follow phone, 1 = light, 2 = dark */
    var theme: Int
        get() = sp.getInt("theme", 0)
        set(v) = sp.edit().putInt("theme", v).apply()

    var showHiddenAlbum: Boolean
        get() = sp.getBoolean("show_hidden", true)
        set(v) = sp.edit().putBoolean("show_hidden", v).apply()

    var fingerprint: Boolean
        get() = sp.getBoolean("fingerprint", false)
        set(v) = sp.edit().putBoolean("fingerprint", v).apply()

    var hideTipShown: Boolean
        get() = sp.getBoolean("hide_tip", false)
        set(v) = sp.edit().putBoolean("hide_tip", v).apply()

    var safeNoteDismissed: Boolean
        get() = sp.getBoolean("safe_note", false)
        set(v) = sp.edit().putBoolean("safe_note", v).apply()

    var askedPermission: Boolean
        get() = sp.getBoolean("asked_perm", false)
        set(v) = sp.edit().putBoolean("asked_perm", v).apply()

    var favorites: Set<String>
        get() = sp.getStringSet("favorites", emptySet())?.toSet() ?: emptySet()
        set(v) = sp.edit().putStringSet("favorites", HashSet(v)).apply()

    // ----- Private safe PIN (only a salted hash is stored) -----

    val hasPin: Boolean get() = sp.contains("pin_hash")

    fun setPin(pin: String) {
        val saltBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        sp.edit()
            .putString("pin_salt", salt)
            .putString("pin_hash", hash(salt, pin))
            .putInt("pin_fails", 0)
            .putLong("pin_lock_until", 0L)
            .apply()
    }

    fun checkPin(pin: String): Boolean {
        val salt = sp.getString("pin_salt", null) ?: return false
        val stored = sp.getString("pin_hash", null) ?: return false
        return MessageDigest.isEqual(stored.toByteArray(), hash(salt, pin).toByteArray())
    }

    var pinFails: Int
        get() = sp.getInt("pin_fails", 0)
        set(v) = sp.edit().putInt("pin_fails", v).apply()

    var pinLockUntil: Long
        get() = sp.getLong("pin_lock_until", 0L)
        set(v) = sp.edit().putLong("pin_lock_until", v).apply()

    private fun hash(salt: String, pin: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        var bytes = (salt + ":" + pin).toByteArray()
        repeat(5000) { bytes = md.digest(bytes) }
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
