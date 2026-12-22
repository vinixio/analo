package app.analo.providers

import app.analo.domain.catalog.MediaInfo
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** Parses the descriptive `info` object of `get_vod_info` and `get_series_info`. Tolerant: unknown shapes yield nothing. */
internal object XtreamInfo {
    fun parse(info: JsonObject?): MediaInfo {
        info ?: return MediaInfo.Empty
        fun text(vararg keys: String) = keys.firstNotNullOfOrNull { info.str(it) }?.take(MediaInfo.MAX_TEXT)
        val seconds = info.str("duration_secs")?.toLongOrNull()?.takeIf { it > 0 }
        val rating = info.str("rating")?.replace(',', '.')?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 10.0 }
            ?: info.str("rating_5based")?.toDoubleOrNull()?.takeIf { it > 0.0 && it <= 5.0 }?.times(2)
        val backdrops = when (val b = info["backdrop_path"]) {
            is JsonArray -> b.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            is JsonPrimitive -> listOfNotNull(b.contentOrNull)
            else -> emptyList()
        }.mapNotNull(::artwork).distinct().take(MediaInfo.MAX_BACKDROPS)
        return MediaInfo(
            plot = text("plot", "description"),
            cast = text("cast", "actors"),
            director = text("director"),
            genre = text("genre"),
            country = text("country"),
            releaseDate = text("releasedate", "releaseDate", "release_date"),
            durationMs = seconds?.times(1000),
            rating = rating,
            backdrops = backdrops,
            cover = artwork(info.str("cover_big") ?: info.str("movie_image") ?: info.str("cover")),
        )
    }

    private fun artwork(raw: String?): String? = raw?.trim()?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
}
