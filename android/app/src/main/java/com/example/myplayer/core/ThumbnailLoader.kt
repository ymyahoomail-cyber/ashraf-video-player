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

    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }
    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = package com.example.myplayer.core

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

            // Method 1: MediaMetadataRetriever (works best for MKV/MP4)
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, uri)
                bmp = retriever.getFrameAtTime(5_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            } catch (_: Exception) {
                bmp = null
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }

            // Method 2: ContentResolver loadThumbnail fallback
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
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    bmp = context.contentResolver.loadThumbnail(uri, Size(320, 180), null)
                }
            } catch (_: Exception) {
                bmp = null
            }

            if (bmp == null) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    bmp = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                } catch (_: Exception) {
                    bmp = null
                } finally {
                    try {
                        retriever.release()
                    } catch (_: Exception) {
                    }
                }
            }

            val finalBmp = bmp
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
