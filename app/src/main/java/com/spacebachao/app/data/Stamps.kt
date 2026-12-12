package com.spacebachao.app.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.BaseColumns
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.security.SecureRandom

/**
 * Every compressed photo and video carries a small tag inside the file (XMP "DocumentID"):
 *
 *     sc1:F:<original bytes>:<random>      F = counted on the free plan, P = compressed on Pro
 *
 * The files stay on the phone when the app is uninstalled, so a fresh install finds them again:
 * - the free limit can't be reset by uninstalling and installing again
 * - files that were already compressed are not offered a second time
 *
 * No personal information is in the tag.
 */
object Stamps {
    private const val PREFIX = "sc1"
    private val PATTERN = Regex("""sc1:([FP]):(\d{1,15}):([0-9a-f]{8})""")
    private val random = SecureRandom()

    /** Largest box / tail we read when looking inside a file ourselves. */
    private const val WINDOW = 64 * 1024

    data class Found(val key: String, val counted: Boolean, val originalBytes: Long)

    fun newId(originalBytes: Long, counted: Boolean): String {
        val token = String.format("%08x", random.nextInt())
        return "$PREFIX:${if (counted) "F" else "P"}:$originalBytes:$token"
    }

    /** XMP packet with the tag. Android's media index reads DocumentID into its DOCUMENT_ID column. */
    fun xmp(id: String): String =
        "<?xpacket begin=\"\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>" +
            "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\">" +
            "<rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">" +
            "<rdf:Description rdf:about=\"\"" +
            " xmlns:xmp=\"http://ns.adobe.com/xap/1.0/\"" +
            " xmlns:xmpMM=\"http://ns.adobe.com/xap/1.0/mm/\"" +
            " xmp:CreatorTool=\"Storage Compressor\"" +
            " xmpMM:DocumentID=\"$id\"/>" +
            "</rdf:RDF></x:xmpmeta><?xpacket end=\"w\"?>"

    private fun found(kind: Kind, id: Long, uri: Uri, text: String?): Found? {
        val m = PATTERN.find(text ?: return null) ?: return null
        val bytes = m.groupValues[2].toLongOrNull() ?: return null
        return Found(MediaFile.keyFor(kind, id, uri), m.groupValues[1] == "F", bytes)
    }

    private val COLLECTIONS: List<Pair<Kind, Uri>>
        get() = listOf(
            Kind.IMAGE to MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            Kind.VIDEO to MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        )

    /** Fast: Android's media index has already read the tag (one query, no file is opened). */
    fun fromIndex(context: Context): List<Found> {
        val result = ArrayList<Found>()
        for ((kind, collection) in COLLECTIONS) {
            runCatching {
                context.contentResolver.query(
                    collection,
                    arrayOf(BaseColumns._ID, MediaStore.MediaColumns.DOCUMENT_ID),
                    "${MediaStore.MediaColumns.DOCUMENT_ID} LIKE ?",
                    arrayOf("$PREFIX:%"),
                    null,
                )?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        val f = found(kind, id, ContentUris.withAppendedId(collection, id), c.getString(1))
                        if (f != null) result += f
                    }
                }
            }
        }
        return result
    }

    /**
     * Slow fallback for phones whose media index doesn't read the tag: looks inside the files
     * (first and last 64 KB of photos, top-level boxes of videos). Stops at [deadlineMs].
     */
    fun fromFiles(context: Context, deadlineMs: Long): List<Found> {
        val result = ArrayList<Found>()
        for ((kind, collection) in COLLECTIONS) {
            val (selection, args) = when (kind) {
                Kind.IMAGE -> "${MediaStore.MediaColumns.MIME_TYPE} IN (?,?,?)" to
                    arrayOf("image/jpeg", "image/heic", "image/heif")
                else -> "${MediaStore.MediaColumns.MIME_TYPE} = ?" to arrayOf("video/mp4")
            }
            val ids = ArrayList<Long>()
            runCatching {
                context.contentResolver.query(collection, arrayOf(BaseColumns._ID), selection, args, null)
                    ?.use { c -> while (c.moveToNext()) ids += c.getLong(0) }
            }
            for (id in ids) {
                if (System.currentTimeMillis() > deadlineMs) return result
                val uri = ContentUris.withAppendedId(collection, id)
                val text = runCatching { readTag(context, uri, kind) }.getOrNull()
                val f = found(kind, id, uri, text)
                if (f != null) result += f
            }
        }
        return result
    }

    private fun readTag(context: Context, uri: Uri, kind: Kind): String? {
        val pfd = context.contentResolver.openFileDescriptor(uri, "r") ?: return null
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { stream ->
            val ch = stream.channel
            val len = ch.size()
            if (kind == Kind.VIDEO) return mp4Tag(ch, len)
            val head = readAt(ch, 0, minOf(len, WINDOW.toLong()).toInt())
            match(head)?.let { return it }
            if (len > WINDOW) {
                val start = maxOf(WINDOW.toLong(), len - WINDOW)
                return match(readAt(ch, start, (len - start).toInt()))
            }
            return null
        }
    }

    /** Walks the MP4's top-level boxes; the tag is in a small "uuid" (XMP) box. */
    private fun mp4Tag(ch: FileChannel, len: Long): String? {
        var pos = 0L
        var boxes = 0
        while (pos + 8 <= len && boxes++ < 64) {
            val hdr = ByteBuffer.wrap(readAt(ch, pos, minOf(16L, len - pos).toInt()))
            if (hdr.remaining() < 8) return null
            var size = hdr.int.toLong() and 0xFFFFFFFFL
            val type = hdr.int
            var headerLen = 8
            if (size == 1L) {
                if (hdr.remaining() < 8) return null
                size = hdr.long
                headerLen = 16
            } else if (size == 0L) {
                size = len - pos
            }
            if (size < headerLen) return null
            if (type == UUID_BOX && size - headerLen <= WINDOW) {
                match(readAt(ch, pos + headerLen, (size - headerLen).toInt()))?.let { return it }
            }
            pos += size
        }
        return null
    }

    private const val UUID_BOX = 0x75756964 // "uuid"

    private fun match(bytes: ByteArray): String? =
        PATTERN.find(String(bytes, Charsets.ISO_8859_1))?.value

    private fun readAt(ch: FileChannel, position: Long, count: Int): ByteArray {
        if (count <= 0) return ByteArray(0)
        val buf = ByteBuffer.allocate(count)
        var p = position
        while (buf.hasRemaining()) {
            val n = ch.read(buf, p)
            if (n <= 0) break
            p += n
        }
        return buf.array().copyOf(buf.position())
    }
}
