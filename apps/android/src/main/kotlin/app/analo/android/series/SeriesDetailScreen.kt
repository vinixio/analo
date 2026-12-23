package app.analo.android.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.SeriesLoad
import app.analo.android.analog.SeriesPage
import app.analo.android.ui.AnaloButton
import app.analo.android.playback.PlayerIcon
import app.analo.android.ui.DetailBackdrop
import app.analo.android.ui.DetailCloseButton
import app.analo.android.ui.DetailHero
import app.analo.android.ui.HeroAction
import app.analo.android.ui.detailMeta
import app.analo.domain.catalog.MediaInfo
import app.analo.android.ui.formatClock
import app.analo.android.ui.importErrorText
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy

/**
 * Series page: one primary action (resume or next episode), seasons, then the episodes of the selected season.
 * Initial focus is the primary action once episodes are loaded, or Retry/Back while loading or after an error.
 * Returning from an episode page restores focus to that episode.
 */
@Composable
fun SeriesDetailScreen(
    page: SeriesPage,
    onPlayCard: (startOver: Boolean) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onOpenEpisode: (ContentId) -> Unit,
    onRemoveFromContinue: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = remember { FocusRequester() }
    val restore = remember { FocusRequester() }
    val fallback = remember { FocusRequester() }
    val listState = remember { LazyListState() }
    val detail = (page.load as? SeriesLoad.Loaded)?.detail
    val season = detail?.seasons?.firstOrNull { it.number == page.season }
    val restoreIndex = season?.episodes?.indexOfFirst { it.id == page.focusEpisode } ?: -1

    LaunchedEffect(page.load::class, page.series.id) {
        if (detail == null) { runCatching { fallback.requestFocus() }; return@LaunchedEffect }
        if (restoreIndex >= 0) {
            listState.scrollToItem(FIXED_ITEMS + restoreIndex)
            withFrameNanos { }
            if (runCatching { restore.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        runCatching { primary.requestFocus() }
    }

    val loadedInfo = detail?.info ?: MediaInfo.Empty
    Box(modifier.fillMaxSize()) {
    DetailBackdrop(loadedInfo.backdrops.firstOrNull(), page.series.artwork ?: loadedInfo.cover)
    Column(Modifier.fillMaxSize().padding(start = 64.dp, end = 64.dp, top = 72.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (detail == null || detail.episodes.isEmpty()) BasicText(page.series.title, style = AnaloTheme.typography.display)
        when (val load = page.load) {
            SeriesLoad.Loading -> {
                BasicText(stringResource(R.string.series_loading), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(R.string.series_back), onBack, Modifier.focusRequester(fallback))
            }
            is SeriesLoad.Failed -> {
                BasicText(importErrorText(load.reason), style = AnaloTheme.typography.bodySecondary)
                BasicText(stringResource(R.string.series_load_error), style = AnaloTheme.typography.body)
                AnaloButton(stringResource(R.string.series_retry), onRetry, Modifier.focusRequester(fallback))
                AnaloButton(stringResource(R.string.series_back), onBack)
            }
            is SeriesLoad.Loaded -> if (load.detail.episodes.isEmpty()) {
                BasicText(stringResource(R.string.series_no_episodes), style = AnaloTheme.typography.bodySecondary)
                AnaloButton(stringResource(R.string.series_back), onBack, Modifier.focusRequester(fallback))
            } else {
                LoadedContent(page, load, season?.number, listState, primary, restore, onPlayCard, onSelectSeason, onOpenEpisode, onRemoveFromContinue, isFavorite, onToggleFavorite, onBack)
            }
        }
    }
    DetailCloseButton(onBack, Modifier.align(Alignment.TopEnd).padding(32.dp))
    }
}

/** Items before the first episode row: hero, seasons heading, seasons row, episodes heading. */
private const val FIXED_ITEMS = 4

@Composable
private fun LoadedContent(
    page: SeriesPage,
    load: SeriesLoad.Loaded,
    seasonNumber: Int?,
    listState: LazyListState,
    primary: FocusRequester,
    restore: FocusRequester,
    onPlayCard: (Boolean) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onOpenEpisode: (ContentId) -> Unit,
    onRemoveFromContinue: () -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onBack: () -> Unit,
) {
    val detail = load.detail
    val card = page.card
    val episodes = detail.seasons.firstOrNull { it.number == seasonNumber }?.episodes.orEmpty()
    LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
        item(key = "hero") {
            val target = card?.episode ?: detail.episodes.first()
            val code = episodeCode(target)
            val decision = ResumePolicy.decide(card?.progress, target.durationMs)
            val resume = decision as? ResumeDecision.Resume
            val info = detail.info
            DetailHero(
                title = page.series.title,
                meta = detailMeta(page.series.year ?: info.releaseDate?.take(4)?.toIntOrNull(), null, info.rating),
                info = info,
                progressFraction = if (resume != null && target.durationMs != null && target.durationMs!! > 0) resume.positionMs.toFloat() / target.durationMs!! else null,
                progressText = resume?.let { stringResource(R.string.series_resume, code, formatClock(it.positionMs)) },
                primaryLabel = when {
                    resume != null -> stringResource(R.string.series_resume, code, formatClock(resume.positionMs))
                    card != null -> stringResource(R.string.series_play_next, code)
                    else -> stringResource(R.string.series_play_first, code)
                },
                onPrimary = { onPlayCard(false) },
                primaryFocus = primary,
                actions = listOf(
                    HeroAction(PlayerIcon.Star, stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add), isFavorite, onToggleFavorite),
                ),
                extra = {
                    if (resume != null || card != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (resume != null) AnaloButton(stringResource(R.string.series_start_over, code), { onPlayCard(true) })
                        if (card != null) AnaloButton(stringResource(R.string.series_remove_continue), onRemoveFromContinue)
                    }
                },
            )
        }
        item(key = "seasons-title") { BasicText(stringResource(R.string.series_seasons), style = AnaloTheme.typography.sectionTitle) }
        item(key = "seasons") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(detail.seasons, key = { it.number }) { s ->
                    AnaloButton(stringResource(R.string.series_season_label, s.number), { onSelectSeason(s.number) }, selected = s.number == seasonNumber)
                }
            }
        }
        item(key = "episodes-title") {
            if (seasonNumber != null) BasicText(stringResource(R.string.series_episodes_heading, seasonNumber), style = AnaloTheme.typography.sectionTitle)
        }
        items(episodes, key = { it.id.value }) { episode ->
            val modifier = Modifier.fillMaxWidth().let { if (episode.id == page.focusEpisode) it.focusRequester(restore) else it }
            AnaloButton(episodeLine(episode, page), { onOpenEpisode(episode.id) }, modifier)
        }
        item(key = "back") { AnaloButton(stringResource(R.string.series_back), onBack, Modifier.widthIn(max = 640.dp)) }
    }
}

@Composable
private fun episodeLine(episode: Episode, page: SeriesPage): String {
    val progress = page.progress[episode.id]
    val status = when {
        progress?.status == ProgressStatus.Completed -> stringResource(R.string.series_episode_watched)
        progress != null && progress.positionMs > 0 -> stringResource(R.string.series_episode_progress, formatClock(progress.positionMs))
        else -> null
    }
    val duration = episode.durationMs?.let { formatClock(it) }
    return listOfNotNull(stringResource(R.string.series_episode_short, episode.number), episode.title, duration, status).joinToString(" · ")
}
