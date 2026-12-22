package app.analo.android.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.AnaloTextField
import app.analo.android.ui.ProfileAvatar
import app.analo.designsystem.AnaloTheme
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.ProfileRules
import app.analo.domain.profile.StartScreen

@Composable
fun roleLabel(role: ProfileRole): String = stringResource(
    when (role) {
        ProfileRole.Administrator -> R.string.role_administrator
        ProfileRole.Standard -> R.string.role_standard
        ProfileRole.Guest -> R.string.role_guest
        ProfileRole.Child -> R.string.role_child
    },
)

private sealed interface Panel {
    data object None : Panel
    data object Create : Panel
    data class Edit(val id: ProfileId) : Panel
}

private val TileShape = RoundedCornerShape(18.dp)

/**
 * "Who's watching?" selector (PRD F05). Switching never needs a PIN except into a PIN-protected administrator.
 * Managing profiles (create, change avatar, remove) is limited to the administrator session.
 */
@Composable
fun ProfilesScreen(
    state: AnalogUiState,
    onSwitch: (ProfileId) -> Unit,
    onManage: () -> Unit,
    onCreate: (String, ProfileRole, Int) -> Boolean,
    onSetAvatar: (ProfileId, Int) -> Unit,
    onSetStart: (ProfileId, StartScreen) -> Unit,
    onDelete: (ProfileId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    var managing by remember { mutableStateOf(false) }
    var panel by remember { mutableStateOf<Panel>(Panel.None) }
    // Leaving the administrator session also leaves management mode.
    if (!state.canManageProfiles && managing) { managing = false; panel = Panel.None }

    Column(
        modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 16.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        BasicText(
            stringResource(if (managing) R.string.profiles_manage_title else R.string.profiles_whos_watching),
            style = AnaloTheme.typography.screenTitle.copy(textAlign = TextAlign.Center),
        )
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.Top) {
            state.profiles.forEachIndexed { index, profile ->
                ProfileTile(
                    profile,
                    active = profile.id == state.profile.id,
                    pinProtected = state.pinSet && profile.role == ProfileRole.Administrator,
                    editing = managing,
                    onClick = { if (managing) panel = Panel.Edit(profile.id) else onSwitch(profile.id) },
                    modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                )
            }
            if (managing && state.profiles.size < ProfileRules.MAX_PROFILES) {
                AddTile(onClick = { panel = Panel.Create })
            }
        }
        if (state.isAdministrator) {
            AnaloButton(
                stringResource(if (managing) R.string.profiles_done else R.string.profiles_manage_button),
                {
                    if (managing) { managing = false; panel = Panel.None }
                    else { onManage(); managing = true }
                },
            )
        }
        when (val p = panel) {
            Panel.None -> Unit
            Panel.Create -> CreatePanel(onCreate = { n, r, a -> onCreate(n, r, a).also { ok -> if (ok) panel = Panel.None } }, onCancel = { panel = Panel.None })
            is Panel.Edit -> state.profiles.firstOrNull { it.id == p.id }?.let { target ->
                EditPanel(
                    target,
                    canRemove = state.canManageProfiles && target.id != state.profile.id && ProfileRules.canDelete(state.profiles, target),
                    onAvatar = { onSetAvatar(target.id, it) },
                    onStart = { onSetStart(target.id, it) },
                    onDelete = { onDelete(target.id); panel = Panel.None },
                    onClose = { panel = Panel.None },
                )
            } ?: run { panel = Panel.None }
        }
        if (!managing && !state.startupGate) AnaloButton(stringResource(R.string.action_back), onBack)
    }
}

@Composable
private fun ProfileTile(profile: Profile, active: Boolean, pinProtected: Boolean, editing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val desc = profile.name + ", " + roleLabel(profile.role)
    Column(
        modifier.widthIn(max = 150.dp)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.border(if (focused) 4.dp else 0.dp, if (focused) c.focusRing else c.background.copy(alpha = 0f), TileShape).padding(if (focused) 4.dp else 0.dp)) {
            ProfileAvatar(profile.avatar, 128.dp)
            if (editing) {
                Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(34.dp).background(c.surfaceElevated, RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
                    BasicText("✎", style = AnaloTheme.typography.body)
                }
            }
        }
        BasicText(
            profile.name,
            style = AnaloTheme.typography.body.copy(color = if (focused) c.textPrimary else c.textSecondary, textAlign = TextAlign.Center),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        // Role and lock are text, so state never depends on color alone.
        val tag = buildList {
            if (profile.role != ProfileRole.Standard) add(roleLabel(profile.role))
            if (pinProtected) add(stringResource(R.string.profiles_pin_protected))
            if (active) add("●")
        }.joinToString(" · ")
        if (tag.isNotEmpty()) BasicText(tag, style = AnaloTheme.typography.metadata.copy(textAlign = TextAlign.Center), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun AddTile(onClick: () -> Unit) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(
        Modifier.widthIn(max = 150.dp).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.border(if (focused) 4.dp else 0.dp, if (focused) c.focusRing else c.background.copy(alpha = 0f), TileShape).padding(if (focused) 4.dp else 0.dp)) {
            Box(Modifier.size(128.dp).background(c.surfaceElevated, TileShape), contentAlignment = Alignment.Center) {
                BasicText("+", style = AnaloTheme.typography.screenTitle)
            }
        }
        BasicText(stringResource(R.string.profiles_add_tile), style = AnaloTheme.typography.body.copy(color = if (focused) c.textPrimary else c.textSecondary, textAlign = TextAlign.Center))
    }
}

@Composable
private fun AvatarChooser(selected: Int, onSelect: (Int) -> Unit) {
    val c = AnaloTheme.colors
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(ProfileRules.AVATAR_COUNT) { i ->
            val source = remember { MutableInteractionSource() }
            val focused by source.collectIsFocusedAsState()
            val label = stringResource(R.string.profiles_avatar_n, i + 1)
            Box(
                Modifier
                    .border(if (focused) 4.dp else if (i == selected) 2.dp else 0.dp, if (focused) c.focusRing else if (i == selected) c.textSecondary else c.background.copy(alpha = 0f), RoundedCornerShape(12.dp))
                    .padding(4.dp)
                    .clickable(interactionSource = source, indication = null, role = Role.RadioButton) { onSelect(i) }
                    .semantics { contentDescription = label },
            ) { ProfileAvatar(i, 64.dp) }
        }
    }
}

@Composable
private fun CreatePanel(onCreate: (String, ProfileRole, Int) -> Boolean, onCancel: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(ProfileRole.Standard) }
    var avatar by remember { mutableStateOf(0) }
    var rejected by remember { mutableStateOf(false) }
    val entry = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { entry.requestFocus() } }
    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().focusRequester(entry).focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(R.string.profiles_add_heading), style = AnaloTheme.typography.sectionTitle)
        AnaloTextField(stringResource(R.string.profiles_name_field), name, { name = it; rejected = false }, keyboardType = KeyboardType.Text)
        BasicText(stringResource(R.string.profiles_choose_avatar), style = AnaloTheme.typography.metadata)
        AvatarChooser(avatar) { avatar = it }
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(ProfileRole.Standard, ProfileRole.Child, ProfileRole.Guest, ProfileRole.Administrator).forEach {
                AnaloButton(roleLabel(it), { role = it }, selected = role == it)
            }
        }
        if (rejected) BasicText(stringResource(R.string.profiles_name_rejected), style = AnaloTheme.typography.body.copy(color = AnaloTheme.colors.error))
        BasicText(stringResource(R.string.profiles_child_note), style = AnaloTheme.typography.metadata)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AnaloButton(stringResource(R.string.profiles_add), { if (!onCreate(name, role, avatar)) rejected = true })
            AnaloButton(stringResource(R.string.action_cancel), onCancel)
        }
    }
}

@Composable
private fun EditPanel(profile: Profile, canRemove: Boolean, onAvatar: (Int) -> Unit, onStart: (StartScreen) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var confirming by remember { mutableStateOf(false) }
    val entry = remember(profile.id) { FocusRequester() }
    LaunchedEffect(profile.id) { runCatching { entry.requestFocus() } }
    Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().focusRequester(entry).focusGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText("${profile.name} · ${roleLabel(profile.role)}", style = AnaloTheme.typography.sectionTitle)
        BasicText(stringResource(R.string.profiles_choose_avatar), style = AnaloTheme.typography.metadata)
        AvatarChooser(profile.avatar, onAvatar)
        BasicText(stringResource(R.string.profiles_start_heading), style = AnaloTheme.typography.metadata)
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StartScreen.entries.forEach { s ->
                AnaloButton(stringResource(startLabel(s)), { onStart(s) }, selected = profile.startScreen == s)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (canRemove) {
                // Destructive action: first press asks for confirmation, second removes (PRD F05).
                AnaloButton(
                    stringResource(if (confirming) R.string.profiles_remove_confirm else R.string.profiles_remove),
                    { if (confirming) onDelete() else confirming = true },
                )
            }
            AnaloButton(stringResource(R.string.profiles_done), onClose)
        }
    }
}

private fun startLabel(s: StartScreen) = when (s) {
    StartScreen.Live -> R.string.start_live
    StartScreen.Movies -> R.string.start_movies
    StartScreen.Series -> R.string.start_series
}
