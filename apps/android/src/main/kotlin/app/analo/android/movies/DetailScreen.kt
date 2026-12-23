package app.analo.android.movies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.MovieDetail
import app.analo.android.playback.PlayerIcon
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.DetailBackdrop
import app.analo.android.ui.DetailCloseButton
import app.analo.android.ui.DetailHero
import app.analo.android.ui.HeroAction
import app.analo.android.ui.detailMeta
import app.analo.android.ui.formatClock
import app.analo.domain.progress.ProgressRules
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy

/**
 * Movie detail page. Opening it never changes progress; only the explicit actions do. Descriptive metadata is optional
 * and arrives after the page is shown; whatever is missing is not drawn.
 */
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
    val info = detail.info
    val progress = detail.progress
    val decision = ResumePolicy.decide(progress, movie.durationMs)
    val watched = progress?.status == ProgressStatus.Completed
    val canRemove = progress != null && ProgressRules.shouldShowInContinueWatching(progress)
    val durationMs = movie.durationMs ?: info.durationMs
    val year = movie.year ?: info.releaseDate?.take(4)?.toIntOrNull()

    Box(modifier.fillMaxSize()) {
        DetailBackdrop(info.backdrops.firstOrNull(), movie.artwork ?: info.cover)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 64.dp, end = 64.dp, top = 80.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val resume = decision as? ResumeDecision.Resume
            DetailHero(
                title = movie.title,
                meta = detailMeta(year, durationMs, info.rating),
                info = info,
                progressFraction = if (resume != null && durationMs != null && durationMs > 0) resume.positionMs.toFloat() / durationMs else null,
                progressText = resume?.let {
                    if (durationMs != null) stringResource(R.string.detail_progress_min, (it.positionMs / 60_000).toInt(), (durationMs / 60_000).toInt())
                    else stringResource(R.string.detail_progress_only, formatClock(it.positionMs))
                },
                primaryLabel = if (resume != null) stringResource(R.string.detail_resume, formatClock(resume.positionMs)) else stringResource(R.string.detail_play),
                onPrimary = { onPlay(false) },
                primaryFocus = first,
                actions = listOf(
                    HeroAction(PlayerIcon.Star, stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add), isFavorite, onToggleFavorite),
                    HeroAction(PlayerIcon.Check, stringResource(if (watched) R.string.detail_mark_unwatched else R.string.detail_mark_watched), watched) { onMarkWatched(!watched) },
                ),
                extra = {
                    if (resume != null || canRemove) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (resume != null) AnaloButton(stringResource(R.string.detail_start_over), { onPlay(true) })
                        if (canRemove) AnaloButton(stringResource(R.string.detail_remove_continue), onRemoveFromContinue)
                    }
                },
            )
        }
        DetailCloseButton(onBack, Modifier.align(Alignment.TopEnd).padding(32.dp))
    }
}
