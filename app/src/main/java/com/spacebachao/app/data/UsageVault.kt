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
    private const val MAGIC = 0x5343_0001 // "SC" v1: usage only
    private const val MAGIC2 = 0x5343_0002 // "SC" v2: usage + space earned with rewarded ads

    /** Free usage and the extra space earned with ads. */
    data class Kept(val used: Long, val bonus: Long)

    /** Saves the current free usage and bonus. Fire and forget. */
    fun save(context: Context, used: Long, bonus: Long) {
        runCatching {
            val data = ByteBuffer.allocate(20).putInt(MAGIC2).putLong(used).putLong(bonus).array()
            val request = StoreBytesData.Builder().setKey(KEY).setBytes(data).build()
            Blockstore.getClient(context.applicationContext).storeBytes(request)
        }
    }

    /** What was saved (zeros if nothing yet), or null if Google Play services couldn't be reached. */
    suspend fun read(context: Context): Kept? = withTimeoutOrNull(8_000L) {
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

    private fun decode(bytes: ByteArray?): Kept {
        if (bytes == null) return Kept(0L, 0L)
        val b = ByteBuffer.wrap(bytes)
        return when {
            bytes.size == 12 && b.int == MAGIC -> Kept(b.long.coerceAtLeast(0L), 0L)
            bytes.size == 20 && b.int == MAGIC2 -> Kept(b.long.coerceAtLeast(0L), b.long.coerceAtLeast(0L))
            else -> Kept(0L, 0L)
        }
    }
}
