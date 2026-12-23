package app.analo.providers.conformance

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File

/**
 * Reads the shared conformance fixtures (`shared/fixtures`). The same files are consumed by every platform's tests,
 * so Android and Roku are held to identical expectations (docs/MULTIPLATFORM.md section 7).
 */
internal object Fixtures {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .map { File(it, "shared/fixtures") }
        .firstOrNull { it.isDirectory }
        ?: error("shared/fixtures not found above ${File("").absolutePath}")

    fun load(name: String): JsonObject =
        Json.parseToJsonElement(File(root, name).readText(Charsets.UTF_8)) as JsonObject
}

internal fun JsonElement.obj() = this as JsonObject
internal fun JsonElement.arr() = this as JsonArray
internal fun JsonObject.str(key: String): String = getValue(key).let { (it as JsonPrimitive).content }
internal fun JsonObject.strOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.long(key: String): Long = (getValue(key) as JsonPrimitive).longOrNull ?: error("$key is not a number")
internal fun JsonObject.longOrNull(key: String): Long? = (this[key] as? JsonPrimitive)?.takeIf { it.contentOrNull != null }?.longOrNull
internal fun JsonObject.int(key: String): Int = (getValue(key) as JsonPrimitive).intOrNull ?: error("$key is not an int")
internal fun JsonObject.bool(key: String): Boolean = (getValue(key) as JsonPrimitive).boolean
internal fun JsonObject.boolOrNull(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
internal fun JsonObject.strings(key: String): List<String> = (this[key]?.arr() ?: JsonArray(emptyList())).map { (it as JsonPrimitive).content }
