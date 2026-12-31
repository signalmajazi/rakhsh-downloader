package ir.rakhsh.dl.ui.lock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import ir.rakhsh.dl.R
import ir.rakhsh.dl.security.AppLockController
import ir.rakhsh.dl.security.PinCheck
import ir.rakhsh.dl.security.canUseBiometric
import ir.rakhsh.dl.security.createBiometricPrompt
import ir.rakhsh.dl.util.resourceFormat
import kotlinx.coroutines.delay

const val PIN_LENGTH = 6

/**
 * Full-screen gate shown before anything else when the lock is armed. PIN always works;
 * the fingerprint button is only a shortcut when the device supports it.
 */
@Composable
fun LockScreen(controller: AppLockController, onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val settings = controller.store.settings
    val activity = context as? FragmentActivity
    val biometricUsable = remember { settings.biometric && canUseBiometric(context) }

    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var cooldown by remember { mutableIntStateOf(0) }
    var shake by remember { mutableIntStateOf(0) }

    val wrongText = stringResource(R.string.lock_wrong)
    val cooldownText = stringResource(R.string.lock_cooldown)

    val biometricPrompt = remember(activity) {
        activity?.let {
            runCatching {
                createBiometricPrompt(
                    activity = it,
                    title = it.getString(R.string.lock_biometric_title),
                    subtitle = it.getString(R.string.lock_biometric_subtitle),
                    onSuccess = { controller.unlock(); onUnlocked() },
                    onError = { message = it },
                )
            }.getOrNull()
        }
    }

    // Offer the fingerprint as soon as the gate opens; a wrong finger just falls back to PIN.
    LaunchedEffect(Unit) {
        if (biometricUsable) biometricPrompt?.authenticate()
    }

    LaunchedEffect(cooldown) {
        if (cooldown <= 0) return@LaunchedEffect
        while (cooldown > 0) {
            delay(1_000)
            cooldown -= 1
        }
    }

    fun submit(value: String) {
        when (val result = controller.store.verify(value)) {
            is PinCheck.Correct -> {
                pin = ""
                controller.unlock()
                onUnlocked()
            }

            is PinCheck.Wrong -> {
                pin = ""
                shake += 1
                message = wrongText
            }

            is PinCheck.CoolDown -> {
                pin = ""
                shake += 1
                message = cooldownText
                cooldown = result.secondsLeft.toInt()
            }
        }
    }

    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(
                listOf(
                    scheme.primary,
                    androidx.compose.ui.graphics.lerp(scheme.primary, Color.Black, 0.45f),
                ),
            )),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(scheme.primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = stringResource(R.string.lock_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (cooldown > 0) {
                    resourceFormat(R.string.lock_cool_down, cooldown)
                } else {
                    message ?: stringResource(R.string.lock_subtitle)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (message != null && cooldown == 0) {
                    scheme.error
                } else {
                    scheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(26.dp))
            Dots(entered = pin.length, wrong = shake, dark = false)
            Spacer(Modifier.height(28.dp))

            PinPad(
                dark = false,
                enabled = cooldown == 0,
                onDigit = {
                    if (pin.length < PIN_LENGTH && cooldown == 0) {
                        message = null
                        pin += it
                        if (pin.length == PIN_LENGTH) submit(pin)
                    }
                },
                onBackspace = { pin = pin.dropLast(1) },
                onBiometric = if (biometricUsable) {
                    { biometricPrompt?.authenticate() }
                } else {
                    null
                },
            )
        }
    }
}

/** Six dots that fill as digits are entered; red and shaking after a wrong PIN. */
@Composable
fun Dots(entered: Int, wrong: Int, dark: Boolean) {
    var shift by remember { mutableStateOf(0f) }
    val offset by animateFloatAsState(
        targetValue = shift,
        animationSpec = tween(90),
        label = "pinShake",
    )
    LaunchedEffect(wrong) {
        if (wrong > 0) {
            shift = -10f
            delay(90)
            shift = 10f
            delay(90)
            shift = -6f
            delay(90)
            shift = 0f
        }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier.offset(x = offset.dp),
    ) {
        repeat(PIN_LENGTH) { index ->
            val filled = index < entered
            Box(
                modifier = Modifier
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            filled -> MaterialTheme.colorScheme.primary
                            dark -> Color.White.copy(alpha = 0.28f)
                            else -> MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
            )
        }
    }
}

/**
 * The shared 3×4 keypad. [dark] draws it for the gradient lock screen, otherwise for the
 * settings dialogs on a normal surface.
 */
@Composable
fun PinPad(
    dark: Boolean,
    enabled: Boolean,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBiometric: (() -> Unit)?,
) {
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
    )

    // A keypad is always laid out left to right: 1 2 3 on the top row, backspace on the
    // right of 0, regardless of the UI language's direction.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.width(300.dp),
        ) {
            rows.forEach { row ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    row.forEach { digit ->
                        KeypadKey(
                            label = digit,
                            dark = dark,
                            enabled = enabled,
                            modifier = Modifier.weight(1f),
                            onClick = { onDigit(digit) },
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (onBiometric != null) {
                    KeypadKey(
                        icon = Icons.Rounded.Fingerprint,
                        dark = dark,
                        enabled = enabled,
                        modifier = Modifier.weight(1f),
                        onClick = onBiometric,
                    )
                } else {
                    Spacer(Modifier.weight(1f))
                }
                KeypadKey(
                    label = "0",
                    dark = dark,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    onClick = { onDigit("0") },
                )
                KeypadKey(
                    icon = Icons.Rounded.Backspace,
                    dark = dark,
                    enabled = enabled,
                    modifier = Modifier.weight(1f),
                    onClick = onBackspace,
                )
            }
        }
    }
}

@Composable
private fun KeypadKey(
    modifier: Modifier = Modifier,
    label: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    dark: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val background = if (dark) {
        Color.White.copy(alpha = if (enabled) 0.16f else 0.08f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val content = if (dark) Color.White else MaterialTheme.colorScheme.onSurface

    SurfaceKey(
        modifier = modifier,
        background = background,
        enabled = enabled,
        onClick = onClick,
    ) {
        if (label != null) {
            Text(
                text = label,
                fontSize = 24.sp,
                fontWeight = FontWeight.Medium,
                color = content,
            )
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun SurfaceKey(
    modifier: Modifier,
    background: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .height(62.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(background)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}
