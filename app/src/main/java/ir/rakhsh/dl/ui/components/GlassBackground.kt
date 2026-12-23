package ir.rakhsh.dl.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import ir.rakhsh.dl.ui.theme.Lavender
import ir.rakhsh.dl.ui.theme.SoftBlue

/**
 * The mist behind the glass: a soft vertical wash plus three very light colour clouds.
 * Glass cards sit on top with translucent fills, so the colour glows through them.
 */
@Composable
fun GlassBackground(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.red < 0.5f
    val teal = scheme.primary
    val blue = if (dark) Color(0xFF6BA6FF) else SoftBlue
    val violet = if (dark) Color(0xFF8B7BE8) else Lavender
    val topAlpha = if (dark) 0.26f else 0.18f
    val lowAlpha = if (dark) 0.16f else 0.11f

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                if (dark) {
                    listOf(scheme.background, scheme.background, Color(0xFF0D1219))
                } else {
                    listOf(Color(0xFFF6FAFF), scheme.background, Color(0xFFEAF1FB))
                },
            ),
        )
        // Cool teal cloud near the top reading side.
        val r1 = size.width * 0.85f
        val c1 = Offset(size.width * 0.9f, size.height * 0.04f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(teal.copy(alpha = topAlpha), Color.Transparent),
                center = c1,
                radius = r1,
            ),
            radius = r1,
            center = c1,
        )
        // Blue cloud on the other top corner.
        val r2 = size.width * 0.75f
        val c2 = Offset(size.width * 0.05f, size.height * 0.12f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(blue.copy(alpha = topAlpha), Color.Transparent),
                center = c2,
                radius = r2,
            ),
            radius = r2,
            center = c2,
        )
        // Quiet lavender haze low on the screen.
        val r3 = size.width * 0.9f
        val c3 = Offset(size.width * 0.55f, size.height * 0.92f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(violet.copy(alpha = lowAlpha), Color.Transparent),
                center = c3,
                radius = r3,
            ),
            radius = r3,
            center = c3,
        )
    }
}
