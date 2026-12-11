package com.spacebachao.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** One copy of a duplicated photo or video. */
data class DupFile(
    val uri: Uri,
    val id: Long,
    val name: String,
    val size: Long,
    val kind: Kind,
    val dateMs: Long,
    val folder: String?,
)

/** Files that are exactly the same. The first one is the suggested copy to keep (the oldest). */
data class DupGroup(val files: List<DupFile>) {
    val extraBytes: Long get() = files.drop(1).sumOf { it.size }
}

/**
 * Finds exact duplicate photos and videos, fully on the phone: files with the same size are compared by a
 * fingerprint of their bytes (whole file for photos; start + end for big videos). Nothing is changed here.
 */
object Duplicates {

    private const val CHUNK = 1L shl 20 // 1 MB

    suspend fun find(context: Context, onProgress: (Float) -> Unit): List<DupGroup> = withContext(Dispatchers.IO) {
        val all = query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, Kind.IMAGE) +
            query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, Kind.VIDEO)
        // Only files that share a size can be the same
        val sameSize = all.groupBy { it.kind to it.size }.values.filter { it.size >= 2 }
        val total = sameSize.sumOf { it.size }.coerceAtLeast(1)
        var done = 0
        val groups = ArrayList<DupGroup>()
        for (candidates in sameSize) {
            coroutineContext.ensureActive()
            val byPrint = candidates.groupBy { f -> runCatching { fingerprint(context, f) }.getOrNull() }
            for ((print, files) in byPrint) {
                if (print == null || files.size < 2) continue
                val ordered = files.sortedWith(compareBy<DupFile>({ if (it.dateMs > 0) it.dateMs else Long.MAX_VALUE }, { it.id }))
                groups += DupGroup(ordered)
            }
            done += candidates.size
            onProgress(done.toFloat() / total)
        }
        onProgress(1f)
        groups.sortedByDescending { it.extraBytes }
    }

    private fun query(context: Context, collection: Uri, kind: Kind): List<DupFile> {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.RELATIVE_PATH,
        )
        val out = ArrayList<DupFile>()
        runCatching {
            context.contentResolver.query(collection, projection, "${MediaStore.MediaColumns.SIZE} > 0", null, null)?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
                val pathCol = c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                while (c.moveToNext()) {
                    val id = c.getLong(idCol)
                    out += DupFile(
                        uri = ContentUris.withAppendedId(collection, id),
                        id = id,
                        name = c.getString(nameCol) ?: "",
                        size = c.getLong(sizeCol),
                        kind = kind,
                        dateMs = c.getLong(dateCol),
                        folder = if (pathCol >= 0) c.getString(pathCol) else null,
                    )
                }
            }
        }
        return out
    }

    /** SHA-1 of the whole file, or of the first and last 1 MB for files over 8 MB (big videos). */
    private fun fingerprint(context: Context, f: DupFile): String? {
        val md = MessageDigest.getInstance("SHA-1")
        context.contentResolver.openInputStream(f.uri)?.use { input ->
            if (f.size <= 8 * CHUNK) {
                pump(input, md, Long.MAX_VALUE)
            } else {
                pump(input, md, CHUNK)
                skipFully(input, f.size - 2 * CHUNK)
                pump(input, md, CHUNK)
            }
        } ?: return null
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun pump(input: InputStream, md: MessageDigest, limit: Long) {
        val buf = ByteArray(64 * 1024)
        var left = limit
        while (left > 0) {
            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
            if (n <= 0) break
            md.update(buf, 0, n)
            left -= n
        }
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var left = bytes
        while (left > 0) {
            val n = input.skip(left)
            if (n <= 0) {
                if (input.read() < 0) return
                left -= 1
            } else {
                left -= n
            }
        }
    }
}
