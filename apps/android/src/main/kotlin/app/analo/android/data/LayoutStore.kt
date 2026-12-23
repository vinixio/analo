package app.analo.android.data

import android.content.Context
import app.analo.domain.layout.CatalogLayout
import app.analo.providers.sync.SyncCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The household's catalog layout (hide / order / number), stored locally in the same wire format that syncs.
 * It holds ids and numbers only, never URLs or secrets. Writes are committed synchronously.
 */
class LayoutStore(context: Context) {
    private val prefs = context.getSharedPreferences("catalog_layout", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<CatalogLayout> = _state

    private fun load(): CatalogLayout =
        prefs.getString(KEY, null)?.let(SyncCodec::decodeLayout) ?: CatalogLayout()

    @Synchronized
    fun save(layout: CatalogLayout) {
        if (layout == _state.value) return
        val editor = prefs.edit()
        if (layout.isEmpty) editor.remove(KEY) else editor.putString(KEY, SyncCodec.encodeLayout(layout))
        editor.commit()
        _state.value = layout
    }

    @Synchronized
    fun update(block: (CatalogLayout) -> CatalogLayout) = save(block(_state.value))

    private companion object { const val KEY = "layout" }
}
