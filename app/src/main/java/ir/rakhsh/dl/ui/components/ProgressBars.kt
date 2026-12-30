package ir.rakhsh.dl.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.data.db.DownloadPartEntity
import ir.rakhsh.dl.data.model.PartSlice
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The ADM-style segment view: one cell per connection.
 *
 * Cells are laid out across the file, so you can see uneven connections at a glance — every cell
 * of the transfer filling at its own pace instead of one anonymous percentage.
 */
@Composable
fun SegmentedProgress(
    parts: List<PartSlice>,
    modifier: Modifier = Modifier,
    height: Dp = 10.dp,
    maxCells: Int = 32,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val activeColor = MaterialTheme.colorScheme.primary
    val doneColor = MaterialTheme.colorScheme.secondary

    Canvas(modifier.fillMaxWidth().height(height)) {
        if (parts.isEmpty()) {
            drawRoundRect(trackColor, cornerRadius = CornerRadius(size.height / 2f))
            return@Canvas
        }

        val cells = min(parts.size, maxCells)
        val gap = 3.dp.toPx()
        val cellWidth = ((size.width - gap * (cells - 1)) / cells).coerceAtLeast(0.5f)
        val radius = CornerRadius(size.height / 2f)

        for (index in 0 until cells) {
            // Merge the parts that fall into this cell when there are more parts than cells.
            val from = index * parts.size / cells
            val to = ((index + 1) * parts.size / cells).coerceAtLeast(from + 1)
            val slice = parts.subList(from, to)
            val fraction = slice.map { it.progress }.average().toFloat().coerceIn(0f, 1f)
            val allDone = slice.all { it.done }

            val x = index * (cellWidth + gap)
            drawRoundRect(
                color = trackColor,
                topLeft = Offset(x, 0f),
                size = Size(cellWidth, size.height),
                cornerRadius = radius,
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = if (allDone) doneColor else activeColor,
                    topLeft = Offset(x, 0f),
                    size = Size((cellWidth * fraction).coerceAtLeast(1f), size.height),
                    cornerRadius = radius,
                )
            }
        }
    }
}

@Composable
fun SpeedChart(points: List<Float>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary

    Canvas(modifier.fillMaxWidth().height(64.dp)) {
        if (points.size < 2) return@Canvas
        val max = points.max().coerceAtLeast(1f)
        val stepX = size.width / (points.size - 1)
        val path = Path()

        points.forEachIndexed { index, value ->
            val x = index * stepX
            val y = size.height - (value / max) * size.height
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }

        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/**
 * The round dial used wherever progress used to be a straight bar: a large ring with a
 * dial of fine tick marks around it, a gradient sweep that starts at twelve o'clock and
 * ends in a dot, and a softly glowing inner circle that holds the percentage or an icon.
 */
@Composable
fun RingProgress(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 210.dp,
    strokeWidth: Dp = 7.dp,
    showTicks: Boolean = true,
    trackColor: Color? = null,
    startColor: Color? = null,
    endColor: Color? = null,
    /** When there is more than one connection, the ring splits into one arc per part. */
    segments: List<PartSlice> = emptyList(),
    content: @Composable BoxScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(450),
        label = "ringProgress",
    )
    val track = trackColor ?: scheme.primary.copy(alpha = 0.14f)
    val from = startColor ?: scheme.primary
    val to = endColor ?: scheme.secondary
    val tickColor = scheme.onSurfaceVariant.copy(alpha = 0.35f)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val tickInset = if (showTicks) 11.dp.toPx() else 0f
            val radius = (min(this.size.width, this.size.height) / 2f - tickInset - strokeWidth.toPx())
                .coerceAtLeast(1f)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val stroke = strokeWidth.toPx()

            if (showTicks) {
                val gap = 3.dp.toPx()
                for (i in 0 until 120) {
                    val major = i % 10 == 0
                    val angle = i * 3.0 * PI / 180.0
                    val inner = radius + stroke / 2f + gap
                    val outer = inner + if (major) 6.dp.toPx() else 3.dp.toPx()
                    val dir = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    drawLine(
                        color = tickColor.copy(alpha = if (major) 0.6f else 0.32f),
                        start = center + dir * inner,
                        end = center + dir * outer,
                        strokeWidth = if (major) 1.4.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }

            drawCircle(color = track, radius = radius, center = center, style = Stroke(stroke))

            val sweep = animated * 360f
            if (segments.size > 1) {
                val brush = Brush.sweepGradient(colors = listOf(from, to, from), center = center)
                val count = segments.size
                val slot = 360f / count
                val gapDeg = min(2.5f, slot * 0.2f)
                segments.forEachIndexed { index, part ->
                    val start = -90f + index * slot + gapDeg / 2f
                    val span = (slot - gapDeg).coerceAtLeast(0.5f)
                    // A faint full-slot track keeps every connection's slice visible.
                    drawArc(
                        color = trackColor ?: scheme.primary.copy(alpha = 0.10f),
                        startAngle = start,
                        sweepAngle = span,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = stroke * 0.8f, cap = StrokeCap.Butt),
                    )
                    val filled = span * part.progress.coerceIn(0f, 1f)
                    if (filled > 0.5f) {
                        drawArc(
                            color = if (part.done) to else from,
                            startAngle = start,
                            sweepAngle = filled,
                            useCenter = false,
                            topLeft = Offset(center.x - radius, center.y - radius),
                            size = Size(radius * 2f, radius * 2f),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                }
            } else if (sweep > 0.5f) {
                val brush = Brush.sweepGradient(
                    colors = listOf(from, to, from),
                    center = center,
                )
                rotate(degrees = -90f, pivot = center) {
                    drawArc(
                        brush = brush,
                        startAngle = 0f,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = Offset(center.x - radius, center.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = stroke, cap = StrokeCap.Round),
                    )
                }
                val radians = (-90.0 + sweep) * PI / 180.0
                val end = Offset(
                    center.x + radius * cos(radians).toFloat(),
                    center.y + radius * sin(radians).toFloat(),
                )
                drawCircle(color = Color.White, radius = stroke * 0.95f, center = end)
                drawCircle(color = to, radius = stroke * 0.7f, center = end)
            }

            // Inner dial: a quiet radial wash with a hairline ring so the centre reads as glass.
            val innerRadius = radius * 0.74f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        from.copy(alpha = 0.16f),
                        from.copy(alpha = 0.04f),
                        Color.Transparent,
                    ),
                    center = center,
                    radius = innerRadius,
                ),
                radius = innerRadius,
                center = center,
            )
            drawCircle(
                color = from.copy(alpha = 0.30f),
                radius = innerRadius,
                center = center,
                style = Stroke(1.2.dp.toPx()),
            )
        }
        content()
    }
}
