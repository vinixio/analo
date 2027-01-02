package app.analo.android.playback

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.series.EpisodeCard
import app.analo.android.series.EpisodeWidth
import app.analo.android.series.SeasonPicker
import app.analo.android.ui.AnaloButton
import app.analo.android.ui.CardRow
import app.analo.domain.catalog.ContentId
import app.analo.domain.catalog.Episode
import app.analo.domain.progress.PlaybackProgress

/** The series of the episode being played, for the episode list inside the player. */
class VodEpisodes(
    val seriesTitle: String,
    val current: Episode,
    /** Every episode of the series, already authorized with it. */
    val episodes: List<Episode>,
    val progress: Map<ContentId, PlaybackProgress>,
    val onSelect: (ContentId) -> Unit,
)

/**
 * One row of episodes over the video, which keeps playing. Focus starts on the playing episode and stays in the panel;
 * the close button or a tap on the picture closes it (BACK is handled by the player).
 */
@Composable
internal fun EpisodePanel(
    episodes: VodEpisodes,
    /** Live position of the playing episode, fresher than the saved one. */
    currentProgress: PlaybackProgress?,
    onDismiss: () -> Unit,
) {
    val seasons = remember(episodes.episodes) { episodes.episodes.map { it.seasonNumber }.distinct() }
    var season by remember { mutableStateOf(episodes.current.seasonNumber) }
    var choosingSeason by remember { mutableStateOf(false) }
    val shown = episodes.episodes.filter { it.seasonNumber == season }
    val row = remember(season) { LazyListState(shown.indexOfFirst { it.id == episodes.current.id }.coerceAtLeast(0)) }
    val current = remember { FocusRequester() }
    val seasonButton = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { current.requestFocus() }
    }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000))))
                // Taps between the cards belong to the panel, not to the picture behind it.
                .pointerInput(Unit) { detectTapGestures { } }
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup()
                .padding(start = 48.dp, end = 48.dp, top = 32.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AnaloButton(
                    stringResource(R.string.series_season_label, season) + "  ▾",
                    { choosingSeason = true },
                    Modifier.focusRequester(seasonButton),
                    minHeight = 48.dp,
                )
                Spacer(Modifier.weight(1f))
                PlayerIconButton(PlayerIcon.Close, stringResource(R.string.detail_close), onDismiss, {}, outlined = true)
            }
            CardRow(EpisodeWidth, row) {
                items(shown, key = { it.id.value }) { episode ->
                    val playing = episode.id == episodes.current.id
                    EpisodeCard(
                        episode,
                        if (playing) currentProgress else episodes.progress[episode.id],
                        { if (playing) onDismiss() else episodes.onSelect(episode.id) },
                        if (playing) Modifier.focusRequester(current) else Modifier,
                        playing = playing,
                    )
                }
            }
        }
    }
    if (choosingSeason) {
        SeasonPicker(
            seasons = seasons,
            current = season,
            onSelect = { season = it; choosingSeason = false },
            onDismiss = { choosingSeason = false },
        )
    }
}
