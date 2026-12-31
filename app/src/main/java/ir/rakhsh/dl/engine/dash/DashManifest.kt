package ir.rakhsh.dl.engine.dash

import java.net.URI

data class DashSegment(
    val url: String,
    val index: Int,
    /** Byte offset when the manifest uses a SegmentBase index; -1 means a whole file. */
    val rangeStart: Long = -1,
    val rangeEnd: Long = -1,
)

data class DashStream(
    val segments: List<DashSegment>,
    val bandwidth: Long,
    val mimeType: String?,
    val width: Int,
    val height: Int,
)

/**
 * Minimal MPD reader. It covers the two shapes real sites serve: a single file per
 * representation (SegmentBase) and a numbered series of chunks (SegmentList/SegmentTemplate).
 *
 * Deliberately hand-tokenised instead of using an XML library: an MPD is flat enough that a
 * small scanner is enough, and the Android XML classes are stubs in plain JVM unit tests.
 *
 * Full live-dynamic manifests with time-based templates are out of scope on purpose: the
 * template maths needs a full clock model and would be a source of silent corruption.
 */
object DashManifest {

    private val TAG = Regex("""<\s*/?\s*([A-Za-z0-9:_.-]+)([^>]*)>""")
    private val ATTRIBUTE = Regex("""([A-Za-z0-9:_.-]+)\s*=\s*"([^"]*)"""")
    private val BASE_URL_TEXT = Regex("""<BaseURL[^>]*>([^<]*)</BaseURL>""", RegexOption.IGNORE_CASE)

    fun isDash(url: String): Boolean {
        val path = url.substringBefore('#').substringBefore('?').lowercase()
        return path.endsWith(".mpd")
    }

    fun parse(text: String, baseUrl: String): DashStream {
        val representations = mutableListOf<Representation>()
        var documentBase = baseUrl
        var current: Representation? = null
        // mimeType usually sits on AdaptationSet and is inherited by its representations.
        var adaptationMimeType: String? = null
        var adaptationWidth = 0
        var adaptationHeight = 0

        var cursor = 0
        while (true) {
            val match = TAG.find(text, cursor) ?: break
            val raw = match.value
            val name = match.groupValues[1].substringAfter(':')
            val rawAttributes = match.groupValues[2]
            val isClosing = raw.trimStart().startsWith("</")

            if (isClosing) {
                if (name == "Representation") {
                    current?.let { representations += it }
                    current = null
                }
                if (name == "AdaptationSet") {
                    adaptationMimeType = null
                    adaptationWidth = 0
                    adaptationHeight = 0
                }
            } else {
                val attributes = parseAttributes(rawAttributes)

                when (name) {
                    "AdaptationSet" -> {
                        adaptationMimeType = attributes["mimeType"]
                        adaptationWidth = attributes["width"]?.toIntOrNull() ?: 0
                        adaptationHeight = attributes["height"]?.toIntOrNull() ?: 0
                    }

                    "Representation" -> current = Representation(
                        id = attributes["id"],
                        bandwidth = attributes["bandwidth"]?.toLongOrNull() ?: 0L,
                        mimeType = attributes["mimeType"] ?: adaptationMimeType,
                        width = attributes["width"]?.toIntOrNull() ?: adaptationWidth,
                        height = attributes["height"]?.toIntOrNull() ?: adaptationHeight,
                        baseUrl = current?.baseUrl ?: documentBase,
                    )

                    "BaseURL" -> {
                        val value = BASE_URL_TEXT.find(text, match.range.first)
                            ?.groupValues?.get(1)?.trim()
                        if (!value.isNullOrEmpty()) {
                            val representation = current
                            if (representation != null) {
                                representation.baseUrl = resolve(representation.baseUrl, value)
                            } else {
                                documentBase = resolve(documentBase, value)
                            }
                        }
                    }

                    "SegmentBase" -> current?.indexRange = attributes["indexRange"]

                    "SegmentList" -> current?.usesSegmentList = true

                    "SegmentTemplate" -> current?.let { representation ->
                        // Manifests in the wild put the useful template last; the latest wins.
                        attributes["media"]?.let { representation.media = it }
                        attributes["startNumber"]?.toIntOrNull()
                            ?.let { representation.startNumber = it }
                        attributes["timescale"]?.toLongOrNull()
                            ?.let { representation.timescale = it }
                    }

                    "SegmentURL" -> current?.let { representation ->
                        attributes["media"]?.let(representation.segmentUrls::add)
                    }

                    "S" -> current?.let { representation ->
                        val start = attributes["t"]?.toLongOrNull()
                        val duration = attributes["d"]?.toLongOrNull()
                        val repeat = attributes["r"]?.toIntOrNull() ?: 0
                        if (start != null && duration != null) {
                            representation.timeline.add(Triple(start, duration, repeat))
                        }
                    }
                }
            }

            cursor = match.range.last + 1
        }

        val best = representations
            .filter { it.hasSegments() }
            .maxByOrNull { it.bandwidth }
            ?: throw IllegalArgumentException("No usable representation in the manifest")

        return DashStream(
            segments = best.segments(),
            bandwidth = best.bandwidth,
            mimeType = best.mimeType,
            width = best.width,
            height = best.height,
        )
    }

    private fun parseAttributes(raw: String): Map<String, String> =
        ATTRIBUTE.findAll(raw).associate { it.groupValues[1] to it.groupValues[2] }

    private fun resolve(base: String, reference: String): String =
        runCatching { URI(base).resolve(reference).toString() }.getOrDefault(reference)

    private class Representation(
        val id: String?,
        val bandwidth: Long,
        val mimeType: String?,
        val width: Int,
        val height: Int,
        var baseUrl: String,
    ) {
        var indexRange: String? = null
        var usesSegmentList = false
        var media: String? = null
        var startNumber: Int = 1
        var timescale: Long = 1
        val segmentUrls = mutableListOf<String>()
        val timeline = mutableListOf<Triple<Long, Long, Int>>()

        fun hasSegments(): Boolean =
            baseUrl.isNotBlank() && (segmentUrls.isNotEmpty() || media != null || timeline.isEmpty())

        fun segments(): List<DashSegment> {
            // A single file with an index range: one range request for the whole media.
            indexRange?.let { range ->
                val (start, end) = parseRange(range)
                return listOf(DashSegment(baseUrl, 0, start, end))
            }

            if (segmentUrls.isNotEmpty()) {
                return segmentUrls.mapIndexed { index, url ->
                    DashSegment(resolve(baseUrl, url), index)
                }
            }

            val template = media
            if (template != null) {
                val count = timeline.sumOf { it.third + 1 }.takeIf { it > 0 } ?: 1
                return (0 until count).map { index ->
                    val number = startNumber + index
                    // The padded form must be tried first, or the plain one eats its prefix.
                    val url = template
                        .replace(NUMBER_PADDED, String.format(java.util.Locale.US, "%05d", number))
                        .replace(NUMBER, number.toString())
                        .replace(REPRESENTATION_ID, id.orEmpty())
                    DashSegment(resolve(baseUrl, url), index)
                }
            }

            return listOf(DashSegment(baseUrl, 0))
        }

        private fun parseRange(range: String): Pair<Long, Long> {
            val parts = range.split('-')
            val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
            val end = parts.getOrNull(1)?.toLongOrNull() ?: -1L
            return start to end
        }

        private companion object {
            // Built from parts so Kotlin never sees a string template.
            val NUMBER: String = "\u0024" + "Number" + "\u0024"
            val NUMBER_PADDED: String = "\u0024" + "Number%05d" + "\u0024"
            val REPRESENTATION_ID: String = "\u0024" + "RepresentationID" + "\u0024"
        }
    }
}
