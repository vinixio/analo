package app.analo.android.epg

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.AnalogUiState
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.formatLocalTime
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.epg.NowNext
import app.analo.domain.epg.Program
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

private const val MIN_MS = 60_000L
private const val VISIBLE_MIN = 180L
private const val SHIFT_MS = VISIBLE_MIN * MIN_MS
private val NameWidth = 150.dp
private val RowHeight = 56.dp

/**
 * Program guide as a time grid: category tabs on top, one row per channel, programs as blocks sized by duration, a red
 * line at the current time and a progress bar on the program on air. Selecting any program, even a future one, tunes
 * that channel. LEFT/RIGHT move between programs (the window scrolls to keep focus visible), UP/DOWN between channels
 * and tabs; "Before"/"After" jump three hours. Only authorized channels reach this screen (the catalog is pre-filtered).
 */
@Composable
fun EpgScreen(
    state: AnalogUiState,
    onTune: (ContentId) -> Unit,
    onSelectCategory: (CategoryId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories = state.analog.categories.filter { it.channels.isNotEmpty() }
    var categoryId by remember { mutableStateOf(state.analog.categoryId ?: categories.firstOrNull()?.id) }
    val category = categories.firstOrNull { it.id == categoryId } ?: categories.firstOrNull()
    val nowMs = rememberNowMs()
    val minStart = nowMs - app.analo.providers.XmltvParser.PAST_MS
    val maxStart = nowMs + app.analo.providers.XmltvParser.FUTURE_MS - SHIFT_MS
    var windowStart by remember { mutableLongStateOf(nowMs / (30 * MIN_MS) * 30 * MIN_MS - 30 * MIN_MS) }
    val windowEnd = windowStart + SHIFT_MS

    // Load the guide of the selected tab shortly after the user stops moving across tabs.
    LaunchedEffect(category?.id) {
        val id = category?.id ?: return@LaunchedEffect
        delay(250)
        onSelectCategory(id)
    }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (category == null) {
            BasicText(stringResource(R.string.guide_no_channels), style = AnaloTheme.typography.bodySecondary)
            return@Column
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(categories, key = { it.id.value }) { c ->
                AnaloButton(
                    c.name, { categoryId = c.id },
                    Modifier.onFocusChanged { if (it.isFocused) categoryId = c.id },
                    selected = c.id == category.id, minHeight = 44.dp,
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AnaloButton(stringResource(R.string.guide_before), { windowStart = (windowStart - SHIFT_MS).coerceAtLeast(minStart) }, minHeight = 40.dp)
            BasicText(
                stringResource(R.string.guide_range, formatLocalTime(windowStart), formatLocalTime(windowEnd)),
                style = AnaloTheme.typography.body,
            )
            AnaloButton(stringResource(R.string.guide_after), { windowStart = (windowStart + SHIFT_MS).coerceAtMost(maxStart) }, minHeight = 40.dp)
            if (state.guideLoading) BasicText(stringResource(R.string.guide_loading), style = AnaloTheme.typography.metadata)
        }
        GuideGrid(
            channels = category.channels,
            startChannel = state.analog.channelId,
            state = state,
            nowMs = nowMs,
            windowStart = windowStart,
            onWindow = { windowStart = it.coerceIn(minStart, maxStart.coerceAtLeast(minStart)) },
            onTune = onTune,
            key = category.id.value,
        )
    }
}

@Composable
private fun GuideGrid(
    channels: List<Channel>,
    startChannel: ContentId?,
    state: AnalogUiState,
    nowMs: Long,
    windowStart: Long,
    onWindow: (Long) -> Unit,
    onTune: (ContentId) -> Unit,
    key: String,
) {
    val c = AnaloTheme.colors
    val startIndex = channels.indexOfFirst { it.id == startChannel }.coerceAtLeast(0)
    val listState = androidx.compose.runtime.key(key) { rememberLazyListState(initialFirstVisibleItemIndex = startIndex) }
    val first = remember(key) { FocusRequester() }
    val startHasData = state.epg.byChannel[channels.getOrNull(startIndex)?.id].orEmpty().isNotEmpty()
    LaunchedEffect(key, startHasData) {
        // Rows are composed lazily: retry until the target program exists and takes focus.
        repeat(10) {
            if (runCatching { first.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(100)
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val timelineWidth: Dp = maxWidth - NameWidth
        val dpPerMs: Dp = timelineWidth / SHIFT_MS.toFloat()
        fun xOf(ms: Long): Dp = dpPerMs * (ms - windowStart).toFloat()
        Column(Modifier.fillMaxSize()) {
            // Time ruler
            Row(Modifier.fillMaxWidth().height(24.dp)) {
                Box(Modifier.width(NameWidth))
                Box(Modifier.width(timelineWidth).fillMaxHeight().clipToBounds()) {
                    var t = (windowStart / (30 * MIN_MS) + 1) * 30 * MIN_MS
                    while (t < windowStart + SHIFT_MS) {
                        BasicText(formatLocalTime(t), Modifier.offset(x = xOf(t) - 18.dp), style = AnaloTheme.typography.metadata)
                        t += 30 * MIN_MS
                    }
                }
            }
            Box(Modifier.fillMaxSize()) {
                LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxSize()) {
                    itemsIndexed(channels, key = { _, ch -> ch.id.value }) { index, channel ->
                        Row(Modifier.fillMaxWidth().height(RowHeight)) {
                            ChannelCell(channel, Modifier.width(NameWidth))
                            Box(Modifier.width(timelineWidth).fillMaxHeight().clipToBounds()) {
                                val programs = state.epg.byChannel[channel.id].orEmpty()
                                    .filter { it.end > windowStart - SHIFT_MS && it.start < windowStart + 2 * SHIFT_MS }
                                if (programs.isEmpty()) {
                                    ProgramBlock(
                                        stringResource(R.string.guide_no_data), null, false, nowMs, 0f, timelineWidth,
                                        onClick = { onTune(channel.id) }, onFocused = {},
                                        modifier = if (index == startIndex) Modifier.focusRequester(first) else Modifier,
                                    )
                                } else {
                                    val focusTarget = programs.firstOrNull { it.isOnAir(nowMs) } ?: programs.first()
                                    programs.forEach { p ->
                                        val x = xOf(maxOf(p.start, windowStart - SHIFT_MS))
                                        val w = dpPerMs * (p.end - maxOf(p.start, windowStart - SHIFT_MS)).toFloat()
                                        ProgramBlock(
                                            p.title, p, p.isOnAir(nowMs), nowMs, x.value, w,
                                            onClick = { onTune(channel.id) },
                                            onFocused = { ensureVisible(p, windowStart, onWindow) },
                                            modifier = if (index == startIndex && p == focusTarget) Modifier.focusRequester(first) else Modifier,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                val nowX = xOf(nowMs)
                if (nowX >= 0.dp && nowX <= timelineWidth) {
                    Box(Modifier.offset(x = NameWidth + nowX).width(2.dp).fillMaxHeight().background(c.error))
                }
            }
        }
    }
}

private fun ensureVisible(p: Program, windowStart: Long, onWindow: (Long) -> Unit) {
    val next = app.analo.domain.epg.GuideWindow.reveal(p, windowStart, SHIFT_MS)
    if (next != windowStart) onWindow(next)
}

@Composable
private fun ChannelCell(channel: Channel, modifier: Modifier) {
    val number = channel.number?.let { stringResource(R.string.channel_number_format, it) }.orEmpty()
    Column(modifier.fillMaxHeight().padding(end = 8.dp), verticalArrangement = Arrangement.Center) {
        if (number.isNotEmpty()) BasicText(number, style = AnaloTheme.typography.metadata)
        BasicText(channel.name, style = AnaloTheme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** One program block. Focus is a ring plus a lighter fill, never color alone. */
@Composable
private fun ProgramBlock(
    title: String,
    program: Program?,
    onAir: Boolean,
    nowMs: Long,
    xDp: Float,
    width: Dp,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier
            .offset(x = xDp.dp)
            .width((width - 3.dp).coerceAtLeast(2.dp))
            .fillMaxHeight()
            .background(if (focused) c.surfaceElevated else c.surface, shape)
            .border(if (focused) 3.dp else 1.dp, if (focused) c.focusRing else c.outline, shape)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            BasicText(title, style = AnaloTheme.typography.body, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (program != null) {
                BasicText("${formatLocalTime(program.start)} – ${formatLocalTime(program.end)}", style = AnaloTheme.typography.metadata, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
        if (onAir && program != null) {
            val fraction = ((nowMs - program.start).toFloat() / (program.end - program.start)).coerceIn(0f, 1f)
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(c.outline)) {
                Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(c.accent))
            }
        }
    }
}
