package app.analo.android.data

import android.content.Context
import app.analo.domain.catalog.ContentId
import app.analo.domain.review.ReviewQueue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray

/** Device-wide set of content ids the administrator has already decided on (PRD F06 review queue). */
class ReviewStore(context: Context) {
    private val prefs = context.getSharedPreferences("review", Context.MODE_PRIVATE)
    private val _reviewed = MutableStateFlow(load())
    val reviewed: StateFlow<Set<ContentId>> = _reviewed

    private fun load(): Set<ContentId> {
        val arr = prefs.getString("reviewed", null)?.let { runCatching { JSONArray(it) }.getOrNull() } ?: return emptySet()
        return (0 until arr.length()).map { ContentId(arr.getString(it)) }.toSet()
    }

    private fun save(next: Set<ContentId>) {
        if (next == _reviewed.value) return
        prefs.edit().putString("reviewed", JSONArray(next.map { it.value }).toString()).commit()
        _reviewed.value = next
    }

    fun markReviewed(ids: Collection<ContentId>) = save(ReviewQueue.markReviewed(_reviewed.value, ids))

    fun forgetUnknown(catalogIds: Collection<ContentId>) = save(ReviewQueue.forgetUnknown(_reviewed.value, catalogIds))
}
