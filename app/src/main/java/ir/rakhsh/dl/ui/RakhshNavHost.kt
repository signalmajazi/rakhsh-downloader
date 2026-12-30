package ir.rakhsh.dl.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.Features
import ir.rakhsh.dl.R
import ir.rakhsh.dl.data.model.DownloadRequest
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.ui.add.AddDownloadSheet
import ir.rakhsh.dl.ui.browser.BrowserScreen
import ir.rakhsh.dl.ui.components.SoftDialog
import ir.rakhsh.dl.ui.detail.DetailScreen
import ir.rakhsh.dl.ui.downloads.DownloadsScreen
import ir.rakhsh.dl.ui.settings.AboutSettingsScreen
import ir.rakhsh.dl.ui.settings.AppearanceSettingsScreen
import ir.rakhsh.dl.ui.settings.BackupSettingsScreen
import ir.rakhsh.dl.ui.settings.CloudSettingsScreen
import ir.rakhsh.dl.ui.settings.DownloadSettingsScreen
import ir.rakhsh.dl.ui.settings.NetworkSettingsScreen
import ir.rakhsh.dl.ui.settings.NotificationsSettingsScreen
import ir.rakhsh.dl.ui.settings.PrivacyPolicyScreen
import ir.rakhsh.dl.ui.settings.ScheduleSettingsScreen
import ir.rakhsh.dl.ui.settings.SecuritySettingsScreen
import ir.rakhsh.dl.ui.settings.SettingsHomeScreen
import ir.rakhsh.dl.ui.stats.StatsScreen
import ir.rakhsh.dl.ui.settings.SettingsRoutes
import ir.rakhsh.dl.ui.settings.StorageSettingsScreen
import ir.rakhsh.dl.ui.torrent.TorrentScreen
import ir.rakhsh.dl.ui.settings.openUrl
import ir.rakhsh.dl.update.UpdateChecker
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private object Routes {
    const val DOWNLOADS = "downloads"
    const val BROWSER = "browser"
    const val TORRENT = "torrent"
    const val SETTINGS = "settings"
    const val STATS = "stats"
    const val DETAIL = "detail/{id}"

    fun detail(id: Long) = "detail/$id"
}

@Composable
fun RakhshNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val scope = rememberCoroutineScope()
    val currentRoute = backStackEntry?.destination?.route

    // The update prompt is only watched when the store update check is built in.
    val updatePrompt = if (Features.autoUpdate) {
        container.updater.prompt.collectAsStateWithLifecycle().value
    } else {
        null
    }
    var showAddSheet by remember { mutableStateOf(false) }
    var pendingUrl by remember { mutableStateOf("") }

    val context = LocalContext.current
    // Null until the stored settings have really been read; the first frame's defaults must
    // never count as "the user has already answered the notification question".
    val storedSettings by container.settings.settings
        .collectAsStateWithLifecycle<AppSettings?>(initialValue = null)
    var askForNotifications by remember { mutableStateOf(false) }
    var askPermissionAfterDialog by remember { mutableStateOf(false) }
    var showBlockedHint by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        // After a permanent denial the system shows nothing; point at the settings page.
        if (!granted && !context.canAskNotificationPermission()) {
            showBlockedHint = true
        }
    }

    LaunchedEffect(storedSettings?.notificationAsked) {
        val asked = storedSettings?.notificationAsked ?: return@LaunchedEffect
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (asked) return@LaunchedEffect
        if (context.notificationsAllowed()) return@LaunchedEffect
        // Remember that the question was asked before showing it, so it can never come
        // back by itself on the next cold start.
        container.settings.setNotificationAsked(true)
        askForNotifications = true
    }

    // The system prompt starts only after the in-app card is gone. Launching a permission
    // request while that dialog window is still dismissing is what closed the app on newer
    // Android versions.
    LaunchedEffect(askPermissionAfterDialog) {
        if (!askPermissionAfterDialog) return@LaunchedEffect
        // Give the dialog window time to finish dismissing before the system prompt opens;
        // the flag is cleared afterwards so this effect is not cancelled mid-wait.
        delay(250)
        askPermissionAfterDialog = false
        container.lock.armInternalRoundTrip()
        val started = runCatching {
            permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }.isSuccess
        if (!started) context.openNotificationSettings()
    }

    /** Queues a link straight away, or shows the form when the user prefers to edit it. */
    suspend fun offerLink(link: String) {
        // rakhsh://add (the launcher shortcut) and raw shared text with no link in it both
        // want the form itself, never a download of an empty or non-link address.
        val downloadable = link.startsWith("http://", ignoreCase = true) ||
            link.startsWith("https://", ignoreCase = true) ||
            link.startsWith("magnet:", ignoreCase = true)
        if (link.isBlank() || !downloadable) {
            pendingUrl = if (link.isBlank()) "" else link
            showAddSheet = true
            return
        }
        // A magnet link never goes through the HTTP form: the torrent client takes it directly.
        if (link.startsWith("magnet:", ignoreCase = true)) {
            val result = container.torrents.addMagnet(link)
            if (result.isSuccess) {
                if (currentRoute != Routes.TORRENT) {
                    navController.navigate(Routes.TORRENT) { launchSingleTop = true }
                }
            } else {
                pendingUrl = link
                showAddSheet = true
            }
            return
        }
        val quick = container.settings.settings.first().quickCapture
        if (quick) {
            // One tap in any app's "open with" or share sheet and the file is already
            // downloading; the user lands on the downloads tab with a visible confirmation.
            val queued = runCatching {
                container.manager.enqueue(DownloadRequest(url = link, priority = 1))
            }.isSuccess
            if (queued) {
                container.linkMessage.value = R.string.toast_link_queued
                if (currentRoute != Routes.DOWNLOADS) {
                    navController.navigate(Routes.DOWNLOADS) {
                        popUpTo(Routes.DOWNLOADS) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            } else {
                // Probing the link failed; keep it in the form so the user can still start it.
                pendingUrl = link
                showAddSheet = true
            }
        } else {
            pendingUrl = link
            showAddSheet = true
        }
    }

    // A link that was copied (not shared) only fills the form; the user decides to start it.
    LaunchedEffect(Unit) {
        container.clipInbox.collect { link ->
            if (link == null) return@collect
            container.clipInbox.value = null
            if (container.lock.locked.value) return@collect
            pendingUrl = link
            showAddSheet = true
        }
    }

    // Links from "open with" and the share sheet are queued in the container and wait there
    // while the lock screen is up (this screen is not composed then), so none is ever lost.
    // The collector is keyed on Unit and never cleared while a link is being handled, so a
    // second link arriving mid-flight cannot cancel the first one's enqueue.
    LaunchedEffect(Unit) {
        for (link in container.linkInbox) {
            try {
                offerLink(link)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // A single bad link must not stop the inbox for the next one.
            }
        }
    }

    val showBottomBar = currentRoute in setOf(
        Routes.DOWNLOADS,
        Routes.BROWSER,
        Routes.TORRENT,
        Routes.SETTINGS,
    )

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                SoftBottomBar(
                    currentRoute = currentRoute,
                    onSelect = { route ->
                        if (currentRoute != route) {
                            navController.navigate(route) {
                                popUpTo(Routes.DOWNLOADS) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DOWNLOADS,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.DOWNLOADS) {
                DownloadsScreen(
                    container = container,
                    onOpenDetail = { id -> navController.navigate(Routes.detail(id)) },
                    onAddClick = {
                        pendingUrl = ""
                        showAddSheet = true
                    },
                    onOpenStats = { navController.navigate(Routes.STATS) },
                    onQuickPaste = { link ->
                        scope.launch {
                            container.manager.enqueue(
                                DownloadRequest(url = link, priority = 1),
                            )
                        }
                    },
                )
            }

            composable(Routes.BROWSER) {
                BrowserScreen(
                    initialUrl = "",
                    onCapture = { captured ->
                        pendingUrl = captured.url
                        showAddSheet = true
                    },
                )
            }

            composable(Routes.TORRENT) {
                TorrentScreen(container = container)
            }

            composable(Routes.SETTINGS) {
                SettingsHomeScreen(
                    container = container,
                    onOpen = { route -> navController.navigate(route) },
                )
            }

            composable(Routes.STATS) {
                StatsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.DOWNLOAD) {
                DownloadSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.APPEARANCE) {
                AppearanceSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.NOTIFICATIONS) {
                NotificationsSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.SCHEDULE) {
                ScheduleSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.NETWORK) {
                NetworkSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.STORAGE) {
                StorageSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.BACKUP) {
                BackupSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.ABOUT) {
                AboutSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.SECURITY) {
                SecuritySettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.PRIVACY) {
                PrivacyPolicyScreen(onBack = { navController.popBackStack() })
            }

            composable(SettingsRoutes.CLOUD) {
                CloudSettingsScreen(container, onBack = { navController.popBackStack() })
            }

            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                DetailScreen(
                    container = container,
                    id = entry.arguments?.getLong("id") ?: 0L,
                    onBack = { navController.popBackStack() },
                    onOpenCloudSettings = { navController.navigate(SettingsRoutes.CLOUD) },
                )
            }
        }
    }

    if (showAddSheet) {
        AddDownloadSheet(
            container = container,
            initialUrl = pendingUrl,
            onDismiss = {
                showAddSheet = false
                pendingUrl = ""
            },
        )
    }

    if (askForNotifications) {
        SoftDialog(
            onDismiss = { askForNotifications = false },
            title = stringResource(R.string.permission_notif_title),
            body = stringResource(R.string.permission_notif_body),
            confirmText = stringResource(R.string.permission_notif_allow),
            onConfirm = {
                askForNotifications = false
                askPermissionAfterDialog = true
            },
            dismissText = stringResource(R.string.permission_notif_later),
        )
    }

    if (showBlockedHint) {
        SoftDialog(
            onDismiss = { showBlockedHint = false },
            title = stringResource(R.string.permission_blocked_title),
            body = stringResource(R.string.permission_blocked_body),
            confirmText = stringResource(R.string.permission_open_settings),
            onConfirm = {
                showBlockedHint = false
                container.lock.armInternalRoundTrip()
                context.openNotificationSettings()
            },
            dismissText = stringResource(R.string.permission_notif_later),
        )
    }

    // A newer version on Myket: shown once per published version, with a direct link.
    val pendingUpdate = updatePrompt
    if (pendingUpdate != null) {
        SoftDialog(
            onDismiss = { container.updater.dismissPrompt() },
            title = stringResource(R.string.update_dialog_title),
            body = stringResource(R.string.update_dialog_body, pendingUpdate.latest),
            confirmText = stringResource(R.string.update_open_bazaar),
            onConfirm = {
                container.updater.dismissPrompt()
                openUrl(context, UpdateChecker.UPDATE_PAGE_URL)
            },
            dismissText = stringResource(R.string.update_later),
        )
    }
}

/** The bottom bar: three quiet tabs, the active one wrapped in a mint outlined pill. */
@Composable
private fun SoftBottomBar(
    currentRoute: String?,
    onSelect: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val items = listOf(
        Triple(Routes.DOWNLOADS, Icons.Outlined.Download, R.string.tab_downloads),
        Triple(Routes.BROWSER, Icons.Outlined.Language, R.string.tab_browser),
        Triple(Routes.TORRENT, Icons.Outlined.Link, R.string.tab_torrent),
        Triple(Routes.SETTINGS, Icons.Outlined.Settings, R.string.tab_settings),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(scheme.surface)
            .navigationBarsPadding(),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(scheme.outlineVariant),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { (route, icon, label) ->
                val selected = currentRoute == route
                val shape = RoundedCornerShape(18.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(
                            if (selected) {
                                Brush.verticalGradient(
                                    listOf(scheme.surface, scheme.primaryContainer.copy(alpha = 0.9f)),
                                )
                            } else {
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Transparent))
                            },
                        )
                        .border(
                            width = 1.dp,
                            color = if (selected) scheme.primary.copy(alpha = 0.5f) else Color.Transparent,
                            shape = shape,
                        )
                        .clickable { onSelect(route) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) scheme.primary else scheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp),
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = stringResource(label),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
