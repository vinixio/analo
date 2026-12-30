package app.analo.android.series

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.EpisodePage
import app.analo.android.playback.PlayerIcon
import app.analo.android.playback.PlayerIconButton
import app.analo.android.ui.DetailBackdrop
import app.analo.android.ui.HeroAction
import app.analo.android.ui.formatClock
import app.analo.designsystem.AnaloTheme
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy

/**
 * Episode page: what the episode is about and a row of icon actions, whose names show while focused, hovered or long
 * pressed. Opening it never changes progress; only those actions do.
 */
@Composable
fun EpisodeScreen(
    page: EpisodePage,
    onPlay: (startOver: Boolean) -> Unit,
    onMarkWatched: (Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AnaloTheme.colors
    val first = remember { FocusRequester() }
    LaunchedEffect(page.episode.id) { runCatching { first.requestFocus() } }
    val episode = page.episode
    val decision = ResumePolicy.decide(page.progress, episode.durationMs)
    val resume = decision as? ResumeDecision.Resume
    val watched = page.progress?.status == ProgressStatus.Completed

    val play = HeroAction(
        PlayerIcon.Play,
        resume?.let { stringResource(R.string.detail_resume, formatClock(it.positionMs)) } ?: stringResource(R.string.detail_play),
    ) { onPlay(false) }
    val actions = listOfNotNull(
        play,
        if (resume != null) HeroAction(PlayerIcon.Restart, stringResource(R.string.detail_start_over)) { onPlay(true) } else null,
        HeroAction(
            PlayerIcon.Eye,
            stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched),
            watched,
        ) { onMarkWatched(!watched) },
        HeroAction(PlayerIcon.Grid, stringResource(R.string.series_back_to_episodes), onClick = onBack),
    )
    var focusedIcon by remember { mutableStateOf<PlayerIcon?>(null) }

    Box(modifier.fillMaxSize()) {
        DetailBackdrop(episode.artwork, page.series.artwork)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 64.dp, end = 64.dp, top = 96.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            BasicText(page.series.title, style = AnaloTheme.typography.bodySecondary)
            BasicText(episode.title, Modifier.widthIn(max = 900.dp), style = AnaloTheme.typography.display, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(
                stringResource(R.string.series_episode_code, episode.seasonNumber, episode.number),
                episode.durationMs?.let { formatClock(it) },
                if (watched) stringResource(R.string.detail_watched) else null,
            ).joinToString(" · ")
            BasicText(meta, style = AnaloTheme.typography.bodySecondary)
            val total = episode.durationMs
            if (resume != null && total != null && total > 0) {
                Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().height(4.dp).background(c.surfaceElevated, RoundedCornerShape(2.dp))) {
                    val fraction = (resume.positionMs.toFloat() / total).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth(fraction).height(4.dp).background(c.accent, RoundedCornerShape(2.dp)))
                }
            }
            episode.plot?.let {
                BasicText(it, Modifier.widthIn(max = 760.dp), style = AnaloTheme.typography.body, maxLines = 6, overflow = TextOverflow.Ellipsis)
            }
            Row(Modifier.padding(top = 8.dp).focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                actions.forEach { action ->
                    // Keyed: "start over" disappears once watched, and focus must stay on the same action.
                    key(action.icon) {
                        PlayerIconButton(
                            action.icon,
                            action.label,
                            action.onClick,
                            { shown -> if (shown) focusedIcon = action.icon else if (focusedIcon == action.icon) focusedIcon = null },
                            if (action.icon == PlayerIcon.Play) Modifier.focusRequester(first) else Modifier,
                            active = action.active,
                        )
                    }
                }
            }
            // The line is always reserved, so the page does not move when a name appears.
            BasicText(
                actions.firstOrNull { it.icon == focusedIcon }?.label.orEmpty(),
                Modifier.height(28.dp),
                style = AnaloTheme.typography.body,
                maxLines = 1,
            )
        }
    }
}
