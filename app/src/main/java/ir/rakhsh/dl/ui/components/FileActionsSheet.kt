package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.db.DownloadEntity
import ir.rakhsh.dl.storage.FileAction

/**
 * The single place the finished file's actions live. The row menu and the detail page both
 * open this, so opening, sharing and revealing a file behave identically everywhere.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionsSheet(
    entity: DownloadEntity,
    locationLabel: String,
    onAction: (FileAction) -> Unit,
    onRename: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    onShareQr: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Column(Modifier.padding(horizontal = 22.dp, vertical = 4.dp)) {
                Text(
                    text = entity.fileName,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = fileTypeName(entity.category) + " · " + locationLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.padding(top = 8.dp))

            FileActionRow(Icons.Rounded.OpenInNew, stringResource(R.string.action_open)) {
                onAction(FileAction.OPEN)
            }
            FileActionRow(Icons.Rounded.Tune, stringResource(R.string.open_with)) {
                onAction(FileAction.OPEN_WITH)
            }
            FileActionRow(Icons.Rounded.FolderOpen, stringResource(R.string.action_show_in_folder)) {
                onAction(FileAction.SHOW_IN_FOLDER)
            }
            FileActionRow(Icons.Rounded.Share, stringResource(R.string.action_share_file)) {
                onAction(FileAction.SHARE)
            }
            FileActionRow(Icons.Rounded.Edit, stringResource(R.string.action_rename)) {
                onRename()
            }
            FileActionRow(Icons.Rounded.ContentCopy, stringResource(R.string.action_copy_path)) {
                onAction(FileAction.COPY_PATH)
            }
            FileActionRow(Icons.Rounded.QrCode2, stringResource(R.string.action_share_qr)) {
                onShareQr()
            }
            FileActionRow(Icons.Rounded.Link, stringResource(R.string.action_copy_link)) {
                onAction(FileAction.COPY_LINK)
            }
            FileActionRow(
                if (entity.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock,
                stringResource(
                    if (entity.locked) R.string.action_unlock_file else R.string.action_lock_file,
                ),
            ) {
                onToggleLock()
            }
        }
    }
}

@Composable
private fun FileActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 13.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(18.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}
