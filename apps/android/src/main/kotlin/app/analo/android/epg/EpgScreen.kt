package app.analo.android.epg

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.formatLocalTime
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.NowNext
import kotlinx.coroutines.delay

/** Wall-clock milliseconds that refresh every 30 seconds, so "now" moves on while a screen stays open. */
@Composable
fun rememberNowMs(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = System.currentTimeMillis()
        }
    }
    return now
}

/** "Now: Title (20:00–21:00)" / "Next: Title (21:00)" lines, or a single "No guide data" line. */
@Composable
fun nowNextLines(nowNext: NowNext): List<String> {
    if (nowNext.isEmpty) return listOf(stringResource(R.string.guide_no_data))
    return buildList {
        nowNext.now?.let { add(stringResource(R.string.guide_now, it.title, formatLocalTime(it.start), formatLocalTime(it.end))) }
        nowNext.next?.let { add(stringResource(R.string.guide_next, it.title, formatLocalTime(it.start))) }
    }
}

/**
 * Simple D-pad program guide: one row per channel of the current category, showing the current and next program.
 * UP/DOWN move between rows, OK tunes the channel, BACK returns to the quick menu (handled by the activity).
 */
@Composable
fun EpgScreen(
    state: AnalogUiState,
    onTune: (ContentId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val category = state.analog.currentCategory
    val channels: List<Channel> = category?.channels.orEmpty()
    val nowMs = rememberNowMs()
    val startIndex = channels.indexOfFirst { it.id == state.analog.channelId }.coerceAtLeast(0)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val first = remember { FocusRequester() }
    LaunchedEffect(channels.isEmpty()) { if (channels.isNotEmpty()) runCatching { first.requestFocus() } }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BasicText(stringResource(R.string.menu_guide), style = AnaloTheme.typography.screenTitle)
        if (category != null) BasicText(category.name, style = AnaloTheme.typography.bodySecondary)
        when {
            channels.isEmpty() -> BasicText(stringResource(R.string.guide_no_channels), style = AnaloTheme.typography.bodySecondary)
            else -> {
                if (state.guideLoading) BasicText(stringResource(R.string.guide_loading), style = AnaloTheme.typography.metadata)
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(channels, key = { _, c -> c.id.value }) { index, channel ->
                        val number = channel.number?.let { stringResource(R.string.channel_number_format, it) }.orEmpty()
                        val lines = nowNextLines(state.epg.nowNext(channel.id, nowMs))
                        AnaloButton(
                            label = (listOf("$number ${channel.name}".trim()) + lines).joinToString("\n"),
                            onClick = { onTune(channel.id) },
                            modifier = (if (index == startIndex) Modifier.focusRequester(first) else Modifier).fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}
