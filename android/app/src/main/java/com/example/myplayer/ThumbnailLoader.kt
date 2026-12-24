package com.example.myplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap

object ThumbnailLoader {

    private const val TAG = "ThumbnailLoader"
    private const val DISK_CACHE_DIR = "thumb_cache"
    private const val DISK_CACHE_LIMIT_BYTES = 64L * 1024 * 1024
    private const val THUMB_MAX_DIMEN = 480
    private const val FALLBACK_TIMESTAMP_MS = 3_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val memoryCache: LruCache<String, Bitmap> =
        object : LruCache<String, Bitmap>(
            (Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()
        ) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
        }

    private val activeJobs = ConcurrentHashMap<ImageView, Job>()
    private val viewKeys = ConcurrentHashMap<ImageView, String>()

    fun load(context: Context, videoUri: Uri, imageView: ImageView) {
        val key = videoUri.toString()
        viewKeys[imageView] = key

        val cached = memoryCache.get(key)
        if (cached != null && !cached.isRecycled) {
            imageView.setImageBitmap(cached)
            return
        }

        val diskBitmap = readFromDisk(context, key)
        if (diskBitmap != null) {
            memoryCache.put(key, diskBitmap)
            imageView.setImageBitmap(diskBitmap)
            return
        }

        activeJobs[imageView]?.cancel()
        val job = scope.launch {
            try {
                val bitmap = loadBitmapInternal(context, videoUri, key)
                if (bitmap != null && viewKeys[imageView] == key) {
                    withContext(Dispatchers.Main) {
                        if (viewKeys[imageView] == key) {
                            imageView.setImageBitmap(bitmap)
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                Log.w(TAG, "Thumbnail load failed for $key", e)
            }
        }
        activeJobs[imageView] = job
    }

    fun cancel(imageView: ImageView) {
        activeJobs.remove(imageView)?.cancel()
        viewKeys.remove(imageView)
    }

    private fun loadBitmapInternal(context: Context, videoUri: Uri, key: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        try {
            try {
                retriever.setDataSource(context, videoUri)
            } catch (e: Throwable) {
                Log.w(TAG, "setDataSource(context, uri) failed, trying path", e)
                val path = videoUri.path
                if (path != null) retriever.setDataSource(path) else return null
            }

            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLongOrNull() ?: 0L

            val candidates = buildTimestampCandidates(durationMs)
            var result: Bitmap? = null

            for (tsUs in candidates) {
                try {
                    val raw = retriever.getFrameAtTime(
                        tsUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                    )
                    if (raw != null && raw.width > 0 && raw.height > 0) {
                        result = scaleBitmap(raw)
                        if (result !== raw) raw.recycle()
                        break
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "getFrameAtTime failed ts=$tsUs", e)
                }
            }

            if (result == null) {
                try {
                    val raw = retriever.frameAtTime
                    if (raw != null && raw.width > 0 && raw.height > 0) {
                        result = scaleBitmap(raw)
                        if (result !== raw) raw.recycle()
                    }
                } catch (e: Throwable) {
                    Log.w(TAG, "frameAtTime fallback failed", e)
                }
            }

            if (result != null) {
                memoryCache.put(key, result)
                writeToDisk(context, key, result)
            }
            return result
        } finally {
            try {
                retriever.release()
            } catch (_: Throwable) {
            }
        }
    }

    private fun buildTimestampCandidates(durationMs: Long): List<Long> {
        val list = mutableListOf<Long>()
        if (durationMs > 0L) {
            val primaryMs = (durationMs * 10L / 100L).coerceAtLeast(1_000L)
            list.add(primaryMs * 1000L)
            val secondaryMs = (durationMs * 50L / 100L).coerceAtLeast(1_000L)
            if (secondaryMs != primaryMs) list.add(secondaryMs * 1000L)
            val tertiaryMs = (durationMs * 25L / 100L).coerceAtLeast(1_000L)
            if (tertiaryMs != primaryMs && tertiaryMs != secondaryMs) list.add(tertiaryMs * 1000L)
        }
        if (list.none { it == FALLBACK_TIMESTAMP_MS * 1000L }) {
            list.add(FALLBACK_TIMESTAMP_MS * 1000L)
        }
        list.add(0L)
        return list
    }

    private fun scaleBitmap(source: Bitmap): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 0 || h <= 0) return source
        val maxSide = maxOf(w, h)
        if (maxSide <= THUMB_MAX_DIMEN) return source
        val ratio = THUMB_MAX_DIMEN.toFloat() / maxSide
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return try {
            Bitmap.createScaledBitmap(source, newW, newH, true)
        } catch (e: Throwable) {
            Log.w(TAG, "scaleBitmap failed", e)
            source
        }
    }

    private fun cacheDir(context: Context): File {
        val dir = File(context.cacheDir, DISK_CACHE_DIR)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun diskFileFor(context: Context, key: String): File {
        return File(cacheDir(context), "${key.hashCode()}.thumb")
    }

    private fun readFromDisk(context: Context, key: String): Bitmap? {
        return try {
            val file = diskFileFor(context, key)
            if (!file.exists()) return null
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (e: Throwable) {
            Log.w(TAG, "readFromDisk failed", e)
            null
        }
    }

    private fun writeToDisk(context: Context, key: String, bitmap: Bitmap) {
        try {
            val dir = cacheDir(context)
            trimDiskCache(dir)
            val file = diskFileFor(context, key)
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "writeToDisk failed", e)
        }
    }

    private fun trimDiskCache(dir: File) {
        try {
            val files = dir.listFiles() ?: return
            var total = 0L
            for (f in files) total += f.length()
            if (total <= DISK_CACHE_LIMIT_BYTES) return
            files.sortBy { it.lastModified() }
            var remaining = total
            for (f in files) {
                if (remaining <= DISK_CACHE_LIMIT_BYTES) break
                remaining -= f.length()
                f.delete()
            }
        } catch (e: Throwable) {
            Log.w(TAG, "trimDiskCache failed", e)
        }
    }

    fun clearAll(context: Context) {
        try {
            memoryCache.evictAll()
            val dir = cacheDir(context)
            dir.listFiles()?.forEach { it.delete() }
        } catch (e: Throwable) {
            Log.w(TAG, "clearAll failed", e)
        }
    }
}
