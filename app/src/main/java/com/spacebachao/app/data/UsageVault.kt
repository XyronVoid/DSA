package com.spacebachao.app.data

import android.content.Context
import com.google.android.gms.auth.blockstore.Blockstore
import com.google.android.gms.auth.blockstore.RetrieveBytesRequest
import com.google.android.gms.auth.blockstore.StoreBytesData
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import kotlin.coroutines.resume

/**
 * Free-plan usage kept by Google Play services (Block Store) on this phone. Unlike the app's own
 * settings, it stays when the app is uninstalled and installed again (with Google backup on, which
 * is the default). It never leaves the phone: cloud backup is not turned on.
 */
object UsageVault {
    private const val KEY = "sc_free_used_v1"
    private const val MAGIC = 0x5343_0001 // "SC" v1

    /** Saves the current free usage. Fire and forget. */
    fun save(context: Context, bytes: Long) {
        runCatching {
            val data = ByteBuffer.allocate(12).putInt(MAGIC).putLong(bytes).array()
            val request = StoreBytesData.Builder().setKey(KEY).setBytes(data).build()
            Blockstore.getClient(context.applicationContext).storeBytes(request)
        }
    }

    /** Saved usage, 0 if nothing was saved yet, or null if Google Play services couldn't be reached. */
    suspend fun read(context: Context): Long? = withTimeoutOrNull(8_000L) {
        suspendCancellableCoroutine { cont ->
            try {
                val request = RetrieveBytesRequest.Builder().setKeys(listOf(KEY)).build()
                Blockstore.getClient(context.applicationContext).retrieveBytes(request)
                    .addOnSuccessListener { response ->
                        val bytes = response.blockstoreDataMap[KEY]?.bytes
                        if (cont.isActive) cont.resume(decode(bytes))
                    }
                    .addOnFailureListener { if (cont.isActive) cont.resume(null) }
            } catch (e: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun decode(bytes: ByteArray?): Long {
        if (bytes == null || bytes.size != 12) return 0L
        val b = ByteBuffer.wrap(bytes)
        if (b.int != MAGIC) return 0L
        return b.long.coerceAtLeast(0L)
    }
}
