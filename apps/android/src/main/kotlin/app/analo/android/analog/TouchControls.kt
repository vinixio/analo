package app.analo.android.analog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.ui.AnaloButton

/**
 * The channel-number dial for fingers (INTERACTION.md section 7). Shown only while the dial is open and the last
 * input was a touch, so a television never shows it. Every button runs the same action as its remote key.
 */
@Composable
internal fun TouchDialControls(input: AnalogInput, modifier: Modifier = Modifier) {
    @Composable
    fun Control(label: Int, action: () -> Unit) = AnaloButton(stringResource(label), action)

    Column(modifier.padding(24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Control(R.string.touch_digit_down) { input.onDialSpin(-1) }
            Control(R.string.touch_digit_up) { input.onDialSpin(1) }
            Control(R.string.touch_digit_add) { input.onDialMore() }
            Control(R.string.touch_digit_remove) { input.onDialFewer() }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Control(R.string.touch_go) { input.onCommitNumber() }
            Control(R.string.touch_cancel) { input.onCancelNumber() }
        }
    }
}
