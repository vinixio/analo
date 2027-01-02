package app.analo.android.data

import app.analo.providers.HttpFetcher
import app.analo.providers.HttpStatusException
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cancellable, size-bounded fetcher. Requests are never logged: URLs may carry credentials. */
class OkHttpFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(120, TimeUnit.SECONDS)
        .build(),
    private val maxBytes: Long = 64L * 1024 * 1024,
) : HttpFetcher {

    companion object {
        /** A large catalog list can take a slow server well over half a minute to start sending. */
        fun forCatalog() = OkHttpFetcher(
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .callTimeout(5, TimeUnit.MINUTES)
                .build(),
        )
    }

    override suspend fun get(url: String): String = suspendCancellableCoroutine { cont ->
        val call = client.newCall(Request.Builder().url(url).build())
        cont.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                response.use {
                    try {
                        if (!it.isSuccessful) throw HttpStatusException(it.code)
                        val source = it.body.source()
                        source.request(maxBytes + 1)
                        if (source.buffer.size > maxBytes) throw IOException("response too large")
                        cont.resume(source.readUtf8())
                    } catch (e: Exception) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                }
            }
        })
    }
}

/** Streaming variant for large bodies (XMLTV). Handles plain and gzip content, caps the size, never logs the URL. */
class OkHttpStreamFetcher(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build(),
    private val maxChars: Long = 400L * 1024 * 1024,
) : app.analo.providers.StreamFetcher {

    override suspend fun <T> open(url: String, block: (java.io.Reader) -> T): T = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val call = client.newCall(Request.Builder().url(url).build())
        // A cancelled caller aborts the blocking read by cancelling the call.
        kotlinx.coroutines.coroutineScope {
        val watcher = launch { try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() } }
        try {
            call.execute().use { r ->
                if (!r.isSuccessful) throw HttpStatusException(r.code)
                val source = r.body.source()
                val peek = source.peek()
                val gzip = peek.request(2) && peek.readByte() == 0x1f.toByte() && peek.readByte() == 0x8b.toByte()
                val bytes = if (gzip) java.util.zip.GZIPInputStream(source.inputStream()) else source.inputStream()
                block(CappedReader(bytes.reader(Charsets.UTF_8).buffered(64 * 1024), maxChars))
            }
        } finally {
            watcher.cancel()
        }
        }
    }

    private class CappedReader(private val inner: java.io.Reader, private val max: Long) : java.io.Reader() {
        private var total = 0L
        override fun read(cbuf: CharArray, off: Int, len: Int): Int {
            val n = inner.read(cbuf, off, len)
            if (n > 0) { total += n; if (total > max) throw IOException("response too large") }
            return n
        }
        override fun close() = inner.close()
    }
}
