package app.analo.android.data

import android.content.Context
import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncKind
import org.json.JSONArray

/**
 * What the last successful sync agreed on, per account: record key to the fingerprint of its value (null for a
 * tombstone). Fingerprints only, never data. Also holds this installation's random device id (no personal data).
 */
class SyncBaseStore(context: Context) {
    private val prefs = context.getSharedPreferences("sync_state", Context.MODE_PRIVATE)

    val deviceId: String
        get() = prefs.getString("device", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("device", it).commit() }

    /** The account this device's data was first synced with, or null when it never was. */
    val owner: String? get() = prefs.getString("owner", null)

    fun setOwner(uid: String) { prefs.edit().putString("owner", uid).commit() }

    fun clearOwner() { prefs.edit().remove("owner").commit() }

    @Synchronized
    fun load(uid: String): Map<SyncKey, String?> {
        val raw = prefs.getString("base:$uid", null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            buildMap {
                for (i in 0 until arr.length()) {
                    val row = arr.getJSONArray(i)
                    val kind = SyncKind.fromWire(row.getString(0)) ?: continue
                    put(SyncKey(kind, row.getString(1)), if (row.isNull(2)) null else row.getString(2))
                }
            }
        }.getOrDefault(emptyMap())
    }

    @Synchronized
    fun save(uid: String, base: Map<SyncKey, String?>) {
        val arr = JSONArray()
        base.forEach { (k, fp) -> arr.put(JSONArray().put(k.kind.wire).put(k.id).put(fp ?: org.json.JSONObject.NULL)) }
        prefs.edit().putString("base:$uid", arr.toString()).commit()
    }

    @Synchronized
    fun clearAll() {
        prefs.edit().apply { prefs.all.keys.filter { it.startsWith("base:") }.forEach(::remove) }.commit()
    }
}
