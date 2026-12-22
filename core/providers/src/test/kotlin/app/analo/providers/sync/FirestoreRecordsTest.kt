package app.analo.providers.sync

import app.analo.domain.sync.SyncKey
import app.analo.domain.sync.SyncKind
import app.analo.domain.sync.SyncRecord
import app.analo.providers.JsonPoster
import app.analo.providers.PostResponse
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FirestoreRecordsTest {
    private class Net(var getBodies: ArrayDeque<PostResponse> = ArrayDeque(), var postCode: Int = 200, var fail: Boolean = false) : JsonPoster, JsonGetter {
        val gets = mutableListOf<Pair<String, Map<String, String>>>()
        val posts = mutableListOf<Triple<String, String, Map<String, String>>>()
        override suspend fun get(url: String, headers: Map<String, String>): PostResponse {
            if (fail) throw IOException("offline")
            gets += url to headers
            return getBodies.removeFirst()
        }
        override suspend fun post(url: String, json: String, headers: Map<String, String>): PostResponse {
            if (fail) throw IOException("offline")
            posts += Triple(url, json, headers)
            return PostResponse(postCode, "{}")
        }
    }

    private val cfg = FirestoreConfig("proj")
    private fun repo(n: Net, c: FirestoreConfig = cfg) = FirestoreRecords(c, n, n)
    private fun doc(kind: String, id: String, at: Long, deleted: Boolean = false, payload: String = "[]") = """{"name":"projects/proj/databases/(default)/documents/users/u1/records/${kind}_x","fields":{
        "kind":{"stringValue":"$kind"},"id":{"stringValue":"$id"},"updatedAt":{"integerValue":"$at"},"deviceId":{"stringValue":"d1"},
        "deleted":{"booleanValue":$deleted},"payload":{"stringValue":${kotlinx.serialization.json.JsonPrimitive(payload)}}}}"""

    @Test fun `list pages through results and skips malformed documents`() = runTest {
        val n = Net(ArrayDeque(listOf(
            PostResponse(200, """{"documents":[${doc("favorites", "p1", 5)},{"name":"x","fields":{"kind":{"stringValue":"weird"}}}],"nextPageToken":"T1"}"""),
            PostResponse(200, """{"documents":[${doc("media", "p1", 6, deleted = true)}]}"""),
        )))
        val r = assertIs<SyncResult.Ok<List<SyncRecord>>>(repo(n).list("u1", "TOKEN")).value
        assertEquals(2, r.size)
        assertEquals(SyncKey(SyncKind.Favorites, "p1"), r[0].key)
        assertTrue(r[1].deleted)
        assertEquals(2, n.gets.size)
        assertTrue("pageToken=T1" in n.gets[1].first)
        assertEquals("Bearer TOKEN", n.gets[0].second["Authorization"])
        assertTrue(n.gets[0].first.contains("/projects/proj/databases/(default)/documents/users/u1/records?pageSize="))
    }

    @Test fun `empty collection and error statuses`() = runTest {
        assertEquals(emptyList(), (repo(Net(ArrayDeque(listOf(PostResponse(200, "{}"))))).list("u1", "t") as SyncResult.Ok).value)
        suspend fun err(code: Int) = (repo(Net(ArrayDeque(listOf(PostResponse(code, "{}"))))).list("u1", "t") as SyncResult.Failed).error
        assertEquals(SyncError.Unauthorized, err(401))
        assertEquals(SyncError.Unauthorized, err(403))
        assertEquals(SyncError.Server, err(503))
        assertEquals(SyncError.Server, err(429))
        assertEquals(SyncError.Invalid, err(400))
        assertEquals(SyncError.Network, (repo(Net(fail = true)).list("u1", "t") as SyncResult.Failed).error)
    }

    @Test fun `write sends batched commits with a deterministic document id`() = runTest {
        val n = Net()
        val records = (1..250).map { SyncRecord(SyncKey(SyncKind.Progress, "p|c$it"), it.toLong(), "dev", false, "{\"a\":$it}") }
        assertIs<SyncResult.Ok<Unit>>(repo(n).write("u1", "T", records))
        assertEquals(3, n.posts.size)
        assertTrue(n.posts[0].first.endsWith("/documents:commit"))
        assertTrue("\"stringValue\":\"progress\"" in n.posts[0].second)
        assertTrue("\"integerValue\":\"1\"" in n.posts[0].second)
        assertTrue("users/u1/records/progress_${FirestoreRecords.docId(records[0].key).removePrefix("progress_")}" in n.posts[0].second)
        assertEquals(FirestoreRecords.docId(records[0].key), FirestoreRecords.docId(records[0].key.copy()))
        assertEquals("Bearer T", n.posts[0].third["Authorization"])
    }

    @Test fun `large payloads are split into several commits by size`() = runTest {
        val n = Net()
        val big = "x".repeat(300_000)
        val records = (1..30).map { SyncRecord(SyncKey(SyncKind.Favorites, "p$it"), 1, "dev", false, big) }
        assertIs<SyncResult.Ok<Unit>>(repo(n).write("u1", "T", records))
        assertTrue(n.posts.size >= 3)
        assertTrue(n.posts.all { it.second.length < 5 * 1024 * 1024 })
    }

    @Test fun `a listing that is still paging after the page limit is refused instead of truncated`() = runTest {
        val n = Net(ArrayDeque((1..500).map { PostResponse(200, """{"documents":[],"nextPageToken":"T$it"}""") }))
        assertIs<SyncResult.Failed>(repo(n).list("u1", "TOKEN"))
    }

    @Test fun `write failure stops and reports`() = runTest {
        val n = Net(postCode = 403)
        val r = repo(n).write("u1", "T", listOf(SyncRecord(SyncKey(SyncKind.Profile, "p"), 1, "d", false, "{}")))
        assertEquals(SyncError.Unauthorized, (r as SyncResult.Failed).error)
    }

    @Test fun `deleteAll removes every document including undecodable ones`() = runTest {
        val n = Net(ArrayDeque(listOf(PostResponse(200, """{"documents":[${doc("favorites", "p1", 5)},{"name":"projects/proj/databases/(default)/documents/users/u1/records/odd","fields":{}}]}"""))))
        assertIs<SyncResult.Ok<Unit>>(repo(n).deleteAll("u1", "T"))
        assertEquals(1, n.posts.size)
        assertTrue("/records/favorites_x" in n.posts[0].second && "/records/odd" in n.posts[0].second)
    }

    @Test fun `unsafe uid and missing project are refused without a network call`() = runTest {
        val n = Net()
        assertEquals(SyncError.Invalid, (repo(n).list("../x", "t") as SyncResult.Failed).error)
        assertEquals(SyncError.NotConfigured, (repo(n, FirestoreConfig("")).list("u1", "t") as SyncResult.Failed).error)
        assertEquals(0, n.gets.size)
    }
}
