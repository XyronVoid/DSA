package com.spacebachao.app.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore

/**
 * What fills the phone, for the storage card. Everything is read on the phone; nothing is sent anywhere.
 * Apps can't be separated without the "Usage access" permission (not used), so they are in "Apps & other".
 */
data class StorageBreakdown(
    /** Phone size as sold (e.g. 128 GB), like Android's Settings shows it. */
    val total: Long,
    val free: Long,
    val photos: Long,
    val videos: Long,
    /** Android itself (the system part of the storage chip). */
    val system: Long,
    /** Photos and videos in the gallery's trash (counted inside [other]). */
    val trash: Long,
    /** Apps, their data, music, documents, downloads, temporary files and the gallery's trash. */
    val other: Long,
) {
    val used: Long get() = (total - free).coerceAtLeast(0)
}

object StorageInfo {

    /** The phone-wide numbers (slow to read). Photos and videos are added later by [compose]. */
    data class Raw(val total: Long, val free: Long, val system: Long, val trash: Long)

    fun readRaw(context: Context): Raw {
        val stat = StatFs(Environment.getDataDirectory().path)
        val ssm = context.getSystemService(StorageStatsManager::class.java)
        val total = runCatching { ssm?.getTotalBytes(StorageManager.UUID_DEFAULT) }.getOrNull()
            ?.takeIf { it > 0 } ?: stat.totalBytes
        val free = (runCatching { ssm?.getFreeBytes(StorageManager.UUID_DEFAULT) }.getOrNull()
            ?.takeIf { it > 0 } ?: stat.availableBytes).coerceIn(0L, total)
        // The part of the chip that isn't the user's data partition holds Android itself
        val system = (total - stat.totalBytes).coerceIn(0L, total - free)
        return Raw(total, free, system, trashBytes(context))
    }

    /** Splits the used space into groups, with the latest photo and video totals. */
    fun compose(raw: Raw, photos: Long, videos: Long): StorageBreakdown {
        val used = raw.total - raw.free
        val p = photos.coerceIn(0L, used)
        val v = videos.coerceIn(0L, used - p)
        val s = raw.system.coerceIn(0L, used - p - v)
        val other = (used - p - v - s).coerceAtLeast(0)
        return StorageBreakdown(
            total = raw.total,
            free = raw.free,
            photos = p,
            videos = v,
            system = s,
            trash = raw.trash.coerceAtMost(other),
            other = other,
        )
    }

    /** Photos and videos waiting in the gallery's trash (Android 11+). */
    private fun trashBytes(context: Context): Long {
        if (Build.VERSION.SDK_INT < 30) return 0L
        var sum = 0L
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY) }
        for (uri in listOf(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)) {
            runCatching {
                context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.SIZE), args, null)?.use { c ->
                    while (c.moveToNext()) sum += c.getLong(0)
                }
            }
        }
        return sum
    }
}
