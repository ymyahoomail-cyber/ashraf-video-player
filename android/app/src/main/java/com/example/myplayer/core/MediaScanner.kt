package com.example.myplayer.core

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

object MediaScanner {

    private val validExtensions = setOf(
        "mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "flv", "wmv", "mpg", "mpeg"
    )

    fun scanVideos(context: Context): List<MediaItemModel> {
        val list = mutableListOf<MediaItemModel>()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.DATE_ADDED
        )

        context.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            null,
            null,
            "${MediaStore.Video.Media.DATE_ADDED} DESC"
        )?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val nameCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val dataCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val durCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val sizeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val wCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val hCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            val mimeCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.MIME_TYPE)
            val dateCol = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)

            while (c.moveToNext()) {
                val name = c.getString(nameCol) ?: continue
                val ext = name.substringAfterLast('.', "").lowercase()
                val dur = c.getLong(durCol)
                if (ext !in validExtensions || dur <= 0L) continue

                val id = c.getLong(idCol)
                val path = c.getString(dataCol) ?: ""
                val folderPath = path.substringBeforeLast('/', "")
                val folderName = c.getString(bucketCol) ?: "Internal"
                val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)

                list.add(
                    MediaItemModel(
                        id = id,
                        title = name,
                        folderName = folderName,
                        folderPath = folderPath,
                        uri = uri,
                        durationMs = dur,
                        sizeBytes = c.getLong(sizeCol),
                        width = c.getInt(wCol),
                        height = c.getInt(hCol),
                        mimeType = c.getString(mimeCol) ?: "video/*",
                        dateAddedSec = c.getLong(dateCol)
                    )
                )
            }
        }
        return list
    }

    fun groupByFolder(videos: List<MediaItemModel>): List<MediaFolderModel> {
        return videos.groupBy { it.folderPath.ifEmpty { it.folderName } }
            .map { (path, items) ->
                MediaFolderModel(
                    name = items.first().folderName,
                    path = path,
                    itemCount = items.size,
                    totalSizeBytes = items.sumOf { it.sizeBytes },
                    latestThumbnailUri = items.firstOrNull()?.uri
                )
            }
            .sortedBy { it.name.lowercase() }
    }
}
