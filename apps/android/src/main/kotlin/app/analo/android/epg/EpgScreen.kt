package app.analo.android.epg

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import app.analo.android.ui.ArtworkLoader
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
private val NameWidth = 132.dp
private val RowHeight = 64.dp
private val RulerHeight = 36.dp
private val ArrowWidth = 44.dp

/**
 * Program guide as a framed time grid: category links on top (the focused one underlined), a tinted time ruler with an
 * arrow at each edge to move the window, one row per channel (logo, or name, plus a small number) and flat program
 * cells sized by duration, with a line at the current time and a progress bar on the program on air. Selecting any
 * program, even a future one, tunes that channel. LEFT/RIGHT move between programs (the window scrolls to keep focus
 * visible), UP/DOWN between channels, the ruler arrows and the links; the arrows jump three hours. Only authorized
 * channels reach this screen (the catalog is pre-filtered).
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

    // Load the guide of the selected tab shortly after the user stops moving across tabs.
    LaunchedEffect(category?.id) {
        val id = category?.id ?: return@LaunchedEffect
        delay(250)
        onSelectCategory(id)
    }

    Column(modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (category == null) {
            BasicText(stringResource(R.string.guide_no_channels), style = AnaloTheme.typography.bodySecondary)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                items(categories, key = { it.id.value }) { c ->
                    GuideTab(c.name, c.id == category.id, { categoryId = c.id }, { categoryId = c.id })
                }
            }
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

/** A category link: plain text, with a line under the one that is focused or selected. */
@Composable
private fun GuideTab(name: String, selected: Boolean, onClick: () -> Unit, onFocused: () -> Unit) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    Column(
        Modifier.width(IntrinsicSize.Max).clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            name,
            style = AnaloTheme.typography.body.copy(color = if (selected || focused) c.textPrimary else c.textSecondary),
            maxLines = 1,
        )
        Box(Modifier.padding(top = 4.dp).height(3.dp).fillMaxWidth().background(if (selected || focused) c.accent else Color.Transparent))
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
    val minStart = nowMs - app.analo.providers.XmltvParser.PAST_MS
    val maxStart = nowMs + app.analo.providers.XmltvParser.FUTURE_MS - SHIFT_MS
    val frame = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        Modifier.fillMaxSize().clip(frame).background(c.surface.copy(alpha = 0.92f)).border(1.dp, c.outline, frame),
    ) {
        val timelineWidth: Dp = maxWidth - NameWidth
        val dpPerMs: Dp = timelineWidth / SHIFT_MS.toFloat()
        fun xOf(ms: Long): Dp = dpPerMs * (ms - windowStart).toFloat()
        Column(Modifier.fillMaxSize()) {
            // Time ruler in its own tone, with an arrow at each edge and no text on them.
            Row(Modifier.fillMaxWidth().height(RulerHeight).background(c.surfaceElevated)) {
                RulerArrow(stringResource(R.string.guide_before), "‹", Modifier.width(NameWidth)) { onWindow((windowStart - SHIFT_MS).coerceAtLeast(minStart)) }
                Box(Modifier.width(timelineWidth - ArrowWidth).fillMaxHeight().clipToBounds()) {
                    var t = (windowStart / (30 * MIN_MS) + 1) * 30 * MIN_MS
                    while (t < windowStart + SHIFT_MS) {
                        Row(Modifier.offset(x = xOf(t)).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.width(1.dp).height(14.dp).background(c.outline))
                            BasicText(formatLocalTime(t), Modifier.padding(start = 6.dp), style = AnaloTheme.typography.metadata, maxLines = 1)
                        }
                        t += 30 * MIN_MS
                    }
                    val nowX = xOf(nowMs)
                    if (nowX >= 0.dp && nowX <= timelineWidth) {
                        Box(Modifier.offset(x = nowX - 5.dp).padding(top = 2.dp).size(10.dp).background(c.warning, RoundedCornerShape(50)))
                    }
                }
                RulerArrow(stringResource(R.string.guide_after), "›", Modifier.width(ArrowWidth)) { onWindow((windowStart + SHIFT_MS).coerceAtMost(maxStart)) }
            }
            Box(Modifier.fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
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
                if (nowX >= 0.dp && nowX <= timelineWidth - ArrowWidth) {
                    Box(Modifier.offset(x = NameWidth + nowX - 1.dp).width(2.dp).fillMaxHeight().background(c.warning))
                }
            }
        }
    }
}

/** A focusable chevron on the ruler; the spoken label is the "earlier"/"later" string, nothing is drawn but the arrow. */
@Composable
private fun RulerArrow(label: String, glyph: String, modifier: Modifier, onClick: () -> Unit) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Box(
        modifier
            .fillMaxHeight()
            .background(if (focused) c.accent else Color.Transparent)
            .semantics { contentDescription = label }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(glyph, style = AnaloTheme.typography.sectionTitle.copy(color = if (focused) c.onAccent else c.textPrimary))
    }
}

private fun ensureVisible(p: Program, windowStart: Long, onWindow: (Long) -> Unit) {
    val next = app.analo.domain.epg.GuideWindow.reveal(p, windowStart, SHIFT_MS)
    if (next != windowStart) onWindow(next)
}

/** Channel column: the station logo when there is one, otherwise the name, with the number small underneath. */
@Composable
private fun ChannelCell(channel: Channel, modifier: Modifier) {
    val c = AnaloTheme.colors
    val logo by produceState<ImageBitmap?>(null, channel.logo) { value = channel.logo?.let { ArtworkLoader.load(it, 160) } }
    val number = channel.number?.let { stringResource(R.string.channel_number_format, it) }.orEmpty()
    Column(
        modifier.fillMaxHeight().background(c.surfaceElevated.copy(alpha = 0.6f)).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val image = logo
        if (image != null) {
            Image(image, channel.name, Modifier.fillMaxWidth().weight(1f), contentScale = ContentScale.Fit)
        } else {
            BasicText(channel.name, style = AnaloTheme.typography.body, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        if (number.isNotEmpty()) BasicText(number, style = AnaloTheme.typography.metadata, maxLines = 1)
    }
}

/** One flat program cell. Focus is a ring plus a lighter fill, never color alone. */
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
    val past = program != null && program.end <= nowMs
    val fill = when {
        focused -> c.surfaceElevated
        onAir -> c.surfaceElevated.copy(alpha = 0.55f)
        else -> c.surfaceElevated.copy(alpha = 0.3f)
    }
    Box(
        modifier
            .offset(x = xDp.dp)
            .width((width - 2.dp).coerceAtLeast(2.dp))
            .fillMaxHeight()
            .padding(bottom = 2.dp)
            .background(fill)
            .let { if (focused) it.border(3.dp, c.focusRing) else it }
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        val textColor = if (past && !focused) c.textMuted else c.textPrimary
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            BasicText(title, style = AnaloTheme.typography.body.copy(color = textColor), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (program != null) {
                BasicText(formatLocalTime(program.start), style = AnaloTheme.typography.metadata, maxLines = 1, overflow = TextOverflow.Clip)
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
