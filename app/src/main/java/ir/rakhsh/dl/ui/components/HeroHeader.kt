package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.R
import ir.rakhsh.dl.util.formatBytes
import ir.rakhsh.dl.util.formatSpeed
import ir.rakhsh.dl.util.ltr
import ir.rakhsh.dl.util.resourceFormat

/**
 * Top status card for the downloads tab.
 *
 * The ring dashboard only appears while there is active or queued work (including a scheduled
 * wait): that is the only time the progress dial carries information. When nothing is pending
 * the card collapses to a slim free-space strip, so the idle home screen is not dominated by
 * an empty dial.
 */
@Composable
fun HeroHeader(
    activeCount: Int,
    queuedCount: Int,
    speedBps: Long,
    progress: Float,
    freeSpaceBytes: Long,
    pausedAll: Boolean,
    waitingForSchedule: Boolean,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
    etaSeconds: Long? = null,
    onAddClick: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val busy = activeCount > 0 || queuedCount > 0 || waitingForSchedule
    val running = busy && !pausedAll && !waitingForSchedule

    if (!busy) {
        SoftCard(modifier = modifier, shape = 20.dp) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f)),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storage,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = stringResource(
                            R.string.free_space_summary,
                            ltr(formatBytes(freeSpaceBytes)),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }

    SoftCard(modifier = modifier, shape = 30.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RingProgress(
                progress = progress,
                size = 176.dp,
                strokeWidth = 7.dp,
                startColor = if (!running) scheme.outline else scheme.primary,
                endColor = if (!running) scheme.outline.copy(alpha = 0.7f) else scheme.secondary,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = ltr("${(progress.coerceIn(0f, 1f) * 100).toInt()}%"),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            waitingForSchedule -> stringResource(R.string.hero_waiting)
                            pausedAll -> stringResource(R.string.hero_paused_caption)
                            else -> formatSpeed(speedBps)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Text(
                text = when {
                    waitingForSchedule -> stringResource(R.string.hero_waiting)
                    pausedAll -> stringResource(R.string.hero_paused)
                    else -> stringResource(R.string.hero_title_active)
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = resourceFormat(
                    R.string.hero_sub_counts,
                    activeCount,
                    queuedCount,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(16.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceVariant.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.7f)),
                tonalElevation = 0.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    val (icon, text) = heroPill(
                        running = running,
                        waitingForSchedule = waitingForSchedule,
                        speedBps = speedBps,
                        etaSeconds = etaSeconds,
                    )
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(17.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 1,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onAddClick != null) {
                    SoftSecondaryButton(
                        text = stringResource(R.string.action_add),
                        onClick = onAddClick,
                        icon = Icons.Rounded.Add,
                        modifier = Modifier.weight(1f),
                    )
                }
                SoftPrimaryButton(
                    text = stringResource(
                        if (pausedAll) R.string.action_resume_all else R.string.action_pause_all,
                    ),
                    onClick = onTogglePause,
                    icon = if (pausedAll) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/** Icon and text for the info pill under the ring; shown only while a download is active. */
@Composable
private fun heroPill(
    running: Boolean,
    waitingForSchedule: Boolean,
    speedBps: Long,
    etaSeconds: Long?,
): Pair<ImageVector, String> = when {
    waitingForSchedule -> Icons.Rounded.Schedule to stringResource(R.string.hero_pill_waiting)
    running -> {
        val eta = etaSeconds?.takeIf { it > 0 }?.let { formatDuration(it) }
        if (eta != null) {
            Icons.Rounded.Speed to stringResource(
                R.string.hero_pill_speed,
                ltr(formatSpeed(speedBps)),
                ltr(eta),
            )
        } else {
            Icons.Rounded.Speed to stringResource(R.string.hero_speed_caption) +
                " " + ltr(formatSpeed(speedBps))
        }
    }
    else -> Icons.Rounded.Speed to stringResource(R.string.hero_paused_caption)
}

private fun formatDuration(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return if (hours > 0) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", minutes, secs)
    }
}