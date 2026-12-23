package com.snapvault.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status IN ('DOWNLOADING','QUEUED','EXTRACTING_AUDIO') ORDER BY createdAt ASC")
    fun observeActive(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' ORDER BY finishedAt DESC")
    fun observeCompleted(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observeById(id: Long): Flow<DownloadEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DownloadEntity): Long

    @Query("UPDATE downloads SET status = :status, downloadedBytes = :downloaded, totalBytes = :total, speedBytesPerSec = :speed, errorMessage = :error WHERE id = :id")
    suspend fun updateProgress(id: Long, status: DownloadStatus, downloaded: Long, total: Long, speed: Double, error: String?)

    @Query("UPDATE downloads SET status = 'COMPLETED', localUri = :uri, downloadedBytes = :downloaded, totalBytes = :total, finishedAt = :finished, errorMessage = NULL WHERE id = :id")
    suspend fun markCompleted(id: Long, uri: String, downloaded: Long, total: Long, finished: Long)

    @Query("UPDATE downloads SET status = :status, errorMessage = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: DownloadStatus, error: String?)

    @Query("UPDATE downloads SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM downloads WHERE status IN ('FAILED','CANCELLED')")
    suspend fun deleteFailed()

    /** After a process death, anything left "downloading" is really paused. */
    @Query("UPDATE downloads SET status = 'PAUSED', speedBytesPerSec = 0 WHERE status IN ('DOWNLOADING','QUEUED','EXTRACTING_AUDIO')")
    suspend fun markInterruptedAsPaused()

    @Query("SELECT COUNT(*) FROM downloads WHERE status = 'COMPLETED'")
    suspend fun completedCount(): Int
}
