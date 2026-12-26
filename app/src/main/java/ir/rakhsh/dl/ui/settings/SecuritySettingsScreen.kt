package ir.rakhsh.dl.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.security.PinCheck
import ir.rakhsh.dl.security.canUseBiometric
import ir.rakhsh.dl.ui.browser.BrowserStore
import ir.rakhsh.dl.util.WebDataCleaner
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.ui.components.SoftSmallButton
import ir.rakhsh.dl.ui.lock.Dots
import ir.rakhsh.dl.ui.lock.PIN_LENGTH
import ir.rakhsh.dl.ui.lock.PinPad
import kotlinx.coroutines.delay

private val pagePadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp)
private val pageSpacing = Arrangement.spacedBy(12.dp)

/** Auto-lock delays, in the order the chips appear. Zero means "as soon as you leave". */
private val AUTO_LOCK_OPTIONS = listOf(
    0L to R.string.lock_delay_now,
    30_000L to R.string.lock_delay_30s,
    60_000L to R.string.lock_delay_1m,
    300_000L to R.string.lock_delay_5m,
)

@Composable
fun SecuritySettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val context = LocalContext.current
    val lock by container.lock.store.state.collectAsStateWithLifecycle()
    val browser = remember { BrowserStore(context) }
    var showPinSetup by remember { mutableStateOf(false) }
    var showDisablePrompt by remember { mutableStateOf(false) }
    var incognito by remember { mutableStateOf(browser.incognito) }
    var cleared by remember { mutableStateOf(false) }

    val biometricAvailable = remember { canUseBiometric(context) }

    SettingsScaffold(title = stringResource(R.string.section_security), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = pagePadding,
            verticalArrangement = pageSpacing,
        ) {
            item {
                SecurityBanner(enabled = lock.lockEnabled)
            }

            item {
                SettingsCard(title = stringResource(R.string.section_lock)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_app_lock),
                        description = stringResource(R.string.pref_app_lock_desc),
                        checked = lock.lockEnabled,
                        onChange = { enable ->
                            if (enable) {
                                if (lock.hasPin) {
                                    container.lock.store.setLockEnabled(true)
                                } else {
                                    showPinSetup = true
                                }
                            } else {
                                showDisablePrompt = true
                            }
                        },
                    )
                    SettingsDivider()
                    LockActionRow(
                        icon = Icons.Rounded.Password,
                        title = stringResource(
                            if (lock.hasPin) R.string.lock_change_pin else R.string.lock_set_pin,
                        ),
                        summary = stringResource(R.string.lock_pin_summary),
                        onClick = { showPinSetup = true },
                    )
                    SettingsDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_biometric),
                        description = if (biometricAvailable) {
                            stringResource(R.string.pref_biometric_desc)
                        } else {
                            stringResource(R.string.pref_biometric_missing)
                        },
                        checked = lock.biometric,
                        enabled = lock.hasPin && biometricAvailable,
                        onChange = { container.lock.store.setBiometric(it) },
                    )
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.section_privacy)) {
                    SwitchRow(
                        title = stringResource(R.string.pref_hide_preview),
                        description = stringResource(R.string.pref_hide_preview_desc),
                        checked = lock.hidePreview,
                        onChange = { container.lock.store.setHidePreview(it) },
                    )
                    SettingsDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_hide_names),
                        description = stringResource(R.string.pref_hide_names_desc),
                        checked = lock.hideNames,
                        onChange = { container.lock.store.setHideNames(it) },
                    )
                    SettingsDivider()
                    SwitchRow(
                        title = stringResource(R.string.pref_incognito),
                        description = stringResource(R.string.pref_incognito_desc),
                        checked = incognito,
                        onChange = {
                            incognito = it
                            browser.incognito = it
                        },
                    )
                    SettingsDivider()
                    LockActionRow(
                        icon = Icons.Rounded.Lock,
                        title = stringResource(R.string.lock_clear_browser),
                        summary = if (cleared) {
                            stringResource(R.string.lock_clear_done)
                        } else {
                            stringResource(R.string.lock_clear_browser_desc)
                        },
                        actionLabel = R.string.action_clear,
                        onClick = {
                            browser.clearHistory()
                            browser.clearBookmarks()
                            // Also drop WebView's HTTP cache, cookies and site storage;
                            // otherwise the real browser data kept growing in the app folder.
                            WebDataCleaner.clear(context)
                            cleared = true
                        },
                    )
                }
            }

            if (lock.hasPin) {
                item {
                    SettingsCard(title = stringResource(R.string.section_lock_timing)) {
                        ChoiceRow(
                            title = stringResource(R.string.pref_auto_lock),
                            options = AUTO_LOCK_OPTIONS,
                            selected = lock.autoLockMs,
                            onSelect = { container.lock.store.setAutoLockMs(it) },
                        )
                    }
                }
            }

            item {
                SoftPrimaryButton(
                    text = stringResource(R.string.lock_now),
                    enabled = lock.hasPin,
                    height = 52.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        container.lock.store.setLockEnabled(true)
                        container.lock.lock()
                    },
                )
            }

            item {
                Text(
                    text = stringResource(R.string.lock_footer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }

    if (showPinSetup) {
        PinSetupDialog(
            container = container,
            hasExistingPin = lock.hasPin,
            onDismiss = { showPinSetup = false },
            onDone = {
                showPinSetup = false
                container.lock.store.setLockEnabled(true)
            },
        )
    }

    if (showDisablePrompt) {
        PinVerifyDialog(
            container = container,
            onDismiss = { showDisablePrompt = false },
            onVerified = {
                showDisablePrompt = false
                container.lock.store.setLockEnabled(false)
                container.lock.store.setBiometric(false)
            },
        )
    }
}

@Composable
private fun SettingsDivider() {
    androidx.compose.material3.HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
    )
}

@Composable
private fun LockActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    summary: String,
    onClick: () -> Unit,
    actionLabel: Int = R.string.action_change,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        androidx.compose.material3.Icon(
            icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SoftSmallButton(
            text = stringResource(actionLabel),
            onClick = onClick,
            height = 36.dp,
        )
    }
}

@Composable
private fun SecurityBanner(enabled: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = if (enabled) scheme.primaryContainer else scheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(18.dp),
        ) {
            androidx.compose.material3.Icon(
                Icons.Rounded.Fingerprint,
                contentDescription = null,
                tint = if (enabled) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = stringResource(
                        if (enabled) R.string.lock_banner_on else R.string.lock_banner_off,
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) scheme.onPrimaryContainer else scheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.lock_banner_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (enabled) scheme.onPrimaryContainer.copy(alpha = 0.8f)
                    else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Two-step PIN entry: choose, then repeat. With an existing PIN the old one must be entered
 * first, so a stranger holding an unlocked phone cannot silently replace it.
 */
@Composable
private fun PinSetupDialog(
    container: AppContainer,
    hasExistingPin: Boolean,
    onDismiss: () -> Unit,
    onDone: () -> Unit,
) {
    var step by remember { mutableStateOf(if (hasExistingPin) Step.VERIFY else Step.NEW) }
    var first by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var shake by remember { mutableStateOf(0) }

    val mismatch = stringResource(R.string.lock_mismatch)
    val wrong = stringResource(R.string.lock_wrong)

    fun handle(entered: String) {
        when (step) {
            Step.VERIFY -> {
                when (val result = container.lock.store.verify(entered)) {
                    is PinCheck.Correct -> {
                        pin = ""
                        message = null
                        step = Step.NEW
                    }

                    else -> {
                        pin = ""
                        shake += 1
                        message = wrong
                    }
                }
            }

            Step.NEW -> {
                first = entered
                pin = ""
                message = null
                step = Step.CONFIRM
            }

            Step.CONFIRM -> {
                if (entered == first) {
                    container.lock.store.setPin(entered)
                    onDone()
                } else {
                    pin = ""
                    first = ""
                    shake += 1
                    message = mismatch
                    step = Step.NEW
                }
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(22.dp),
            ) {
                Text(
                    text = stringResource(
                        when (step) {
                            Step.VERIFY -> R.string.lock_enter_current
                            Step.NEW -> R.string.lock_choose_pin
                            Step.CONFIRM -> R.string.lock_repeat_pin
                        },
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Dots(entered = pin.length, wrong = shake, dark = false)
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(16.dp))
                PinPad(
                    dark = false,
                    enabled = true,
                    onDigit = {
                        if (pin.length < PIN_LENGTH) {
                            pin += it
                            message = null
                            if (pin.length == PIN_LENGTH) {
                                val entered = pin
                                pin = ""
                                handle(entered)
                            }
                        }
                    },
                    onBackspace = { pin = pin.dropLast(1) },
                    onBiometric = null,
                )
                Spacer(Modifier.height(12.dp))
                SoftSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                )
            }
        }
    }
}

/** Asks for the current PIN before the lock can be turned off. */
@Composable
private fun PinVerifyDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var shake by remember { mutableStateOf(0) }
    var cooldown by remember { mutableStateOf(0) }
    val wrongText = stringResource(R.string.lock_wrong)
    val cooldownText = stringResource(R.string.lock_cooldown)

    LaunchedEffect(cooldown) {
        if (cooldown <= 0) return@LaunchedEffect
        while (cooldown > 0) {
            delay(1_000)
            cooldown -= 1
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(22.dp),
            ) {
                Text(
                    text = stringResource(R.string.lock_confirm_off),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(12.dp))
                Dots(entered = pin.length, wrong = shake, dark = false)
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(16.dp))
                PinPad(
                    dark = false,
                    enabled = cooldown == 0,
                    onDigit = {
                        if (pin.length < PIN_LENGTH && cooldown == 0) {
                            pin += it
                            message = null
                            if (pin.length == PIN_LENGTH) {
                                when (val result = container.lock.store.verify(pin)) {
                                    is PinCheck.Correct -> onVerified()
                                    is PinCheck.Wrong -> {
                                        pin = ""
                                        shake += 1
                                        message = wrongText
                                    }

                                    is PinCheck.CoolDown -> {
                                        pin = ""
                                        shake += 1
                                        cooldown = result.secondsLeft.toInt()
                                        message = cooldownText
                                    }
                                }
                            }
                        }
                    },
                    onBackspace = { pin = pin.dropLast(1) },
                    onBiometric = null,
                )
                Spacer(Modifier.height(12.dp))
                SoftSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth(),
                    height = 46.dp,
                )
            }
        }
    }
}

private enum class Step { VERIFY, NEW, CONFIRM }
