package app.analo.android.data

import android.content.Context
import app.analo.domain.analog.RemoteLongPress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Device-level remote control preferences (not per profile and not synced: remotes differ per device). */
class RemotePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("remote", Context.MODE_PRIVATE)
    private val _longPress = MutableStateFlow(
        runCatching { RemoteLongPress.valueOf(prefs.getString("long_press", null).orEmpty()) }.getOrDefault(RemoteLongPress.ToggleFavorite),
    )
    val longPress: StateFlow<RemoteLongPress> = _longPress

    fun setLongPress(value: RemoteLongPress) {
        prefs.edit().putString("long_press", value.name).apply()
        _longPress.value = value
    }
}
