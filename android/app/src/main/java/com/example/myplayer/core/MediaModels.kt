package com.example.myplayer.core

import android.net.Uri

enum class DecoderMode(val shortLabel: String, val displayName: String) {
    AUTO("AUTO", "Automatic"),
    HW("HW", "HW decoder (MediaCodec)"),
    SW("SW", "SW decoder (Fallback)")
}

enum class FeatureStatus {
    NOT_STARTED, IN_DEVELOPMENT, IMPLEMENTED, TESTING, VERIFIED, BLOCKED
}

data class MediaItemModel(
    val id: Long,
    val title: String,
    val folderName: String,
    val folderPath: String,
    val uri: Uri,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val dateAddedSec: Long,
    val lastPositionMs: Long = 0L,
    val isFavorite: Boolean = false,
    val isPrivate: Boolean = false
)

data class MediaFolderModel(
    val name: String,
    val path: String,
    val itemCount: Int,
    val totalSizeBytes: Long,
    val latestThumbnailUri: Uri?
)

sealed interface AppResult<out T> {
    data class Success<T>(val data: T) : AppResult<T>
    data class Error(val message: String, val cause: Throwable? = null, val recoveryAction: String? = null) : AppResult<Nothing>
    data object Loading : AppResult<Nothing>
}
