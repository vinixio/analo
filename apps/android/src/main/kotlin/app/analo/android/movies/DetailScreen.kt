package app.analo.android.movies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.MovieDetail
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.formatClock
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.progress.ProgressRules
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy

/** Detail page. Opening it never changes progress; only the explicit actions below do. */
@Composable
fun DetailScreen(
    detail: MovieDetail,
    onPlay: (startOver: Boolean) -> Unit,
    onMarkWatched: (Boolean) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRemoveFromContinue: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(detail.movie.id) { runCatching { first.requestFocus() } }
    val movie = detail.movie
    val progress = detail.progress
    val decision = ResumePolicy.decide(progress, movie.durationMs)
    val watched = progress?.status == ProgressStatus.Completed
    val canRemove = progress != null && ProgressRules.shouldShowInContinueWatching(progress)

    Column(modifier.fillMaxSize().padding(48.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GlassPanel(Modifier.widthIn(max = 760.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                BasicText(movie.title, style = AnaloTheme.typography.display)
                val meta = listOfNotNull(
                    movie.year?.toString(),
                    movie.durationMs?.let { formatClock(it) },
                    if (watched) stringResource(R.string.detail_watched) else null,
                ).joinToString(" · ")
                if (meta.isNotEmpty()) BasicText(meta, style = AnaloTheme.typography.bodySecondary)
                if (decision is ResumeDecision.Resume) {
                    val text = if (movie.durationMs != null)
                        stringResource(R.string.detail_progress_of, formatClock(decision.positionMs), formatClock(movie.durationMs!!))
                    else stringResource(R.string.detail_progress_only, formatClock(decision.positionMs))
                    BasicText(text, style = AnaloTheme.typography.body)
                }
                if (decision is ResumeDecision.Resume) {
                    AnaloButton(stringResource(R.string.detail_resume, formatClock(decision.positionMs)), { onPlay(false) }, Modifier.focusRequester(first))
                    AnaloButton(stringResource(R.string.detail_start_over), { onPlay(true) })
                } else {
                    AnaloButton(stringResource(R.string.detail_play), { onPlay(false) }, Modifier.focusRequester(first))
                }
                AnaloButton(
                    stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched),
                    { onMarkWatched(!watched) },
                )
                AnaloButton(stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add), onToggleFavorite)
                if (canRemove) AnaloButton(stringResource(R.string.detail_remove_continue), onRemoveFromContinue)
                AnaloButton(stringResource(R.string.movies_back), onBack)
            }
        }
    }
}
