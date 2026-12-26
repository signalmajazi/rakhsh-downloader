package ir.rakhsh.dl.util

import ir.rakhsh.dl.data.model.Category
import java.net.URLDecoder

private val URL_REGEX = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
private val MAGNET_REGEX = Regex("""magnet:\?[^\s<>"']+""", RegexOption.IGNORE_CASE)

fun extractFirstUrl(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val match = URL_REGEX.find(text)?.value ?: return null
    return match.trimEnd('.', ',', ')', ']', '"', '\'')
}

/**
 * Every link a share sheet may hand over: http(s) links and magnet links, in the order they
 * appear in the text. A magnet link is data the torrent client can take as-is, so it must not
 * be dropped just because the text also contains an ordinary page link before it.
 */
fun extractSharedLinks(text: String?): List<String> {
    if (text.isNullOrBlank()) return emptyList()
    val found = mutableListOf<Pair<Int, String>>()
    URL_REGEX.findAll(text).forEach {
        found += it.range.first to it.value.trimEnd('.', ',', ')', ']', '"', '\'')
    }
    MAGNET_REGEX.findAll(text).forEach {
        found += it.range.first to it.value.trimEnd('.', ',', ')', ']', '"', '\'')
    }
    return found.sortedBy { it.first }.map { it.second }.distinct()
}

/** Every http(s) link in the text, de-duplicated and in order. */
fun extractLinks(text: String?): List<String> {
    if (text.isNullOrBlank()) return emptyList()
    return URL_REGEX.findAll(text)
        .map { it.value.trimEnd('.', ',', ')', ']', '"', '\'') }
        .distinct()
        .toList()
}

fun fileNameFromUrl(url: String): String? {
    val withoutQuery = url.substringBefore('#').substringBefore('?')
    val raw = withoutQuery.trimEnd('/').substringAfterLast('/')
    if (raw.isBlank()) return null
    return runCatching { URLDecoder.decode(raw, "UTF-8") }
        .getOrDefault(raw)
        .takeIf { it.isNotBlank() }
}

/**
 * What kind of file this is.
 *
 * The extension is the fastest signal and wins when it is decisive. When a link has no
 * extension — `download.php?id=7` — the server's MIME type decides instead, so a video is
 * still filed as a video.
 */
fun categoryFor(fileName: String, mimeType: String? = null): Category {
    val byName = categoryForName(fileName)
    if (byName != Category.OTHER) return byName
    return categoryForMime(mimeType) ?: Category.OTHER
}

private fun categoryForMime(mimeType: String?): Category? {
    val mime = mimeType?.substringBefore(';')?.trim()?.lowercase() ?: return null
    if (mime.isEmpty()) return null
    return when {
        mime.startsWith("video/") -> Category.VIDEO
        mime.startsWith("audio/") -> Category.MUSIC
        mime.startsWith("image/") -> Category.IMAGE
        mime == "application/vnd.apple.mpegurl" ||
            mime == "application/x-mpegurl" ||
            mime == "application/dash+xml" -> Category.VIDEO
        mime == "application/vnd.android.package-archive" -> Category.APK
        mime.startsWith("text/") ||
            mime == "application/pdf" ||
            mime == "application/epub+zip" ||
            mime.contains("word") ||
            mime.contains("excel") ||
            mime.contains("spreadsheet") ||
            mime.contains("presentation") -> Category.DOCUMENT
        mime.contains("zip") ||
            mime.contains("rar") ||
            mime.contains("7z") ||
            mime.contains("tar") ||
            mime.contains("gzip") -> Category.ARCHIVE
        else -> null
    }
}

private fun categoryForName(fileName: String): Category = when (fileName.substringAfterLast('.', "").lowercase()) {
    "mp4", "mkv", "avi", "mov", "webm", "flv", "ts", "m4v", "wmv" -> Category.VIDEO
    "mp3", "m4a", "ogg", "opus", "wav", "flac", "aac", "amr" -> Category.MUSIC
    "jpg", "jpeg", "png", "gif", "webp", "heic", "bmp", "svg" -> Category.IMAGE
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub" -> Category.DOCUMENT
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> Category.ARCHIVE
    "apk", "apks", "xapk" -> Category.APK
    else -> Category.OTHER
}
