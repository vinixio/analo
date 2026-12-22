package app.analo.android.movies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.PosterCard
import app.analo.android.ui.keepShelfVisible
import app.analo.android.ui.formatClock
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Movie

private fun Movie.label() = if (year != null) "$title ($year)" else title

/** Movie shelves: Continue watching first, then categories. Focus never plays anything (INTERACTION.md). */
@Composable
fun MoviesScreen(
    state: AnalogUiState,
    onOpen: (ContentId) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val first = remember { FocusRequester() }
    // Continue watching loads asynchronously; re-request when it appears so the first card gets the initial focus.
    LaunchedEffect(state.movies.isEmpty(), state.continueItems.isEmpty(), state.favoriteMovies.isEmpty()) { runCatching { first.requestFocus() } }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(R.string.movies_title), style = AnaloTheme.typography.screenTitle)
        if (state.movies.isEmpty()) {
            BasicText(stringResource(R.string.movies_empty), style = AnaloTheme.typography.bodySecondary)
            AnaloButton(stringResource(R.string.movies_back), onBack, Modifier.focusRequester(first))
            return@Column
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (state.continueItems.isNotEmpty()) {
                item(key = "continue") {
                    Shelf(stringResource(R.string.movies_continue)) {
                        itemsIndexed(state.continueItems, key = { _, c -> c.movie.id.value }) { index, c ->
                            val total = c.movie.durationMs
                            val badge = if (total != null) "${formatClock(c.progress.positionMs)} / ${formatClock(total)}" else formatClock(c.progress.positionMs)
                            PosterCard(
                                c.movie.label(), c.movie.artwork, { onOpen(c.movie.id) }, if (index == 0) Modifier.focusRequester(first) else Modifier,
                                badge = badge, progress = total?.takeIf { it > 0 }?.let { c.progress.positionMs.toFloat() / it },
                            )
                        }
                    }
                }
            }
            if (state.favoriteMovies.isNotEmpty()) {
                item(key = "favorites") {
                    Shelf(stringResource(R.string.favorites_title)) {
                        itemsIndexed(state.favoriteMovies, key = { _, m -> m.id.value }) { index, movie ->
                            PosterCard(movie.label(), movie.artwork, { onOpen(movie.id) }, if (state.continueItems.isEmpty() && index == 0) Modifier.focusRequester(first) else Modifier)
                        }
                    }
                }
            }
            itemsIndexed(state.movies, key = { _, c -> c.id.value }) { categoryIndex, category ->
                Shelf(category.name) {
                    itemsIndexed(category.movies, key = { _, m -> m.id.value }) { index, movie ->
                        val isFirst = state.continueItems.isEmpty() && state.favoriteMovies.isEmpty() && categoryIndex == 0 && index == 0
                        PosterCard(movie.label(), movie.artwork, { onOpen(movie.id) }, if (isFirst) Modifier.focusRequester(first) else Modifier)
                    }
                }
            }
            item(key = "back") { AnaloButton(stringResource(R.string.movies_back), onBack) }
        }
    }
}

@Composable
private fun Shelf(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.keepShelfVisible(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(title, style = AnaloTheme.typography.sectionTitle)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
