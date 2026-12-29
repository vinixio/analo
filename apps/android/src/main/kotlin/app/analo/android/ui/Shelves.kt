package app.analo.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.analo.designsystem.AnaloTheme

private val HeadingGap = 8.dp

/** The horizontal scrolling behavior of the platform, restored inside each row. */
@OptIn(ExperimentalFoundationApi::class)
private val LocalRowBringIntoViewSpec = compositionLocalOf<BringIntoViewSpec?> { null }

/**
 * Vertical list of poster shelves. Whenever a card takes focus, the list puts the heading of its shelf at the top.
 * This is the only thing that scrolls vertically, so the same card always lands in the same place.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val measurer = rememberTextMeasurer()
    val style = AnaloTheme.typography.sectionTitle
    val density = LocalDensity.current
    val rowSpec = LocalBringIntoViewSpec.current
    // Distance from the top of a shelf to the top of its cards: the heading (at the current font scale) plus the gap.
    val lead = remember(measurer, style, density) { measurer.measure("A", style).size.height + with(density) { HeadingGap.toPx() } }
    val columnSpec = remember(lead) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - lead
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides columnSpec, LocalRowBringIntoViewSpec provides rowSpec) {
        LazyColumn(modifier, state = state, verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}

/** One titled row of cards inside a [ShelfColumn]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Shelf(title: String, rowState: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(HeadingGap)) {
        BasicText(title, style = AnaloTheme.typography.sectionTitle, maxLines = 1)
        CompositionLocalProvider(LocalBringIntoViewSpec provides (LocalRowBringIntoViewSpec.current ?: LocalBringIntoViewSpec.current)) {
            // Past the last (or first) card, LEFT and RIGHT stay in the row instead of jumping to the navigation bar.
            val keepSideways = Modifier.focusProperties {
                onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
            }.focusGroup()
            LazyRow(keepSideways, state = rowState, horizontalArrangement = Arrangement.spacedBy(12.dp), content = content)
        }
    }
}
