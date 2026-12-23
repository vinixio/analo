package app.analo.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.unit.dp

/**
 * Immersive Glass treatment (DESIGN.md): #0E1117 tint with a fine light border.
 *
 * Real-time blur is deliberately not used: low-powered TV hardware is a target, so this is the
 * documented solid-tint fallback. Callers over live video should raise [tintAlpha] for contrast.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    tintAlpha: Float = 0.68f,
    content: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .clip(shape)
            .background(AnaloTheme.colors.surface.copy(alpha = tintAlpha))
            .border(1.dp, Color.White.copy(alpha = 0.13f), shape)
            .padding(24.dp),
    ) { content() }
}

@Preview(widthDp = 480, heightDp = 240)
@Composable
private fun GlassPanelPreview() = AnaloTheme {
    MidnightBackground {
        GlassPanel {
            Column {
                BasicText("Quick menu", style = AnaloTheme.typography.sectionTitle)
                BasicText("Live TV", style = AnaloTheme.typography.body)
            }
        }
    }
}
