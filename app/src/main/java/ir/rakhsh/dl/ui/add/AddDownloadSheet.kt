package ir.rakhsh.dl.ui.add

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.model.Category
import ir.rakhsh.dl.ui.components.CategoryColors
import ir.rakhsh.dl.ui.components.SoftChoicePill
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.errorLabel
import ir.rakhsh.dl.util.ClipboardLink
import ir.rakhsh.dl.util.extractLinks
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.util.resourceFormat
import kotlinx.coroutines.delay

/**
 * The "new download" sheet.
 *
 * One job, in order: take the link, say what the link is, let the user rename or re-file
 * it, and offer speed and queue options without turning them into a settings form. Every
 * block is a soft card so the eye follows a single column down to the start button.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddDownloadSheet(
    container: AppContainer,
    initialUrl: String,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val viewModel: AddDownloadViewModel = viewModel(
        key = "add-sheet",
        factory = viewModelFactory { initializer { AddDownloadViewModel(container) } },
    )
    val inspection by viewModel.inspection.collectAsStateWithLifecycle()
    val duplicate by viewModel.duplicate.collectAsStateWithLifecycle()
    val queueNames by viewModel.queueNames.collectAsStateWithLifecycle()

    var url by remember(initialUrl) { mutableStateOf(initialUrl) }
    var name by remember { mutableStateOf("") }
    var nameEdited by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf(Category.OTHER) }
    var categoryEdited by remember { mutableStateOf(false) }
    var startNow by remember { mutableStateOf(false) }
    var wifiOnly by remember { mutableStateOf(false) }
    var chargeOnly by remember { mutableStateOf(false) }
    var limitMb by remember { mutableStateOf(0f) }
    var queueName by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    /** True once the user has typed in the link field, so the clipboard never overwrites it. */
    var urlTyped by remember { mutableStateOf(false) }
    /** The link came from the clipboard, so the form says where it came from. */
    var fromClipboard by remember { mutableStateOf(false) }

    fun paste() {
        val text = clipboard.getText()?.text?.trim().orEmpty()
        if (text.isNotEmpty()) {
            url = text
            invalid = false
            urlTyped = false
            fromClipboard = false
            nameEdited = false
            categoryEdited = false
        }
    }

    // Opening the form is the moment to look at the clipboard: a copied link lands in the
    // field by itself instead of waiting for the user to press paste.
    LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank() || urlTyped || url.isNotBlank()) return@LaunchedEffect
        val link = ClipboardLink.read(context) ?: return@LaunchedEffect
        url = link
        fromClipboard = true
    }

    // While the form is open, a fresh copy (from the in-app browser, for example) is picked
    // up too — but only into an empty field the user has not touched.
    DisposableEffect(context) {
        val stop = ClipboardLink.observe(context) { link ->
            if (urlTyped || url.isNotBlank()) return@observe
            url = link
            fromClipboard = true
        }
        onDispose { stop() }
    }

    // As soon as a link looks complete, ask the server what it is — ADM's editor does this too.
    LaunchedEffect(url) {
        val trimmed = url.trim()
        nameEdited = false
        if (trimmed.startsWith("http")) {
            delay(350)
            viewModel.inspect(trimmed)
        }
    }

    // The name is known from the URL alone, so it appears before the server answers.
    LaunchedEffect(inspection.fileName) {
        val guessed = inspection.fileName ?: return@LaunchedEffect
        if (!nameEdited && name.isBlank()) name = guessed
        if (!categoryEdited) category = viewModel.guessCategory(guessed)
    }

    // The server answer can still correct the name, size and category.
    LaunchedEffect(inspection) {
        if (!inspection.hasResult) return@LaunchedEffect
        if (!nameEdited) {
            inspection.fileName?.let { name = it }
        }
        if (!categoryEdited) {
            category = viewModel.guessCategory(inspection.fileName)
        }
    }

    val linkCount = remember(url) { extractLinks(url).size }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_store),
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp)),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.add_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.add_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
            ) {
            Spacer(Modifier.height(4.dp))

            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    invalid = false
                    urlTyped = true
                    fromClipboard = false
                    nameEdited = false
                    categoryEdited = false
                },
                placeholder = { Text(stringResource(R.string.add_url_placeholder)) },
                singleLine = true,
                isError = invalid,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Link,
                        contentDescription = null,
                        modifier = Modifier.size(19.dp),
                    )
                },
                trailingIcon = {
                    Surface(
                        onClick = { paste() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .size(38.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = stringResource(R.string.action_paste),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            if (invalid) {
                Text(
                    text = stringResource(R.string.toast_invalid_url),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                )
            } else if (url.isBlank()) {
                Text(
                    text = stringResource(R.string.add_link_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                )
            } else if (fromClipboard) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.add_from_clipboard),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            LinkSummary(
                inspection = inspection,
                duplicate = duplicate,
                linkCount = linkCount,
            )

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    nameEdited = true
                    if (!categoryEdited) category = viewModel.guessCategory(name)
                },
                label = { Text(stringResource(R.string.add_name_label)) },
                placeholder = { Text(stringResource(R.string.add_name_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.add_category),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))

            // All seven categories must be reachable: wrap instead of scrolling them off
            // the screen edge, where the last one was getting cut in half.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Category.entries.forEach { option ->
                    CategoryPill(
                        category = option,
                        selected = category == option,
                        onClick = {
                            category = option
                            categoryEdited = true
                        },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.add_category_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp),
            )

            Spacer(Modifier.height(16.dp))

            OutlinedTextField(
                value = queueName,
                onValueChange = { queueName = it },
                label = { Text(stringResource(R.string.add_queue_label)) },
                placeholder = { Text(stringResource(R.string.add_queue_placeholder)) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            if (queueNames.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    queueNames.forEach { existing ->
                        SoftChoicePill(
                            text = existing,
                            selected = queueName.trim() == existing,
                            onClick = {
                                queueName = if (queueName.trim() == existing) "" else existing
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.add_section_options),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.add_speed_limit),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.add_speed_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = if (limitMb == 0f) {
                                stringResource(R.string.unlimited)
                            } else {
                                ltr("${limitMb.toInt()} MB/s")
                            },
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    Slider(
                        value = limitMb,
                        onValueChange = { limitMb = it },
                        valueRange = 0f..10f,
                        steps = 9,
                    )

                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(MaterialTheme.colorScheme.outlineVariant),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.add_start_now),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.add_start_now_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = startNow, onCheckedChange = { startNow = it })
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Wifi,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.add_wifi_only),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.add_wifi_only_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = wifiOnly, onCheckedChange = { wifiOnly = it })
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatteryChargingFull,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.add_charge_only),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = stringResource(R.string.add_charge_only_desc),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = chargeOnly, onCheckedChange = { chargeOnly = it })
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 18.dp),
            ) {
                SoftPrimaryButton(
                    text = if (linkCount > 1) {
                        resourceFormat(R.string.add_start_many, linkCount)
                    } else {
                        stringResource(R.string.add_start)
                    },
                    icon = Icons.Rounded.Download,
                    enabled = linkCount > 0,
                    height = 54.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        if (linkCount == 0) {
                            invalid = true
                        } else {
                            viewModel.submit(
                                raw = url,
                                name = name,
                                category = category,
                                priority = startNow,
                                speedLimitKbps = (limitMb * 1024).toInt(),
                                wifiOnly = wifiOnly,
                                chargeOnly = chargeOnly,
                                queueName = queueName,
                            )
                            onDismiss()
                        }
                    },
                )
            }
        }
    }
}

/** One line that answers "what is this link?" before the user commits to it. */
@Composable
private fun LinkSummary(
    inspection: LinkInspection,
    duplicate: Boolean,
    linkCount: Int,
) {
    val scheme = MaterialTheme.colorScheme
    val error = inspection.errorCode

    when {
        error != null -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = scheme.onErrorContainer,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = errorLabel(error),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onErrorContainer,
                )
            }
        }

        inspection.inspecting -> Surface(
            shape = RoundedCornerShape(16.dp),
            color = scheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = scheme.primary,
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.inspecting),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }

        inspection.hasResult -> Column(Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.primary.copy(alpha = 0.07f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = inspection.fileName ?: stringResource(R.string.inspect_no_name),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        SummaryFact(
                            label = stringResource(R.string.add_detect_size),
                            value = if (inspection.sizeBytes > 0) {
                                formatBytes(inspection.sizeBytes)
                            } else {
                                stringResource(R.string.add_detect_unknown)
                            },
                        )
                        SummaryFact(
                            label = stringResource(
                                if (inspection.resumeSupported) {
                                    R.string.add_detect_resume
                                } else {
                                    R.string.add_detect_single
                                },
                            ),
                            value = null,
                            dotColor = if (inspection.resumeSupported) scheme.primary else scheme.tertiary,
                        )
                    }
                }
            }

            if (duplicate) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = scheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.duplicate_warning),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }

        linkCount > 1 -> Text(
            text = resourceFormat(R.string.add_link_ready_many, linkCount),
            style = MaterialTheme.typography.labelSmall,
            color = scheme.primary,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun SummaryFact(label: String, value: String?, dotColor: androidx.compose.ui.graphics.Color? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (dotColor != null) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = if (value != null) "$label ${ltr(value)}" else label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun CategoryPill(category: Category, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val accent = CategoryColors.of(category)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else scheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) accent.copy(alpha = 0.5f) else scheme.outlineVariant,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = categoryIcon(category),
                contentDescription = null,
                tint = if (selected) accent else scheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = categoryLabel(category),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) scheme.onSurface else scheme.onSurfaceVariant,
            )
        }
    }
}

private fun categoryIcon(category: Category): ImageVector = when (category) {
    Category.VIDEO -> Icons.Rounded.Movie
    Category.MUSIC -> Icons.Rounded.MusicNote
    Category.IMAGE -> Icons.Rounded.Image
    Category.DOCUMENT -> Icons.Rounded.Description
    Category.ARCHIVE -> Icons.Rounded.FolderZip
    Category.APK -> Icons.Rounded.Android
    Category.OTHER -> Icons.Rounded.InsertDriveFile
}

@Composable
private fun categoryLabel(category: Category): String = when (category) {
    Category.VIDEO -> stringResource(R.string.category_video)
    Category.MUSIC -> stringResource(R.string.category_music)
    Category.IMAGE -> stringResource(R.string.category_image)
    Category.DOCUMENT -> stringResource(R.string.category_document)
    Category.ARCHIVE -> stringResource(R.string.category_archive)
    Category.APK -> stringResource(R.string.category_apk)
    Category.OTHER -> stringResource(R.string.category_other)
}
