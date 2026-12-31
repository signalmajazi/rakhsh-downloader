package ir.rakhsh.dl.util

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import java.util.Locale

/**
 * Wraps a number/unit run in a left-to-right isolate so "2.7 MB" does not come out as
 * "MB 2.7" when it sits inside an RTL paragraph. The markers are invisible.
 */
fun ltr(text: String): String = "\u2066$text\u2069"

/**
 * Fills a localized pattern with arguments using Western digits (0–9), left to right.
 * Android's own [android.content.res.Resources.getString] formats `%d` with the resource
 * locale, which turns numbers into Persian digits on fa devices; formatting the pattern
 * here with [Locale.US] keeps every number Latin and keeps the pattern itself translated.
 */
fun formatPattern(pattern: String, vararg args: Any): String =
    if (args.isEmpty()) pattern else String.format(Locale.US, pattern, *args)

/** Context variant of [formatPattern]: reads the raw pattern, then formats with Latin digits. */
fun formatResource(context: Context, @StringRes id: Int, vararg args: Any): String =
    formatPattern(context.resources.getString(id), *args)

/** Compose variant of [formatPattern]: reads the raw pattern, then formats with Latin digits. */
@Composable
fun resourceFormat(@StringRes id: Int, vararg args: Any): String =
    formatPattern(stringResource(id), *args)

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) {
        value /= 1024
        unit++
    }
    return if (value >= 100) {
        String.format(Locale.US, "%.0f %s", value, units[unit])
    } else {
        String.format(Locale.US, "%.1f %s", value, units[unit])
    }
}

fun formatSpeed(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0) "—" else "${formatBytes(bytesPerSecond)}/s"

fun formatEta(remainingBytes: Long, speedBps: Long): String? {
    if (speedBps <= 0 || remainingBytes <= 0) return null
    val seconds = remainingBytes / speedBps
    if (seconds <= 0) return null
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return when {
        hours > 0 -> String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        else -> String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

fun formatDate(epochMillis: Long): String {
    val format = java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US)
    return format.format(java.util.Date(epochMillis))
}

/** Compact timestamp for the download row, where space is tight. */
fun formatShortDateTime(epochMillis: Long): String {
    val format = java.text.SimpleDateFormat("MM/dd HH:mm", Locale.US)
    return format.format(java.util.Date(epochMillis))
}
