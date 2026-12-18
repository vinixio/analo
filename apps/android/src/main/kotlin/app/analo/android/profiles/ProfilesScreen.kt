package app.analo.android.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.AnaloTextField
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId
import app.analo.domain.profile.ProfileRole
import app.analo.domain.profile.ProfileRules

@Composable
fun roleLabel(role: ProfileRole): String = stringResource(
    when (role) {
        ProfileRole.Administrator -> R.string.role_administrator
        ProfileRole.Standard -> R.string.role_standard
        ProfileRole.Guest -> R.string.role_guest
        ProfileRole.Child -> R.string.role_child
    },
)

/** Profile selector (PRD F05). Switching never needs a PIN except into a PIN-protected administrator. */
@Composable
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
fun ProfilesScreen(
    state: AnalogUiState,
    onSwitch: (ProfileId) -> Unit,
    onManage: () -> Unit,
    onCreate: (String, ProfileRole) -> Boolean,
    onDelete: (ProfileId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }
    var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(ProfileRole.Standard) }
    var nameRejected by remember { mutableStateOf(false) }
    val firstRole = remember { FocusRequester() }

    Column(
        modifier.fillMaxSize().padding(48.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(stringResource(R.string.profiles_title), style = AnaloTheme.typography.screenTitle)
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.profiles.forEachIndexed { index, profile ->
                    ProfileRow(
                        profile, active = profile.id == state.profile.id,
                        protectedByPin = state.pinSet && profile.role == ProfileRole.Administrator,
                        canRemove = state.canManageProfiles && profile.id != state.profile.id &&
                            ProfileRules.canDelete(state.profiles, profile),
                        onSwitch = onSwitch, onDelete = onDelete,
                        modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
                    )
                }
                if (state.isAdministrator && !state.canManageProfiles) {
                    AnaloButton(stringResource(R.string.profiles_manage), onManage)
                }
                if (state.canManageProfiles) {
                    BasicText(stringResource(R.string.profiles_add_heading), style = AnaloTheme.typography.sectionTitle)
                    AnaloTextField(stringResource(R.string.profiles_name_field), name, { name = it; nameRejected = false }, keyboardType = KeyboardType.Text)
                    Row(
                        Modifier.focusProperties { enter = { firstRole } }.focusGroup(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        listOf(ProfileRole.Standard, ProfileRole.Child, ProfileRole.Guest, ProfileRole.Administrator).forEach {
                            AnaloButton(roleLabel(it), { role = it }, if (it == ProfileRole.Standard) Modifier.focusRequester(firstRole) else Modifier, selected = role == it)
                        }
                    }
                    if (nameRejected) BasicText(stringResource(R.string.profiles_name_rejected), style = AnaloTheme.typography.body.copy(color = AnaloTheme.colors.error))
                    BasicText(stringResource(R.string.profiles_child_note), style = AnaloTheme.typography.metadata)
                    AnaloButton(stringResource(R.string.profiles_add), {
                        if (onCreate(name, role)) { name = ""; nameRejected = false } else nameRejected = true
                    })
                }
                AnaloButton(stringResource(R.string.action_back), onBack)
            }
        }
    }
}

@Composable
private fun ProfileRow(
    profile: Profile,
    active: Boolean,
    protectedByPin: Boolean,
    canRemove: Boolean,
    onSwitch: (ProfileId) -> Unit,
    onDelete: (ProfileId) -> Unit,
    modifier: Modifier = Modifier,
) {
    var confirming by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val lock = if (protectedByPin) " · " + stringResource(R.string.profiles_pin_protected) else ""
        // The profile button takes the full row width so DOWN reaches the next profile, never "Remove".
        AnaloButton("${profile.name} · ${roleLabel(profile.role)}$lock", { onSwitch(profile.id) }, modifier.weight(1f), selected = active)
        if (canRemove) {
            // Destructive action: first press asks for confirmation, second removes (PRD F05).
            AnaloButton(
                stringResource(if (confirming) R.string.profiles_remove_confirm else R.string.profiles_remove),
                { if (confirming) onDelete(profile.id) else confirming = true },
                Modifier.widthIn(min = 160.dp),
            )
        }
    }
}
