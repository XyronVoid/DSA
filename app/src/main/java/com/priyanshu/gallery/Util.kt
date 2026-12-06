package com.priyanshu.gallery

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

object Fmt {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val dayThisYear = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())
    private val dayOtherYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val fmtFull = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())
    private val fmtTime = DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault())

    fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun dayLabel(ms: Long): String {
        val d = localDate(ms)
        val today = LocalDate.now(zone)
        return when {
            d == today -> "Today"
            d == today.minusDays(1) -> "Yesterday"
            d.year == today.year -> d.format(dayThisYear)
            else -> d.format(dayOtherYear)
        }
    }

    fun fullDate(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(fmtFull)
    fun time(ms: Long): String = Instant.ofEpochMilli(ms).atZone(zone).format(fmtTime)

    fun duration(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    fun size(context: Context, bytes: Long): String =
        android.text.format.Formatter.formatShortFileSize(context, bytes)

    fun count(n: Int): String = "%,d".format(n)
}

object Intents {
    fun share(context: Context, uris: List<Uri>, mimes: List<String>) {
        if (uris.isEmpty()) return
        val type = when {
            mimes.all { it.startsWith("image/") } -> if (uris.size == 1) mimes.first() else "image/*"
            mimes.all { it.startsWith("video/") } -> if (uris.size == 1) mimes.first() else "video/*"
            else -> "*/*"
        }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply { putExtra(Intent.EXTRA_STREAM, uris[0]) }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
            }
        }
        intent.type = type
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val clip = ClipData.newRawUri("", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        launch(context, Intent.createChooser(intent, "Share"))
    }

    fun edit(context: Context, uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        launch(context, Intent.createChooser(intent, "Edit with"))
    }

    fun setAs(context: Context, uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_ATTACH_DATA).apply {
            setDataAndType(uri, mime)
            putExtra("mimeType", mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(context, Intent.createChooser(intent, "Set as"))
    }

    fun openWith(context: Context, uri: Uri, mime: String) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        launch(context, Intent.createChooser(intent, "Open with"))
    }

    private fun launch(context: Context, intent: Intent) {
        try {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (e: Exception) {
            context.toast("No app found for this")
        }
    }
}
