package ir.rakhsh.dl.ui.torrent

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ir.rakhsh.dl.R
import ir.rakhsh.dl.torrent.TorrentTask
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton

/**
 * Per-torrent transfer settings: seeding toggle plus optional download and upload caps.
 * Limits are typed in MB/s; an empty or zero field means unlimited.
 */
@Composable
fun TorrentSettingsDialog(
    task: TorrentTask,
    onDismiss: () -> Unit,
    onSave: (seeding: Boolean, speedLimitKbps: Int, uploadLimitKbps: Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var seeding by remember(task.id) { mutableStateOf(task.seeding) }
    var downText by remember(task.id) { mutableStateOf(mbLabel(task.speedLimitKbps)) }
    var upText by remember(task.id) { mutableStateOf(mbLabel(task.uploadLimitKbps)) }
    val downValue = parseLimit(downText)
    val upValue = parseLimit(upText)
    val downValid = downText.isBlank() || downValue != null
    val upValid = upText.isBlank() || upValue != null

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            tonalElevation = 4.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 22.dp)) {
                Text(
                    text = stringResource(R.string.torrent_settings_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = task.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.torrent_seed_title),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.torrent_seed_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(checked = seeding, onCheckedChange = { seeding = it })
                }

                Spacer(Modifier.height(14.dp))
                LimitField(
                    label = stringResource(R.string.torrent_download_limit),
                    hint = stringResource(R.string.torrent_limit_hint),
                    value = downText,
                    valid = downValid,
                    onChange = { downText = cleanNumber(it) },
                )
                Spacer(Modifier.height(10.dp))
                LimitField(
                    label = stringResource(R.string.torrent_upload_limit),
                    hint = stringResource(R.string.torrent_limit_hint),
                    value = upText,
                    valid = upValid,
                    onChange = { upText = cleanNumber(it) },
                )

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        height = 40.dp,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    SoftPrimaryButton(
                        text = stringResource(R.string.action_save),
                        enabled = downValid && upValid,
                        height = 40.dp,
                        onClick = {
                            onSave(
                                seeding,
                                (downValue ?: 0f).times(1024).toInt(),
                                (upValue ?: 0f).times(1024).toInt(),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun LimitField(
    label: String,
    hint: String,
    value: String,
    valid: Boolean,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        isError = !valid,
        shape = RoundedCornerShape(16.dp),
        label = { Text(label) },
        placeholder = { Text(hint) },
        suffix = { Text("MB/s") },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        modifier = Modifier.fillMaxWidth(),
    )
}

private fun mbLabel(kbps: Int): String {
    if (kbps <= 0) return ""
    val mb = kbps / 1024f
    return if (mb == mb.toInt().toFloat()) mb.toInt().toString() else String.format(java.util.Locale.US, "%.1f", mb)
}

private fun cleanNumber(input: String): String {
    val cleaned = input.replace(',', '.').filter { it.isDigit() || it == '.' }
    val firstDot = cleaned.indexOf('.')
    val unique = if (firstDot < 0) cleaned else {
        cleaned.take(firstDot + 1) + cleaned.drop(firstDot + 1).filter { it.isDigit() }
    }
    return unique.take(6)
}

private fun parseLimit(text: String): Float? {
    if (text.isBlank()) return 0f
    return text.toFloatOrNull()?.takeIf { it >= 0f && it <= 1024f }
}