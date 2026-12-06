package com.priyanshu.gallery.data

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import coil.ImageLoader
import coil.decode.DataSource
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.key.Keyer
import coil.request.Options
import coil.size.Dimension

/** Grid thumbnail. Uses Android's own cached thumbnails, so scrolling stays fast. */
data class Thumb(val uri: Uri)

class ThumbFetcher(
    private val data: Thumb,
    private val options: Options,
    private val context: Context,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val w = options.size.width
        val px = if (w is Dimension.Pixels) w.px.coerceIn(128, 512) else 384
        val bitmap = context.contentResolver.loadThumbnail(data.uri, android.util.Size(px, px), null)
        return DrawableResult(
            drawable = BitmapDrawable(context.resources, bitmap),
            isSampled = true,
            dataSource = DataSource.DISK,
        )
    }

    class Factory(private val context: Context) : Fetcher.Factory<Thumb> {
        override fun create(data: Thumb, options: Options, imageLoader: ImageLoader): Fetcher =
            ThumbFetcher(data, options, context)
    }
}

class ThumbKeyer : Keyer<Thumb> {
    override fun key(data: Thumb, options: Options): String = "thumb:" + data.uri
}
