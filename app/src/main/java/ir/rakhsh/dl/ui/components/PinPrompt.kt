package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.security.PinCheck
import ir.rakhsh.dl.ui.lock.Dots
import ir.rakhsh.dl.ui.lock.PIN_LENGTH
import ir.rakhsh.dl.ui.lock.PinPad
import kotlinx.coroutines.delay

/**
 * Two-step PIN entry: choose, then repeat. With an existing PIN the old one must be entered
 * first, so a stranger holding an unlocked phone cannot silently replace it.
 */
@Composable
fun PinSetupDialog(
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
                when (container.lock.store.verify(entered)) {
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

/** Asks for the current PIN before a protected action can go through. */
@Composable
fun PinVerifyDialog(
    container: AppContainer,
    onDismiss: () -> Unit,
    onVerified: () -> Unit,
    titleRes: Int = R.string.lock_confirm_off,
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
                    text = stringResource(titleRes),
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