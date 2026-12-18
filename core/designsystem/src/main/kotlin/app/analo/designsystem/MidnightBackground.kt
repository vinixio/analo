package app.analo.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview

/**
 * Neutral Midnight wallpaper used for general navigation (DESIGN.md "Background policy").
 * Two static radial glows over the base; no artwork, no animation.
 */
@Composable
fun MidnightBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val c = AnaloTheme.colors
    Box(
        modifier
            .fillMaxSize()
            .background(c.background)
            .drawBehind {
                val w = size.width
                val h = size.height
                val r = maxOf(w, h)
                drawRect(
                    Brush.radialGradient(
                        0f to c.backgroundGlowPrimary,
                        0.66f to Color.Transparent,
                        center = Offset(w * 0.14f, 0f),
                        radius = r * 0.9f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        0f to c.backgroundGlowSecondary,
                        0.70f to Color.Transparent,
                        center = Offset(w, h * 0.85f),
                        radius = r * 0.9f,
                    ),
                )
            },
    ) { content() }
}

@Preview(widthDp = 960, heightDp = 540)
@Composable
private fun MidnightBackgroundPreview() = AnaloTheme { MidnightBackground {} }
