package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ir.rakhsh.dl.R
import ir.rakhsh.dl.util.resourceFormat

/**
 * One delete dialog for the whole app — a single row or a group of selected rows.
 *
 * The menu only ever says "حذف"; this dialog asks the real question — remove the row and
 * keep the file, or remove the file from storage as well. A second destructive button in
 * the menu was easy to tap by accident and unclear about what it did.
 */
@Composable
fun DeleteDownloadDialog(
    fileName: String,
    hasFile: Boolean,
    onDismiss: () -> Unit,
    onRowOnly: () -> Unit,
    onWithFile: () -> Unit,
    fileCount: Int = 1,
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(22.dp)) {
                Text(
                    text = stringResource(R.string.delete_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = if (fileCount > 1) {
                        resourceFormat(R.string.delete_group_line, fileCount)
                    } else {
                        fileName
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(16.dp))

                DeleteChoice(
                    title = stringResource(R.string.delete_row_only),
                    description = stringResource(R.string.delete_row_only_desc),
                    icon = Icons.Rounded.PlaylistRemove,
                    tint = scheme.onSurfaceVariant,
                    onClick = onRowOnly,
                )

                if (hasFile) {
                    Spacer(Modifier.height(10.dp))
                    DeleteChoice(
                        title = stringResource(R.string.delete_with_file),
                        description = stringResource(R.string.delete_with_file_desc),
                        icon = Icons.Rounded.DeleteForever,
                        tint = scheme.error,
                        onClick = onWithFile,
                    )
                }

                Spacer(Modifier.height(16.dp))
                SoftSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    height = 48.dp,
                )
            }
        }
    }
}

/** A pill-shaped choice with its own icon and a single line of explanation. */
@Composable
private fun DeleteChoice(
    title: String,
    description: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = tint.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.24f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = tint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
