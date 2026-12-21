package app.analo.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.analo.domain.profile.ProfileRules

private val Backgrounds = listOf(
    Color(0xFF3E6FB0), Color(0xFFB0573E), Color(0xFF3E9A7A), Color(0xFF8A5FB0),
    Color(0xFFC49A3A), Color(0xFF4F8FA8), Color(0xFFA84F76), Color(0xFF6E8F3E),
)
private val Ink = Color(0xFF17202D)

/**
 * Original built-in avatar: a simple drawn face. [index] picks a color, an eye style and a mouth style, so the eight
 * avatars differ by more than color alone. No third-party character art is used.
 */
@Composable
fun ProfileAvatar(index: Int, size: Dp, modifier: Modifier = Modifier) {
    val i = ProfileRules.normalizeAvatar(index)
    Canvas(modifier.size(size).clip(RoundedCornerShape(size / 7))) {
        val w = this.size.width
        drawRect(Backgrounds[i % Backgrounds.size])
        // Soft lighter disc behind the face.
        drawCircle(Color.White.copy(alpha = 0.16f), radius = w * 0.34f, center = Offset(w / 2, w * 0.5f))
        val eyeY = w * 0.43f
        val dx = w * 0.15f
        val r = w * 0.045f
        when (i % 3) {
            0 -> { // round dots
                drawCircle(Ink, r, Offset(w / 2 - dx, eyeY)); drawCircle(Ink, r, Offset(w / 2 + dx, eyeY))
            }
            1 -> { // happy closed eyes
                val s = Stroke(width = w * 0.025f, cap = StrokeCap.Round)
                drawArc(Ink, 200f, 140f, false, Offset(w / 2 - dx - r * 1.6f, eyeY - r), Size(r * 3.2f, r * 2.4f), style = s)
                drawArc(Ink, 200f, 140f, false, Offset(w / 2 + dx - r * 1.6f, eyeY - r), Size(r * 3.2f, r * 2.4f), style = s)
            }
            else -> { // tall eyes
                drawOval(Ink, Offset(w / 2 - dx - r, eyeY - r * 1.5f), Size(r * 2, r * 3))
                drawOval(Ink, Offset(w / 2 + dx - r, eyeY - r * 1.5f), Size(r * 2, r * 3))
            }
        }
        val mouthY = w * 0.58f
        val stroke = Stroke(width = w * 0.03f, cap = StrokeCap.Round)
        when (i % 4) {
            0 -> drawArc(Ink, 20f, 140f, false, Offset(w * 0.36f, mouthY - w * 0.06f), Size(w * 0.28f, w * 0.16f), style = stroke)
            1 -> drawArc(Ink, 0f, 180f, true, Offset(w * 0.4f, mouthY - w * 0.02f), Size(w * 0.2f, w * 0.13f))
            2 -> drawLine(Ink, Offset(w * 0.4f, mouthY + w * 0.03f), Offset(w * 0.6f, mouthY + w * 0.03f), w * 0.03f, StrokeCap.Round)
            else -> drawArc(Ink, 30f, 120f, false, Offset(w * 0.38f, mouthY - w * 0.04f), Size(w * 0.24f, w * 0.12f), style = stroke)
        }
    }
}
