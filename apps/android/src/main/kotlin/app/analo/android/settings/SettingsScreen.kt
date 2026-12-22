package app.analo.android.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.analo.android.R
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.AnaloTextField
import app.analo.android.ui.importErrorText
import app.analo.android.ui.sourceIssueText
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.analog.RemoteLongPress
import androidx.compose.ui.text.input.KeyboardType

/** Source settings (PRD F01): define an Xtream Codes API or M3U playlist source. Administrator only. */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    pinSet: Boolean,
    onSetPin: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenParental: () -> Unit,
    onOpenOrganize: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }

    Column(
        modifier.fillMaxSize().padding(48.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        BasicText(stringResource(R.string.settings_title), style = AnaloTheme.typography.screenTitle)
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.settings_pin_heading), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(if (pinSet) R.string.settings_pin_set else R.string.settings_pin_unset), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(if (pinSet) R.string.settings_pin_change else R.string.settings_pin_create), onSetPin, Modifier.focusRequester(first))
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.organize_title), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.settings_organize_note), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(R.string.settings_organize_open), onOpenOrganize)
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.menu_parental), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.settings_parental_note), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(R.string.settings_parental_open), onOpenParental)
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.account_title), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.settings_account_note), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(R.string.settings_account_open), onOpenAccount)
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.settings_remote_heading), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.settings_longpress_label), style = AnaloTheme.typography.bodySecondary)
                val longPress by viewModel.longPress.collectAsStateWithLifecycle()
                RemoteLongPress.entries.forEach { option ->
                    AnaloButton(stringResource(longPressLabel(option)), { viewModel.setLongPress(option) }, selected = longPress == option)
                }
                BasicText(stringResource(R.string.settings_remote_note), style = AnaloTheme.typography.metadata)
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            val epg by viewModel.epgStatus.collectAsStateWithLifecycle()
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(stringResource(R.string.settings_epg_heading), style = AnaloTheme.typography.sectionTitle)
                BasicText(stringResource(R.string.settings_epg_note), style = AnaloTheme.typography.bodySecondary)
                AnaloTextField(stringResource(R.string.field_epg_url), state.epgUrl, viewModel::setEpgUrl)
                val statusText = when {
                    state.epgInvalid -> stringResource(R.string.settings_epg_invalid) to AnaloTheme.colors.error
                    epg.updating -> stringResource(R.string.settings_epg_updating) to AnaloTheme.colors.textSecondary
                    epg.failed -> stringResource(R.string.settings_epg_failed) to AnaloTheme.colors.error
                    epg.updatedAtMs != null -> stringResource(
                        R.string.settings_epg_updated,
                        android.text.format.DateUtils.getRelativeTimeSpanString(epg.updatedAtMs!!, System.currentTimeMillis(), android.text.format.DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar { it.lowercase() },
                        epg.programs,
                    ) to AnaloTheme.colors.success
                    epg.configured -> stringResource(R.string.settings_epg_pending) to AnaloTheme.colors.textSecondary
                    else -> stringResource(R.string.settings_epg_none) to AnaloTheme.colors.textSecondary
                }
                BasicText(statusText.first, style = AnaloTheme.typography.body.copy(color = statusText.second))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnaloButton(stringResource(R.string.settings_epg_save), viewModel::saveEpg)
                    if (epg.configured) AnaloButton(stringResource(R.string.settings_epg_refresh), viewModel::refreshEpg)
                }
            }
        }
        GlassPanel(Modifier.widthIn(max = 720.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                BasicText(stringResource(R.string.settings_source_heading), style = AnaloTheme.typography.sectionTitle)
                val current = state.currentEndpoint
                BasicText(
                    if (current == null) stringResource(R.string.settings_none)
                    else stringResource(R.string.settings_current, stringResource(typeLabel(state.currentType)), current),
                    style = AnaloTheme.typography.bodySecondary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnaloButton(stringResource(R.string.source_type_m3u), { viewModel.setType(SourceType.M3u) },
                        selected = state.type == SourceType.M3u)
                    AnaloButton(stringResource(R.string.source_type_xtream), { viewModel.setType(SourceType.Xtream) },
                        selected = state.type == SourceType.Xtream)
                }
                when (state.type) {
                    SourceType.M3u -> AnaloTextField(stringResource(R.string.field_m3u_url), state.m3uUrl, viewModel::setM3uUrl)
                    SourceType.Xtream -> {
                        AnaloTextField(stringResource(R.string.field_server), state.server, viewModel::setServer)
                        AnaloTextField(stringResource(R.string.field_username), state.username, viewModel::setUsername, keyboardType = KeyboardType.Text)
                        AnaloTextField(stringResource(R.string.field_password), state.password, viewModel::setPassword, secret = true)
                    }
                }
                StatusLine(state.status)
                Column(Modifier.widthIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AnaloButton(stringResource(R.string.action_save), viewModel::save, Modifier.fillMaxWidth())
                    if (state.currentEndpoint != null) AnaloButton(stringResource(R.string.action_remove), viewModel::remove, Modifier.fillMaxWidth())
                    AnaloButton(stringResource(R.string.action_back), onBack, Modifier.fillMaxWidth())
                }
                BasicText(stringResource(R.string.settings_secrets_note), style = AnaloTheme.typography.metadata)
            }
        }
    }
}

private fun typeLabel(t: SourceType?) = if (t == SourceType.Xtream) R.string.source_type_xtream else R.string.source_type_m3u

@Composable
private fun StatusLine(status: SaveStatus) {
    val c = AnaloTheme.colors
    val (text, color) = when (status) {
        SaveStatus.Idle -> return
        SaveStatus.Working -> stringResource(R.string.state_loading) to c.textSecondary
        is SaveStatus.Success -> pluralStringResource(R.plurals.settings_loaded, status.channels, status.channels) to c.success
        is SaveStatus.Invalid -> status.issues.map { sourceIssueText(it) }.joinToString(" ") to c.error
        is SaveStatus.Failed -> importErrorText(status.reason) to c.error
    }
    // Status is always text (never color alone).
    BasicText(text, Modifier.fillMaxWidth(), style = AnaloTheme.typography.body.copy(color = color))
}

private fun longPressLabel(o: RemoteLongPress) = when (o) {
    RemoteLongPress.ToggleFavorite -> R.string.longpress_favorite
    RemoteLongPress.GoToChannel -> R.string.longpress_goto
    RemoteLongPress.PreviousChannel -> R.string.longpress_previous
    RemoteLongPress.Guide -> R.string.longpress_guide
    RemoteLongPress.Nothing -> R.string.longpress_nothing
}
