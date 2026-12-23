package app.analo.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** TV text scale from DESIGN.md section 2. Every style sets an explicit Ivory foreground. */
class AnaloTypography(colors: AnaloColors) {
    val display = TextStyle(color = colors.textPrimary, fontSize = 40.sp, fontWeight = FontWeight.Bold)
    val screenTitle = TextStyle(color = colors.textPrimary, fontSize = 30.sp, fontWeight = FontWeight.SemiBold)
    val sectionTitle = TextStyle(color = colors.textPrimary, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(color = colors.textPrimary, fontSize = 20.sp)
    val bodySecondary = TextStyle(color = colors.textSecondary, fontSize = 20.sp)
    val metadata = TextStyle(color = colors.textSecondary, fontSize = 16.sp)
}

private val LocalColors = staticCompositionLocalOf { AnaloColors() }
private val LocalTypography = staticCompositionLocalOf { AnaloTypography(AnaloColors()) }

object AnaloTheme {
    val colors: AnaloColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val typography: AnaloTypography @Composable @ReadOnlyComposable get() = LocalTypography.current
}

@Composable
fun AnaloTheme(colors: AnaloColors = AnaloColors(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalColors provides colors,
        LocalTypography provides AnaloTypography(colors),
        content = content,
    )
}
