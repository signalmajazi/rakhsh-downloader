package ir.rakhsh.dl.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadStatus

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val fileName: String,
    val mimeType: String? = null,
    val totalBytes: Long = -1,
    val downloadedBytes: Long = 0,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val etag: String? = null,
    val lastModified: String? = null,
    val supportsRanges: Boolean = false,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null,
    val category: Category = Category.OTHER,
    val localPath: String? = null,
    val priority: Int = 0,
    /** Per-download cap in KB/s; 0 means "use the global limit". */
    val speedLimitKbps: Int = 0,
    /** When set, this download writes into a user-picked tree instead of Downloads. */
    val treeUri: String? = null,
    /** Path of the file inside the picked tree; needed to open or delete it later. */
    val treePath: String? = null,
    /** Per-download override of the global User-Agent. */
    val userAgent: String? = null,
    /** Sent as Referer; many hosts refuse direct links without it. */
    val referer: String? = null,
    /** Sent as Cookie; lets a link from a logged-in page keep working. */
    val cookies: String? = null,
    /** Wait for Wi-Fi before this one starts, even if the global setting allows mobile data. */
    val wifiOnly: Boolean = false,
    /** Wait for the charger before this one starts, independent of the schedule. */
    val chargeOnly: Boolean = false,
    /** Optional named queue; null means "default queue". */
    val queueName: String? = null,
    /** Pinned rows stay above the rest of the list no matter how the list is sorted. */
    val pinned: Boolean = false,
    /** Earliest start time in epoch millis; 0 means "as soon as the queue allows". */
    val notBefore: Long = 0,
    /** Locked rows require the app PIN before the file can be opened, shared or deleted. */
    val locked: Boolean = false,
)

@Entity(
    tableName = "download_parts",
    primaryKeys = ["downloadId", "idx"],
    foreignKeys = [
        ForeignKey(
            entity = DownloadEntity::class,
            parentColumns = ["id"],
            childColumns = ["downloadId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("downloadId")],
)
data class DownloadPartEntity(
    val downloadId: Long,
    val idx: Int,
    val start: Long,
    val end: Long,
    val downloaded: Long = 0,
    val done: Boolean = false,
) {
    val size: Long get() = end - start + 1
}
