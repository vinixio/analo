package app.analo.android.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.analo.designsystem.AnaloTheme
import kotlin.math.roundToInt

private val HeadingGap = 8.dp
private val ShelfSpacing = 16.dp

/** Lets each shelf tell its column how tall it is. */
private val LocalShelfMeasured = compositionLocalOf<(Int) -> Unit> { {} }

private val CardGap = 12.dp

/**
 * Vertical list of poster shelves. Whenever a card takes focus, the list puts the heading of its shelf at the top.
 * This is the only thing that scrolls vertically, so the same card always lands in the same place. A swipe settles on
 * the nearest shelf, and the space after the last one lets it reach the top like any other, so no row rests cut in half.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShelfColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    var shelfHeight by remember { mutableIntStateOf(0) }
    val snap = rememberSnapFlingBehavior(state, SnapPosition.Start)
    val measurer = rememberTextMeasurer()
    val style = AnaloTheme.typography.sectionTitle
    val density = LocalDensity.current
    // Distance from the top of a shelf to the top of its cards: the heading (at the current font scale) plus the gap.
    val lead = remember(measurer, style, density) { measurer.measure("A", style).size.height + with(density) { HeadingGap.toPx() } }
    val columnSpec = remember(lead) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - lead
        }
    }
    val onShelfMeasured = remember { { height: Int -> if (shelfHeight == 0 || height < shelfHeight) shelfHeight = height } }
    CompositionLocalProvider(
        LocalBringIntoViewSpec provides columnSpec,
        LocalShelfMeasured provides onShelfMeasured,
    ) {
        BoxWithConstraints(modifier) {
            val rest = (maxHeight - with(density) { shelfHeight.toDp() } - ShelfSpacing).coerceAtLeast(0.dp)
            LazyColumn(state = state, flingBehavior = snap, verticalArrangement = Arrangement.spacedBy(ShelfSpacing)) {
                content()
                // Nothing else goes below the shelves: anything there would push the last row half off the screen.
                if (rest > 0.dp) item(key = "end") { Spacer(Modifier.height(rest)) }
            }
        }
    }
}

/** One titled row of cards inside a [ShelfColumn]. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Shelf(title: String, rowState: LazyListState = rememberLazyListState(), content: LazyListScope.() -> Unit) {
    val onMeasured = LocalShelfMeasured.current
    Column(Modifier.onSizeChanged { onMeasured(it.height) }, verticalArrangement = Arrangement.spacedBy(HeadingGap)) {
        BasicText(title, style = AnaloTheme.typography.sectionTitle, maxLines = 1)
        CardRow(PosterWidth, rowState, content = content)
    }
}

/**
 * A horizontal row of equal cards that rests on whole cards, by remote and by swipe. Past the last (or first) card,
 * LEFT and RIGHT stay in the row instead of jumping elsewhere.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CardRow(cardWidth: Dp, state: LazyListState, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    val rowSpec = rememberWholeCardSpec()
    CompositionLocalProvider(LocalBringIntoViewSpec provides rowSpec) {
        val keepSideways = Modifier.focusProperties {
            onExit = { if (requestedFocusDirection == FocusDirection.Left || requestedFocusDirection == FocusDirection.Right) cancelFocusChange() }
        }.focusGroup()
        BoxWithConstraints(modifier) {
            // Space after the last card so that, at the end too, the row stops with a whole card on the left.
            val cards = ((maxWidth + CardGap) / (cardWidth + CardGap)).toInt().coerceAtLeast(1)
            val end = (maxWidth - (cardWidth + CardGap) * cards + CardGap).coerceAtLeast(0.dp)
            LazyRow(
                keepSideways,
                state = state,
                contentPadding = PaddingValues(end = end),
                flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
                horizontalArrangement = Arrangement.spacedBy(CardGap),
                content = content,
            )
        }
    }
}

/**
 * Horizontal rule of a row: scroll only when the focused card is not one of the whole cards on screen, and then by
 * whole cards, so no card rests cut on the left.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun rememberWholeCardSpec(): BringIntoViewSpec {
    val gap = with(LocalDensity.current) { CardGap.toPx() }
    return remember(gap) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
                val step = size + gap
                val last = (((containerSize + gap) / step).toInt() - 1).coerceAtLeast(0)
                return offset - (offset / step).roundToInt().coerceIn(0, last) * step
            }
        }
    }
}
