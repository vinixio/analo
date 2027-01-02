package app.analo.android.series

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.window.Dialog
import app.analo.android.ui.ArtworkLoader
import app.analo.android.ui.CardRow
import app.analo.designsystem.GlassPanel
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import app.analo.android.ui.DetailBackdrop
import app.analo.android.ui.DetailCloseButton
import app.analo.android.ui.DetailHero
import app.analo.android.ui.detailMeta
import app.analo.domain.catalog.MediaInfo
import app.analo.android.ui.formatClock
import app.analo.android.ui.importErrorText
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.progress.PlaybackProgress
import app.analo.domain.progress.ProgressStatus
import app.analo.domain.progress.ResumeDecision
import app.analo.domain.progress.ResumePolicy

/**
 * Series page: one primary action (resume or next episode), seasons, then the episodes of the selected season;
 * choosing an episode plays it.
 * Initial focus is the primary action once episodes are loaded, or Retry/Back while loading or after an error.
 * Returning from the player restores focus to the episode that was chosen.
 */
@Composable
fun SeriesDetailScreen(
    page: SeriesPage,
    onPlayCard: (startOver: Boolean) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onPlayEpisode: (ContentId) -> Unit,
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
    // A new season starts at its first episode.
    val episodeRow = remember(page.season) { LazyListState() }

    LaunchedEffect(page.load::class, page.series.id) {
        if (detail == null) { runCatching { fallback.requestFocus() }; return@LaunchedEffect }
        if (restoreIndex >= 0) {
            listState.scrollToItem(EPISODES_ITEM)
            episodeRow.scrollToItem(restoreIndex)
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
                LoadedContent(page, load, season?.number, listState, episodeRow, primary, restore, onPlayCard, onSelectSeason, onPlayEpisode, isFavorite, onToggleFavorite)
            }
        }
    }
    DetailCloseButton(onBack, Modifier.align(Alignment.TopEnd).padding(32.dp))
    }
}

/** Position of the episode strip in the page: after the hero and the heading with the season selector. */
private const val EPISODES_ITEM = 2
internal val EpisodeWidth = 280.dp
private val StillShape = RoundedCornerShape(12.dp)

@Composable
private fun LoadedContent(
    page: SeriesPage,
    load: SeriesLoad.Loaded,
    seasonNumber: Int?,
    listState: LazyListState,
    episodeRow: LazyListState,
    primary: FocusRequester,
    restore: FocusRequester,
    onPlayCard: (Boolean) -> Unit,
    onSelectSeason: (Int) -> Unit,
    onPlayEpisode: (ContentId) -> Unit,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
) {
    var choosingSeason by remember { mutableStateOf(false) }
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
            val length = card?.progress?.durationMs ?: target.durationMs
            DetailHero(
                title = page.series.title,
                meta = detailMeta(page.series.year ?: info.releaseDate?.take(4)?.toIntOrNull(), null, info.rating),
                info = info,
                progressFraction = if (resume != null && length != null && length > 0) resume.positionMs.toFloat() / length else null,
                progressText = resume?.let {
                                        val watched = if (length != null) stringResource(R.string.detail_progress_min, (it.positionMs / 60_000).toInt(), (length / 60_000).toInt())
                    else stringResource(R.string.detail_progress_only, formatClock(it.positionMs))
                    stringResource(R.string.series_card_subtitle, code, watched)
                },
                primaryLabel = when {
                    resume != null -> stringResource(R.string.detail_resume_action)
                    card != null -> stringResource(R.string.series_play_next, code)
                    else -> stringResource(R.string.series_play_first, code)
                },
                onPrimary = { onPlayCard(false) },
                primaryFocus = primary,
                onStartOver = if (resume != null) ({ onPlayCard(true) }) else null,
                isFavorite = isFavorite,
                onToggleFavorite = onToggleFavorite,
            )
        }
        item(key = "episodes-title") {
            // Kept on the left, under the primary action, so DOWN from it and UP from the episodes both reach the selector.
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(stringResource(R.string.series_episodes), style = AnaloTheme.typography.sectionTitle)
                if (seasonNumber != null) {
                    AnaloButton(stringResource(R.string.series_season_label, seasonNumber) + "  ▾", { choosingSeason = true })
                }
            }
        }
        item(key = "episodes") {
            CardRow(EpisodeWidth, episodeRow) {
                items(episodes, key = { it.id.value }) { episode ->
                    val modifier = if (episode.id == page.focusEpisode) Modifier.focusRequester(restore) else Modifier
                    EpisodeCard(episode, page.progress[episode.id], { onPlayEpisode(episode.id) }, modifier)
                }
            }
        }
    }
    if (choosingSeason) {
        SeasonPicker(
            seasons = detail.seasons.map { it.number },
            current = seasonNumber,
            onSelect = { choosingSeason = false; onSelectSeason(it) },
            onDismiss = { choosingSeason = false },
        )
    }
}

/** The season list opened from the selector. BACK closes it; focus starts on the current season. */
@Composable
internal fun SeasonPicker(seasons: List<Int>, current: Int?, onSelect: (Int) -> Unit, onDismiss: () -> Unit) {
    val selected = remember { FocusRequester() }
    val state = remember { LazyListState(seasons.indexOf(current).coerceAtLeast(0)) }
    Dialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) {
            withFrameNanos { }
            runCatching { selected.requestFocus() }
        }
        GlassPanel(tintAlpha = 0.96f) {
            LazyColumn(Modifier.width(280.dp).heightIn(max = 420.dp), state, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(seasons, key = { it }) { number ->
                    val modifier = Modifier.fillMaxWidth().let { if (number == current) it.focusRequester(selected) else it }
                    AnaloButton(stringResource(R.string.series_season_label, number), { onSelect(number) }, modifier, selected = number == current)
                }
            }
        }
    }
}

/** One episode as a landscape card: still, watched progress, number and title, duration and synopsis. */
@Composable
internal fun EpisodeCard(
    episode: Episode,
    progress: PlaybackProgress?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val still by produceState<ImageBitmap?>(null, episode.artwork) { value = episode.artwork?.let { ArtworkLoader.load(it) } }
    val completed = progress?.status == ProgressStatus.Completed
    // The duration measured while playing is preferred: sources often omit it or get it wrong.
    val total = progress?.durationMs ?: episode.durationMs
    val watched = when {
        completed -> 1f
        progress != null && total != null && total > 0 -> (progress.positionMs.toFloat() / total).coerceIn(0f, 1f)
        else -> 0f
    }
    val status = when {
        playing -> stringResource(R.string.series_episode_playing)
        completed -> stringResource(R.string.series_episode_watched)
        progress != null && progress.positionMs > 0 -> stringResource(R.string.series_episode_progress, formatClock(progress.positionMs))
        else -> null
    }
    Column(
        modifier.width(EpisodeWidth).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(EpisodeWidth, 158.dp)
                .clip(StillShape)
                .background(c.surfaceElevated)
                .border(if (focused) 4.dp else 1.dp, if (focused) c.focusRing else c.outline, StillShape),
            contentAlignment = Alignment.Center,
        ) {
            val bitmap = still
            if (bitmap != null) {
                Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                BasicText(stringResource(R.string.series_episode_short, episode.number), style = AnaloTheme.typography.sectionTitle)
            }
            if (watched > 0f) {
                // Lifted above the focus border, which would otherwise cover it.
                val inset = if (focused) Modifier.padding(start = 10.dp, end = 10.dp, bottom = 8.dp) else Modifier
                Box(Modifier.align(Alignment.BottomStart).then(inset).fillMaxWidth().height(4.dp).background(c.outline)) {
                    Box(Modifier.fillMaxWidth(watched).height(4.dp).background(c.progress))
                }
            }
        }
        BasicText(
            "${episode.number}. ${episode.title}",
            style = AnaloTheme.typography.body.copy(color = if (focused) c.onAccent else c.textPrimary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.background(if (focused) c.accent else c.surface.copy(alpha = 0f), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        )
        val meta = listOfNotNull(total?.let { formatClock(it) }, status).joinToString(" · ")
        // Both lines are always reserved: a row is as tall as its tallest card, so it would jump while scrolling.
        BasicText(meta, style = AnaloTheme.typography.metadata, maxLines = 1)
        BasicText(episode.plot.orEmpty(), style = AnaloTheme.typography.metadata, minLines = 3, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
