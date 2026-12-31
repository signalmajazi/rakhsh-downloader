package ir.rakhsh.dl.data.model

import ir.rakhsh.dl.data.db.DownloadEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadItemTest {

    private fun entity(status: DownloadStatus, downloaded: Long = 0, total: Long = -1) = DownloadEntity(
        id = 1,
        url = "https://example.com/file.apk",
        fileName = "file.apk",
        totalBytes = total,
        downloadedBytes = downloaded,
        status = status,
    )

    @Test
    fun `live snapshot promotes a queued row to downloading`() {
        val live = LiveProgress(downloaded = 240, total = 1000, speedBps = 198_656, partsDone = 0, partsTotal = 1)
        val item = DownloadItem.from(entity(DownloadStatus.QUEUED, downloaded = 0, total = 1000), live)

        assertEquals(DownloadStatus.DOWNLOADING, item.status)
        assertEquals(0.24f, item.progress, 0.0001f)
        assertEquals(198_656L, item.speedBps)
    }

    @Test
    fun `live snapshot promotes a connecting row to downloading`() {
        val live = LiveProgress(downloaded = 100, total = 1000, speedBps = 2048, partsDone = 0, partsTotal = 1)
        val item = DownloadItem.from(entity(DownloadStatus.CONNECTING), live)

        assertEquals(DownloadStatus.DOWNLOADING, item.status)
    }

    @Test
    fun `paused row stays paused even if a snapshot is still around`() {
        val live = LiveProgress(downloaded = 100, total = 1000, speedBps = 0, partsDone = 0, partsTotal = 1)
        val item = DownloadItem.from(entity(DownloadStatus.PAUSED), live)

        assertEquals(DownloadStatus.PAUSED, item.status)
    }

    @Test
    fun `completed and failed rows keep their stored status`() {
        val live = LiveProgress(downloaded = 1000, total = 1000, speedBps = 0, partsDone = 1, partsTotal = 1)
        assertEquals(
            DownloadStatus.COMPLETED,
            DownloadItem.from(entity(DownloadStatus.COMPLETED, total = 1000), live).status,
        )
        assertEquals(
            DownloadStatus.FAILED,
            DownloadItem.from(entity(DownloadStatus.FAILED, total = 1000), live).status,
        )
    }

    @Test
    fun `stored bytes are shown when there is no live snapshot`() {
        val item = DownloadItem.from(entity(DownloadStatus.PAUSED, downloaded = 250, total = 1000), null)

        assertEquals(0.25f, item.progress, 0.0001f)
        assertEquals(0L, item.speedBps)
    }
}