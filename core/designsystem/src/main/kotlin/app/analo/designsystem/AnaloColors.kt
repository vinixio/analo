package app.analo.designsystem

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** Semantic tokens from DESIGN.md v0.2 (Midnight + Ivory). Text and accent are separate roles. */
@Immutable
data class AnaloColors(
    val background: Color = Color(0xFF0B111B),
    val backgroundGlowPrimary: Color = Color(0xFF202E49),
    val backgroundGlowSecondary: Color = Color(0xFF182535),
    val surface: Color = Color(0xFF0E1117),
    val surfaceElevated: Color = Color(0xFF202837),
    val textPrimary: Color = Color(0xFFF5F1E7),
    val textSecondary: Color = Color(0xFFB9C3CD),
    val textMuted: Color = Color(0xFFA4AFBC),
    val accent: Color = Color(0xFFF5F1E7),
    val onAccent: Color = Color(0xFF17202D),
    val outline: Color = Color(0xFF48566A),
    val focusRing: Color = Color(0xFFF5F1E7),
    val success: Color = Color(0xFFA6DBB0),
    val warning: Color = Color(0xFFF2C57C),
    val error: Color = Color(0xFFFFB4AB),
    /** The line that says how much of a title was watched. */
    val progress: Color = Color(0xFFE5383B),
)
