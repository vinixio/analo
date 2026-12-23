package app.analo.android.analog

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.analo.android.R
import app.analo.designsystem.AnaloTheme
import app.analo.designsystem.GlassPanel
import app.analo.domain.analog.NumberEntry
import app.analo.domain.catalog.Channel

/**
 * Number being typed or dialed (top right, over the video). Shows which channel it would tune to, and for the dial
 * the keys that drive it, so a remote without number keys is self-explanatory. Only authorized channels are ever named.
 */
@Composable
internal fun NumberEntryOverlay(entry: NumberEntry, match: Channel?, modifier: Modifier = Modifier) {
    val c = AnaloTheme.colors
    val shown = entry.digits.ifEmpty { "0" }
    val status = when {
        entry.notFound || (entry.dialing && entry.value != null && match == null) -> stringResource(R.string.number_no_channel, entry.value ?: 0)
        match != null -> match.name
        else -> ""
    }
    val description = stringResource(R.string.number_entry_description, shown, status)
    GlassPanel(modifier.padding(32.dp).semantics { contentDescription = description }, tintAlpha = 0.82f) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                shown.forEachIndexed { i, ch ->
                    val active = entry.dialing && i == shown.lastIndex
                    BasicText(
                        ch.toString(),
                        style = AnaloTheme.typography.display.copy(color = if (entry.notFound) c.error else if (active) c.warning else c.textPrimary),
                    )
                }
            }
            if (status.isNotEmpty()) BasicText(status, style = AnaloTheme.typography.body.copy(color = if (match == null) c.error else c.textPrimary))
            if (entry.dialing) BasicText(stringResource(R.string.number_dial_hint), style = AnaloTheme.typography.metadata)
        }
    }
}

/**
 * Names the category right after LEFT/RIGHT changes it. Translucent glass at the top centre, large enough to read from
 * the sofa, away from the channel overlay at the bottom. [position] is (index, count) among navigable categories.
 */
@Composable
internal fun CategoryBanner(name: String, position: Pair<Int, Int>?, modifier: Modifier = Modifier) {
    val description = if (position == null) name else stringResource(R.string.category_banner_description, name, position.first, position.second)
    GlassPanel(modifier.padding(top = 40.dp).semantics { contentDescription = description }, tintAlpha = 0.74f) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(name, style = AnaloTheme.typography.screenTitle)
            if (position != null) BasicText(stringResource(R.string.category_banner_position, position.first, position.second), style = AnaloTheme.typography.metadata)
        }
    }
}
