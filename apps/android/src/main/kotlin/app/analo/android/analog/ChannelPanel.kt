package app.analo.android.analog

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.epg.rememberNowMs
import app.analo.android.ui.ArtworkLoader
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.Category
import app.analo.domain.catalog.CategoryId
import app.analo.domain.catalog.Channel
import app.analo.domain.catalog.ContentId
import app.analo.domain.favorites.Favorites
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private const val EPG_SETTLE_MS = 500L
private val RowShape = RoundedCornerShape(12.dp)

/**
 * Side list of live categories and their channels over the running video. Looking through categories never retunes;
 * OK (or a tap) on a channel does, and long OK (or a long press) toggles it as a favorite. Focus starts on the tuned
 * channel, LEFT and RIGHT move between the two lists and never leave the panel; BACK is handled by the caller.
 */
@Composable
fun ChannelPanel(
    state: AnalogUiState,
    onTune: (CategoryId, ContentId) -> Unit,
    onToggleFavorite: (ContentId) -> Unit,
    onNeedGuide: (List<ContentId>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories = state.analog.categories.filter { it.channels.isNotEmpty() }
    if (categories.isEmpty()) return
    var browsedId by remember { mutableStateOf(state.analog.categoryId) }
    val browsed = categories.firstOrNull { it.id == browsedId } ?: categories.first()
    // Where RIGHT lands: the tuned channel, else the one last watched in that category, else the first.
    fun entryIndex(category: Category): Int {
        val wanted = if (category.id == state.analog.categoryId) state.analog.channelId else state.analog.lastChannelByCategory[category.id]
        return category.channels.indexOfFirst { it.id == wanted }.coerceAtLeast(0)
    }
    val entry = remember(browsed.id) { entryIndex(browsed) }
    val categoryState = remember { LazyListState((categories.indexOfFirst { it.id == browsed.id } - 2).coerceAtLeast(0)) }
    val channelState = remember(browsed.id) { LazyListState((entry - 2).coerceAtLeast(0)) }
    val categoryFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    // The channel row that holds, or takes back, the focus of the channel list.
    var target by remember(browsed.id) { mutableStateOf(entry) }
    val targetIndex = target.coerceAtMost(browsed.channels.lastIndex)
    var hasFocus by remember { mutableStateOf(false) }

    // On opening, and again if the focused row disappears (a channel removed while browsing Favorites).
    LaunchedEffect(browsed.channels.map { it.id }) {
        withFrameNanos { }
        if (!hasFocus) runCatching { channelFocus.requestFocus() }
    }
    // Program names are asked only for the rows on screen, once scrolling settles.
    LaunchedEffect(browsed.id, channelState) {
        snapshotFlow { channelState.layoutInfo.visibleItemsInfo.map { it.index } }
            .distinctUntilChanged()
            .collectLatest { visible ->
                delay(EPG_SETTLE_MS)
                onNeedGuide(visible.mapNotNull { browsed.channels.getOrNull(it)?.id })
            }
    }

    val c = AnaloTheme.colors
    val now = rememberNowMs()
    Row(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxHeight().background(c.surface.copy(alpha = 0.92f)).padding(horizontal = 16.dp, vertical = 24.dp)
                .onFocusChanged { hasFocus = it.hasFocus }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyColumn(
                Modifier.width(220.dp).fillMaxHeight(), categoryState, verticalArrangement = Arrangement.spacedBy(4.dp),
                flingBehavior = rememberSnapFlingBehavior(categoryState, SnapPosition.Start),
            ) {
                items(categories, key = { it.id.value }) { category ->
                    val name = if (category.id == Favorites.FAVORITES_CATEGORY) "★ " + stringResource(R.string.favorites_title) else category.name
                    val selected = category.id == browsed.id
                    val source = remember { MutableInteractionSource() }
                    PanelRow(
                        source,
                        selected,
                        Modifier
                            .let { if (selected) it.focusRequester(categoryFocus) else it }
                            .focusProperties { right = channelFocus }
                            .onFocusChanged { if (it.isFocused) browsedId = category.id }
                            .clickable(interactionSource = source, indication = null, role = Role.Button) { browsedId = category.id },
                    ) { color ->
                        BasicText(name, style = AnaloTheme.typography.body.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            LazyColumn(
                Modifier.width(400.dp).fillMaxHeight(), channelState, verticalArrangement = Arrangement.spacedBy(4.dp),
                flingBehavior = rememberSnapFlingBehavior(channelState, SnapPosition.Start),
            ) {
                itemsIndexed(browsed.channels, key = { _, channel -> channel.id.value }) { index, channel ->
                    ChannelRow(
                        channel = channel,
                        program = state.epg.nowNext(channel.id, now).now?.title,
                        playing = channel.id == state.analog.channelId,
                        favorite = channel.id in state.favorites,
                        onClick = { onTune(browsed.id, channel.id) },
                        onLongClick = { onToggleFavorite(channel.id) },
                        modifier = Modifier
                            .let { if (index == targetIndex) it.focusRequester(channelFocus) else it }
                            .focusProperties { left = categoryFocus }
                            .onFocusChanged { if (it.isFocused) target = index },
                    )
                }
            }
        }
        // Touch equivalent of BACK: tapping the picture closes the list.
        Box(Modifier.weight(1f).fillMaxHeight().background(Color(0x33000000)).pointerInput(Unit) { detectTapGestures { onClose() } })
    }
}

/** Focus is shown by fill AND a ring, the browsed or tuned entry by a surface tint (DESIGN.md section 2). */
@Composable
private fun PanelRow(source: MutableInteractionSource, selected: Boolean, modifier: Modifier, content: @Composable (Color) -> Unit) {
    val c = AnaloTheme.colors
    val focused by source.collectIsFocusedAsState()
    Box(
        modifier
            .fillMaxWidth()
            .background(if (focused) c.accent else if (selected) c.surfaceElevated else Color.Transparent, RowShape)
            .border(if (focused) 3.dp else 0.dp, if (focused) c.focusRing else Color.Transparent, RowShape)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) { content(if (focused) c.onAccent else c.textPrimary) }
}

/** The station as the guide shows it: its logo over its number, or the number alone when there is no logo. */
@Composable
private fun StationTile(channel: Channel) {
    val c = AnaloTheme.colors
    val logo by produceState<ImageBitmap?>(null, channel.logo) { value = channel.logo?.let { ArtworkLoader.load(it, 160) } }
    Column(
        Modifier.size(width = 84.dp, height = 56.dp).background(c.surfaceElevated, RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        logo?.let { Image(it, contentDescription = null, Modifier.fillMaxWidth().weight(1f), contentScale = ContentScale.Fit) }
        channel.number?.let { BasicText(stringResource(R.string.channel_number_format, it), style = AnaloTheme.typography.metadata, maxLines = 1) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChannelRow(
    channel: Channel,
    program: String?,
    playing: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    // OK is handled here so that a hold acts once as a long press, and a release whose press happened elsewhere does nothing.
    var armed by remember { mutableStateOf(false) }
    PanelRow(
        source,
        playing,
        modifier
            .onPreviewKeyEvent { e ->
                val code = e.key.nativeKeyCode
                val ok = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER || code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (!ok) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    if (e.nativeKeyEvent.repeatCount == 0) armed = true else if (armed) { armed = false; onLongClick() }
                } else if (armed) {
                    armed = false
                    onClick()
                }
                true
            }
            .combinedClickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick, onLongClick = onLongClick),
    ) { color ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StationTile(channel)
            Column(Modifier.weight(1f)) {
                BasicText(channel.name, style = AnaloTheme.typography.body.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (program != null) BasicText(program, style = AnaloTheme.typography.metadata.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (favorite) BasicText("★", style = AnaloTheme.typography.body.copy(color = color))
            if (playing) BasicText("▶", style = AnaloTheme.typography.metadata.copy(color = color))
        }
    }
}
