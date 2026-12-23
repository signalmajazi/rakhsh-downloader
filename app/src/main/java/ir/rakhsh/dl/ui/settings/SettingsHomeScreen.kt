package ir.rakhsh.dl.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.data.prefs.SpeedPreset
import ir.rakhsh.dl.ui.components.SectionHeader
import ir.rakhsh.dl.ui.components.SegmentOption
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftPill
import ir.rakhsh.dl.ui.components.SoftSegmentedChoice
import ir.rakhsh.dl.ui.components.SoftTopBar

/** Routes for the settings sub-pages; also used by the nav host. */
object SettingsRoutes {
    const val HOME = "settings"
    const val DOWNLOAD = "settings/download"
    const val APPEARANCE = "settings/appearance"
    const val NOTIFICATIONS = "settings/notifications"
    const val SCHEDULE = "settings/schedule"
    const val NETWORK = "settings/network"
    const val STORAGE = "settings/storage"
    const val BACKUP = "settings/backup"
    const val ABOUT = "settings/about"
    const val SECURITY = "settings/security"
    const val PRIVACY = "settings/privacy"
    const val PREMIUM = "settings/premium"
    const val CLOUD = "settings/cloud"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsHomeScreen(
    container: AppContainer,
    onOpen: (String) -> Unit,
) {
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory { initializer { SettingsViewModel(container) } },
    )
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SoftTopBar {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_store),
                    contentDescription = null,
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(11.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.tab_settings),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
                SoftPill(text = "v" + ir.rakhsh.dl.BuildConfig.VERSION_NAME)
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { IdentityHeader() }

            item {
                PresetCard(settings = settings, onPick = viewModel::applyPreset)
            }

            item {
                SectionHeader(
                    title = stringResource(R.string.settings_group_behaviour),
                    icon = Icons.Rounded.Tune,
                )
            }

            item {
                SoftCard {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MenuRowFlat(
                            title = stringResource(R.string.section_download),
                            summary = stringResource(
                                R.string.menu_download_summary,
                                settings.maxConcurrent,
                                settings.connectionsPerDownload,
                            ),
                            icon = Icons.Rounded.Tune, tint = Color(0xFF0E9F94),
                            onClick = { onOpen(SettingsRoutes.DOWNLOAD) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_schedule),
                            summary = if (settings.scheduleEnabled) {
                                stringResource(
                                    R.string.menu_schedule_on,
                                    formatHour(settings.scheduleStartHour),
                                    formatHour(settings.scheduleEndHour),
                                )
                            } else {
                                stringResource(R.string.menu_schedule_off)
                            },
                            icon = Icons.Rounded.Schedule, tint = Color(0xFFE08A2B),
                            onClick = { onOpen(SettingsRoutes.SCHEDULE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_appearance),
                            summary = stringResource(R.string.menu_appearance_summary),
                            icon = Icons.Rounded.Brush, tint = Color(0xFF6D5BD0),
                            onClick = { onOpen(SettingsRoutes.APPEARANCE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_notifications),
                            summary = stringResource(R.string.menu_notifications_summary),
                            icon = Icons.Rounded.Notifications, tint = Color(0xFFE11D48),
                            onClick = { onOpen(SettingsRoutes.NOTIFICATIONS) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_network),
                            summary = stringResource(R.string.menu_network_summary),
                            icon = Icons.Rounded.Wifi, tint = Color(0xFF2563EB),
                            onClick = { onOpen(SettingsRoutes.NETWORK) },
                        )
                    }
                }
            }

            item {
                SectionHeader(
                    title = stringResource(R.string.settings_group_data),
                    icon = Icons.Rounded.Security,
                )
            }

            item {
                SoftCard {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MenuRowFlat(
                            title = stringResource(R.string.section_security),
                            summary = stringResource(R.string.menu_security_summary),
                            icon = Icons.Rounded.Security, tint = Color(0xFFDC2626),
                            onClick = { onOpen(SettingsRoutes.SECURITY) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_storage),
                            summary = viewModel.storageLabel,
                            icon = Icons.Rounded.Folder, tint = Color(0xFF0891B2),
                            onClick = { onOpen(SettingsRoutes.STORAGE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_backup),
                            summary = stringResource(R.string.menu_backup_summary),
                            icon = Icons.Rounded.CloudUpload, tint = Color(0xFF16A34A),
                            onClick = { onOpen(SettingsRoutes.BACKUP) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.cloud_settings_title),
                            summary = if (settings.cloudBaseUrl.isBlank()) {
                                stringResource(R.string.cloud_settings_url_ph)
                            } else {
                                settings.cloudBaseUrl
                            },
                            icon = Icons.Rounded.CloudQueue, tint = Color(0xFF0EA5E9),
                            onClick = { onOpen(SettingsRoutes.CLOUD) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_privacy_policy),
                            summary = stringResource(R.string.menu_privacy_summary),
                            icon = Icons.Rounded.Policy, tint = Color(0xFF7C3AED),
                            onClick = { onOpen(SettingsRoutes.PRIVACY) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_about_support),
                            summary = stringResource(R.string.menu_about_summary),
                            icon = Icons.Rounded.Info, tint = Color(0xFF64748B),
                            onClick = { onOpen(SettingsRoutes.ABOUT) },
                        )
                    }
                }
            }

            item { PlusCard(onClick = { onOpen(SettingsRoutes.PREMIUM) }) }
        }
    }
}

@Composable
fun PresetCard(
    settings: AppSettings,
    onPick: (SpeedPreset) -> Unit,
) {
    val options = listOf(
        SegmentOption(
            value = SpeedPreset.BATTERY,
            label = stringResource(R.string.preset_battery),
            icon = Icons.Rounded.BatteryFull,
        ),
        SegmentOption(
            value = SpeedPreset.BALANCED,
            label = stringResource(R.string.preset_balanced),
            icon = Icons.Rounded.Speed,
        ),
        SegmentOption(
            value = SpeedPreset.TURBO,
            label = stringResource(R.string.preset_turbo),
            icon = Icons.Rounded.Bolt,
        ),
    )
    val active = options.firstOrNull { it.value.matches(settings) }?.value

    Column {
        SectionHeader(
            title = stringResource(R.string.section_preset),
            icon = Icons.Rounded.Speed,
        )
        Spacer(Modifier.height(8.dp))
        SoftCard {
            Box(Modifier.padding(10.dp)) {
                SoftSegmentedChoice(
                    options = options,
                    selected = active,
                    onSelect = onPick,
                )
            }
        }
    }
}

@Composable
private fun IdentityHeader() {
    SoftCard {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_store),
                contentDescription = null,
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stringResource(R.string.app_tagline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
            ) {
                Text(
                    text = "v" + ir.rakhsh.dl.BuildConfig.VERSION_NAME,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/** Title bar shared by every sub-page, with a back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { inner ->
        // Every sub-page scrolls to the very end; keep the last card clear of the system
        // navigation bar (buttons or gesture pill) on every Android version.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .navigationBarsPadding()
                .imePadding(),
        ) {
            content(PaddingValues(0.dp))
        }
    }
}
