package ir.rakhsh.dl.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import ir.rakhsh.dl.data.model.DownloadStatus
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    fun observeById(id: Long): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: Long): DownloadEntity?

    @Query(
        "SELECT * FROM downloads WHERE status IN ('QUEUED', 'CONNECTING', 'DOWNLOADING') " +
            "ORDER BY priority DESC, createdAt ASC",
    )
    suspend fun pending(): List<DownloadEntity>

    @Insert
    suspend fun insert(entity: DownloadEntity): Long

    @Update
    suspend fun update(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED'")
    suspend fun completed(): List<DownloadEntity>

    @Query("SELECT * FROM downloads")
    suspend fun all(): List<DownloadEntity>

    @Query("SELECT COUNT(*) FROM downloads WHERE url = :url")
    suspend fun countByUrl(url: String): Int

    @Query("DELETE FROM downloads")
    suspend fun deleteAll()

    @Query("DELETE FROM downloads WHERE status = 'COMPLETED'")
    suspend fun deleteCompleted()

    @Query("UPDATE downloads SET downloadedBytes = :downloaded, totalBytes = :total WHERE id = :id")
    suspend fun updateProgressOnly(id: Long, downloaded: Long, total: Long)

    @Query("UPDATE downloads SET status = :status, errorMessage = :error WHERE id = :id")
    suspend fun updateStatus(id: Long, status: DownloadStatus, error: String? = null)

    @Query(
        "UPDATE downloads SET status = 'COMPLETED', downloadedBytes = totalBytes, " +
            "completedAt = :completedAt, localPath = :path, errorMessage = NULL WHERE id = :id",
    )
    suspend fun markCompleted(id: Long, path: String, completedAt: Long)

    @Query("UPDATE downloads SET treeUri = :treeUri, treePath = :treePath WHERE id = :id")
    suspend fun updateTree(id: Long, treeUri: String?, treePath: String?)

    @Query(
        "UPDATE downloads SET fileName = :name, localPath = :localPath, " +
            "treeUri = :treeUri, treePath = :treePath WHERE id = :id",
    )
    suspend fun updateFileLocation(
        id: Long,
        name: String,
        localPath: String?,
        treeUri: String?,
        treePath: String?,
    )

    @Query("UPDATE downloads SET fileName = :name, mimeType = :mime, totalBytes = :total, " +
        "etag = :etag, lastModified = :lastModified, supportsRanges = :ranges, " +
        "localPath = :path WHERE id = :id")
    suspend fun updateMetadata(
        id: Long,
        name: String,
        mime: String?,
        total: Long,
        etag: String?,
        lastModified: String?,
        ranges: Boolean,
        path: String?,
    )

    /** Edits the per-download server profile; takes effect on the next connection. */
    @Query(
        "UPDATE downloads SET userAgent = :userAgent, referer = :referer, cookies = :cookies " +
            "WHERE id = :id",
    )
    suspend fun updateProfile(
        id: Long,
        userAgent: String?,
        referer: String?,
        cookies: String?,
    )

    /** Sets (or clears, with 0) the earliest start time of a row. */
    @Query("UPDATE downloads SET notBefore = :at WHERE id = :id")
    suspend fun updateNotBefore(id: Long, at: Long)

    /** Locks or unlocks a single row; locked rows need the app PIN for file actions. */
    @Query("UPDATE downloads SET locked = :locked WHERE id = :id")
    suspend fun updateLocked(id: Long, locked: Boolean)

    @Query("UPDATE downloads SET status = 'QUEUED' WHERE status IN ('CONNECTING', 'DOWNLOADING')")
    suspend fun requeueStale()

    /**
     * Requeues rows left active by a dead process, but never rows that still have a job in
     * this process: a second restore() call must not mark a running download as queued.
     */
    @Query(
        "UPDATE downloads SET status = 'QUEUED' " +
            "WHERE status IN ('CONNECTING', 'DOWNLOADING') AND id NOT IN (:keepIds)",
    )
    suspend fun requeueStaleExcept(keepIds: List<Long>)

    @Query("SELECT * FROM download_parts WHERE downloadId = :id ORDER BY idx ASC")
    suspend fun parts(id: Long): List<DownloadPartEntity>

    @Query("SELECT * FROM download_parts WHERE downloadId = :id ORDER BY idx ASC")
    fun observeParts(id: Long): Flow<List<DownloadPartEntity>>

    /**
     * Parts only matter for downloads that can still move. Completed rows would otherwise add
     * thousands of rows to every list emission.
     */
    @Query(
        "SELECT p.* FROM download_parts p INNER JOIN downloads d ON p.downloadId = d.id " +
            "WHERE d.status != 'COMPLETED' ORDER BY p.downloadId, p.idx",
    )
    fun observeActiveParts(): Flow<List<DownloadPartEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertParts(parts: List<DownloadPartEntity>)

    @Query("DELETE FROM download_parts WHERE downloadId = :id")
    suspend fun clearParts(id: Long)

    @Query("UPDATE downloads SET wifiOnly = :wifiOnly, chargeOnly = :chargeOnly WHERE id = :id")
    suspend fun updateWaitFlags(id: Long, wifiOnly: Boolean, chargeOnly: Boolean)

    // ---- Named queues ----------------------------------------------------------------

    @Query("SELECT DISTINCT queueName FROM downloads WHERE queueName IS NOT NULL AND queueName != ''")
    fun observeQueueNames(): Flow<List<String>>

    @Query("UPDATE downloads SET queueName = :name WHERE id = :id")
    suspend fun updateQueueName(id: Long, name: String?)

    @Query("UPDATE downloads SET pinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: Long, pinned: Boolean)

    // ---- Completion stats -------------------------------------------------------------

    /**
     * Completed counts and bytes since [since] (exclusive). A row with no completedAt (finished
     * before that column existed) only counts toward the all-time query, never toward a day.
     */
    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(totalBytes), 0) AS bytes FROM downloads " +
            "WHERE status = 'COMPLETED' AND completedAt IS NOT NULL AND completedAt >= :since",
    )
    fun observeCompletedSince(since: Long): Flow<StatsRow>

    /** One row per finished download since [since], used to draw the seven-day bar chart. */
    @Query(
        "SELECT completedAt AS completedAt, totalBytes AS bytes FROM downloads " +
            "WHERE status = 'COMPLETED' AND completedAt IS NOT NULL AND completedAt >= :since",
    )
    fun observeCompletedPoints(since: Long): Flow<List<CompletedPoint>>

    @Query(
        "SELECT COUNT(*) AS count, COALESCE(SUM(totalBytes), 0) AS bytes FROM downloads " +
            "WHERE status = 'COMPLETED'",
    )
    fun observeCompletedTotal(): Flow<StatsRow>

    // ---- Retry from the original link --------------------------------------------------

    /**
     * Wipes everything the last attempt learned so the next run starts clean from the link:
     * no saved slices, no offsets, no old validators, and a fresh destination file.
     */
    @Query(
        "UPDATE downloads SET status = 'QUEUED', errorMessage = NULL, downloadedBytes = 0, " +
            "completedAt = NULL, localPath = NULL, totalBytes = -1, etag = NULL, " +
            "lastModified = NULL, supportsRanges = 0 WHERE id = :id",
    )
    suspend fun resetForRetry(id: Long)
}

/** One finished file with its completion time; source rows for the weekly chart. */
data class CompletedPoint(
    @androidx.room.ColumnInfo(name = "completedAt") val completedAt: Long = 0L,
    @androidx.room.ColumnInfo(name = "bytes") val bytes: Long = 0L,
)

/** Row shape for the two aggregate stats queries. */
data class StatsRow(
    @androidx.room.ColumnInfo(name = "count") val count: Int = 0,
    @androidx.room.ColumnInfo(name = "bytes") val bytes: Long = 0L,
)
