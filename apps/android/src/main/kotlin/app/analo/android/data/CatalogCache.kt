package app.analo.android.data

import android.content.Context
import app.analo.domain.source.SourceConfig
import app.analo.providers.RecordedResponses
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The last good import of the configured source, encrypted at rest, so the app can show the catalog at start-up.
 * Each write uses a new data key, itself wrapped by the Keystore key: the Keystore is slow with large data.
 * Losing or corrupting the file only means the next start waits for the network, so failures are not reported.
 */
class CatalogCache(context: Context) {
    private val file = File(context.noBackupFilesDir, "catalog.bin")

    @Synchronized
    fun load(config: SourceConfig): RecordedResponses? = runCatching {
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readUTF() != fingerprint(config)) return null
            val key = SecretCipher.decrypt(input.readUTF()).split(':').map { it.toInt().toByte() }.toByteArray()
            val iv = ByteArray(IV_BYTES).also(input::readFully)
            RecordedResponses.fromBytes(cipher(Cipher.DECRYPT_MODE, key, iv).doFinal(input.readBytes()))
        }
    }.getOrNull()

    @Synchronized
    fun save(config: SourceConfig, responses: RecordedResponses) {
        runCatching {
            val random = SecureRandom()
            val key = ByteArray(32).also(random::nextBytes)
            val iv = ByteArray(IV_BYTES).also(random::nextBytes)
            val temp = File(file.path + ".tmp")
            DataOutputStream(temp.outputStream().buffered()).use { out ->
                out.writeUTF(fingerprint(config))
                out.writeUTF(SecretCipher.encrypt(key.joinToString(":")))
                out.write(iv)
                out.write(cipher(Cipher.ENCRYPT_MODE, key, iv).doFinal(responses.toBytes()))
            }
            // Replacing in one step keeps the previous copy if the process dies while writing.
            check(temp.renameTo(file))
        }
    }

    @Synchronized
    fun clear() {
        file.delete()
    }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray) =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }

    /** Ties the copy to one source without writing its address or credentials in the clear. */
    private fun fingerprint(config: SourceConfig): String {
        val identity = when (config) {
            is SourceConfig.M3uPlaylist -> listOf("m3u", config.url.trim())
            is SourceConfig.XtreamCodes -> listOf("xtream", config.server.trim(), config.username, config.password)
        }.joinToString("\n")
        return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private companion object { const val IV_BYTES = 12 }
}
