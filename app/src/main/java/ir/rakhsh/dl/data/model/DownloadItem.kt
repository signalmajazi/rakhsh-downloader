package ir.rakhsh.dl.data.model

import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.db.DownloadPartEntity
import ir.rakhsh.dl.util.categoryFor

/** A live snapshot the engine publishes while a file is moving. */
data class LiveProgress(
    val downloaded: Long,
    val total: Long,
    val speedBps: Long,
    val partsDone: Int,
    val partsTotal: Int,
)

/** How far one connection has got through its slice of the file. */
data class PartSlice(
    val progress: Float,
    val done: Boolean,
)

/** Everything a list row needs, merged from the database row and the live snapshot. */
data class DownloadItem(
    val id: Long,
    val url: String,
    val fileName: String,
    val status: DownloadStatus,
    val category: Category,
    val downloaded: Long,
    val total: Long,
    val speedBps: Long,
    val partsDone: Int,
    val partsTotal: Int,
    val errorMessage: String?,
    val createdAt: Long,
    val completedAt: Long? = null,
    val wifiOnly: Boolean = false,
    val chargeOnly: Boolean = false,
    /** Named queue this row is filed under, or null for the default queue. */
    val queueName: String? = null,
    /** Pinned rows sit above the rest regardless of the chosen sort order. */
    val pinned: Boolean = false,
    /** Finished row whose file is no longer on the device (deleted or moved). */
    val fileMissing: Boolean = false,
    /** Needs the app PIN before its file can be opened, shared or removed. */
    val locked: Boolean = false,
    /** One entry per connection, in file order; empty until the engine has planned the split. */
    val parts: List<PartSlice> = emptyList(),
) {
    val progress: Float
        get() = if (total > 0) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f

    companion object {
        fun from(
            entity: DownloadEntity,
            live: LiveProgress?,
            parts: List<DownloadPartEntity>? = null,
        ): DownloadItem = DownloadItem(
            id = entity.id,
            url = entity.url,
            fileName = entity.fileName,
            // A live snapshot means bytes are moving right now. The stored status can lag
            // behind (for example a "queued" row while the engine is already downloading),
            // which used to leave the in-app ring at 0% while the notification advanced.
            status = if (
                live != null &&
                (entity.status == DownloadStatus.QUEUED ||
                    entity.status == DownloadStatus.CONNECTING ||
                    entity.status == DownloadStatus.DOWNLOADING)
            ) {
                DownloadStatus.DOWNLOADING
            } else {
                entity.status
            },
            // Older rows were filed by extension only; re-check the MIME when it was unsure,
            // so a video without an extension stops showing up as "other".
            category = if (entity.category == Category.OTHER) {
                categoryFor(entity.fileName, entity.mimeType)
            } else {
                entity.category
            },
            downloaded = live?.downloaded ?: entity.downloadedBytes,
            total = live?.total?.takeIf { it > 0 } ?: entity.totalBytes,
            speedBps = live?.speedBps ?: 0L,
            partsDone = live?.partsDone ?: 0,
            partsTotal = live?.partsTotal ?: 0,
            errorMessage = entity.errorMessage,
            createdAt = entity.createdAt,
            completedAt = entity.completedAt,
            wifiOnly = entity.wifiOnly,
            chargeOnly = entity.chargeOnly,
            queueName = entity.queueName,
            pinned = entity.pinned,
            locked = entity.locked,
            parts = parts?.map { part ->
                PartSlice(
                    progress = if (part.size > 0) {
                        (part.downloaded.toFloat() / part.size).coerceIn(0f, 1f)
                    } else if (part.done) 1f else 0f,
                    done = part.done,
                )
            } ?: emptyList(),
        )
    }
}

/** What the user asked us to download, before it becomes a database row. */
data class DownloadRequest(
    val url: String,
    val fileName: String? = null,
    val category: Category = Category.OTHER,
    val mimeType: String? = null,
    /** 1 means "start before everything else in the queue". */
    val priority: Int = 0,
    /** Per-download cap in KB/s; 0 falls back to the global limit. */
    val speedLimitKbps: Int = 0,
    /** Optional SAF tree to write into instead of the default Downloads folder. */
    val treeUri: String? = null,
    /**
     * What the add form already learned about the link. Passing it here saves a second and
     * a third round trip: the queue does not ask the server again just to start.
     */
    val knownLength: Long = -1,
    val knownRanges: Boolean = false,
    val knownEtag: String? = null,
    val knownLastModified: String? = null,
    /** Optional per-download server profile; blank means "use the global settings". */
    val userAgent: String? = null,
    val referer: String? = null,
    val cookies: String? = null,
    /** Per-link waits: start only on Wi-Fi / only while charging. */
    val wifiOnly: Boolean = false,
    val chargeOnly: Boolean = false,
    /** Optional named queue to file the new row under. */
    val queueName: String? = null,
)
