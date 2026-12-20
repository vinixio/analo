package app.analo.android.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel

/**
 * Immersive Glass quick menu. Functional entries come first; destinations that do not exist yet are
 * listed as disabled, with an explicit label, rather than pretending to work.
 */
@Composable
fun QuickMenu(
    profileName: String,
    onReturnToLive: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenMovies: () -> Unit,
    onOpenSeries: () -> Unit,
    onOpenGuide: () -> Unit,
    showSettings: Boolean,
    onOpenSettings: () -> Unit,
    onOpenParental: () -> Unit,
    /** Null when no channel is tuned; otherwise whether it is a favorite. */
    channelIsFavorite: Boolean? = null,
    onToggleChannelFavorite: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    Box(
        modifier.fillMaxSize().background(Color(0x990B111B)).padding(48.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        GlassPanel(Modifier.width(520.dp), tintAlpha = 0.86f) {
            Column(Modifier.focusRestorer(first).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicText(stringResource(R.string.menu_title), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.menu_profile_label, profileName), style = AnaloTheme.typography.metadata)
                MenuItem(stringResource(R.string.menu_return_to_live), true, onReturnToLive, Modifier.focusRequester(first))
                if (channelIsFavorite != null) {
                    MenuItem(stringResource(if (channelIsFavorite) R.string.favorite_channel_remove else R.string.favorite_channel_add), true, onToggleChannelFavorite)
                }
                MenuItem(stringResource(R.string.menu_movies), true, onOpenMovies)
                MenuItem(stringResource(R.string.menu_series), true, onOpenSeries)
                MenuItem(stringResource(R.string.menu_profiles), true, onOpenProfiles)
                if (showSettings) MenuItem(stringResource(R.string.menu_parental), true, onOpenParental)
                if (showSettings) MenuItem(stringResource(R.string.menu_settings), true, onOpenSettings)
                MenuItem(stringResource(R.string.menu_live_tv), false, {})


                MenuItem(stringResource(R.string.menu_guide), true, onOpenGuide)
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
    // Focus is shown by fill AND a ring, never by color alone (DESIGN.md section 2).
    val textColor = when {
        focused -> colors.onAccent
        enabled -> colors.textPrimary
        else -> colors.textMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .background(if (focused) colors.accent else Color.Transparent, shape)
            .border(if (focused) 3.dp else 1.dp, if (focused) colors.focusRing else Color.Transparent, shape)
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText(label, style = AnaloTheme.typography.body.copy(color = textColor))
        if (!enabled) BasicText(stringResource(R.string.menu_unavailable), style = AnaloTheme.typography.metadata)
    }
}
