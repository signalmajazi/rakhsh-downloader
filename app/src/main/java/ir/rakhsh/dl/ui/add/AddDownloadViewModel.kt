package ir.rakhsh.dl.ui.add

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.data.model.DownloadRequest
import ir.rakhsh.dl.engine.ErrorCodes
import ir.rakhsh.dl.util.categoryFor
import ir.rakhsh.dl.util.extractLinks
import ir.rakhsh.dl.util.fileNameFromUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the server told us about a link before the user commits to it. */
data class LinkInspection(
    val inspecting: Boolean = false,
    val fileName: String? = null,
    val sizeBytes: Long = -1L,
    val mimeType: String? = null,
    val resumeSupported: Boolean = false,
    val errorCode: String? = null,
) {
    val hasResult: Boolean
        get() = !inspecting && errorCode == null && (sizeBytes > 0 || fileName != null)
}

class AddDownloadViewModel(private val container: AppContainer) : ViewModel() {

    private val _inspection = MutableStateFlow(LinkInspection())
    val inspection: StateFlow<LinkInspection> = _inspection.asStateFlow()

    private val _duplicate = MutableStateFlow(false)
    val duplicate: StateFlow<Boolean> = _duplicate.asStateFlow()

    /** Queue names already used, offered as one-tap suggestions. */
    val queueNames: StateFlow<List<String>> = container.dao.observeQueueNames()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private var job: Job? = null

    /** Probes the link the same way the engine will, so the form shows real values. */
    fun inspect(raw: String) {
        val url = raw.trim()
        job?.cancel()

        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            _inspection.value = LinkInspection()
            _duplicate.value = false
            return
        }

        job = viewModelScope.launch {
            // Show the name the URL itself suggests right away, then refine it with the answer.
            _inspection.value = LinkInspection(
                inspecting = true,
                fileName = fileNameFromUrl(url),
            )
            _duplicate.value = runCatching { container.dao.countByUrl(url) > 0 }.getOrDefault(false)
            val settings = container.settings.settings.first()
            val result = runCatching { container.probe.probe(url, settings.userAgent) }
            _inspection.value = result.fold(
                onSuccess = { probed ->
                    LinkInspection(
                        inspecting = false,
                        fileName = probed.fileName ?: fileNameFromUrl(url),
                        sizeBytes = probed.length,
                        mimeType = probed.mimeType,
                        resumeSupported = probed.ranges,
                    )
                },
                onFailure = { error ->
                    LinkInspection(
                        inspecting = false,
                        fileName = fileNameFromUrl(url),
                        errorCode = ErrorCodes.from(error),
                    )
                },
            )
        }
    }

    /**
     * Queues every link in the field. A single link keeps the name and category the user
     * picked; extra links get their own name and category detected from the URL.
     */
    fun submit(
        raw: String,
        name: String?,
        category: Category,
        priority: Boolean,
        speedLimitKbps: Int = 0,
        wifiOnly: Boolean = false,
        chargeOnly: Boolean = false,
        queueName: String? = null,
    ): Int {
        val links = extractLinks(raw)
        if (links.isEmpty()) return 0

        // What the form already learned about the first link travels with the request, so the
        // queue does not ask the server the same questions again.
        val known = _inspection.value
        val hasKnown = known.hasResult && links.size == 1

        viewModelScope.launch {
            links.forEachIndexed { index, link ->
                val isFirst = index == 0
                container.manager.enqueue(
                    DownloadRequest(
                        url = link,
                        fileName = if (isFirst) name?.trim()?.takeIf { it.isNotEmpty() } else null,
                        category = if (isFirst) category else Category.OTHER,
                        mimeType = if (isFirst && hasKnown) known.mimeType else null,
                        priority = if (priority && isFirst) 1 else 0,
                        speedLimitKbps = speedLimitKbps,
                        wifiOnly = wifiOnly,
                        chargeOnly = chargeOnly,
                        queueName = queueName?.trim()?.takeIf { it.isNotEmpty() },
                        knownLength = if (isFirst && hasKnown) known.sizeBytes else -1,
                        knownRanges = if (isFirst && hasKnown) known.resumeSupported else false,
                    ),
                )
            }
        }
        return links.size
    }

    /** The best category guess we can make before the server answers. */
    fun guessCategory(name: String?): Category =
        name?.let { categoryFor(it) } ?: Category.OTHER
}
