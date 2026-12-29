package app.analo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.playback.PlayerIcon
import app.analo.android.playback.PlayerIconButton
import app.analo.designsystem.AnaloTheme

/** Top-level destinations of Complete mode. Analog live TV and the quick menu never show this bar. */
enum class NavTab { Search, Movies, Series, Live, Guide, Settings }

private val TabShape = RoundedCornerShape(24.dp)

/**
 * Complete-mode frame: a restrained top navigation bar (wordmark, destinations, profile) above the screen content.
 * Everything is D-pad reachable: focus UP from any screen to land on the bar. Settings is shown to administrators only.
 */
@Composable
fun CompleteShell(
    active: NavTab?,
    profileName: String,
    profileAvatar: Int,
    showSettings: Boolean,
    onSelect: (NavTab) -> Unit,
    onOpenProfiles: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        TopNavBar(active, profileName, profileAvatar, showSettings, onSelect, onOpenProfiles)
        Box(Modifier.weight(1f).fillMaxWidth()) { content() }
    }
}

@Composable
private fun TopNavBar(
    active: NavTab?,
    profileName: String,
    profileAvatar: Int,
    showSettings: Boolean,
    onSelect: (NavTab) -> Unit,
    onOpenProfiles: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicText("analo.", style = AnaloTheme.typography.sectionTitle, modifier = Modifier.width(140.dp))
        // Scrolls horizontally instead of wrapping when the font scale is large.
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val tabs = buildList {
                add(NavTab.Movies to R.string.menu_movies)
                add(NavTab.Series to R.string.menu_series)
                add(NavTab.Live to R.string.nav_live_tv)
                add(NavTab.Guide to R.string.nav_guide)
                if (showSettings) add(NavTab.Settings to R.string.nav_settings)
            }
            tabs.forEach { (tab, label) ->
                NavItem(stringResource(label), selected = tab == active, onClick = { onSelect(tab) })
                Spacer(Modifier.width(8.dp))
            }
        }
        SearchNavItem(selected = active == NavTab.Search, onClick = { onSelect(NavTab.Search) })
        Spacer(Modifier.width(12.dp))
        AvatarNavItem(profileName, profileAvatar, selected = active == null, onClick = onOpenProfiles)
    }
}

@Composable
private fun NavItem(label: String, selected: Boolean, onClick: () -> Unit, description: String? = null) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .background(if (focused) c.accent else c.surface.copy(alpha = 0f), TabShape)
                .border(if (focused) 3.dp else 0.dp, if (focused) c.focusRing else c.surface.copy(alpha = 0f), TabShape)
                .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
                .semantics {
                    this.selected = selected
                    if (description != null) contentDescription = "$description: $label"
                }
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            BasicText(
                label,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = (if (selected) AnaloTheme.typography.body else AnaloTheme.typography.bodySecondary)
                    .copy(color = if (focused) c.onAccent else if (selected) c.textPrimary else c.textSecondary),
            )
        }
        // The current destination is marked with an underline as well as weight, never by color alone.
        Box(Modifier.padding(top = 2.dp).width(28.dp).height(3.dp).background(if (selected) c.accent else c.surface.copy(alpha = 0f)))
    }
}

/** Search is an icon at the right of the bar (DESIGN.md), so the destinations keep their room in every language. */
@Composable
private fun SearchNavItem(selected: Boolean, onClick: () -> Unit) {
    val c = AnaloTheme.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        PlayerIconButton(PlayerIcon.Search, stringResource(R.string.menu_search), onClick, onFocused = {})
        Box(Modifier.padding(top = 2.dp).width(28.dp).height(3.dp).background(if (selected) c.accent else c.surface.copy(alpha = 0f)))
    }
}

/** Active profile shown as its avatar. The name is the accessible label, so nothing is lost for screen readers. */
@Composable
private fun AvatarNavItem(name: String, avatar: Int, selected: Boolean, onClick: () -> Unit) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val label = stringResource(R.string.menu_profiles) + ": " + name
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .border(if (focused) 3.dp else 0.dp, if (focused) c.focusRing else c.surface.copy(alpha = 0f), RoundedCornerShape(12.dp))
                .padding(3.dp)
                .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
                .semantics { this.selected = selected; contentDescription = label },
        ) { app.analo.android.ui.ProfileAvatar(avatar, 44.dp) }
        Box(Modifier.padding(top = 2.dp).width(28.dp).height(3.dp).background(if (selected) c.accent else c.surface.copy(alpha = 0f)))
    }
}
