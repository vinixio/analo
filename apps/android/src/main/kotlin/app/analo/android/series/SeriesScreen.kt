package app.analo.android.series

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.withFrameNanos
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.PosterCard
import app.analo.android.ui.keepShelfVisible
import app.analo.android.ui.formatClock
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.catalog.Series

@Composable
internal fun episodeCode(e: Episode) = stringResource(R.string.series_episode_code, e.seasonNumber, e.number)

private fun Series.label() = if (year != null) "$title ($year)" else title

/**
 * Series shelves: one Continue watching card per series first, then categories. Focus never plays anything.
 * Initial focus goes to the first card; coming back from a series page restores focus to the series last opened.
 */
@Composable
fun SeriesScreen(
    state: AnalogUiState,
    onOpen: (ContentId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    val restore = remember { FocusRequester() }
    val columnState = remember { LazyListState() }
    val rowStates = remember { mutableMapOf<Int, LazyListState>() }
    val last = state.lastSeriesId
    val lastShelf = last?.let { id -> state.series.indexOfFirst { c -> c.series.any { it.id == id } } } ?: -1
    val lastIndex = if (lastShelf >= 0) state.series[lastShelf].series.indexOfFirst { it.id == last } else -1
    val offset = (if (state.seriesContinue.isNotEmpty()) 1 else 0) + (if (state.favoriteSeries.isNotEmpty()) 1 else 0)

    // The Continue shelf loads asynchronously: when it appears, the restore target or the first card takes focus again.
    LaunchedEffect(state.series.isEmpty(), state.seriesContinue.size, state.favoriteSeries.isEmpty()) {
        if (lastShelf >= 0) {
            columnState.scrollToItem(lastShelf + offset)
            rowStates[lastShelf]?.scrollToItem(lastIndex)
            withFrameNanos { }
            if (runCatching { restore.requestFocus() }.isSuccess) return@LaunchedEffect
        }
        runCatching { first.requestFocus() }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(R.string.series_title), style = AnaloTheme.typography.screenTitle)
        if (state.series.isEmpty()) {
            BasicText(stringResource(R.string.series_empty), style = AnaloTheme.typography.bodySecondary)
            AnaloButton(stringResource(R.string.movies_back), onBack, Modifier.focusRequester(first))
            return@Column
        }
        LazyColumn(state = columnState, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (state.seriesContinue.isNotEmpty()) {
                item(key = "continue") {
                    Shelf(stringResource(R.string.series_continue), remember { LazyListState() }) {
                        itemsIndexed(state.seriesContinue, key = { _, c -> c.detail.series.id.value }) { index, c ->
                            val code = episodeCode(c.episode)
                            val badge = if (c.progress != null) stringResource(R.string.series_card_subtitle, code, formatClock(c.progress!!.positionMs)) else code
                            val total = c.episode.durationMs
                            PosterCard(
                                c.detail.series.title, c.detail.series.artwork, { onOpen(c.detail.series.id) }, if (index == 0) Modifier.focusRequester(first) else Modifier,
                                badge = badge, progress = c.progress?.let { p -> total?.takeIf { it > 0 }?.let { p.positionMs.toFloat() / it } },
                            )
                        }
                    }
                }
            }
            if (state.favoriteSeries.isNotEmpty()) {
                item(key = "favorites") {
                    Shelf(stringResource(R.string.favorites_title), remember { LazyListState() }) {
                        itemsIndexed(state.favoriteSeries, key = { _, s -> s.id.value }) { index, series ->
                            PosterCard(series.label(), series.artwork, { onOpen(series.id) }, if (state.seriesContinue.isEmpty() && index == 0) Modifier.focusRequester(first) else Modifier)
                        }
                    }
                }
            }
            itemsIndexed(state.series, key = { _, c -> c.id.value }) { categoryIndex, category ->
                val rowState = rowStates.getOrPut(categoryIndex) { LazyListState() }
                Shelf(category.name, rowState) {
                    itemsIndexed(category.series, key = { _, s -> s.id.value }) { index, series ->
                        val isFirst = state.seriesContinue.isEmpty() && state.favoriteSeries.isEmpty() && categoryIndex == 0 && index == 0
                        val isRestore = categoryIndex == lastShelf && index == lastIndex
                        var m: Modifier = Modifier
                        if (isFirst) m = m.focusRequester(first)
                        if (isRestore) m = m.focusRequester(restore)
                        PosterCard(series.label(), series.artwork, { onOpen(series.id) }, m)
                    }
                }
            }
            item(key = "back") { AnaloButton(stringResource(R.string.movies_back), onBack) }
        }
    }
}

@Composable
private fun Shelf(title: String, rowState: LazyListState, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.keepShelfVisible(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, style = AnaloTheme.typography.sectionTitle)
        LazyRow(state = rowState, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
