package app.analo.android.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloTextField
import app.analo.android.ui.PosterCard
import app.analo.android.ui.Shelf
import app.analo.android.ui.ShelfColumn
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Movie
import app.analo.domain.catalog.Series
import app.analo.domain.search.TitleSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val TYPING_PAUSE_MILLIS = 250L

private class Results(val query: String, val movies: List<Movie>, val series: List<Series>)

/**
 * Title search across movies and series. It only sees [AnalogUiState.movies] and [AnalogUiState.series], which are
 * already filtered for the active profile. Coming back from a title page restores focus to the card that opened it.
 */
@Composable
fun SearchScreen(
    state: AnalogUiState,
    onQueryChange: (String) -> Unit,
    onOpenMovie: (ContentId) -> Unit,
    onOpenSeries: (ContentId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val field = remember { FocusRequester() }
    val restore = remember { FocusRequester() }
    val restoreId = remember { state.lastSearchId }

    val index by produceState<Pair<TitleSearch<Movie>, TitleSearch<Series>>?>(null, state.movies, state.series) {
        value = withContext(Dispatchers.Default) {
            TitleSearch(state.movies.flatMap { it.movies }.distinctBy { it.id }) { it.title } to
                TitleSearch(state.series.flatMap { it.series }.distinctBy { it.id }) { it.title }
        }
    }
    val results by produceState<Results?>(null, index, state.searchQuery) {
        val (movies, series) = index ?: return@produceState
        if (value != null) delay(TYPING_PAUSE_MILLIS)
        value = withContext(Dispatchers.Default) { Results(state.searchQuery, movies.find(state.searchQuery), series.find(state.searchQuery)) }
    }

    val column = rememberLazyListState()
    val movieRow = rememberLazyListState()
    val seriesRow = rememberLazyListState()
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(results != null) {
        val found = results
        if (restoreId == null) {
            runCatching { field.requestFocus() }
        } else if (found != null && !restored) {
            restored = true
            val movie = found.movies.indexOfFirst { it.id == restoreId }
            val series = found.series.indexOfFirst { it.id == restoreId }
            // Rows outside the screen are not composed: bring the shelf and the card into being before asking for focus.
            if (movie >= 0) movieRow.scrollToItem(movie)
            if (series >= 0) {
                column.scrollToItem(if (found.movies.isEmpty()) 0 else 1)
                seriesRow.scrollToItem(series)
            }
            withFrameNanos { }
            if (movie < 0 && series < 0 || !runCatching { restore.requestFocus() }.isSuccess) runCatching { field.requestFocus() }
        }
    }

    fun restoreModifier(id: ContentId) = if (id == restoreId) Modifier.focusRequester(restore) else Modifier

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        AnaloTextField(
            stringResource(R.string.search_field),
            state.searchQuery,
            onQueryChange,
            Modifier.focusRequester(field),
            keyboardType = KeyboardType.Text,
        )
        val found = results ?: return@Column
        if (found.movies.isEmpty() && found.series.isEmpty()) {
            val message = if (found.query.trim().length < TitleSearch.MIN_QUERY) R.string.search_hint else R.string.search_no_results
            BasicText(stringResource(message), style = AnaloTheme.typography.bodySecondary)
            return@Column
        }
        ShelfColumn(state = column) {
            if (found.movies.isNotEmpty()) {
                item(key = "movies") {
                    Shelf(stringResource(R.string.movies_title), movieRow) {
                        itemsIndexed(found.movies, key = { _, m -> m.id.value }) { _, m ->
                            PosterCard(if (m.year != null) "${m.title} (${m.year})" else m.title, m.artwork, { onOpenMovie(m.id) }, restoreModifier(m.id))
                        }
                    }
                }
            }
            if (found.series.isNotEmpty()) {
                item(key = "series") {
                    Shelf(stringResource(R.string.series_title), seriesRow) {
                        itemsIndexed(found.series, key = { _, s -> s.id.value }) { _, s ->
                            PosterCard(if (s.year != null) "${s.title} (${s.year})" else s.title, s.artwork, { onOpenSeries(s.id) }, restoreModifier(s.id))
                        }
                    }
                }
            }
        }
    }
}
