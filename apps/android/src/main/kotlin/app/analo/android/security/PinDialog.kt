package app.analo.android.security

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.android.analog.PinError
import app.analo.android.analog.PinPrompt
import app.analo.android.analog.PinStep
import app.analo.android.ui.AnaloButton
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.security.PinPolicy

/**
 * Modal PIN pad, fully operable with the D-pad (INTERACTION.md: PIN / confirmation dialog).
 * Digits are masked and live only in this composable. Errors are non-revealing text.
 */
@Composable
fun PinDialog(prompt: PinPrompt, onSubmit: (String) -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    var digits by remember { mutableStateOf("") }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { first.requestFocus() }

    fun add(d: Char) { if (digits.length < PinPolicy.MAX_LENGTH) digits += d }
    fun submit() {
        if (digits.length >= PinPolicy.MIN_LENGTH) { val pin = digits; digits = ""; onSubmit(pin) }
    }

    Box(
        modifier
            .fillMaxSize()
            .background(Color(0xCC0B111B))
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val code = e.key.nativeKeyCode
                when (code) {
                    in AndroidKeyEvent.KEYCODE_0..AndroidKeyEvent.KEYCODE_9 -> { add('0' + (code - AndroidKeyEvent.KEYCODE_0)); true }
                    AndroidKeyEvent.KEYCODE_DEL -> { digits = digits.dropLast(1); true }
                    else -> false
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        // Grow with the system font scale so labels such as "Borrar" never wrap, and scroll if it still does not fit.
        val panelWidth = (460f * LocalDensity.current.fontScale.coerceIn(1f, 2f)).coerceAtMost(880f).dp
        val keyWidth = (panelWidth - 76.dp) / 3
        GlassPanel(Modifier.width(panelWidth).padding(vertical = 16.dp), tintAlpha = 0.92f) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicText(stringResource(titleFor(prompt.step)), style = AnaloTheme.typography.sectionTitle)
                val masked = "●".repeat(digits.length) + "○".repeat((PinPolicy.MIN_LENGTH - digits.length).coerceAtLeast(0))
                val maskedDescription = stringResource(R.string.pin_entered_count, digits.length)
                BasicText(masked, Modifier.semantics { contentDescription = maskedDescription }, style = AnaloTheme.typography.screenTitle)
                prompt.error?.let { BasicText(errorText(prompt), style = AnaloTheme.typography.body.copy(color = AnaloTheme.colors.error)) }
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "OK")
                keys.chunked(3).forEachIndexed { row, rowKeys ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        rowKeys.forEachIndexed { col, key ->
                            val label = when (key) {
                                "⌫" -> stringResource(R.string.pin_key_delete)
                                "OK" -> stringResource(R.string.pin_key_ok)
                                else -> key
                            }
                            AnaloButton(
                                label = label,
                                onClick = {
                                    when (key) {
                                        "⌫" -> digits = digits.dropLast(1)
                                        "OK" -> submit()
                                        else -> add(key[0])
                                    }
                                },
                                minHeight = 48.dp,
                                modifier = Modifier.width(keyWidth).let { if (row == 0 && col == 0) it.focusRequester(first) else it },
                            )
                        }
                    }
                }
                AnaloButton(stringResource(R.string.action_cancel), onCancel, Modifier.width(panelWidth - 56.dp), minHeight = 48.dp)
            }
        }
    }
}

private fun titleFor(step: PinStep) = when (step) {
    PinStep.Verify -> R.string.pin_title_verify
    PinStep.EnterNew -> R.string.pin_title_new
    PinStep.ConfirmNew -> R.string.pin_title_confirm
}

@Composable
private fun errorText(prompt: PinPrompt): String = when (prompt.error) {
    PinError.Wrong -> stringResource(R.string.pin_error_wrong, prompt.attemptsLeft)
    PinError.Locked -> stringResource(R.string.pin_error_locked, prompt.lockedSeconds.toInt())
    PinError.InvalidFormat -> stringResource(R.string.pin_error_format)
    PinError.Mismatch -> stringResource(R.string.pin_error_mismatch)
    null -> ""
}
