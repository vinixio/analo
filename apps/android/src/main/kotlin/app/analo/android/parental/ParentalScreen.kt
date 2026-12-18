package app.analo.android.parental

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.profile.ParentalPolicy
import app.analo.domain.profile.PolicyEditor
import app.analo.domain.profile.Profile
import app.analo.domain.profile.ProfileId

private class Item(val id: ContentId, val title: String)
private class Group(val key: String, val title: String, val items: List<Item>)

/**
 * Parental administration (PRD F06). Shown only to an unlocked administrator, whose catalog view is unfiltered.
 * "Allowed" is what the profile can discover and play. Approving a group approves only the items in it today, so
 * content imported later stays hidden from restricted profiles until reviewed here.
 */
@Composable
fun ParentalScreen(
    state: AnalogUiState,
    onSetVisible: (ProfileId, Collection<ContentId>, Boolean) -> Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var profileId by remember { mutableStateOf<ProfileId?>(null) }
    var groupKey by remember { mutableStateOf<String?>(null) }
    val managed = state.profiles.filter(PolicyEditor::isManageable)
    val profile = managed.firstOrNull { it.id == profileId }
    val groups = remember(state.analog.categories, state.movies, state.series) {
        state.analog.categories.map { c -> Group("live:${c.id.value}", c.name, c.channels.map { Item(it.id, it.name) }) } +
            state.movies.map { c -> Group("movie:${c.id.value}", c.name, c.movies.map { Item(it.id, it.title) }) } +
            state.series.map { c -> Group("series:${c.id.value}", c.name, c.series.map { Item(it.id, it.title) }) }
    }
    val group = groups.firstOrNull { it.key == groupKey }

    // Inner levels close first; the outer BACK handler then leaves the screen.
    BackHandler(enabled = group != null) { groupKey = null }
    BackHandler(enabled = group == null && profile != null) { profileId = null }

    val first = remember { FocusRequester() }
    LaunchedEffect(profileId, groupKey) { runCatching { first.requestFocus() } }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(R.string.parental_title), style = AnaloTheme.typography.screenTitle)
        when {
            profile == null -> ProfileList(managed, state.policies, groups, onPick = { profileId = it.id }, onBack, first)
            group == null -> GroupList(profile, state.policies[profile.id] ?: ParentalPolicy(), groups, onPick = { groupKey = it.key }, { profileId = null }, first)
            else -> ItemList(profile, state.policies[profile.id] ?: ParentalPolicy(), group, onSetVisible, { groupKey = null }, first)
        }
    }
}

@Composable
private fun ProfileList(
    profiles: List<Profile>,
    policies: Map<ProfileId, ParentalPolicy>,
    groups: List<Group>,
    onPick: (Profile) -> Unit,
    onBack: () -> Unit,
    first: FocusRequester,
) {
    val all = groups.flatMap { g -> g.items.map { it.id } }
    BasicText(stringResource(R.string.parental_intro), style = AnaloTheme.typography.bodySecondary)
    if (profiles.isEmpty()) BasicText(stringResource(R.string.parental_no_profiles), style = AnaloTheme.typography.body)
    profiles.forEachIndexed { i, p ->
        val count = PolicyEditor.visibleCount(p, policies[p.id] ?: ParentalPolicy(), all)
        AnaloButton(
            "${p.name} · ${stringResource(R.string.parental_allowed_count, count, all.size)}",
            { onPick(p) }, Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
        )
    }
    AnaloButton(stringResource(R.string.movies_back), onBack, if (profiles.isEmpty()) Modifier.focusRequester(first) else Modifier)
}

@Composable
private fun GroupList(
    profile: Profile,
    policy: ParentalPolicy,
    groups: List<Group>,
    onPick: (Group) -> Unit,
    onBack: () -> Unit,
    first: FocusRequester,
) {
    BasicText(stringResource(R.string.parental_for_profile, profile.name), style = AnaloTheme.typography.sectionTitle)
    if (groups.isEmpty()) BasicText(stringResource(R.string.parental_no_content), style = AnaloTheme.typography.bodySecondary)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(groups.size, key = { groups[it].key }) { i ->
            val g = groups[i]
            val count = PolicyEditor.visibleCount(profile, policy, g.items.map { it.id })
            val kind = stringResource(
                when {
                    g.key.startsWith("movie:") -> R.string.parental_kind_movies
                    g.key.startsWith("series:") -> R.string.parental_kind_series
                    else -> R.string.parental_kind_live
                },
            )
            AnaloButton(
                "${g.title} · $kind · ${stringResource(R.string.parental_allowed_count, count, g.items.size)}",
                { onPick(g) }, Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier),
            )
        }
        item(key = "back") { AnaloButton(stringResource(R.string.movies_back), onBack, if (groups.isEmpty()) Modifier.focusRequester(first) else Modifier) }
    }
}

@Composable
private fun ItemList(
    profile: Profile,
    policy: ParentalPolicy,
    group: Group,
    onSetVisible: (ProfileId, Collection<ContentId>, Boolean) -> Boolean,
    onBack: () -> Unit,
    first: FocusRequester,
) {
    val ids = group.items.map { it.id }
    BasicText("${profile.name} · ${group.title}", style = AnaloTheme.typography.sectionTitle)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "allow") { AnaloButton(stringResource(R.string.parental_allow_all), { onSetVisible(profile.id, ids, true) }, Modifier.fillMaxWidth().focusRequester(first)) }
        item(key = "hide") { AnaloButton(stringResource(R.string.parental_hide_all), { onSetVisible(profile.id, ids, false) }, Modifier.fillMaxWidth()) }
        items(group.items, key = { it.id.value }) { item ->
            val visible = PolicyEditor.isVisible(profile, policy, item.id)
            // The state is written out, so it never depends on color or a marker alone.
            AnaloButton(
                "${item.title} · ${stringResource(if (visible) R.string.parental_allowed else R.string.parental_hidden)}",
                { onSetVisible(profile.id, listOf(item.id), !visible) },
                Modifier.fillMaxWidth(), selected = visible,
            )
        }
        item(key = "back") { AnaloButton(stringResource(R.string.movies_back), onBack) }
    }
}
