package app.analo.android.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.analo.designsystem.AnaloTheme
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Minimal artwork loader: http(s) only, size-capped, down-sampled, memory-cached. A failure yields null and the card
 * falls back to the title, so a missing or blocked image never hides the item. Artwork is requested only for items the
 * current profile is already allowed to see (the lists passed in are filtered by Authorization).
 */
internal object ArtworkLoader {
    private const val MAX_BYTES = 4L * 1024 * 1024
    private const val TARGET_WIDTH = 320
    private val client = OkHttpClient.Builder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()
    private val cache = object : android.util.LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    suspend fun load(url: String, targetWidth: Int = TARGET_WIDTH): ImageBitmap? {
        val key = if (targetWidth == TARGET_WIDTH) url else "$targetWidth|$url"
        cache.get(key)?.let { return it }
        if (!(url.startsWith("https://") || url.startsWith("http://"))) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val bytes = client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@runCatching null
                    val body = r.body
                    if (body.contentLength() > MAX_BYTES) return@runCatching null
                    val source = body.source()
                    source.request(MAX_BYTES + 1) // reads at most one byte past the cap, then stops
                    if (source.buffer.size > MAX_BYTES) return@runCatching null
                    source.readByteArray()
                } ?: return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                bmp?.asImageBitmap()?.also { cache.put(key, it) }
            }.getOrNull()
        }
    }
}

private val PosterShape = RoundedCornerShape(12.dp)

/**
 * Poster card: artwork (or a title tile when there is none), title and optional subtitle below. Focus is an Ivory ring
 * plus a filled label so it never relies on color alone.
 */
@Composable
fun PosterCard(
    title: String,
    artwork: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Short text drawn inside the poster, bottom left (for example elapsed time), so the title below never moves. */
    badge: String? = null,
    /** 0..1 watched fraction, drawn as a thin bar along the bottom edge of the poster. */
    progress: Float? = null,
) {
    val c = AnaloTheme.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val image by produceState<ImageBitmap?>(null, artwork) { value = artwork?.let { ArtworkLoader.load(it) } }
    Column(
        modifier.width(160.dp).clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            Modifier.size(160.dp, 240.dp)
                .clip(PosterShape)
                .background(c.surfaceElevated)
                .border(if (focused) 4.dp else 1.dp, if (focused) c.focusRing else c.outline, PosterShape),
            contentAlignment = Alignment.Center,
        ) {
            val bmp = image
            if (bmp != null) {
                Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                BasicText(
                    title,
                    style = AnaloTheme.typography.body.copy(textAlign = TextAlign.Center),
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(12.dp),
                )
            }
            if (badge != null || progress != null) {
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color(0xB30B111B)).padding(horizontal = 8.dp, vertical = 6.dp)) {
                    if (badge != null) BasicText(badge, style = AnaloTheme.typography.metadata.copy(color = c.textPrimary), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (progress != null) {
                        Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(c.outline)) {
                            Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).background(c.textPrimary))
                        }
                    }
                }
            }
        }
        BasicText(
            title,
            style = AnaloTheme.typography.body.copy(color = if (focused) c.onAccent else c.textPrimary),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp).background(if (focused) c.accent else c.surface.copy(alpha = 0f), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        )
    }
}

/**
 * Keeps a whole shelf (its heading included) on screen while any card in it has focus. Without this the list scrolls
 * only far enough to show the focused card and the heading slides under the screen title.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Modifier.keepShelfVisible(): Modifier {
    val requester = remember { androidx.compose.foundation.relocation.BringIntoViewRequester() }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    return this
        .bringIntoViewRequester(requester)
        .onFocusChanged { if (it.hasFocus) scope.launch { requester.bringIntoView() } }
}
