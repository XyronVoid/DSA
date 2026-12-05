package com.spacebachao.app.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyStore
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Seals saved values (paid plan, coupons) with a key kept in the phone's secure hardware (Android Keystore).
 * The key can't be read out of the phone, so editing the saved settings file by hand breaks the seal and the
 * edited value is ignored. If the Keystore isn't working on a phone, values are accepted as they are.
 */
internal object Seal {
    private const val ALIAS = "sc_state_seal_v1"

    private fun key(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            .apply { init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN).build()) }
            .generateKey()
    }.getOrNull()

    /** null = Keystore not available on this phone. */
    fun of(value: String): String? = runCatching {
        val k = key() ?: return null
        val mac = Mac.getInstance("HmacSHA256").apply { init(k) }
        Base64.encodeToString(mac.doFinal(("sc|$value").toByteArray()), Base64.NO_WRAP)
    }.getOrNull()

    /** true when the seal matches, or when the Keystore can't be used on this phone. */
    fun matches(value: String, seal: String?): Boolean {
        val expected = of(value) ?: return true
        return seal != null && java.security.MessageDigest.isEqual(expected.toByteArray(), seal.toByteArray())
    }
}

/**
 * Checks that a purchase really comes from Google Play: Play signs every purchase with the app's own key,
 * and the public half of that key (Play Console > Monetization setup > Licensing) is built into the app.
 * Fake "purchases" made by patching tools don't have a valid signature.
 */
internal object PurchaseCheck {
    fun valid(publicKeyBase64: String, signedData: String, signature: String): Boolean {
        if (publicKeyBase64.isBlank()) return true // key not set yet: Google Play still verifies payments itself
        if (signature.isBlank()) return false
        return runCatching {
            val keyBytes = Base64.decode(publicKeyBase64, Base64.DEFAULT)
            val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
            val sig = Signature.getInstance("SHA1withRSA").apply {
                initVerify(key)
                update(signedData.toByteArray())
            }
            sig.verify(Base64.decode(signature, Base64.DEFAULT))
        }.getOrDefault(false)
    }
}
