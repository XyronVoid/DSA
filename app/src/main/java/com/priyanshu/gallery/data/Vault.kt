package com.priyanshu.gallery.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import android.util.Size
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Private safe. Hidden photos/videos are moved into this app's private storage
 * (no other app, file manager or gallery can see them) and listed in index.json.
 */
class Vault(private val context: Context) {

    private val root = File(context.filesDir, "vault")
    private val filesDir = File(root, "files")
    private val thumbsDir = File(root, "thumbs")
    private val indexFile = File(root, "index.json")
    private val lock = Any()
    private var entries: MutableList<HiddenItem> = mutableListOf()
    private var loaded = false

    init {
        filesDir.mkdirs()
        thumbsDir.mkdirs()
        // Keeps the safe out of any media scan, just in case.
        File(root, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }
    }

    fun file(item: HiddenItem) = File(filesDir, item.fileName)
    fun thumb(item: HiddenItem) = File(thumbsDir, item.id + ".jpg")
    fun freeBytes(): Long = filesDir.usableSpace

    /** Visible (finished) items, newest first. Also finishes any hide that was interrupted. */
    fun load(): List<HiddenItem> = synchronized(lock) {
        if (!loaded) {
            entries = readIndex().toMutableList()
            loaded = true
            recoverPending()
        }
        visible()
    }

    private fun visible() = entries.filter { !it.pending }.sortedByDescending { it.date }

    /** Step 1 of hiding: copy the item into the safe (original untouched). */
    fun stage(m: Media): HiddenItem? {
        val id = UUID.randomUUID().toString()
        val ext = m.name.substringAfterLast('.', "").lowercase().takeIf { it.isNotBlank() && it.length <= 5 }
            ?: if (m.isVideo) "mp4" else "jpg"
        val fileName = "$id.$ext"
        val dst = File(filesDir, fileName)
        try {
            val input = context.contentResolver.openInputStream(m.uri) ?: return null
            input.use { inp -> FileOutputStream(dst).use { out -> inp.copyTo(out, 1 shl 17) } }
            if (m.size > 0 && dst.length() != m.size) {
                dst.delete(); return null
            }
        } catch (e: Exception) {
            dst.delete(); return null
        }
        // Small preview for the safe's grid
        try {
            val bmp = context.contentResolver.loadThumbnail(m.uri, Size(480, 480), null)
            FileOutputStream(File(thumbsDir, "$id.jpg")).use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
            bmp.recycle()
        } catch (_: Exception) {
        }
        val item = HiddenItem(
            id = id, fileName = fileName, name = m.name, mime = m.mime, isVideo = m.isVideo,
            date = m.date, size = dst.length(), width = m.width, height = m.height,
            duration = m.duration, relativePath = m.relativePath, hiddenAt = System.currentTimeMillis(),
            sourceUri = m.uri.toString(), pending = true,
        )
        synchronized(lock) {
            ensureLoaded()
            entries.add(item)
            writeIndex()
        }
        return item
    }

    /** Step 2a: Android removed the originals, so the safe copies become the real ones. */
    fun commit(ids: Collection<String>): List<HiddenItem> = synchronized(lock) {
        ensureLoaded()
        val set = ids.toSet()
        entries = entries.map { if (it.id in set) it.copy(pending = false) else it }.toMutableList()
        writeIndex()
        visible()
    }

    /** Step 2b: user said no, so throw the copies away. */
    fun discard(ids: Collection<String>): List<HiddenItem> = synchronized(lock) {
        ensureLoaded()
        val set = ids.toSet()
        entries.filter { it.id in set }.forEach { deleteFiles(it) }
        entries.removeAll { it.id in set }
        writeIndex()
        visible()
    }

    /** Put an item back in the gallery. Returns true if it worked. */
    fun unhide(item: HiddenItem): Boolean {
        val src = file(item)
        if (!src.exists()) return false
        val collection: Uri = if (item.isVideo)
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val fallback = if (item.isVideo) "Movies/Unhidden/" else "Pictures/Unhidden/"
        val original = item.relativePath.ifBlank { fallback }

        fun insert(path: String): Uri? = try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.name.ifBlank { item.fileName })
                put(MediaStore.MediaColumns.MIME_TYPE, item.mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, path)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
                if (item.date > 0) put(MediaStore.MediaColumns.DATE_TAKEN, item.date)
            }
            context.contentResolver.insert(collection, values)
        } catch (e: Exception) {
            null
        }

        val uri = insert(original) ?: insert(fallback) ?: return false
        return try {
            val out = context.contentResolver.openOutputStream(uri) ?: throw IllegalStateException()
            out.use { o -> src.inputStream().use { it.copyTo(o, 1 shl 17) } }
            context.contentResolver.update(
                uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null
            )
            synchronized(lock) {
                ensureLoaded()
                entries.removeAll { it.id == item.id }
                writeIndex()
            }
            deleteFiles(item)
            true
        } catch (e: Exception) {
            runCatching { context.contentResolver.delete(uri, null, null) }
            false
        }
    }

    fun deleteForever(items: Collection<HiddenItem>): List<HiddenItem> = synchronized(lock) {
        ensureLoaded()
        val set = items.map { it.id }.toSet()
        entries.filter { it.id in set }.forEach { deleteFiles(it) }
        entries.removeAll { it.id in set }
        writeIndex()
        visible()
    }

    // ----- internals -----

    private fun ensureLoaded() {
        if (!loaded) {
            entries = readIndex().toMutableList()
            loaded = true
        }
    }

    /** A hide was interrupted (app closed while Android was asking). Never lose a photo. */
    private fun recoverPending() {
        val pending = entries.filter { it.pending }
        if (pending.isEmpty()) return
        val keep = mutableSetOf<String>()
        val drop = mutableSetOf<String>()
        for (p in pending) {
            val stillInGallery = MediaRepo.exists(context, Uri.parse(p.sourceUri))
            if (stillInGallery) drop += p.id else keep += p.id
        }
        entries.filter { it.id in drop }.forEach { deleteFiles(it) }
        entries = entries.filter { it.id !in drop }
            .map { if (it.id in keep) it.copy(pending = false) else it }
            .toMutableList()
        writeIndex()
    }

    private fun deleteFiles(item: HiddenItem) {
        file(item).delete()
        thumb(item).delete()
    }

    private fun readIndex(): List<HiddenItem> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val arr = JSONArray(indexFile.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                runCatching {
                    HiddenItem(
                        id = o.getString("id"),
                        fileName = o.getString("file"),
                        name = o.optString("name"),
                        mime = o.optString("mime", "image/*"),
                        isVideo = o.optBoolean("video"),
                        date = o.optLong("date"),
                        size = o.optLong("size"),
                        width = o.optInt("w"),
                        height = o.optInt("h"),
                        duration = o.optLong("dur"),
                        relativePath = o.optString("path"),
                        hiddenAt = o.optLong("hiddenAt"),
                        sourceUri = o.optString("src"),
                        pending = o.optBoolean("pending"),
                    )
                }.getOrNull()
            }
        } catch (e: Exception) {
            // Keep a copy of a damaged index rather than overwrite it.
            runCatching { indexFile.copyTo(File(root, "index.broken.json"), overwrite = true) }
            emptyList()
        }
    }

    private fun writeIndex() {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(JSONObject().apply {
                put("id", e.id); put("file", e.fileName); put("name", e.name); put("mime", e.mime)
                put("video", e.isVideo); put("date", e.date); put("size", e.size)
                put("w", e.width); put("h", e.height); put("dur", e.duration)
                put("path", e.relativePath); put("hiddenAt", e.hiddenAt)
                put("src", e.sourceUri); put("pending", e.pending)
            })
        }
        val tmp = File(root, "index.json.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(arr.toString())
            tmp.delete()
        }
    }
}
