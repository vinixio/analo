package app.analo.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.playback.PlayerIcon
import app.analo.android.playback.PlayerIconButton
import app.analo.designsystem.AnaloTheme
import app.analo.domain.catalog.MediaInfo

/**
 * Wide backdrop with a gradient. Falls back to the blurred poster, then to the plain background. Artwork is only
 * requested for items the profile may already see; a failed download leaves the plain background.
 */
@Composable
fun DetailBackdrop(backdrop: String?, poster: String?, modifier: Modifier = Modifier) {
    val wide by produceState<ImageBitmap?>(null, backdrop) { value = backdrop?.let { ArtworkLoader.load(it, 1280) } }
    val small by produceState<ImageBitmap?>(null, poster, wide == null) { value = if (wide == null) poster?.let { ArtworkLoader.load(it) } else null }
    Box(modifier.fillMaxSize()) {
        wide?.let {
            Image(it, null, Modifier.fillMaxSize().alpha(0.55f), contentScale = ContentScale.Crop)
        } ?: small?.let {
            Image(it, null, Modifier.fillMaxSize().blur(28.dp).alpha(0.4f), contentScale = ContentScale.Crop)
        }
        val base = AnaloTheme.colors.background
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(base, base.copy(alpha = 0.85f), Color.Transparent))))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, base))))
    }
}

/**
 * Detail header shared by movies and series: title, thin progress, one row with the main action, start over (when
 * there is something to resume) and the round "my list" button, then synopsis on the left and cast, genre and director on the right. Missing fields are simply not drawn.
 */
@Composable
internal fun DetailHero(
    title: String,
    meta: String?,
    info: MediaInfo,
    progressFraction: Float?,
    progressText: String?,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryFocus: FocusRequester,
    onStartOver: (() -> Unit)?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = AnaloTheme.colors
    var listFocused by remember { mutableStateOf(false) }
    val listLabel = stringResource(if (isFavorite) R.string.favorite_remove else R.string.favorite_add)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        BasicText(title, Modifier.widthIn(max = 900.dp), style = AnaloTheme.typography.display, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!meta.isNullOrEmpty()) BasicText(meta, style = AnaloTheme.typography.bodySecondary)
        if (progressFraction != null) {
            Row(Modifier.widthIn(max = 640.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).height(4.dp).background(c.surfaceElevated, RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(progressFraction.coerceIn(0f, 1f)).height(4.dp).background(c.progress, RoundedCornerShape(2.dp)))
                }
                if (progressText != null) BasicText(progressText, style = AnaloTheme.typography.metadata)
            }
        }
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            AnaloButton(primaryLabel, onPrimary, Modifier.focusRequester(primaryFocus), primary = true, playIcon = true)
            if (onStartOver != null) AnaloButton(stringResource(R.string.detail_start_over), onStartOver)
            PlayerIconButton(
                if (isFavorite) PlayerIcon.Check else PlayerIcon.Plus,
                listLabel, onToggleFavorite, { listFocused = it }, outlined = true,
            )
            if (listFocused) BasicText(listLabel, style = AnaloTheme.typography.body)
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(48.dp)) {
            Column(Modifier.weight(2f)) {
                info.plot?.let { BasicText(it, style = AnaloTheme.typography.body, maxLines = 6, overflow = TextOverflow.Ellipsis) }
            }
            val credits = listOfNotNull(
                info.cast?.let { stringResource(R.string.detail_cast) to it },
                info.genre?.let { stringResource(R.string.detail_genre) to it },
                info.director?.let { stringResource(R.string.detail_director) to it },
            )
            if (credits.isNotEmpty()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    credits.forEach { (label, value) ->
                        Column {
                            BasicText(label, style = AnaloTheme.typography.metadata)
                            BasicText(value, style = AnaloTheme.typography.body, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            } else Column(Modifier.weight(1f)) {}
        }
    }
}

/** Round close button, top right of a detail page. */
@Composable
internal fun DetailCloseButton(onClose: () -> Unit, modifier: Modifier = Modifier) {
    PlayerIconButton(PlayerIcon.Close, stringResource(R.string.detail_close), onClose, {}, modifier)
}

/** Joins year, duration and rating into the subtitle line, skipping what is missing. */
fun detailMeta(year: Int?, durationMs: Long?, rating: Double?): String? =
    listOfNotNull(
        year?.toString(),
        durationMs?.let { formatClock(it) },
        rating?.let { "★ " + String.format(java.util.Locale.ROOT, "%.1f", it) },
    ).joinToString(" · ").ifEmpty { null }
