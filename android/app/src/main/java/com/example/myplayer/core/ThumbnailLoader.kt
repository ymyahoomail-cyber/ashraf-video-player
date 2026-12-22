package com.example.myplayer.core

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.util.concurrent.Executors

object ThumbnailLoader {

    private val cache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val executor = Executors.newFixedThreadPool(4)
    private val mainHandler = Handler(Looper.getMainLooper())

    fun load(context: Context, uri: Uri, target: ImageView) {
        val key = uri.toString()
        target.tag = key

        val cached = cache.get(key)
        if (cached != null) {
            target.setImageBitmap(cached)
            return
        }

        target.setImageResource(android.R.drawable.ic_media_play)

        executor.execute {
            var bmp: Bitmap? = null

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                val durStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                val durMs = durStr?.toLongOrNull() ?: 0L
                val timeUs = when {
                    durMs > 120_000L -> 60_000_000L
                    durMs > 30_000L -> (durMs * 1000L) / 3
                    else -> 2_000_000L
                }
                bmp = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                bmp = null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            if (bmp == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                try {
                    bmp = context.contentResolver.loadThumbnail(uri, Size(480, 270), null)
                } catch (_: Exception) {
                    bmp = null
                }
            }

            val finalBmp = bmp?.let {
                try {
                    Bitmap.createScaledBitmap(it, 320, 180, true)
                } catch (_: Exception) {
                    it
                }
            }

            if (finalBmp != null) {
                cache.put(key, finalBmp)
                mainHandler.post {
                    if (target.tag == key) {
                        target.setImageBitmap(finalBmp)
                    }
                }
            }
        }
    }
}
