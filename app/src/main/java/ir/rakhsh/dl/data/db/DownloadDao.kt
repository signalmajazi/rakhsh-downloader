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

    @Query("UPDATE downloads SET status = 'QUEUED' WHERE status IN ('CONNECTING', 'DOWNLOADING')")
    suspend fun requeueStale()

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
}
