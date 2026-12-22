package app.analo.designsystem

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview

/**
 * Wallpaper used for general navigation (DESIGN.md "Background policy"): the ANALO dark-blue artwork with its light
 * edge on the right, over the Midnight base color so any uncovered area stays on palette. Static, no animation.
 */
@Composable
fun MidnightBackground(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize().background(AnaloTheme.colors.background)) {
        Image(
            painterResource(R.drawable.analo_background),
            contentDescription = null,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
        content()
    }
}

@Preview(widthDp = 960, heightDp = 540)
@Composable
private fun MidnightBackgroundPreview() = AnaloTheme { MidnightBackground {} }
