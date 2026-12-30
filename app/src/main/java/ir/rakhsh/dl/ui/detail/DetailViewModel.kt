package ir.rakhsh.dl.ui.detail

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.cloud.CloudFailure
import ir.rakhsh.dl.cloud.CloudUploadResult
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.data.db.DownloadPartEntity
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadStatus
import ir.rakhsh.dl.data.model.LiveProgress
import ir.rakhsh.dl.storage.FileActions
import ir.rakhsh.dl.storage.RenameResult
import ir.rakhsh.dl.util.Checksum
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A small decoded frame for the finished image or video shown on the detail page. */
sealed interface PreviewState {
    data object None : PreviewState
    data object Loading : PreviewState
    data class Done(val bitmap: Bitmap) : PreviewState
    data object Failed : PreviewState
}

/** State of the optional integrity check for a finished file. */
sealed interface ChecksumState {
    data object Idle : ChecksumState
    data object Running : ChecksumState
    data class Done(val md5: String?, val sha256: String?) : ChecksumState
}

/** State of uploading a finished file to the host and minting its 24h one-time link. */
sealed interface CloudShareState {
    data object Idle : CloudShareState

    /** [fraction] reaches 1f once the upload is done and the link is being created. */
    data class Uploading(val fraction: Float) : CloudShareState
    data class Done(val url: String, val expiresAt: Long) : CloudShareState
    data class Failed(val reason: CloudFailure) : CloudShareState
}

class DetailViewModel(
    private val container: AppContainer,
    private val id: Long,
) : ViewModel() {

    val entity: StateFlow<DownloadEntity?> = container.dao.observeById(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val parts: StateFlow<List<DownloadPartEntity>> = container.dao.observeParts(id)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val live: StateFlow<LiveProgress?> = container.manager.live
        .map { it[id] }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _checksum = MutableStateFlow<ChecksumState>(ChecksumState.Idle)
    val checksum: StateFlow<ChecksumState> = _checksum.asStateFlow()

    private val _cloud = MutableStateFlow<CloudShareState>(CloudShareState.Idle)
    val cloud: StateFlow<CloudShareState> = _cloud.asStateFlow()

    private val _preview = MutableStateFlow<PreviewState>(PreviewState.None)
    val preview: StateFlow<PreviewState> = _preview.asStateFlow()

    init {
        // A preview is decoded once the row is finished and unlocked; a locked row never
        // leaks its picture before the PIN is checked.
        viewModelScope.launch {
            entity.collectLatest { current ->
                if (current == null || current.status != DownloadStatus.COMPLETED || current.locked) {
                    _preview.value = PreviewState.None
                    return@collectLatest
                }
                if (!isPreviewable(current)) {
                    _preview.value = PreviewState.None
                    return@collectLatest
                }
                _preview.value = PreviewState.Loading
                _preview.value = withContext(Dispatchers.IO) { loadPreview(current) }
            }
        }
    }

    private fun isPreviewable(entity: DownloadEntity): Boolean {
        val mime = entity.mimeType?.lowercase().orEmpty()
        return entity.category == Category.IMAGE ||
            entity.category == Category.VIDEO ||
            mime.startsWith("image/") ||
            mime.startsWith("video/")
    }

    private fun loadPreview(entity: DownloadEntity): PreviewState {
        val path = entity.localPath ?: return PreviewState.None
        return runCatching {
            val isVideo = entity.category == Category.VIDEO ||
                entity.mimeType?.lowercase().orEmpty().startsWith("video/")
            if (isVideo) decodeVideoFrame(path) else decodeImage(path)
        }.getOrNull()?.let { PreviewState.Done(it) } ?: PreviewState.Failed
    }

    private fun decodeVideoFrame(path: String): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            if (path.startsWith("content:")) {
                retriever.setDataSource(container.context, Uri.parse(path))
            } else {
                retriever.setDataSource(path)
            }
            val frame = retriever.getFrameAtTime(-1L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.frameAtTime
                ?: return null
            scaleDown(frame)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun decodeImage(path: String): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openStream(path)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_PREVIEW_PX)
        }
        val decoded = openStream(path)?.use { BitmapFactory.decodeStream(it, null, options) }
        return decoded?.let { scaleDown(it) }
    }

    private fun openStream(path: String): InputStream? = runCatching {
        if (path.startsWith("content:")) {
            container.context.contentResolver.openInputStream(Uri.parse(path))
        } else {
            File(path).inputStream()
        }
    }.getOrNull()

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= target) {
            longest /= 2
            sample *= 2
        }
        return sample
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= MAX_PREVIEW_PX) return bitmap
        val ratio = MAX_PREVIEW_PX.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true,
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** Locks or unlocks this row; locked rows need the app PIN for file actions. */
    fun setLocked(locked: Boolean) = viewModelScope.launch {
        runCatching { container.dao.updateLocked(id, locked) }
    }

    fun pause() = viewModelScope.launch { container.manager.pause(id) }

    fun resume() = viewModelScope.launch { container.manager.resume(id) }

    fun retry() = viewModelScope.launch { container.manager.retry(id) }

    fun cancel() = viewModelScope.launch { container.manager.cancel(id) }

    /** Holds the row until [at] (epoch millis); 0 clears the wait. */
    fun setNotBefore(at: Long) = viewModelScope.launch {
        container.manager.setNotBefore(id, at)
    }

    /** Flips the per-download "Wi-Fi only" / "charging only" waits. */
    fun setWaitFlags(wifiOnly: Boolean, chargeOnly: Boolean) = viewModelScope.launch {
        container.manager.setWaitFlags(id, wifiOnly, chargeOnly)
    }

    /** Saves the per-download server profile; the next connection uses it. */
    fun saveProfile(userAgent: String?, referer: String?, cookies: String?) =
        viewModelScope.launch {
            container.dao.updateProfile(
                id = id,
                userAgent = userAgent?.takeIf { it.isNotBlank() },
                referer = referer?.takeIf { it.isNotBlank() },
                cookies = cookies?.takeIf { it.isNotBlank() },
            )
        }

    private val _renameResult = MutableStateFlow<RenameResult?>(null)
    val renameResult: StateFlow<RenameResult?> = _renameResult.asStateFlow()

    /** Renames the finished file in place and moves the row to its new location. */
    fun rename(requested: String) = viewModelScope.launch {
        val current = entity.value ?: return@launch
        val outcome = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            FileActions.rename(container.context, current, requested)
        }
        if (outcome.result == RenameResult.OK) {
            container.dao.updateFileLocation(
                id = id,
                name = outcome.fileName,
                localPath = outcome.localPath,
                treeUri = outcome.treeUri,
                treePath = outcome.treePath,
            )
        }
        _renameResult.value = outcome.result
    }

    fun consumeRenameResult() {
        _renameResult.value = null
    }

    fun delete(deleteFile: Boolean) = viewModelScope.launch {
        container.manager.delete(id, deleteFile)
    }

    /** Computes both digests once, on demand; a large file is read only when the user asks. */
    fun computeChecksum() {
        if (_checksum.value is ChecksumState.Running) return
        val location = entity.value?.localPath ?: return
        _checksum.value = ChecksumState.Running
        viewModelScope.launch {
            val md5 = Checksum.md5(container.context, location)
            val sha256 = Checksum.sha256(container.context, location)
            _checksum.value = ChecksumState.Done(md5, sha256)
        }
    }

    /** Uploads the finished file to the configured host and returns a 24h one-time link. */
    fun createOneTimeLink() {
        val current = entity.value ?: return
        if (_cloud.value is CloudShareState.Uploading) return
        viewModelScope.launch {
            val stored = container.settings.settings.first()
            if (stored.cloudBaseUrl.isBlank()) {
                _cloud.value = CloudShareState.Failed(CloudFailure.NO_HOST)
                return@launch
            }
            if (!FileActions.exists(container.context, current)) {
                _cloud.value = CloudShareState.Failed(CloudFailure.MISSING_FILE)
                return@launch
            }
            _cloud.value = CloudShareState.Uploading(0f)
            val size = fileSize(current)
            val result = container.cloud.uploadAndCreateLink(
                baseUrl = stored.cloudBaseUrl,
                token = stored.cloudToken,
                fileName = current.fileName,
                mimeType = current.mimeType ?: "application/octet-stream",
                sizeBytes = size,
                ttlHours = 24,
                maxDownloads = 1,
                open = { openDownload(current) },
                onProgress = { fraction ->
                    _cloud.update { previous ->
                        if (previous is CloudShareState.Uploading) {
                            CloudShareState.Uploading(maxOf(previous.fraction, fraction))
                        } else {
                            previous
                        }
                    }
                },
            )
            _cloud.value = when (result) {
                is CloudUploadResult.LinkReady ->
                    CloudShareState.Done(result.url, result.expiresAt)
                is CloudUploadResult.Failed -> CloudShareState.Failed(result.reason)
            }
        }
    }

    fun resetCloudShare() {
        if (_cloud.value !is CloudShareState.Uploading) _cloud.value = CloudShareState.Idle
    }

    private fun fileSize(entity: DownloadEntity): Long {
        entity.totalBytes.takeIf { it > 0 }?.let { return it }
        val path = entity.localPath
        if (path != null && !path.startsWith("content:")) {
            val length = runCatching { File(path).length() }.getOrDefault(0L)
            if (length > 0) return length
        }
        return entity.downloadedBytes.coerceAtLeast(0L)
    }

    private fun openDownload(entity: DownloadEntity): InputStream? {
        val path = entity.localPath ?: return null
        return runCatching {
            if (path.startsWith("content:")) {
                container.context.contentResolver.openInputStream(Uri.parse(path))
            } else {
                File(path).inputStream()
            }
        }.getOrNull()
    }

    private companion object {
        /** Longest side of the preview bitmap; keeps the detail page light on memory. */
        const val MAX_PREVIEW_PX = 720
    }
}
