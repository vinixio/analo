package app.analo.providers.sync

import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncKind
import app.analo.domain.sync.SyncRecord
import app.analo.providers.JsonPoster
import app.analo.providers.PostResponse
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest

enum class SyncError { Unauthorized, Network, Server, Invalid, NotConfigured }

sealed interface SyncResult<out T> {
    data class Ok<T>(val value: T) : SyncResult<T>
    data class Failed(val error: SyncError) : SyncResult<Nothing>
}

/** GET with headers; status and body for any HTTP status, [IOException] on network failure. */
fun interface JsonGetter {
    suspend fun get(url: String, headers: Map<String, String>): PostResponse
}

data class FirestoreConfig(
    val projectId: String,
    val base: String = "https://firestore.googleapis.com/v1",
) {
    val isConfigured: Boolean get() = projectId.isNotBlank()
}

/**
 * The user's records over the Firestore REST API, all under `users/{uid}/records` (Security Rules allow only the
 * owner there). Each record is one document with flat string/number fields, so rules and queries stay trivial.
 * The ID token is passed per call and never stored or logged here.
 */
class FirestoreRecords(
    private val config: FirestoreConfig,
    private val poster: JsonPoster,
    private val getter: JsonGetter,
) {
    suspend fun list(uid: String, idToken: String): SyncResult<List<SyncRecord>> {
        val docs = listDocuments(uid, idToken)
        return when (docs) {
            is SyncResult.Failed -> docs
            is SyncResult.Ok -> SyncResult.Ok(docs.value.mapNotNull { (_, fields) -> toRecord(fields) })
        }
    }

    /** Splits into commits of at most [BATCH] writes and about [MAX_BATCH_BYTES] of payload (Firestore caps requests at 10 MiB). */
    private fun batches(records: List<SyncRecord>): List<List<SyncRecord>> {
        val out = ArrayList<List<SyncRecord>>()
        var cur = ArrayList<SyncRecord>()
        var bytes = 0
        for (r in records) {
            val size = r.payload.toByteArray(Charsets.UTF_8).size + 512
            if (cur.isNotEmpty() && (cur.size >= BATCH || bytes + size > MAX_BATCH_BYTES)) { out += cur; cur = ArrayList(); bytes = 0 }
            cur += r; bytes += size
        }
        if (cur.isNotEmpty()) out += cur
        return out
    }

    suspend fun write(uid: String, idToken: String, records: List<SyncRecord>): SyncResult<Unit> {
        if (records.isEmpty()) return SyncResult.Ok(Unit)
        val prefix = docPrefix(uid) ?: return SyncResult.Failed(SyncError.Invalid)
        for (chunk in batches(records)) {
            val body = buildJsonObject {
                put("writes", buildJsonArray {
                    chunk.forEach { r ->
                        add(buildJsonObject {
                            put("update", buildJsonObject {
                                put("name", "$prefix/${docId(r.key)}")
                                put("fields", fields(r))
                            })
                        })
                    }
                })
            }.toString()
            when (val res = post(commitUrl(), body, idToken)) {
                is SyncResult.Failed -> return res
                is SyncResult.Ok -> Unit
            }
        }
        return SyncResult.Ok(Unit)
    }

    /** Deletes every record of the account. Used before the account itself is deleted, so no data is orphaned. */
    suspend fun deleteAll(uid: String, idToken: String): SyncResult<Unit> {
        val docs = when (val d = listDocuments(uid, idToken)) {
            is SyncResult.Failed -> return d
            is SyncResult.Ok -> d.value
        }
        for (chunk in docs.map { it.first }.chunked(BATCH)) {
            val body = buildJsonObject {
                put("writes", buildJsonArray { chunk.forEach { name -> add(buildJsonObject { put("delete", name) }) } })
            }.toString()
            when (val res = post(commitUrl(), body, idToken)) {
                is SyncResult.Failed -> return res
                is SyncResult.Ok -> Unit
            }
        }
        return SyncResult.Ok(Unit)
    }

    // ---- internals -------------------------------------------------------------------------------------------------

    /** Returns (document name, fields) pairs across all pages, including documents this version cannot decode. */
    private suspend fun listDocuments(uid: String, idToken: String): SyncResult<List<Pair<String, JsonObject>>> {
        if (!config.isConfigured) return SyncResult.Failed(SyncError.NotConfigured)
        val prefix = docPrefix(uid) ?: return SyncResult.Failed(SyncError.Invalid)
        val out = ArrayList<Pair<String, JsonObject>>()
        var token: String? = null
        var pages = 0
        do {
            val url = buildString {
                append(config.base).append("/").append(prefix).append("?pageSize=").append(PAGE)
                token?.let { append("&pageToken=").append(URLEncoder.encode(it, "UTF-8")) }
            }
            val res = when (val r = send { getter.get(url, auth(idToken)) }) {
                is SyncResult.Failed -> return r
                is SyncResult.Ok -> r.value
            }
            val json = runCatching { Json.parseToJsonElement(res.body).jsonObject }.getOrNull() ?: return SyncResult.Failed(SyncError.Invalid)
            json["documents"]?.jsonArray?.forEach { d ->
                val o = d as? JsonObject ?: return@forEach
                val name = (o["name"] as? JsonPrimitive)?.contentOrNull ?: return@forEach
                out += name to (o["fields"] as? JsonObject ?: JsonObject(emptyMap()))
            }
            token = (json["nextPageToken"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
        } while (token != null && ++pages < MAX_PAGES)
        // Never act on a truncated view of the account (it would look like missing records).
        if (token != null) return SyncResult.Failed(SyncError.Invalid)
        return SyncResult.Ok(out)
    }

    private suspend fun post(url: String, body: String, idToken: String): SyncResult<PostResponse> {
        if (!config.isConfigured) return SyncResult.Failed(SyncError.NotConfigured)
        return send { poster.post(url, body, auth(idToken) + ("Content-Type" to "application/json")) }
    }

    private suspend fun send(call: suspend () -> PostResponse): SyncResult<PostResponse> {
        val res = try {
            call()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return SyncResult.Failed(SyncError.Network)
        } catch (e: Exception) {
            return SyncResult.Failed(SyncError.Invalid)
        }
        return when (res.code) {
            in 200..299 -> SyncResult.Ok(res)
            401, 403 -> SyncResult.Failed(SyncError.Unauthorized)
            408, 429, in 500..599 -> SyncResult.Failed(SyncError.Server)
            else -> SyncResult.Failed(SyncError.Invalid)
        }
    }

    private fun auth(idToken: String) = mapOf("Authorization" to "Bearer $idToken")

    private fun commitUrl() = "${config.base}/projects/${config.projectId}/databases/(default)/documents:commit"

    private fun docPrefix(uid: String): String? =
        if (UID.matches(uid)) "projects/${config.projectId}/databases/(default)/documents/users/$uid/records" else null

    private fun fields(r: SyncRecord) = buildJsonObject {
        put("kind", string(r.key.kind.wire))
        put("id", string(r.key.id))
        put("updatedAt", buildJsonObject { put("integerValue", r.updatedAt.toString()) })
        put("deviceId", string(r.deviceId))
        put("deleted", buildJsonObject { put("booleanValue", r.deleted) })
        put("payload", string(r.payload))
    }

    private fun string(v: String) = buildJsonObject { put("stringValue", v) }

    private fun toRecord(f: JsonObject): SyncRecord? = runCatching {
        fun s(k: String) = ((f[k] as? JsonObject)?.get("stringValue") as? JsonPrimitive)?.contentOrNull
        val kind = SyncKind.fromWire(s("kind") ?: return null) ?: return null
        val id = s("id")?.takeIf { it.isNotEmpty() && it.length <= SyncKey.MAX_ID_LENGTH } ?: return null
        val at = ((f["updatedAt"] as? JsonObject)?.get("integerValue") as? JsonPrimitive)?.contentOrNull?.toLongOrNull() ?: return null
        val device = s("deviceId")?.takeIf { it.length <= 128 } ?: return null
        val deleted = ((f["deleted"] as? JsonObject)?.get("booleanValue") as? JsonPrimitive)?.booleanOrNull ?: return null
        val payload = s("payload") ?: ""
        SyncRecord(SyncKey(kind, id), at, device, deleted, if (deleted) "" else payload)
    }.getOrNull()

    companion object {
        const val BATCH = 100
        const val MAX_BATCH_BYTES = 4 * 1024 * 1024
        private const val PAGE = 300
        private const val MAX_PAGES = 200
        private val UID = Regex("[A-Za-z0-9_-]{1,128}")

        /** Deterministic, URL-safe document id: the kind plus a hash of the opaque record id. */
        fun docId(key: SyncKey): String {
            val h = MessageDigest.getInstance("SHA-256").digest(key.id.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
            return "${key.kind.wire}_${h.take(40)}"
        }
    }
}
