package com.priyanshu.gallery.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore

object MediaRepo {

    private val projection = arrayOf(
        MediaStore.Files.FileColumns._ID,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_MODIFIED,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DATE_EXPIRES,
        MediaStore.MediaColumns.VOLUME_NAME,
    )

    /** All photos + videos, newest first. [trashed] = only items in Android's "Recently deleted". */
    fun query(context: Context, trashed: Boolean = false): List<Media> {
        val uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val args = Bundle().apply {
            putString(
                ContentResolver.QUERY_ARG_SQL_SELECTION,
                "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (?, ?)"
            )
            putStringArray(
                ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString(),
                )
            )
            putString(
                ContentResolver.QUERY_ARG_SQL_SORT_ORDER,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )
            if (trashed) putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val out = ArrayList<Media>(4096)
        context.contentResolver.query(uri, projection, args, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iMod = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val iW = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val iDur = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val iBucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iExp = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)
            val iVol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.VOLUME_NAME)

            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val isVideo = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                val volume = c.getString(iVol) ?: MediaStore.VOLUME_EXTERNAL_PRIMARY
                val base: Uri = if (isVideo) MediaStore.Video.Media.getContentUri(volume)
                else MediaStore.Images.Media.getContentUri(volume)
                val taken = if (c.isNull(iTaken)) 0L else c.getLong(iTaken)
                val date = when {
                    taken > 0 -> taken
                    !c.isNull(iMod) && c.getLong(iMod) > 0 -> c.getLong(iMod) * 1000L
                    else -> c.getLong(iAdded) * 1000L
                }
                val name = c.getString(iName) ?: ""
                val mime = c.getString(iMime) ?: if (isVideo) "video/*" else "image/*"
                out += Media(
                    id = id,
                    uri = ContentUris.withAppendedId(base, id),
                    name = name,
                    mime = mime,
                    isVideo = isVideo,
                    date = date,
                    size = c.getLong(iSize),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                    duration = if (c.isNull(iDur)) 0L else c.getLong(iDur),
                    bucketId = c.getLong(iBucket),
                    bucketName = c.getString(iBucketName) ?: "Other",
                    relativePath = c.getString(iPath) ?: "",
                    expiresAt = if (c.isNull(iExp)) 0L else c.getLong(iExp) * 1000L,
                )
            }
        }
        out.sortByDescending { it.date }
        return out
    }

    /** Group into albums: Camera first, then Screenshots, then by most recent photo. */
    fun albums(items: List<Media>): List<Album> {
        val groups = LinkedHashMap<Long, MutableList<Media>>()
        for (m in items) groups.getOrPut(m.bucketId) { ArrayList() }.add(m)
        val albums = groups.map { (id, list) ->
            val first = list.first()
            Album(id = id, name = first.bucketName, cover = first, count = list.size, path = first.relativePath)
        }
        return albums.sortedWith(
            compareBy<Album> { rank(it) }.thenByDescending { it.cover.date }
        )
    }

    private fun rank(a: Album): Int {
        val p = a.path.lowercase()
        val n = a.name.lowercase()
        return when {
            p.startsWith("dcim/camera") || n == "camera" -> 0
            n.contains("screenshot") -> 1
            n.contains("screen record") || n.contains("screenrecord") -> 2
            else -> 3
        }
    }

    /** True if this media item still exists (used to finish an interrupted hide safely). */
    fun exists(context: Context, uri: Uri): Boolean = try {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)
            ?.use { it.count > 0 } ?: false
    } catch (e: Exception) {
        false
    }
}
