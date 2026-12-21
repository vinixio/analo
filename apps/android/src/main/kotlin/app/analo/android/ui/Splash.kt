package app.analo.android.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.analo.android.R
import app.analo.designsystem.AnaloTheme
import kotlinx.coroutines.delay

private const val SPLASH_MILLIS = 1_800L

/**
 * Welcome screen shown once when the app opens: the ANALO mark, wordmark and tagline on a Midnight glow.
 * It is short on purpose and never blocks: any remote key skips it. Playback starts only after it ends.
 */
@Composable
fun SplashScreen(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val c = AnaloTheme.colors
    val finished by rememberUpdatedState(onFinished)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        delay(SPLASH_MILLIS)
        finished()
    }
    val description = stringResource(R.string.app_name) + ". " + stringResource(R.string.splash_tagline)
    Column(
        modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF1B2A47), Color(0xFF0B111B)), radius = 1100f))
            .focusRequester(focus)
            .focusable()
            .onPreviewKeyEvent { finished(); true }
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(painterResource(R.drawable.analo_logo_mark), contentDescription = null, modifier = Modifier.size(150.dp, 130.dp))
        BasicText(
            "analo.",
            style = TextStyle(color = c.textPrimary, fontSize = 88.sp, fontWeight = FontWeight.Black, letterSpacing = (-3).sp),
        )
        BasicText(
            stringResource(R.string.splash_tagline),
            style = TextStyle(color = c.textPrimary, fontSize = 28.sp, fontFamily = FontFamily.Serif),
        )
    }
}
