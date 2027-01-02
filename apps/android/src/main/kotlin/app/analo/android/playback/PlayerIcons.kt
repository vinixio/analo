package app.analo.android.playback

import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.analo.designsystem.AnaloTheme

/** Original, drawn-in-code player icons (no third-party artwork). */
internal enum class PlayerIcon { Play, Pause, Back10, Forward10, Subtitles, Audio, Star, Plus, Check, Close, Dial, Search, ChannelList }

/**
 * Round icon-only button. [label] is the accessibility description; the visible label is shown by the caller
 * only while the button has focus, is hovered or was long pressed, reported through [onFocused].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PlayerIconButton(
    icon: PlayerIcon,
    label: String,
    onClick: () -> Unit,
    onFocused: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Filled state for toggles such as favorite. */
    active: Boolean = false,
    /** Solid circle with a border also while unfocused, for an icon that stands next to text buttons. */
    outlined: Boolean = false,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    // Fingers have no hover: a long press shows the name for a moment without running the action.
    val hovered by source.collectIsHoveredAsState()
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(held) { if (held) { delay(2_000); held = false } }
    val named = focused || hovered || held
    LaunchedEffect(named) { onFocused(named) }
    Box(
        modifier
            .size(56.dp)
            .background(if (focused || outlined) c.surfaceElevated else Color.Transparent, CircleShape)
            .border(
                if (focused) 3.dp else if (outlined) 2.dp else 0.dp,
                if (focused) c.focusRing else if (outlined) c.textMuted else Color.Transparent,
                CircleShape,
            )
            .hoverable(source)
            .combinedClickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick, onLongClick = { held = true })
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (active) c.accent else if (focused || outlined) c.textPrimary else c.textSecondary
        when (icon) {
            PlayerIcon.Back10, PlayerIcon.Forward10 -> {
                Canvas(Modifier.size(32.dp)) { drawSeekArrow(tint, forward = icon == PlayerIcon.Forward10) }
                BasicText("10", style = TextStyle(color = tint, fontSize = 11.sp))
            }
            else -> Canvas(Modifier.size(30.dp)) {
                when (icon) {
                    PlayerIcon.Play -> drawPlay(tint)
                    PlayerIcon.Pause -> drawPause(tint)
                    PlayerIcon.Subtitles -> drawSubtitles(tint)
                    PlayerIcon.Star -> drawStar(tint, active)
                    PlayerIcon.Plus -> drawPlus(tint)
                    PlayerIcon.Check -> drawCheck(tint)
                    PlayerIcon.Close -> drawClose(tint)
                    PlayerIcon.Dial -> drawDial(tint)
                    PlayerIcon.ChannelList -> drawChannelList(tint)
                    PlayerIcon.Search -> drawSearch(tint)
                    else -> drawAudio(tint)
                }
            }
        }
    }
}

internal fun DrawScope.drawPlay(color: Color) {
    val p = Path().apply {
        moveTo(size.width * 0.22f, size.height * 0.12f)
        lineTo(size.width * 0.88f, size.height * 0.5f)
        lineTo(size.width * 0.22f, size.height * 0.88f)
        close()
    }
    drawPath(p, color)
}

private fun DrawScope.drawPause(color: Color) {
    val w = size.width * 0.2f
    drawRect(color, Offset(size.width * 0.22f, size.height * 0.14f), Size(w, size.height * 0.72f))
    drawRect(color, Offset(size.width * 0.58f, size.height * 0.14f), Size(w, size.height * 0.72f))
}

/** Open circular arrow; the head sits at the top and points the way the seek goes. */
private fun DrawScope.drawSeekArrow(color: Color, forward: Boolean) {
    val stroke = Stroke(width = size.width * 0.08f, cap = StrokeCap.Round)
    val inset = size.width * 0.14f
    val arcSize = Size(size.width - 2 * inset, size.height - 2 * inset)
    val start = if (forward) -60f else 240f
    val sweep = if (forward) 300f else -300f
    drawArc(color, start, sweep, false, Offset(inset, inset + size.height * 0.04f), arcSize, style = stroke)
    val cx = size.width / 2
    val top = inset + size.height * 0.04f
    val dir = if (forward) 1f else -1f
    val head = Path().apply {
        moveTo(cx, top - size.height * 0.1f)
        lineTo(cx + dir * size.width * 0.18f, top)
        lineTo(cx, top + size.height * 0.1f)
    }
    drawPath(head, color, style = stroke)
}

private fun DrawScope.drawSubtitles(color: Color) {
    val stroke = Stroke(width = size.width * 0.07f, cap = StrokeCap.Round)
    drawRoundRect(color, Offset(size.width * 0.06f, size.height * 0.18f), Size(size.width * 0.88f, size.height * 0.64f),
        androidx.compose.ui.geometry.CornerRadius(size.width * 0.12f), style = stroke)
    drawLine(color, Offset(size.width * 0.24f, size.height * 0.45f), Offset(size.width * 0.5f, size.height * 0.45f), stroke.width, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.58f, size.height * 0.45f), Offset(size.width * 0.76f, size.height * 0.45f), stroke.width, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.24f, size.height * 0.64f), Offset(size.width * 0.4f, size.height * 0.64f), stroke.width, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.48f, size.height * 0.64f), Offset(size.width * 0.76f, size.height * 0.64f), stroke.width, StrokeCap.Round)
}

private fun DrawScope.drawAudio(color: Color) {
    val speaker = Path().apply {
        moveTo(size.width * 0.08f, size.height * 0.38f)
        lineTo(size.width * 0.28f, size.height * 0.38f)
        lineTo(size.width * 0.5f, size.height * 0.18f)
        lineTo(size.width * 0.5f, size.height * 0.82f)
        lineTo(size.width * 0.28f, size.height * 0.62f)
        lineTo(size.width * 0.08f, size.height * 0.62f)
        close()
    }
    drawPath(speaker, color)
    val stroke = Stroke(width = size.width * 0.07f, cap = StrokeCap.Round)
    drawArc(color, -45f, 90f, false, Offset(size.width * 0.38f, size.height * 0.3f), Size(size.width * 0.4f, size.height * 0.4f), style = stroke)
    drawArc(color, -45f, 90f, false, Offset(size.width * 0.3f, size.height * 0.16f), Size(size.width * 0.62f, size.height * 0.68f), style = stroke)
}

private fun DrawScope.drawStar(color: Color, filled: Boolean) {
    val cx = size.width / 2
    val cy = size.height * 0.54f
    val outer = size.width * 0.46f
    val inner = outer * 0.42f
    val p = Path()
    for (i in 0 until 10) {
        val r = if (i % 2 == 0) outer else inner
        val a = Math.toRadians(-90.0 + i * 36.0)
        val x = cx + (r * Math.cos(a)).toFloat()
        val y = cy + (r * Math.sin(a)).toFloat()
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    p.close()
    if (filled) drawPath(p, color) else drawPath(p, color, style = Stroke(width = size.width * 0.07f, cap = StrokeCap.Round))
}

private fun DrawScope.drawPlus(color: Color) {
    val w = size.width * 0.09f
    drawLine(color, Offset(size.width * 0.5f, size.height * 0.14f), Offset(size.width * 0.5f, size.height * 0.86f), w, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.14f, size.height * 0.5f), Offset(size.width * 0.86f, size.height * 0.5f), w, StrokeCap.Round)
}

/** Tick: already in the list. */
private fun DrawScope.drawCheck(color: Color) {
    val w = size.width * 0.09f
    drawLine(color, Offset(size.width * 0.14f, size.height * 0.52f), Offset(size.width * 0.4f, size.height * 0.76f), w, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.4f, size.height * 0.76f), Offset(size.width * 0.86f, size.height * 0.26f), w, StrokeCap.Round)
}

private fun DrawScope.drawClose(color: Color) {
    val w = size.width * 0.09f
    drawLine(color, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), w, StrokeCap.Round)
    drawLine(color, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), w, StrokeCap.Round)
}

/** Three rows with their bullets: the channel list. */
private fun DrawScope.drawChannelList(color: Color) {
    val w = size.width * 0.09f
    for (y in listOf(0.24f, 0.5f, 0.76f)) {
        drawCircle(color, size.width * 0.06f, Offset(size.width * 0.16f, size.height * y))
        drawLine(color, Offset(size.width * 0.34f, size.height * y), Offset(size.width * 0.86f, size.height * y), w, StrokeCap.Round)
    }
}

/** Thin-line magnifier. */
private fun DrawScope.drawSearch(color: Color) {
    val w = size.width * 0.08f
    drawCircle(color, size.width * 0.29f, Offset(size.width * 0.42f, size.height * 0.42f), style = Stroke(width = w))
    drawLine(color, Offset(size.width * 0.63f, size.height * 0.63f), Offset(size.width * 0.86f, size.height * 0.86f), w, StrokeCap.Round)
}

/** Keypad: a 3x3 grid of dots, the "go to channel number" symbol. */
private fun DrawScope.drawDial(color: Color) {
    val r = size.width * 0.075f
    for (row in 0..2) for (col in 0..2) {
        drawCircle(color, r, Offset(size.width * (0.2f + 0.3f * col), size.height * (0.2f + 0.3f * row)))
    }
}
