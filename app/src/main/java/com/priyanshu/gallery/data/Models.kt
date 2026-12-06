package com.priyanshu.gallery.data

import android.net.Uri

/** One photo or video from the phone's media library. */
data class Media(
    val id: Long,
    val uri: Uri,
    val name: String,
    val mime: String,
    val isVideo: Boolean,
    /** Milliseconds since epoch. */
    val date: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    /** Milliseconds (videos only). */
    val duration: Long,
    val bucketId: Long,
    val bucketName: String,
    val relativePath: String,
    /** For items in Recently deleted: when Android removes them for good (ms). */
    val expiresAt: Long = 0L,
) {
    val key: String get() = uri.toString()
}

data class Album(
    val id: Long,
    val name: String,
    val cover: Media,
    val count: Int,
    val path: String,
)

/** A photo or video inside the Private safe (stored only in this app's private storage). */
data class HiddenItem(
    val id: String,
    val fileName: String,
    val name: String,
    val mime: String,
    val isVideo: Boolean,
    val date: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val duration: Long,
    val relativePath: String,
    val hiddenAt: Long,
    /** Original item in the gallery; kept until Android confirms it was removed. */
    val sourceUri: String,
    val pending: Boolean,
)

/** Where a viewer / grid takes its list from. */
sealed interface Source {
    data object All : Source
    data class Bucket(val id: Long) : Source
    data object Favorites : Source
    data object Videos : Source
    data object Trash : Source
}
