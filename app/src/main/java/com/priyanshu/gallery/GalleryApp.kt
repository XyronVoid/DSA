package com.priyanshu.gallery

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.memory.MemoryCache
import com.priyanshu.gallery.data.ThumbFetcher
import com.priyanshu.gallery.data.ThumbKeyer

class GalleryApp : Application(), ImageLoaderFactory {
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                add(ThumbKeyer())
                add(ThumbFetcher.Factory(this@GalleryApp))
                add(ImageDecoderDecoder.Factory()) // GIF / animated WebP
                add(VideoFrameDecoder.Factory())
            }
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.3).build() }
            .crossfade(false)
            .build()
}
