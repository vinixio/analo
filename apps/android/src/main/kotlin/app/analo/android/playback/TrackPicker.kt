package app.analo.android.playback

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import app.analo.android.ui.AnaloButton
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import java.util.Locale

/** One audio or subtitle track that the playing media really has. */
internal data class TrackChoice(
    val group: TrackGroup,
    val index: Int,
    val language: String?,
    val label: String,
    val selected: Boolean,
)

/**
 * The playable tracks of one type, named by the media's own label or else by language. Tracks without either are
 * numbered with [unnamed], and repeated names get a number so that each entry can be told apart.
 */
@OptIn(UnstableApi::class)
internal fun trackChoices(tracks: Tracks, type: Int, ui: Locale, unnamed: String): List<TrackChoice> {
    val found = tracks.groups.filter { it.type == type }.flatMap { group ->
        (0 until group.length).filter { group.isTrackSupported(it) }.map { index ->
            val format = group.getTrackFormat(index)
            val language = format.language?.takeIf { it != C.LANGUAGE_UNDETERMINED }
            val name = format.label?.takeIf { it.isNotBlank() }
                ?: language?.let { code -> Locale.forLanguageTag(code).getDisplayLanguage(ui).replaceFirstChar { it.titlecase(ui) } }
            TrackChoice(group.mediaTrackGroup, index, language, name.orEmpty(), group.isTrackSelected(index))
        }
    }
    val repeated = found.groupingBy { it.label }.eachCount()
    return found.mapIndexed { i, choice ->
        when {
            choice.label.isEmpty() -> choice.copy(label = "$unnamed ${i + 1}")
            repeated.getValue(choice.label) > 1 -> choice.copy(label = "${choice.label} (${i + 1})")
            else -> choice
        }
    }
}

/**
 * List of tracks over the video, which keeps playing. Drawn inside the player so full screen is kept. Focus starts on
 * the current entry and stays in the list; a tap outside closes it (BACK is handled by the player).
 */
@Composable
internal fun TrackPicker(
    title: String,
    options: List<String>,
    selected: Int,
    note: String?,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val current = remember { FocusRequester() }
    val start = selected.coerceAtLeast(0)
    val state = remember { LazyListState(start) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { current.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(Color(0x66000000)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        GlassPanel(Modifier.align(Alignment.CenterEnd).padding(32.dp), tintAlpha = 0.96f) {
            LazyColumn(
                Modifier.width(320.dp).heightIn(max = 420.dp).focusProperties { onExit = { cancelFocusChange() } }.focusGroup(),
                state,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "title") { BasicText(title, style = AnaloTheme.typography.sectionTitle) }
                itemsIndexed(options) { i, label ->
                    val modifier = Modifier.fillMaxWidth().let { if (i == start) it.focusRequester(current) else it }
                    AnaloButton(label, { onSelect(i) }, modifier, selected = i == selected)
                }
                if (note != null) item(key = "note") { BasicText(note, style = AnaloTheme.typography.metadata) }
            }
        }
    }
}
