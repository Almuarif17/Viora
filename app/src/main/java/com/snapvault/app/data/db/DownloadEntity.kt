package com.snapvault.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

enum class DownloadStatus {
    QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED, CANCELLED, EXTRACTING_AUDIO
}

enum class MediaKind { VIDEO, AUDIO, IMAGE }

/**
 * One row per download. [localUri] is a MediaStore content URI on Android 10+
 * and a plain file path on Android 8–9. [partPath] is the temp file used while
 * downloading (kept so a paused download can resume).
 */
@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val sourceUrl: String,
    val sourceSite: String,
    val originalPageUrl: String? = null,
    val kind: MediaKind,
    val status: DownloadStatus,
    val formatLabel: String,
    val fileName: String,
    val partPath: String? = null,
    val localUri: String? = null,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val speedBytesPerSec: Double = 0.0,
    val errorMessage: String? = null,
    val isHls: Boolean = false,
    val requestHeaders: String = "{}",
    val engineSelector: String? = null,
    @ColumnInfo(defaultValue = "0") val convertMp3: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null
) {
    val progress: Int
        get() = if (totalBytes <= 0) 0
        else ((downloadedBytes.toDouble() / totalBytes) * 100).toInt().coerceIn(0, 100)

    val isActive: Boolean
        get() = status == DownloadStatus.DOWNLOADING ||
            status == DownloadStatus.QUEUED ||
            status == DownloadStatus.EXTRACTING_AUDIO
}
