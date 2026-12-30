package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ir.rakhsh.dl.R
import ir.rakhsh.dl.storage.FileActions

/**
 * Rename dialog shared by the row menu, the selection bar and the detail page.
 *
 * The field starts with the base name, so typing a new word keeps the extension; typing a
 * full name with its own extension replaces it. The same validation the storage layer
 * uses runs here to keep the confirm button honest before anything touches the disk.
 */
@Composable
fun RenameDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val ext = remember(fileName) { extensionOf(fileName) }
    val base = remember(fileName) {
        if (ext.isNotEmpty()) fileName.dropLast(ext.length + 1) else fileName
    }
    var value by remember(fileName) { mutableStateOf(base) }
    val trimmed = value.trim()
    val valid = remember(trimmed, fileName) {
        trimmed.isNotEmpty() && FileActions.normaliseNewName(trimmed, fileName) != null
    }
    val unchanged = remember(trimmed, fileName) {
        FileActions.normaliseNewName(trimmed, fileName) == fileName
    }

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
                    text = stringResource(R.string.rename_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.rename_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.replace('\n', ' ') },
                    singleLine = true,
                    isError = trimmed.isEmpty() || !valid,
                    shape = RoundedCornerShape(16.dp),
                    placeholder = { Text(fileName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    suffix = if (ext.isNotEmpty() && !trimmed.endsWith(".$ext")) {
                        { Text(".$ext", color = scheme.onSurfaceVariant, maxLines = 1) }
                    } else {
                        null
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (valid && !unchanged) onConfirm(trimmed)
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (!valid && trimmed.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.rename_invalid),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.error,
                    )
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_cancel),
                        height = 44.dp,
                        modifier = Modifier.weight(1f),
                        onClick = onDismiss,
                    )
                    Spacer(Modifier.width(10.dp))
                    SoftPrimaryButton(
                        text = stringResource(R.string.rename_confirm),
                        height = 44.dp,
                        enabled = valid && !unchanged,
                        modifier = Modifier.weight(1f),
                        onClick = { onConfirm(trimmed) },
                    )
                }
            }
        }
    }
}

/** The trailing extension, when it looks like one; otherwise empty. */
private fun extensionOf(name: String): String {
    if (!name.contains('.')) return ""
    val ext = name.substringAfterLast('.')
    return if (ext.length in 1..10 && ext.all { it.isLetterOrDigit() }) ext else ""
}