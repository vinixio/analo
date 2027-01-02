package app.analo.android.ui

import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.playback.drawPlay
import app.analo.designsystem.AnaloTheme
import app.analo.domain.source.SourceIssue
import app.analo.providers.ImportFailureReason

private val FieldShape = RoundedCornerShape(12.dp)
private val ButtonShape = RoundedCornerShape(8.dp)

/**
 * Remote-friendly button: rounded rectangle with an opaque fill. Focus = Ivory fill + 3dp ring; [selected] adds a
 * marker so it is not color-only. [primary] is the Ivory-filled main action, whose focus ring stands apart from the fill.
 */
@Composable
fun AnaloButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    minHeight: androidx.compose.ui.unit.Dp = 56.dp,
    primary: Boolean = false,
    playIcon: Boolean = false,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val text = when {
        focused || primary -> c.onAccent
        enabled -> c.textPrimary
        else -> c.textMuted
    }
    val fill = if (focused || primary) c.accent else c.surfaceElevated
    // An Ivory ring on an Ivory button would be invisible, so the primary one keeps a gap between ring and fill.
    val frame = if (primary) {
        Modifier
            .border(3.dp, if (focused) c.focusRing else Color.Transparent, RoundedCornerShape(12.dp))
            .padding(5.dp)
            .background(fill, ButtonShape)
    } else {
        Modifier
            .background(fill, ButtonShape)
            .border(if (focused) 3.dp else 1.dp, if (focused) c.focusRing else c.outline, ButtonShape)
    }
    Box(
        modifier
            .clickable(interactionSource = source, indication = null, enabled = enabled, onClick = onClick)
            .then(frame)
            .heightIn(min = if (primary) minHeight - 10.dp else minHeight)
            .padding(horizontal = if (primary) 24.dp else 28.dp, vertical = if (primary) 8.dp else 12.dp),
        contentAlignment = androidx.compose.ui.Alignment.CenterStart,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (playIcon) Canvas(Modifier.size(18.dp)) { drawPlay(text) }
            BasicText((if (selected) "● " else "") + label, style = AnaloTheme.typography.body.copy(color = text))
        }
    }
}

@Composable
fun AnaloTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Uri,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    // A single-line field would otherwise keep UP and DOWN for its cursor and trap a D-pad user inside it.
    val leaveVertically = Modifier.onPreviewKeyEvent { event ->
        val direction = when (event.key) {
            Key.DirectionUp -> FocusDirection.Up
            Key.DirectionDown -> FocusDirection.Down
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) focusManager.moveFocus(direction)
        true
    }
    Column(modifier.fillMaxWidth().then(leaveVertically)) {
        BasicText(label, style = AnaloTheme.typography.metadata)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            interactionSource = source,
            textStyle = AnaloTheme.typography.body,
            cursorBrush = SolidColor(c.accent),
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (secret) KeyboardType.Password else keyboardType, autoCorrectEnabled = false, imeAction = ImeAction.Next),
            // Done/Next on the on-screen keyboard hands focus to the next control so D-pad users are never stuck.
            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }, onDone = { focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier
                .fillMaxWidth()
                .background(c.surfaceElevated, FieldShape)
                .border(if (focused) 3.dp else 1.dp, if (focused) c.focusRing else c.outline, FieldShape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }
}

@Composable
fun importErrorText(reason: ImportFailureReason): String = stringResource(
    when (reason) {
        ImportFailureReason.InvalidConfig -> R.string.error_invalid_config
        ImportFailureReason.Network -> R.string.error_network
        ImportFailureReason.Unauthorized -> R.string.error_unauthorized
        ImportFailureReason.Malformed -> R.string.error_malformed
        ImportFailureReason.Empty -> R.string.error_empty
    },
)

@Composable
fun sourceIssueText(issue: SourceIssue): String = stringResource(
    when (issue) {
        SourceIssue.InvalidUrl -> R.string.issue_invalid_url
        SourceIssue.MissingUsername -> R.string.issue_missing_username
        SourceIssue.MissingPassword -> R.string.issue_missing_password
    },
)

private const val NOTICE_MILLIS = 2_000L

/** Short, non-focusable confirmation of a favorites change. It never takes focus, so the remote keeps working. */
@Composable
fun FavoriteNoticeBanner(
    notice: app.analo.android.analog.FavoriteNotice?,
    onHide: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.runtime.LaunchedEffect(notice?.revision) {
        if (notice != null) {
            kotlinx.coroutines.delay(NOTICE_MILLIS)
            onHide(notice.revision)
        }
    }
    if (notice == null) return
    val text = stringResource(if (notice.added) R.string.favorite_notice_added else R.string.favorite_notice_removed)
    Box(
        modifier.padding(32.dp)
            .background(AnaloTheme.colors.surfaceElevated, FieldShape)
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Heart(filled = notice.added)
            BasicText(text, style = AnaloTheme.typography.body)
        }
    }
}

/** Decorative: the notice text already says whether the item was added or removed. */
@Composable
private fun Heart(filled: Boolean) {
    val color = AnaloTheme.colors.accent
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.5f, h * 0.88f)
            cubicTo(w * 0.05f, h * 0.58f, 0f, h * 0.36f, w * 0.1f, h * 0.22f)
            cubicTo(w * 0.22f, h * 0.06f, w * 0.43f, h * 0.1f, w * 0.5f, h * 0.3f)
            cubicTo(w * 0.57f, h * 0.1f, w * 0.78f, h * 0.06f, w * 0.9f, h * 0.22f)
            cubicTo(w, h * 0.36f, w * 0.95f, h * 0.58f, w * 0.5f, h * 0.88f)
            close()
        }
        if (filled) drawPath(path, color) else drawPath(path, color, style = Stroke(width = w * 0.08f))
    }
}
