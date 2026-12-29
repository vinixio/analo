package app.analo.providers

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The provider responses behind one catalog import, so the same catalog can be rebuilt later without the network.
 * URLs and bodies may carry credentials: [toBytes] output must only be stored encrypted and never logged.
 */
class RecordedResponses private constructor(private val bodies: LinkedHashMap<String, ByteArray>) {
    constructor() : this(LinkedHashMap())

    /** Passes requests to [source] and keeps a compressed copy of each body. */
    fun recording(source: HttpFetcher) = HttpFetcher { url ->
        source.get(url).also { body ->
            val packed = gzip(body)
            synchronized(bodies) { bodies[url] = packed }
        }
    }

    /** Answers from the copies only; a request that was not recorded fails like a network error. */
    fun replaying() = HttpFetcher { url ->
        val packed = synchronized(bodies) { bodies[url] } ?: throw IOException("not recorded")
        GZIPInputStream(ByteArrayInputStream(packed)).use { it.readBytes().toString(Charsets.UTF_8) }
    }

    fun toBytes(): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { data ->
            synchronized(bodies) {
                data.writeInt(bodies.size)
                bodies.forEach { (url, packed) ->
                    data.writeUTF(url)
                    data.writeInt(packed.size)
                    data.write(packed)
                }
            }
        }
        return out.toByteArray()
    }

    companion object {
        /** Throws [IOException] when [bytes] are truncated or not in this format. */
        fun fromBytes(bytes: ByteArray): RecordedResponses {
            val bodies = LinkedHashMap<String, ByteArray>()
            DataInputStream(ByteArrayInputStream(bytes)).use { data ->
                repeat(data.readInt()) {
                    val url = data.readUTF()
                    val size = data.readInt()
                    if (size < 0 || size > bytes.size) throw IOException("bad record")
                    bodies[url] = ByteArray(size).also(data::readFully)
                }
            }
            return RecordedResponses(bodies)
        }

        private fun gzip(body: String): ByteArray {
            val out = ByteArrayOutputStream()
            GZIPOutputStream(out).use { it.write(body.toByteArray(Charsets.UTF_8)) }
            return out.toByteArray()
        }
    }
}
