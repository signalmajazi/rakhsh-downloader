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
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.Tune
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
import ir.rakhsh.dl.Features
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
                    icon = Icons.Outlined.Tune,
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
                            icon = Icons.Outlined.Tune, tint = MaterialTheme.colorScheme.primary,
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
                            icon = Icons.Outlined.Schedule, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.SCHEDULE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_appearance),
                            summary = stringResource(R.string.menu_appearance_summary),
                            icon = Icons.Outlined.Brush, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.APPEARANCE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_notifications),
                            summary = stringResource(R.string.menu_notifications_summary),
                            icon = Icons.Outlined.Notifications, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.NOTIFICATIONS) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_network),
                            summary = stringResource(R.string.menu_network_summary),
                            icon = Icons.Outlined.Wifi, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.NETWORK) },
                        )
                    }
                }
            }

            item {
                SectionHeader(
                    title = stringResource(R.string.settings_group_data),
                    icon = Icons.Outlined.Security,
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
                            icon = Icons.Outlined.Security, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.SECURITY) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_storage),
                            summary = viewModel.storageLabel,
                            icon = Icons.Outlined.Folder, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.STORAGE) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_backup),
                            summary = stringResource(R.string.menu_backup_summary),
                            icon = Icons.Outlined.CloudUpload, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.BACKUP) },
                        )
                        if (Features.cloudHost) {
                            MenuRowFlat(
                                title = stringResource(R.string.cloud_settings_title),
                                summary = if (settings.cloudBaseUrl.isBlank()) {
                                    stringResource(R.string.cloud_settings_url_ph)
                                } else {
                                    settings.cloudBaseUrl
                                },
                                icon = Icons.Outlined.CloudQueue, tint = MaterialTheme.colorScheme.primary,
                                onClick = { onOpen(SettingsRoutes.CLOUD) },
                            )
                        }
                        MenuRowFlat(
                            title = stringResource(R.string.section_privacy_policy),
                            summary = stringResource(R.string.menu_privacy_summary),
                            icon = Icons.Outlined.Policy, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.PRIVACY) },
                        )
                        MenuRowFlat(
                            title = stringResource(R.string.section_about_support),
                            summary = stringResource(R.string.menu_about_summary),
                            icon = Icons.Outlined.Info, tint = MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(SettingsRoutes.ABOUT) },
                        )
                    }
                }
            }

            if (Features.subscription) {
                item { PlusCard(onClick = { onOpen(SettingsRoutes.PREMIUM) }) }
            }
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
            icon = Icons.Outlined.BatteryFull,
        ),
        SegmentOption(
            value = SpeedPreset.BALANCED,
            label = stringResource(R.string.preset_balanced),
            icon = Icons.Outlined.Speed,
        ),
        SegmentOption(
            value = SpeedPreset.TURBO,
            label = stringResource(R.string.preset_turbo),
            icon = Icons.Outlined.Bolt,
        ),
    )
    val active = options.firstOrNull { it.value.matches(settings) }?.value

    Column {
        SectionHeader(
            title = stringResource(R.string.section_preset),
            icon = Icons.Outlined.Speed,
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
