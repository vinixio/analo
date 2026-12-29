package app.analo.android.analog

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.domain.analog.AnalogAction
import kotlin.math.abs

/**
 * Touch equivalents of the remote on live video: swipes are the four arrows, a tap opens the menu and a long press
 * toggles the favorite. The same actions are offered to screen readers, which cannot perform the swipes.
 */
@Composable
internal fun Modifier.liveTouchGestures(enabled: Boolean, input: AnalogInput): Modifier {
    val active by rememberUpdatedState(enabled)
    val current by rememberUpdatedState(input)
    val actions = listOf(
        R.string.touch_channel_previous to AnalogAction.PreviousChannel,
        R.string.touch_channel_next to AnalogAction.NextChannel,
        R.string.touch_category_previous to AnalogAction.PreviousCategory,
        R.string.touch_category_next to AnalogAction.NextCategory,
    ).map { (label, action) -> CustomAccessibilityAction(stringResource(label)) { current.onAction(action); true } }
    return semantics { customActions = actions }
        .pointerInput(Unit) {
            detectTapGestures(
                onTap = { if (active) current.onOpenMenu() },
                onLongPress = { if (active) current.onToggleFavorite() },
            )
        }
        .pointerInput(Unit) {
            val minimum = 48.dp.toPx()
            var total = Offset.Zero
            detectDragGestures(
                onDragStart = { total = Offset.Zero },
                onDragEnd = {
                    val (x, y) = total
                    // One swipe is one step, along whichever axis moved further.
                    if (active && maxOf(abs(x), abs(y)) >= minimum) {
                        current.onAction(
                            when {
                                abs(x) > abs(y) -> if (x > 0) AnalogAction.NextCategory else AnalogAction.PreviousCategory
                                else -> if (y > 0) AnalogAction.NextChannel else AnalogAction.PreviousChannel
                            },
                        )
                    }
                },
            ) { change, amount -> change.consume(); total += amount }
        }
}
