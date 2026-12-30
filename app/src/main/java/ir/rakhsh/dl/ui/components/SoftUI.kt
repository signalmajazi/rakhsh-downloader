package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import ir.rakhsh.dl.ui.theme.SoftBlue

/**
 * The app's one visual language, now in a glass style: frosted white cards floating over a
 * soft blue mist with hairline highlights, small iOS-like rounded controls, and a teal-to-blue
 * gradient reserved for the single primary action of each screen.
 */

/** Translucent frosted fill shared by cards and controls so the mist glows through. */
@Composable
private fun glassFill(strength: Float = 0.86f): Color =
    MaterialTheme.colorScheme.surface.copy(alpha = strength)

/** Inner hairline: bright on light glass, quiet in dark mode. */
@Composable
private fun glassBorder(): Color {
    val scheme = MaterialTheme.colorScheme
    val light = scheme.background.red > 0.5f
    return if (light) Color.White.copy(alpha = 0.92f) else scheme.outlineVariant
}

/** The teal → blue brush used by every primary action; mirrored for right-to-left scripts. */
@Composable
fun primaryGradientBrush(): Brush {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val stops = accentGradientStops()
    return Brush.horizontalGradient(if (rtl) stops.reversed() else stops)
}

/** The teal → cyan → blue stops of the NetGozar primary gradient. */
@Composable
fun accentGradientStops(): List<Color> {
    val scheme = MaterialTheme.colorScheme
    return listOf(scheme.primary, scheme.secondary, SoftBlue)
}

/** Text drawn over the gradient button: dark ink in dark mode, white in light. */
@Composable
fun onAccentColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.4f) Color(0xFF041820) else Color.White

/** A page-level card: surface gradient, hairline border and a soft shadow. */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    shape: Dp = 26.dp,
    color: Color = MaterialTheme.colorScheme.surface,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rounded = RoundedCornerShape(shape)
    val glassy = color == scheme.surface
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .shadow(
                elevation = 10.dp,
                shape = rounded,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.12f),
                spotColor = Color.Black.copy(alpha = 0.10f),
            ),
        shape = rounded,
        color = Color.Transparent,
        border = BorderStroke(1.dp, scheme.outlineVariant),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(
                    if (glassy) {
                        Brush.linearGradient(
                            listOf(scheme.surfaceVariant, scheme.surface),
                            start = Offset(0f, 0f),
                            end = Offset(0f, 900f),
                        )
                    } else {
                        Brush.linearGradient(listOf(color, color))
                    },
                ),
        ) {
            content()
        }
    }
}

/** A row-sized glass card nested inside a page. */
@Composable
fun SoftRowCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    shape: Dp = 18.dp,
    content: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val rounded = RoundedCornerShape(shape)
    val base = modifier.fillMaxWidth()
    Surface(
        modifier = if (onClick != null) base.clip(rounded).clickable(onClick = onClick) else base,
        shape = rounded,
        color = glassFill(0.8f),
        border = BorderStroke(1.dp, glassBorder()),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
    ) {
        content()
    }
}

/**
 * Section title with the small vertical accent bar and teal icon the design uses:
 * a slim gradient bar, a rounded icon and a bold title.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(width = 4.dp, height = 16.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(primaryGradientBrush()),
        )
        if (icon != null) {
            Spacer(Modifier.width(7.dp))
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(17.dp),
            )
        }
        Spacer(Modifier.width(7.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/**
 * Soft mint rounded tile behind a row icon, in the same shape and accent as the NetGozar
 * settings list: a flat pale tint with a thin border and the icon drawn in the accent at a
 * calm size, instead of a saturated gradient block.
 */
@Composable
fun IconTile(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    background: Color = tint.copy(alpha = 0.13f),
    size: Dp = 40.dp,
) {
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(background)
            .border(1.dp, tint.copy(alpha = 0.12f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** The chevron that says "this row opens something"; auto-mirrors in RTL. */
@Composable
fun RowChevron(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.outline,
        modifier = modifier.size(20.dp),
    )
}

/** Hairline between rows inside one card, inset so it never touches the border. */
@Composable
fun SoftDivider(modifier: Modifier = Modifier, inset: Dp = 16.dp) {
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    )
}

/**
 * The page header: a floating transparent row with status-bar padding, a logo/title on the
 * reading side and small glass controls on the other.
 */
@Composable
fun SoftTopBar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/**
 * A small 36dp rounded-square glass icon button, used in top bars and toolbars.
 * Pass [highlighted] for an active state (mint fill, teal border).
 */
@Composable
fun SoftIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    size: Dp = 36.dp,
    highlighted: Boolean = false,
    enabled: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        modifier = modifier
            .size(size)
            .alpha(if (enabled) 1f else 0.4f)
            .shadow(
                elevation = if (highlighted) 4.dp else 1.dp,
                shape = shape,
                clip = false,
                ambientColor = scheme.primary.copy(alpha = 0.2f),
                spotColor = SoftBlue.copy(alpha = 0.16f),
            )
            .clip(shape)
            .background(
                if (highlighted) {
                    scheme.primaryContainer
                } else {
                    glassFill(0.72f)
                },
            )
            .border(
                width = if (highlighted) 1.5.dp else 1.dp,
                color = if (highlighted) scheme.primary.copy(alpha = 0.5f) else glassBorder(),
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (highlighted) scheme.primary else tint,
            modifier = Modifier.size(size * 0.5f),
        )
    }
}

/** Small glass rounded label, e.g. «فعال» or the app version. */
@Composable
fun SoftPill(
    text: String,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    background: Color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
    border: Color = tint.copy(alpha = 0.28f),
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = background,
        border = BorderStroke(1.dp, border),
        tonalElevation = 0.dp,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

/** The primary action: a small gradient pill with white bold text and a soft glow. */
@Composable
fun SoftPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 44.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val brush = primaryGradientBrush()
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .shadow(
                elevation = 8.dp,
                shape = shape,
                clip = false,
                ambientColor = scheme.primary.copy(alpha = 0.4f),
                spotColor = SoftBlue.copy(alpha = 0.4f),
            )
            .clip(shape)
            .background(brush)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            val ink = onAccentColor()
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** The quiet partner of [SoftPrimaryButton]: frosted glass fill, hairline border, dark text. */
@Composable
fun SoftSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 44.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(glassFill(0.7f))
            .border(1.dp, glassBorder(), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A rounded glass confirmation card with the gradient primary action. */
@Composable
fun SoftDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    onDismissClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = shape,
            color = scheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, glassBorder()),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(18.dp, shape, clip = false),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoftPrimaryButton(
                        text = confirmText,
                        onClick = onConfirm,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                    )
                    if (dismissText != null) {
                        SoftSecondaryButton(
                            text = dismissText,
                            onClick = { onDismissClick?.invoke() ?: onDismiss() },
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                        )
                    }
                }
            }
        }
    }
}

/**
 * A compact 34dp glass pill button, the size of the small controls in the reference screens:
 * frosted fill, hairline border, a small teal icon and semibold dark text.
 */
@Composable
fun SoftSmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 34.dp,
    tint: Color = MaterialTheme.colorScheme.primary,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(glassFill(0.72f))
            .border(1.dp, glassBorder(), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Small glass choice chip: mint fill and teal border when selected. */
@Composable
fun SoftChoicePill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    dotColor: Color? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(11.dp)
    val content = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(if (selected) scheme.primaryContainer.copy(alpha = 0.9f) else glassFill(0.7f))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary.copy(alpha = 0.5f) else glassBorder(),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (dotColor != null) {
            Box(
                Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(5.dp))
        } else if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) scheme.primary else content,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** One option of a [SoftSegmentedChoice]; an optional [iconTint] colours the icon when active. */
data class SegmentOption<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
    val iconTint: Color? = null,
)

/**
 * The compact segmented control: equal-width glass boxes, the selected one filled mint
 * with a teal border. [selected] may be null when none of the presets matches.
 */
@Composable
fun <T> SoftSegmentedChoice(
    options: List<SegmentOption<T>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        options.forEach { option ->
            val active = option.value == selected
            val shape = RoundedCornerShape(12.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(shape)
                    .background(if (active) scheme.primaryContainer.copy(alpha = 0.9f) else glassFill(0.7f))
                    .border(
                        width = if (active) 1.5.dp else 1.dp,
                        color = if (active) scheme.primary.copy(alpha = 0.55f) else glassBorder(),
                        shape = shape,
                    )
                    .clickable { onSelect(option.value) }
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                if (option.icon != null) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = null,
                        tint = when {
                            active && option.iconTint != null -> option.iconTint
                            active -> scheme.primary
                            else -> scheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Visual weight of an action inside [SoftActionDialog]. */
enum class SoftActionStyle { PRIMARY, SECONDARY, DANGER }

/** One button of a [SoftActionDialog]. */
data class SoftDialogAction(
    val text: String,
    val style: SoftActionStyle = SoftActionStyle.SECONDARY,
    val onClick: () -> Unit,
)

/** The destructive partner of the soft buttons: pale red fill, red border and text. */
@Composable
fun SoftDangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .height(height)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(scheme.error.copy(alpha = 0.10f))
            .border(1.dp, scheme.error.copy(alpha = 0.35f), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = scheme.error,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
    }
}

/**
 * A rounded glass dialog with any number of full-width actions stacked vertically.
 */
@Composable
fun SoftActionDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String,
    actions: List<SoftDialogAction>,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = shape,
            color = scheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, glassBorder()),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(18.dp, shape, clip = false),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
                Spacer(Modifier.height(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    actions.forEach { action ->
                        when (action.style) {
                            SoftActionStyle.PRIMARY -> SoftPrimaryButton(
                                text = action.text,
                                onClick = action.onClick,
                                modifier = Modifier.fillMaxWidth(),
                                height = 44.dp,
                            )
                            SoftActionStyle.SECONDARY -> SoftSecondaryButton(
                                text = action.text,
                                onClick = action.onClick,
                                modifier = Modifier.fillMaxWidth(),
                                height = 44.dp,
                            )
                            SoftActionStyle.DANGER -> SoftDangerButton(
                                text = action.text,
                                onClick = action.onClick,
                                modifier = Modifier.fillMaxWidth(),
                                height = 44.dp,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The soft dialog frame with custom content (e.g. a text field) between the body and the
 * two actions.
 */
@Composable
fun SoftInputDialog(
    onDismiss: () -> Unit,
    title: String,
    body: String? = null,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String? = null,
    confirmEnabled: Boolean = true,
    content: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = shape,
            color = scheme.surface.copy(alpha = 0.97f),
            border = BorderStroke(1.dp, glassBorder()),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = Modifier
                .fillMaxWidth()
                .shadow(18.dp, shape, clip = false),
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onSurface,
                )
                if (body != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = body,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        textAlign = TextAlign.Start,
                    )
                }
                Spacer(Modifier.height(14.dp))
                content()
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SoftPrimaryButton(
                        text = confirmText,
                        onClick = onConfirm,
                        enabled = confirmEnabled,
                        modifier = Modifier.weight(1f),
                        height = 44.dp,
                    )
                    if (dismissText != null) {
                        SoftSecondaryButton(
                            text = dismissText,
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            height = 44.dp,
                        )
                    }
                }
            }
        }
    }
}
