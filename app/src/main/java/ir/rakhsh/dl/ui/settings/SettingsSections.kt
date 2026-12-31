package ir.rakhsh.dl.ui.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.BuildConfig
import ir.rakhsh.dl.Features
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.prefs.AccentColor
import ir.rakhsh.dl.data.prefs.SortOrder
import ir.rakhsh.dl.data.prefs.ThemeMode
import ir.rakhsh.dl.data.prefs.UserAgentMode
import ir.rakhsh.dl.ui.canAskNotificationPermission
import ir.rakhsh.dl.ui.components.SoftActionDialog
import ir.rakhsh.dl.ui.components.SoftActionStyle
import ir.rakhsh.dl.ui.components.SoftChoicePill
import ir.rakhsh.dl.ui.components.SegmentOption
import ir.rakhsh.dl.ui.components.SoftDangerButton
import ir.rakhsh.dl.ui.components.SoftDialogAction
import ir.rakhsh.dl.ui.components.SoftDivider
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftInputDialog
import ir.rakhsh.dl.ui.components.SoftPill
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.ui.components.SoftSegmentedChoice
import ir.rakhsh.dl.ui.components.SoftSmallButton
import ir.rakhsh.dl.ui.components.SoftTopBar
import ir.rakhsh.dl.ui.notificationsAllowed
import ir.rakhsh.dl.ui.openNotificationSettings
import ir.rakhsh.dl.update.UpdateChecker
import ir.rakhsh.dl.update.UpdateState
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.util.formatResource
import ir.rakhsh.dl.util.resourceFormat
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val pagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)
private val pageSpacing = Arrangement.spacedBy(12.dp)

@Composable
private fun rememberSettingsViewModel(container: AppContainer): SettingsViewModel =
    viewModel(factory = viewModelFactory { initializer { SettingsViewModel(container) } })

@Composable
fun DownloadSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SettingsScaffold(title = stringResource(R.string.section_download), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item { PresetCard(settings = settings, onPick = viewModel::applyPreset) }

            item {
                SettingsCard(title = null) {
                    SliderRow(
                        title = stringResource(R.string.pref_max_concurrent),
                        description = stringResource(R.string.pref_max_concurrent_desc),
                        value = settings.maxConcurrent.toFloat(),
                        range = 1f..5f,
                        steps = 3,
                        valueLabel = settings.maxConcurrent.toString(),
                        onChange = { viewModel.setMaxConcurrent(it.roundToInt()) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_connections),
                        description = stringResource(R.string.pref_connections_desc),
                        value = settings.connectionsPerDownload.toFloat(),
                        range = 1f..32f,
                        steps = 30,
                        valueLabel = settings.connectionsPerDownload.toString(),
                        onChange = { viewModel.setConnections(it.roundToInt()) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_retry),
                        description = stringResource(R.string.pref_retry_desc),
                        value = settings.retryAttempts.toFloat(),
                        range = 0f..8f,
                        steps = 7,
                        valueLabel = settings.retryAttempts.toString(),
                        onChange = { viewModel.setRetryAttempts(it.roundToInt()) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_buffer),
                        description = stringResource(R.string.pref_buffer_desc),
                        value = settings.bufferSizeKb.toFloat(),
                        range = 16f..256f,
                        steps = 14,
                        valueLabel = "${settings.bufferSizeKb} KB",
                        onChange = { viewModel.setBufferSizeKb((it / 16).roundToInt() * 16) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_speed_limit),
                        description = stringResource(R.string.pref_speed_limit_desc),
                        value = settings.speedLimitKbps / 1024f,
                        range = 0f..20f,
                        steps = 19,
                        valueLabel = if (settings.speedLimitKbps == 0) {
                            stringResource(R.string.unlimited)
                        } else {
                            "${settings.speedLimitKbps / 1024} MB/s"
                        },
                        onChange = { viewModel.setSpeedLimit((it * 1024).roundToInt()) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_bg_speed_limit),
                        description = stringResource(R.string.pref_bg_speed_limit_desc),
                        value = settings.backgroundSpeedLimitKbps / 1024f,
                        range = 0f..20f,
                        steps = 19,
                        valueLabel = if (settings.backgroundSpeedLimitKbps == 0) {
                            stringResource(R.string.unlimited)
                        } else {
                            "${settings.backgroundSpeedLimitKbps / 1024} MB/s"
                        },
                        onChange = { viewModel.setBackgroundSpeedLimit((it * 1024).roundToInt()) },
                    )
                    SoftDivider()
                    ChoiceRow(
                        title = stringResource(R.string.pref_part_size),
                        options = listOf(
                            256 to R.string.part_size_256,
                            512 to R.string.part_size_512,
                            1024 to R.string.part_size_1m,
                            2048 to R.string.part_size_2m,
                            4096 to R.string.part_size_4m,
                            8192 to R.string.part_size_8m,
                        ),
                        selected = settings.partSizeKb,
                        onSelect = { viewModel.setPartSize(it) },
                    )
                    Text(
                        text = stringResource(R.string.pref_part_size_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_behaviour)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_smart_split),
                        description = stringResource(R.string.pref_smart_split_desc),
                        checked = settings.smartSplit,
                        onChange = { viewModel.setSmartSplit(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_dynamic_split),
                        description = stringResource(R.string.pref_dynamic_split_desc),
                        checked = settings.dynamicSplit,
                        onChange = { viewModel.setDynamicSplit(it) },
                    )
                    SoftDivider()
                    ChoiceRow(
                        title = stringResource(R.string.pref_hls_quality),
                        options = listOf(
                            0 to R.string.quality_best,
                            1080 to R.string.quality_1080,
                            720 to R.string.quality_720,
                            480 to R.string.quality_480,
                        ),
                        selected = settings.hlsMaxHeight,
                        onSelect = { viewModel.setHlsMaxHeight(it) },
                    )
                    Text(
                        text = stringResource(R.string.pref_hls_quality_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_remove_after),
                        description = stringResource(R.string.pref_remove_after_desc),
                        checked = settings.removeAfterComplete,
                        onChange = { viewModel.setRemoveAfterComplete(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_auto_resume),
                        description = stringResource(R.string.pref_auto_resume_desc),
                        checked = settings.autoResume,
                        onChange = { viewModel.setAutoResume(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_wifi_only),
                        description = stringResource(R.string.pref_wifi_only_desc),
                        checked = settings.wifiOnly,
                        onChange = { viewModel.setWifiOnly(it) },
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_list)) {
                    ChoiceRow(
                        title = stringResource(R.string.pref_sort),
                        options = SortOrder.entries.map { it to sortLabel(it) },
                        selected = settings.sortOrder,
                        onSelect = { viewModel.setSortOrder(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_compact),
                        description = stringResource(R.string.pref_compact_desc),
                        checked = settings.compactList,
                        onChange = { viewModel.setCompactList(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_confirm_delete),
                        description = stringResource(R.string.pref_confirm_delete_desc),
                        checked = settings.confirmDelete,
                        onChange = { viewModel.setConfirmDelete(it) },
                    )
                }
            }
        }
    }
}

@Composable
fun AppearanceSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SettingsScaffold(title = stringResource(R.string.section_appearance), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item {
                SettingsCard(title = null) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            text = stringResource(R.string.pref_theme),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                        SoftSegmentedChoice(
                            options = listOf(
                                SegmentOption(
                                    value = ThemeMode.SYSTEM,
                                    label = stringResource(R.string.pref_theme_system),
                                    icon = Icons.Rounded.BrightnessAuto,
                                ),
                                SegmentOption(
                                    value = ThemeMode.LIGHT,
                                    label = stringResource(R.string.pref_theme_light),
                                    icon = Icons.Rounded.LightMode,
                                    iconTint = Color(0xFFF59E0B),
                                ),
                                SegmentOption(
                                    value = ThemeMode.DARK,
                                    label = stringResource(R.string.pref_theme_dark),
                                    icon = Icons.Rounded.DarkMode,
                                    iconTint = Color(0xFF6366F1),
                                ),
                            ),
                            selected = settings.themeMode,
                            onSelect = { viewModel.setTheme(it) },
                        )
                    }
                    SoftDivider()
                    AccentRow(
                        selected = settings.accent,
                        enabled = !settings.dynamicColor,
                        onSelect = { viewModel.setAccent(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_dynamic_color),
                        description = stringResource(R.string.pref_dynamic_color_desc),
                        checked = settings.dynamicColor,
                        onChange = { viewModel.setDynamicColor(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_amoled),
                        description = stringResource(R.string.pref_amoled_desc),
                        checked = settings.amoled,
                        onChange = { viewModel.setAmoled(it) },
                    )
                    SoftDivider()
                    SliderRow(
                        title = stringResource(R.string.pref_font_scale),
                        description = stringResource(R.string.pref_font_scale_desc),
                        value = settings.fontScale,
                        range = 0.85f..1.3f,
                        steps = 8,
                        valueLabel = "${(settings.fontScale * 100).roundToInt()}%",
                        onChange = { raw ->
                            val snapped = (Math.round(raw / 0.05f) * 0.05f)
                            viewModel.setFontScale(snapped)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun NotificationsSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(context.notificationsAllowed()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        allowed = granted || context.notificationsAllowed()
        // Permanently denied: the prompt no longer appears, so lead the user to settings.
        if (!allowed && !context.canAskNotificationPermission()) {
            container.lock.armInternalRoundTrip()
            context.openNotificationSettings()
        }
    }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                allowed = context.notificationsAllowed()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    SettingsScaffold(
        title = stringResource(R.string.section_notifications),
        onBack = onBack,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                item {
                    SettingsCard(title = stringResource(R.string.permission_system_title)) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.section_notifications),
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                SoftPill(
                                    text = if (allowed) {
                                        stringResource(R.string.permission_granted_pill)
                                    } else {
                                        stringResource(R.string.permission_not_granted_pill)
                                    },
                                    tint = if (allowed) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.error
                                    },
                                    background = if (allowed) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.8f)
                                    } else {
                                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                                    },
                                )
                            }
                            if (!allowed) {
                                SoftPrimaryButton(
                                    text = stringResource(R.string.permission_enable),
                                    onClick = {
                                        container.lock.armInternalRoundTrip()
                                        val started = runCatching {
                                            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }.isSuccess
                                        if (!started) context.openNotificationSettings()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 46.dp,
                                )
                                SoftSecondaryButton(
                                    text = stringResource(R.string.permission_open_settings),
                                    onClick = {
                                        container.lock.armInternalRoundTrip()
                                        context.openNotificationSettings()
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 46.dp,
                                )
                            }
                        }
                    }
                }
            }
            item {
                SettingsCard(title = null) {
                    SwitchRow(
                        title = stringResource(R.string.pref_notify),
                        description = stringResource(R.string.pref_notify_desc),
                        checked = settings.notifyProgress,
                        onChange = { viewModel.setNotify(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_vibrate),
                        description = null,
                        checked = settings.vibrate,
                        onChange = { viewModel.setVibrate(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_sound),
                        description = null,
                        checked = settings.sound,
                        onChange = { viewModel.setSound(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_open_after),
                        description = stringResource(R.string.pref_open_after_desc),
                        checked = settings.openAfterComplete,
                        onChange = { viewModel.setOpenAfterComplete(it) },
                    )
                    SoftDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_notify_on_complete),
                        description = stringResource(R.string.pref_notify_on_complete_desc),
                        checked = settings.notifyOnComplete,
                        onChange = { viewModel.setNotifyOnComplete(it) },
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_clipboard)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_clipboard),
                        description = stringResource(R.string.pref_clipboard_desc),
                        checked = settings.clipboardPrompt,
                        onChange = { viewModel.setClipboard(it) },
                    )
                }
            }
        }
    }
}

/** Monday-first weekday chips; a schedule can run only on the days that are switched on. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DayPicker(days: Set<Int>, onToggle: (Int) -> Unit) {
    val labels = listOf(
        1 to R.string.day_mon,
        2 to R.string.day_tue,
        3 to R.string.day_wed,
        4 to R.string.day_thu,
        5 to R.string.day_fri,
        6 to R.string.day_sat,
        7 to R.string.day_sun,
    )
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(
            text = stringResource(R.string.pref_schedule_days),
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            labels.forEach { (day, label) ->
                SoftChoicePill(
                    text = stringResource(label),
                    selected = day in days,
                    onClick = { onToggle(day) },
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.schedule_days_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun ScheduleSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    SettingsScaffold(title = stringResource(R.string.section_schedule), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item {
                SettingsCard(title = null) {
                    SwitchRow(
                        title = stringResource(R.string.pref_schedule),
                        description = stringResource(R.string.pref_schedule_desc),
                        checked = settings.scheduleEnabled,
                        onChange = { viewModel.setScheduleEnabled(it) },
                    )
                    if (settings.scheduleEnabled) {
                        SoftDivider()
                        HourRow(
                            title = stringResource(R.string.pref_schedule_start),
                            hour = settings.scheduleStartHour,
                            onChange = { viewModel.setScheduleStart(it) },
                        )
                        SoftDivider()
                        HourRow(
                            title = stringResource(R.string.pref_schedule_end),
                            hour = settings.scheduleEndHour,
                            onChange = { viewModel.setScheduleEnd(it) },
                        )
                        SoftDivider()
                        DayPicker(
                            days = settings.scheduleDays,
                            onToggle = { day ->
                                val next = if (day in settings.scheduleDays) {
                                    settings.scheduleDays - day
                                } else {
                                    settings.scheduleDays + day
                                }
                                viewModel.setScheduleDays(next)
                            },
                        )
                        SoftDivider()
                        SwitchRow(
                            title = stringResource(R.string.pref_charge_only),
                            description = stringResource(R.string.pref_charge_only_desc),
                            checked = settings.chargeOnly,
                            onChange = { viewModel.setChargeOnly(it) },
                        )
                    }
                }
            }

            item {
                Text(
                    text = stringResource(R.string.schedule_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
fun NetworkSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var uaDialog by remember { mutableStateOf(false) }

    SettingsScaffold(title = stringResource(R.string.section_network), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item {
                SettingsCard(title = null) {
                    ChoiceRow(
                        title = stringResource(R.string.pref_user_agent),
                        options = listOf(
                            UserAgentMode.DEFAULT to R.string.ua_default,
                            UserAgentMode.DESKTOP to R.string.ua_desktop,
                            UserAgentMode.CUSTOM to R.string.ua_custom,
                        ),
                        selected = settings.userAgentMode,
                        onSelect = { mode ->
                            if (mode == UserAgentMode.CUSTOM) uaDialog = true
                            viewModel.setUserAgentMode(mode)
                        },
                    )
                    if (settings.userAgentMode == UserAgentMode.CUSTOM) {
                        Text(
                            text = settings.customUserAgent.ifBlank {
                                stringResource(R.string.ua_not_set)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    SoftDivider()
                    Text(
                        text = stringResource(R.string.ua_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            item {
                ProxyCard(
                    initial = settings.proxy,
                    onSave = { viewModel.setProxy(it) },
                )
            }

            item {
                TextSettingCard(
                    title = stringResource(R.string.pref_proxy_bypass),
                    description = stringResource(R.string.pref_proxy_bypass_desc),
                    placeholder = stringResource(R.string.pref_proxy_bypass_hint),
                    initial = settings.proxyBypass,
                    singleLine = false,
                    onSave = { viewModel.setProxyBypass(it) },
                )
            }

            item {
                TextSettingCard(
                    title = stringResource(R.string.pref_site_connections),
                    description = stringResource(R.string.pref_site_connections_desc),
                    placeholder = stringResource(R.string.pref_site_connections_hint),
                    initial = ir.rakhsh.dl.util.SiteConnections.toLines(settings.siteConnections),
                    singleLine = false,
                    onSave = { text ->
                        viewModel.setSiteConnections(ir.rakhsh.dl.util.SiteConnections.fromLines(text))
                    },
                )
            }

            item {
                TextSettingCard(
                    title = stringResource(R.string.pref_site_headers),
                    description = stringResource(R.string.pref_site_headers_desc),
                    placeholder = stringResource(R.string.pref_site_headers_hint),
                    initial = ir.rakhsh.dl.util.SiteHeaders.toLines(settings.siteHeaders),
                    singleLine = false,
                    onSave = { text ->
                        viewModel.setSiteHeaders(ir.rakhsh.dl.util.SiteHeaders.fromLines(text))
                    },
                )
            }

            item {
                SettingsCard(title = stringResource(R.string.section_capture)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_quick_capture),
                        description = stringResource(R.string.pref_quick_capture_desc),
                        checked = settings.quickCapture,
                        onChange = { viewModel.setQuickCapture(it) },
                    )
                    Text(
                        text = stringResource(R.string.quick_capture_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }

    if (uaDialog) {
        UserAgentDialog(
            initial = settings.customUserAgent,
            onDismiss = { uaDialog = false },
            onSave = {
                viewModel.setCustomUserAgent(it)
                viewModel.setUserAgentMode(UserAgentMode.CUSTOM)
                uaDialog = false
            },
        )
    }
}

@Composable
fun StorageSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    var pickFolder by remember { mutableStateOf(false) }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) {
            // Persisting the grant is what lets background downloads keep writing after a reboot.
            runCatching {
                container.context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                        android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            viewModel.setDownloadTree(uri.toString())
        }
    }

    androidx.compose.runtime.LaunchedEffect(pickFolder) {
        if (pickFolder) {
            folderPicker.launch(null)
            pickFolder = false
        }
    }

    SettingsScaffold(title = stringResource(R.string.section_storage), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item {
                SettingsCard(title = null) {
                    InfoRow(
                        label = stringResource(R.string.pref_storage),
                        value = viewModel.storageLabel,
                    )
                    SoftDivider()
                    InfoRow(
                        label = stringResource(R.string.pref_free_space),
                        value = ltr(formatBytes(viewModel.freeSpaceBytes)),
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_folder)) {
                    Text(
                        text = stringResource(R.string.folder_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    FolderNameRow(
                        value = settings.downloadFolder,
                        onChange = viewModel::setDownloadFolder,
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_saf)) {
                    Text(
                        text = stringResource(R.string.saf_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SoftSmallButton(
                            text = stringResource(R.string.saf_pick),
                            onClick = { pickFolder = true },
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                        )
                        if (settings.downloadTreeUri.isNotBlank()) {
                            SoftSmallButton(
                                text = stringResource(R.string.saf_clear),
                                onClick = { viewModel.setDownloadTree("") },
                                height = 44.dp,
                            )
                        }
                    }
                    if (settings.downloadTreeUri.isNotBlank()) {
                        Text(
                            text = stringResource(R.string.saf_active),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_category_folders)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_category_folders),
                        description = stringResource(R.string.pref_category_folders_desc),
                        checked = settings.categoryFolders,
                        onChange = viewModel::setCategoryFolders,
                    )
                }
            }

            item {
                SiteRulesCard(
                    json = settings.siteFolders,
                    onChange = viewModel::setSiteFolders,
                )
            }
        }
    }
}

/**
 * Rules of "everything from this site goes into that folder". They are stored as JSON so the
 * list travels with a backup, and a rule wins over the category sub-folder.
 */
@Composable
private fun SiteRulesCard(json: String, onChange: (String) -> Unit) {
    val rules = remember(json) { ir.rakhsh.dl.storage.SiteFolders.parse(json) }
    var adding by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf("") }
    var folder by remember { mutableStateOf("") }

    SettingsCard(title = stringResource(R.string.section_site_folders)) {
        Text(
            text = stringResource(R.string.site_folders_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        )

        rules.forEach { rule ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(rule.host, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = rule.folder,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SoftIconButton(
                    onClick = {
                        onChange(
                            ir.rakhsh.dl.storage.SiteFolders.encode(
                                rules.filterNot { it.host == rule.host },
                            ),
                        )
                    },
                    icon = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.action_delete),
                    size = 36.dp,
                )
            }
        }

        if (adding) {
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text(stringResource(R.string.site_rule_host)) },
                placeholder = { Text("example.com") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = folder,
                onValueChange = {
                    folder = ir.rakhsh.dl.storage.SiteFolders.sanitizeFolder(it)
                },
                label = { Text(stringResource(R.string.site_rule_folder)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SoftSmallButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = {
                        adding = false
                        host = ""
                        folder = ""
                    },
                    height = 44.dp,
                )
                SoftPrimaryButton(
                    text = stringResource(R.string.action_add),
                    onClick = {
                        val cleanHost = host.trim().lowercase().removePrefix("www.")
                        val cleanFolder = ir.rakhsh.dl.storage.SiteFolders.sanitizeFolder(folder)
                        if (cleanHost.isNotBlank() && cleanFolder.isNotBlank()) {
                            val next = (rules.filterNot { it.host == cleanHost } +
                                ir.rakhsh.dl.storage.SiteFolderRule(cleanHost, cleanFolder))
                            onChange(ir.rakhsh.dl.storage.SiteFolders.encode(next))
                            adding = false
                            host = ""
                            folder = ""
                        }
                    },
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                )
            }
        } else {
            SoftSmallButton(
                text = stringResource(R.string.site_rule_new),
                onClick = { adding = true },
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 10.dp),
                height = 44.dp,
            )
        }
    }
}

@Composable
private fun FolderNameRow(value: String, onChange: (String) -> Unit) {
    var draft by remember(value) { mutableStateOf(value) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            shape = RoundedCornerShape(16.dp),
            value = draft,
            onValueChange = { input ->
                draft = input.filter { ch -> ch.isLetterOrDigit() || ch == '-' || ch == '_' }.take(40)
            },
            singleLine = true,
            label = { Text(stringResource(R.string.folder_name)) },
            modifier = Modifier.weight(1f),
        )
        SoftSmallButton(
            text = stringResource(R.string.action_save),
            onClick = { onChange(draft.ifBlank { "Rakhsh" }) },
            enabled = draft != value,
            height = 44.dp,
        )
    }
}

@Composable
fun BackupSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val viewModel = rememberSettingsViewModel(container)
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var busy by remember { mutableStateOf(false) }

    // One password for this screen: it protects the exported file and unlocks imported ones.
    var lockFile by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var askPasswordFor by remember { mutableStateOf<AskPassword?>(null) }

    // The Google sign-in redirect lands in MainActivity; this shows how it went.
    val driveResult by container.driveMessage.collectAsStateWithLifecycle()
    LaunchedEffect(driveResult) {
        val result = driveResult ?: return@LaunchedEffect
        container.driveMessage.value = null
        snackbar.showSnackbar(
            when {
                result.isBlank() -> context.getString(R.string.drive_failed)
                result == ir.rakhsh.dl.data.backup.DriveBackup.CONNECTED_MARK ->
                    context.getString(R.string.drive_connected_short)
                else -> context.getString(R.string.drive_connected, result)
            },
        )
    }

    fun report(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    fun runImport(text: String, pass: String?) {
        scope.launch {
            busy = true
            val message = runCatching { container.backup.importJson(text, pass) }.fold(
                onSuccess = { summary ->
                    formatResource(context, R.string.backup_import_done, summary.queued, summary.skipped)
                },
                onFailure = {
                    if (it is ir.rakhsh.dl.data.backup.BackupLockedException) {
                        context.getString(R.string.backup_needs_password)
                    } else {
                        context.getString(R.string.backup_failed)
                    }
                },
            )
            busy = false
            snackbar.showSnackbar(message)
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val secret = if (lockFile) password.takeIf { it.isNotBlank() } else null
            val message = runCatching { container.backup.exportTo(uri, secret) }.fold(
                onSuccess = { count -> formatResource(context, R.string.backup_export_done, count) },
                onFailure = { context.getString(R.string.backup_failed) },
            )
            busy = false
            snackbar.showSnackbar(message)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = runCatching { container.backup.importFrom(uri) }.getOrNull()
            if (text == null) {
                report(context.getString(R.string.backup_failed))
                return@launch
            }
            if (container.backup.isLocked(text) && password.isBlank()) {
                // Keep the file in hand; the dialog supplies the password and imports it.
                askPasswordFor = AskPassword.Local(text)
            } else {
                runImport(text, password.takeIf { it.isNotBlank() })
            }
        }
    }

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar, modifier = Modifier.navigationBarsPadding()) },
        topBar = {
            SoftTopBar {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.section_backup),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .padding(inner)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 28.dp, top = 4.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsCard(title = stringResource(R.string.backup_lock_title)) {
                    SwitchRow(
                        title = stringResource(R.string.backup_encrypt),
                        description = stringResource(R.string.backup_encrypt_desc),
                        checked = lockFile,
                        onChange = { lockFile = it },
                    )
                    if (lockFile) {
                        PasswordField(
                            value = password,
                            label = stringResource(R.string.backup_password_hint),
                            onValueChange = { password = it },
                        )
                    }
                }
            }

            item {
                SettingsCard(title = null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SoftSmallButton(
                            text = stringResource(R.string.backup_export),
                            onClick = { exportLauncher.launch("rakhsh-backup.json") },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                        )

                        SoftSmallButton(
                            text = stringResource(R.string.backup_import),
                            onClick = { importLauncher.launch(arrayOf("application/json")) },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                        )
                    }
                    Text(
                        text = stringResource(R.string.backup_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                    )
                }
            }

            item {
                WebDavCard(
                    initial = settings,
                    busy = busy,
                    onSave = { url, user, pass -> viewModel.setWebDav(url, user, pass) },
                    onUpload = {
                        scope.launch {
                            busy = true
                            val secret = if (lockFile) password.takeIf { it.isNotBlank() } else null
                            val message = runCatching { container.backup.uploadToWebDav(secret) }.fold(
                                onSuccess = { context.getString(R.string.webdav_upload_done) },
                                onFailure = { context.getString(R.string.webdav_failed) },
                            )
                            busy = false
                            snackbar.showSnackbar(message)
                        }
                    },
                    onRestore = {
                        scope.launch {
                            busy = true
                            val message = runCatching {
                                container.backup.restoreFromWebDav(password.takeIf { it.isNotBlank() })
                            }.fold(
                                onSuccess = { summary ->
                                    formatResource(
                                        context,
                                        R.string.backup_import_done,
                                        summary.queued,
                                        summary.skipped,
                                    )
                                },
                                onFailure = {
                                    if (it is ir.rakhsh.dl.data.backup.BackupLockedException) {
                                        context.getString(R.string.backup_needs_password)
                                    } else {
                                        context.getString(R.string.webdav_failed)
                                    }
                                },
                            )
                            busy = false
                            snackbar.showSnackbar(message)
                        }
                    },
                    onTest = { url, user, pass ->
                        scope.launch {
                            busy = true
                            val message = runCatching {
                                container.backup.testWebDav(url, user, pass)
                            }.fold(
                                onSuccess = { context.getString(R.string.webdav_test_ok) },
                                onFailure = { context.getString(R.string.webdav_test_failed) },
                            )
                            busy = false
                            snackbar.showSnackbar(message)
                        }
                    },
                )
            }

            item {
                SettingsCard(title = stringResource(R.string.section_backup_auto)) {
                    SwitchRow(
                        title = stringResource(R.string.backup_auto_title),
                        description = stringResource(R.string.backup_auto_desc),
                        checked = settings.autoBackupEnabled,
                        enabled = !busy,
                        onChange = { enabled ->
                            scope.launch { container.settings.setAutoBackup(enabled) }
                        },
                    )
                }
            }

            if (Features.driveBackup) item {
                DriveCard(
                    settings = settings,
                    busy = busy,
                    onConnect = {
                        scope.launch {
                            val result = runCatching { container.driveBackup.beginAuthorization() }
                            val url = result.getOrNull()
                            if (url == null) {
                                report(context.getString(R.string.drive_needs_client_id))
                            } else {
                                val opened = runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                }.isSuccess
                                if (!opened) report(context.getString(R.string.drive_failed))
                            }
                        }
                    },
                    onDisconnect = {
                        scope.launch {
                            runCatching { container.driveBackup.disconnect() }
                            report(context.getString(R.string.drive_disconnected))
                        }
                    },
                    onUpload = {
                        scope.launch {
                            busy = true
                            val secret = if (lockFile) password.takeIf { it.isNotBlank() } else null
                            val message = runCatching { container.backup.uploadToDrive(secret) }.fold(
                                onSuccess = { context.getString(R.string.webdav_upload_done) },
                                onFailure = { context.getString(R.string.drive_failed) },
                            )
                            busy = false
                            snackbar.showSnackbar(message)
                        }
                    },
                    onRestore = {
                        scope.launch {
                            busy = true
                            val message = runCatching {
                                container.backup.restoreFromDrive(password.takeIf { it.isNotBlank() })
                            }.fold(
                                onSuccess = { summary ->
                                    formatResource(
                                        context,
                                        R.string.backup_import_done,
                                        summary.queued,
                                        summary.skipped,
                                    )
                                },
                                onFailure = {
                                    if (it is ir.rakhsh.dl.data.backup.BackupLockedException) {
                                        context.getString(R.string.backup_needs_password)
                                    } else {
                                        context.getString(R.string.drive_failed)
                                    }
                                },
                            )
                            busy = false
                            snackbar.showSnackbar(message)
                        }
                    },
                )
            }
        }
    }

    askPasswordFor?.let { ask ->
        var typed by remember(ask) { mutableStateOf("") }
        SoftInputDialog(
            onDismiss = { askPasswordFor = null },
            title = stringResource(R.string.backup_password_title),
            confirmText = stringResource(R.string.action_open),
            dismissText = stringResource(R.string.action_cancel),
            confirmEnabled = typed.isNotBlank(),
            onConfirm = {
                askPasswordFor = null
                when (ask) {
                    is AskPassword.Local -> runImport(ask.text, typed)
                    is AskPassword.Remote -> scope.launch {
                        busy = true
                        val message = runCatching {
                            container.backup.restoreFromWebDav(typed)
                        }.fold(
                            onSuccess = { summary ->
                                formatResource(
                                    context,
                                    R.string.backup_import_done,
                                    summary.queued,
                                    summary.skipped,
                                )
                            },
                            onFailure = { context.getString(R.string.backup_failed) },
                        )
                        busy = false
                        snackbar.showSnackbar(message)
                    }
                }
            },
        ) {
            PasswordField(
                value = typed,
                label = stringResource(R.string.backup_password_hint),
                onValueChange = { typed = it },
                outerPadding = false,
            )
        }
    }
}

/** Where the pending password is needed. */
private sealed interface AskPassword {
    data class Local(val text: String) : AskPassword
    data object Remote : AskPassword
}

/** A masked input with a show/hide toggle, shared by the backup and profile dialogs. */
@Composable
fun PasswordField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    outerPadding: Boolean = true,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        visualTransformation = if (visible) {
            androidx.compose.ui.text.input.VisualTransformation.None
        } else {
            androidx.compose.ui.text.input.PasswordVisualTransformation()
        },
        trailingIcon = {
            SoftIconButton(
                onClick = { visible = !visible },
                icon = if (visible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = null,
                size = 34.dp,
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (outerPadding) {
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                } else {
                    Modifier
                },
            ),
    )
}

@Composable
fun AboutSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel = rememberSettingsViewModel(container)
    val context = LocalContext.current
    // The store update check is optional; nothing is watched or queried when it is off.
    val updateState = if (Features.autoUpdate) {
        container.updater.state.collectAsStateWithLifecycle().value
    } else {
        null
    }
    var showReset by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }

    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }

    SettingsScaffold(title = stringResource(R.string.section_about), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = padding16,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsCard(title = null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ir.rakhsh.dl.ui.components.IconTile(
                            icon = Icons.Rounded.Download,
                            tint = MaterialTheme.colorScheme.primary,
                            size = 54.dp,
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.about_version, version),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // The story of the app, folded away until someone asks for it.
            item {
                SettingsCard(title = null) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { aboutOpen = !aboutOpen }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ir.rakhsh.dl.ui.components.IconTile(
                                icon = Icons.Rounded.Info,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 38.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.about_us_title),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = if (aboutOpen) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        androidx.compose.animation.AnimatedVisibility(visible = aboutOpen) {
                            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                                Text(
                                    text = stringResource(R.string.about_us_body),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.about_us_body2),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_support)) {
                    Text(
                        text = stringResource(R.string.support_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    )
                    SupportRow(
                        icon = Icons.Rounded.Chat,
                        title = stringResource(R.string.support_bale_title),
                        tint = Color(0xFF0E9F94),
                        onClick = { openUrl(context, SUPPORT_BALE_URL) },
                    )
                    Spacer(Modifier.height(8.dp))
                    SupportRow(
                        icon = Icons.Rounded.Email,
                        title = stringResource(R.string.support_email_title),
                        tint = Color(0xFF2563EB),
                        onClick = { composeEmail(context, SUPPORT_EMAIL) },
                    )
                    Spacer(Modifier.height(8.dp))
                    SupportRow(
                        icon = Icons.Rounded.ContentCopy,
                        title = stringResource(R.string.support_copy_email),
                        tint = Color(0xFF64748B),
                        onClick = {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                as? android.content.ClipboardManager
                            clipboard?.setPrimaryClip(
                                android.content.ClipData.newPlainText("email", SUPPORT_EMAIL),
                            )
                            android.widget.Toast.makeText(
                                context,
                                context.getString(R.string.support_email_copied),
                                android.widget.Toast.LENGTH_SHORT,
                            ).show()
                        },
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.about_app_info)) {
                    InfoRow(
                        label = stringResource(R.string.about_version_label),
                        value = version,
                    )
                    SoftDivider()
                    InfoRow(
                        label = stringResource(R.string.about_license),
                        value = stringResource(R.string.about_license_value),
                    )
                }
            }

            // Checks the app's Myket page for a newer published version.
            if (Features.autoUpdate) item {
                SettingsCard(title = stringResource(R.string.update_check_title)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        val state = updateState ?: UpdateState.Idle
                        val summary = when (state) {
                            UpdateState.Idle -> stringResource(R.string.update_check_hint)
                            UpdateState.Checking -> stringResource(R.string.update_checking)
                            is UpdateState.UpToDate ->
                                stringResource(R.string.update_up_to_date, state.current)
                            is UpdateState.Available ->
                                stringResource(R.string.update_available, state.latest)
                            is UpdateState.Failed -> stringResource(R.string.update_failed)
                        }
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val available = state is UpdateState.Available
                            val checking = state == UpdateState.Checking
                            SoftPrimaryButton(
                                text = stringResource(
                                    if (available) {
                                        R.string.update_open_bazaar
                                    } else {
                                        R.string.update_check_action
                                    },
                                ),
                                onClick = {
                                    if (available) {
                                        openUrl(context, UpdateChecker.UPDATE_PAGE_URL)
                                    } else {
                                        container.updater.checkNow()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                enabled = !checking,
                                height = 46.dp,
                            )
                            if (available) {
                                SoftSecondaryButton(
                                    text = stringResource(R.string.update_check_action),
                                    onClick = { container.updater.checkNow() },
                                    modifier = Modifier.weight(1f),
                                    height = 46.dp,
                                )
                            }
                        }
                    }
                }
            }

            // Right after the facts, before anything the eye has to scroll for.
            item {
                SettingsCard(title = stringResource(R.string.section_danger)) {
                    SoftDangerButton(
                        text = stringResource(R.string.reset_settings),
                        onClick = { showReset = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        height = 46.dp,
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.about_made_by),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                )
            }
        }
    }

    if (showReset) {
        SoftActionDialog(
            onDismiss = { showReset = false },
            title = stringResource(R.string.reset_settings_title),
            body = stringResource(R.string.reset_settings_body),
            actions = listOf(
                SoftDialogAction(
                    text = stringResource(R.string.reset_settings_confirm),
                    style = SoftActionStyle.DANGER,
                    onClick = {
                        showReset = false
                        viewModel.resetToDefaults()
                    },
                ),
                SoftDialogAction(
                    text = stringResource(R.string.action_cancel),
                    style = SoftActionStyle.SECONDARY,
                    onClick = { showReset = false },
                ),
            ),
        )
    }
}

/** The three support actions; each one is a full button with no address shown as text. */
private const val SUPPORT_BALE_URL = "https://ble.ir/majaziwc"
private const val SUPPORT_EMAIL = "mihanp20@gmail.com"

private val padding16 = PaddingValues(16.dp)

@Composable
private fun SupportRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ir.rakhsh.dl.ui.components.IconTile(icon = icon, tint = tint, size = 36.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Rounded.OpenInNew,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** Opens any link in whatever app the phone uses for it, without crashing if there is none. */
internal fun openUrl(context: android.content.Context, url: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** Opens the mail app with our address already filled in. */
private fun composeEmail(context: android.content.Context, address: String) {
    val intent = android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
        data = android.net.Uri.parse("mailto:$address")
        putExtra(android.content.Intent.EXTRA_SUBJECT, "رخش")
        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val opened = runCatching { context.startActivity(intent) }.isSuccess
    if (!opened) openUrl(context, "mailto:$address")
}

@Composable
private fun AccentRow(
    selected: AccentColor,
    enabled: Boolean,
    onSelect: (AccentColor) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
        Text(
            text = stringResource(R.string.pref_accent),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentColor.entries.forEach { accent ->
                val color = accentPreview(accent)
                val active = selected == accent
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(
                            if (active) color else color.copy(alpha = if (enabled) 0.16f else 0.08f),
                        )
                        .border(
                            width = if (active) 2.dp else 1.dp,
                            color = if (active) color else color.copy(alpha = if (enabled) 0.45f else 0.22f),
                            shape = CircleShape,
                        )
                        .clickable(enabled = enabled) { onSelect(accent) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (active) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
        if (!enabled) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.pref_accent_disabled),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

private fun accentPreview(accent: AccentColor): Color = when (accent) {
    AccentColor.BRAND -> Color(0xFF0E9F94)
    AccentColor.OCEAN -> Color(0xFF2563EB)
    AccentColor.AMBER -> Color(0xFFB45309)
    AccentColor.FOREST -> Color(0xFF15803D)
}

@Composable
private fun UserAgentDialog(
    initial: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember { mutableStateOf(initial) }

    SoftInputDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.ua_dialog_title),
        body = stringResource(R.string.ua_dialog_body),
        confirmText = stringResource(R.string.action_save),
        dismissText = stringResource(R.string.action_cancel),
        onConfirm = { onSave(value.trim()) },
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = { value = it },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** A titled multi-line text setting that only saves on the button, never mid-typing. */
@Composable
private fun TextSettingCard(
    title: String,
    description: String,
    placeholder: String,
    initial: String,
    singleLine: Boolean,
    onSave: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    SettingsCard(title = title) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = value,
                onValueChange = { value = it },
                singleLine = singleLine,
                placeholder = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                SoftSmallButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onSave(value) },
                    height = 40.dp,
                )
            }
        }
    }
}

@Composable
private fun ProxyCard(
    initial: ir.rakhsh.dl.data.prefs.ProxyConfig,
    onSave: (ir.rakhsh.dl.data.prefs.ProxyConfig) -> Unit,
) {
    var type by remember { mutableStateOf(initial.type) }
    var host by remember { mutableStateOf(initial.host) }
    var port by remember { mutableStateOf(if (initial.port > 0) initial.port.toString() else "8080") }
    var user by remember { mutableStateOf(initial.user) }
    var pass by remember { mutableStateOf(initial.password) }

    SettingsCard(title = stringResource(R.string.section_proxy)) {
        ChoiceRow(
            title = stringResource(R.string.pref_proxy_type),
            options = listOf(
                ir.rakhsh.dl.data.prefs.ProxyType.OFF to R.string.proxy_off,
                ir.rakhsh.dl.data.prefs.ProxyType.HTTP to R.string.proxy_http,
                ir.rakhsh.dl.data.prefs.ProxyType.SOCKS to R.string.proxy_socks,
            ),
            selected = type,
            onSelect = { type = it },
        )

        if (type != ir.rakhsh.dl.data.prefs.ProxyType.OFF) {
            SoftDivider()
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = host,
                onValueChange = { host = it.trim() },
                label = { Text(stringResource(R.string.proxy_host)) },
                placeholder = { Text("127.0.0.1") },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Uri,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = port,
                onValueChange = { text -> port = text.filter { it.isDigit() }.take(5) },
                label = { Text(stringResource(R.string.proxy_port)) },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            )

            if (type == ir.rakhsh.dl.data.prefs.ProxyType.HTTP) {
                OutlinedTextField(
                    shape = RoundedCornerShape(16.dp),
                    value = user,
                    onValueChange = { user = it.take(120) },
                    label = { Text(stringResource(R.string.proxy_user_optional)) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                )
                if (user.isNotBlank()) {
                    PasswordField(
                        value = pass,
                        label = stringResource(R.string.proxy_password),
                        onValueChange = { pass = it },
                    )
                }
            }

            Text(
                text = stringResource(R.string.proxy_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            SoftSmallButton(
                text = stringResource(R.string.action_save),
                onClick = {
                    onSave(
                        ir.rakhsh.dl.data.prefs.ProxyConfig(
                            type = type,
                            host = host.trim(),
                            port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 8080,
                            user = user.trim(),
                            password = pass,
                        ),
                    )
                },
                height = 44.dp,
            )
        }
    }
}

@Composable
private fun WebDavCard(
    initial: ir.rakhsh.dl.data.prefs.AppSettings,
    busy: Boolean,
    onSave: (String, String, String) -> Unit,
    onUpload: () -> Unit,
    onRestore: () -> Unit,
    onTest: (String, String, String) -> Unit,
) {
    var url by remember(initial.webDavUrl) { mutableStateOf(initial.webDavUrl) }
    var user by remember(initial.webDavUser) { mutableStateOf(initial.webDavUser) }
    var password by remember(initial.webDavPassword) { mutableStateOf(initial.webDavPassword) }

    SettingsCard(title = stringResource(R.string.section_webdav)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = url,
                onValueChange = { url = it },
                singleLine = true,
                label = { Text(stringResource(R.string.webdav_url)) },
                placeholder = { Text("https://cloud.example.com/remote.php/dav/files/me/Rakhsh") },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = user,
                onValueChange = { user = it },
                singleLine = true,
                label = { Text(stringResource(R.string.webdav_user)) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                shape = RoundedCornerShape(16.dp),
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                label = { Text(stringResource(R.string.webdav_password)) },
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftSmallButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onSave(url, user, password) },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                )

                SoftSmallButton(
                    text = stringResource(R.string.webdav_test),
                    onClick = { onTest(url, user, password) },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SoftSmallButton(
                    text = stringResource(R.string.webdav_upload),
                    onClick = {
                        onSave(url, user, password)
                        onUpload()
                    },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                )

                SoftSmallButton(
                    text = stringResource(R.string.webdav_restore),
                    onClick = {
                        onSave(url, user, password)
                        onRestore()
                    },
                    enabled = !busy && url.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 40.dp,
                )
            }
            Text(
                text = stringResource(R.string.webdav_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Google Drive: connect once, then upload/restore to the app's private Drive folder. */
@Composable
private fun DriveCard(
    settings: ir.rakhsh.dl.data.prefs.AppSettings,
    busy: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onUpload: () -> Unit,
    onRestore: () -> Unit,
) {
    val configured = BuildConfig.DRIVE_CLIENT_ID.isNotBlank()
    val connected = configured && settings.driveRefreshToken.isNotBlank()

    SettingsCard(title = stringResource(R.string.section_drive)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            if (!configured) {
                Text(
                    text = stringResource(R.string.drive_not_configured),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = if (connected) {
                        if (settings.driveEmail.isBlank()) {
                            stringResource(R.string.drive_connected_short)
                        } else {
                            stringResource(R.string.drive_connected, settings.driveEmail)
                        }
                    } else {
                        stringResource(R.string.drive_disconnected)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (connected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (connected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                Spacer(Modifier.height(10.dp))
                if (connected) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SoftSmallButton(
                            text = stringResource(R.string.webdav_upload),
                            onClick = onUpload,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                        )
                        SoftSmallButton(
                            text = stringResource(R.string.webdav_restore),
                            onClick = onRestore,
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            height = 40.dp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    SoftSmallButton(
                        text = stringResource(R.string.drive_disconnect),
                        onClick = onDisconnect,
                        enabled = !busy,
                        height = 38.dp,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    SoftSmallButton(
                        text = stringResource(R.string.drive_connect),
                        onClick = onConnect,
                        enabled = !busy,
                        height = 40.dp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.drive_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
