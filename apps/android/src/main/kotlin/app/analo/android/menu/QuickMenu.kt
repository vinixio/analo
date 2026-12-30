package app.analo.android.menu

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.playback.PlayerIcon
import app.analo.android.playback.PlayerIconButton
import app.analo.android.ui.ProfileAvatar
import app.analo.designsystem.AnaloTheme

/**
 * Quick menu: a floating, translucent top bar over the live picture (wordmark, destinations, favorite toggle,
 * channel-number dial and the profile avatar). Focus starts on "Live TV"; BACK closes it. Icons show their label
 * only while focused. Settings is offered to administrators only; Parental controls live inside Settings.
 */
@Composable
fun QuickMenu(
    profileName: String,
    profileAvatar: Int,
    onReturnToLive: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenMovies: () -> Unit,
    onOpenSeries: () -> Unit,
    onOpenGuide: () -> Unit,
    showSettings: Boolean,
    onOpenSettings: () -> Unit,
    onOpenDial: () -> Unit,
    onOpenChannels: () -> Unit,
    /** Null when no channel is tuned; otherwise whether it is a favorite. */
    channelIsFavorite: Boolean? = null,
    onToggleChannelFavorite: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    var focusedLabel by remember { mutableStateOf<String?>(null) }
    val c = AnaloTheme.colors
    Box(
        modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xB30B111B), Color.Transparent), endY = 420f))
            // Touch equivalent of BACK: tapping the picture closes the menu. A remote never triggers it.
            .pointerInput(Unit) { detectTapGestures { onReturnToLive() } },
        contentAlignment = Alignment.TopStart,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 24.dp), horizontalAlignment = Alignment.End) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(c.surface.copy(alpha = 0.72f), RoundedCornerShape(32.dp))
                    .border(1.dp, c.outline, RoundedCornerShape(32.dp))
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .focusRestorer(first),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText("analo.", style = AnaloTheme.typography.sectionTitle, modifier = Modifier.width(112.dp))
                // Scrolls horizontally instead of wrapping when the font scale is large.
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BarItem(stringResource(R.string.menu_movies), onOpenMovies)
                    Spacer(Modifier.width(2.dp))
                    BarItem(stringResource(R.string.menu_series), onOpenSeries)
                    Spacer(Modifier.width(2.dp))
                    BarItem(stringResource(R.string.nav_guide), onOpenGuide)
                    Spacer(Modifier.width(2.dp))
                    BarItem(stringResource(R.string.nav_live_tv), onReturnToLive, Modifier.focusRequester(first))
                    if (showSettings) {
                        Spacer(Modifier.width(2.dp))
                        BarItem(stringResource(R.string.nav_settings), onOpenSettings)
                    }
                }
                val searchLabel = stringResource(R.string.menu_search)
                PlayerIconButton(
                    PlayerIcon.Search, searchLabel, onOpenSearch,
                    { if (it) focusedLabel = searchLabel else if (focusedLabel == searchLabel) focusedLabel = null },
                )
                if (channelIsFavorite != null) {
                    val label = stringResource(if (channelIsFavorite) R.string.favorite_channel_remove else R.string.favorite_channel_add)
                    PlayerIconButton(
                        PlayerIcon.Star, label, onToggleChannelFavorite,
                        { if (it) focusedLabel = label else if (focusedLabel == label) focusedLabel = null },
                        active = channelIsFavorite,
                    )
                }
                if (channelIsFavorite != null) {
                    val label = stringResource(R.string.menu_channels)
                    PlayerIconButton(
                        PlayerIcon.ChannelList, label, onOpenChannels,
                        { if (it) focusedLabel = label else if (focusedLabel == label) focusedLabel = null },
                    )
                }
                val dialLabel = stringResource(R.string.menu_go_to_channel)
                PlayerIconButton(
                    PlayerIcon.Dial, dialLabel, onOpenDial,
                    { if (it) focusedLabel = dialLabel else if (focusedLabel == dialLabel) focusedLabel = null },
                )
                Spacer(Modifier.width(2.dp))
                AvatarItem(profileName, profileAvatar, onOpenProfiles) { focusedLabel = it }
            }
            focusedLabel?.let {
                BasicText(
                    it,
                    style = AnaloTheme.typography.metadata.copy(color = c.textPrimary),
                    modifier = Modifier.padding(top = 8.dp).background(c.surfaceElevated, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun BarItem(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val shape = RoundedCornerShape(24.dp)
    // Focus is shown by fill AND a ring, never by color alone (DESIGN.md section 2).
    Box(
        modifier
            .background(if (focused) c.accent else Color.Transparent, shape)
            .border(if (focused) 3.dp else 0.dp, if (focused) c.focusRing else Color.Transparent, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
    ) {
        BasicText(
            label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = AnaloTheme.typography.body.copy(color = if (focused) c.onAccent else c.textPrimary),
        )
    }
}

/** The profile avatar opens the profile picker; its name is the accessible label and the focus label. */
@Composable
private fun AvatarItem(name: String, avatar: Int, onClick: () -> Unit, onFocusLabel: (String?) -> Unit) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val label = stringResource(R.string.menu_profiles) + ": " + name
    LaunchedEffect(focused) { onFocusLabel(if (focused) label else null) }
    Box(
        Modifier
            .border(if (focused) 3.dp else 0.dp, if (focused) c.focusRing else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(3.dp)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
    ) { ProfileAvatar(avatar, 44.dp) }
}
