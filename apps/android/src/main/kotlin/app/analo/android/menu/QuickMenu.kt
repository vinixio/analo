package app.analo.android.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel

/**
 * Immersive Glass quick menu. Only "Return to live" is functional in Milestone 1; other
 * destinations are listed but disabled, and say so, rather than pretending to work.
 */
@Composable
fun QuickMenu(onReturnToLive: () -> Unit, modifier: Modifier = Modifier) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(
        modifier.fillMaxSize().background(Color(0x990B111B)).padding(48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        GlassPanel(Modifier.width(420.dp), tintAlpha = 0.86f) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(stringResource(R.string.menu_title), style = AnaloTheme.typography.sectionTitle)
                MenuItem(stringResource(R.string.menu_return_to_live), true, onReturnToLive, Modifier.focusRequester(first))
                MenuItem(stringResource(R.string.menu_live_tv), false, {})
                MenuItem(stringResource(R.string.menu_movies), false, {})
                MenuItem(stringResource(R.string.menu_series), false, {})
                MenuItem(stringResource(R.string.menu_guide), false, {})
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)
    val bg = if (focused) colors.accent else Color.Transparent
    // Focus is shown by fill AND a ring, never by color alone (DESIGN.md section 2).
    val textColor = when {
        focused -> colors.onAccent
        enabled -> colors.textPrimary
        else -> colors.textMuted
    }
    Column(
        modifier
            .fillMaxWidth()
            .background(bg, shape)
            .border(if (focused) 3.dp else 1.dp, if (focused) colors.focusRing else Color.Transparent, shape)
            .focusProperties { canFocus = true }
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        BasicText(label, style = AnaloTheme.typography.body.copy(color = textColor))
        if (!enabled) BasicText(stringResource(R.string.menu_unavailable), style = AnaloTheme.typography.metadata)
    }
}
