/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.extensions

import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Semaphore
import java.util.zip.ZipEntry
import kotlin.io.encoding.Base64
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * Answers what a script asks for with data in bytes. Bytes are in Base64 on their way.
 *
 * An answer starts with a character that says what it is: [BYTES], [VALUE] for JSON, or [ERROR]. An empty one is null.
 *
 * @param takeBytes gives what a task has brought, see [ExtensionTasks].
 * @param readFile gives what is in the file of a setting.
 */
class ExtensionDataCalls(
    private val manifest: ExtensionManifest,
    private val takeBytes: (task: String) -> ByteArray? = { null },
    private val readFile: (key: String) -> ByteArray?
) {

    /**
     * @param options a JSON object with all but the data.
     * @param findBook gives the book of a call that is running, by the id of the call.
     */
    fun answer(name: String, options: String, data: String, findBook: (id: String) -> ExtensionBookFile?): String = try {
        answer(name, parseOptions(options), data, findBook)
    } catch (e: ExtensionDataException) {
        ERROR + e.message
    } catch (_: IOException) {
        ERROR + "the file can't be read"
    } catch (_: OutOfMemoryError) {
        ERROR + "there is not enough memory"
    }

    private fun answer(name: String, options: JsonObject, data: String, findBook: (String) -> ExtensionBookFile?): String {
        fun book(): ExtensionBookFile {
            // Tickets come with the other permission. A call only has a book if the extension has the one that it needs.
            if (manifest.permissions.none { it == ExtensionPermission.BOOKS || it == ExtensionPermission.NETWORK }) throw missingPermission(ExtensionPermission.BOOKS)
            return findBook(options.text("book")) ?: throw ExtensionDataException("the book is closed")
        }
        return when (name) {
            "digest" -> bytes(ExtensionToolkit.digest(options.text("algorithm"), decode(data)))
            "aesCbcDecrypt" -> bytes(options.aes(data, ExtensionToolkit::aesCbcDecrypt))
            "aesCbcEncrypt" -> bytes(options.aes(data, ExtensionToolkit::aesCbcEncrypt))
            "rsaDecrypt" -> bytes(ExtensionToolkit.rsaDecrypt(decode(options.text("key")), decode(data)))
            "rsaDecryptRaw" -> bytes(ExtensionToolkit.rsaDecryptRaw(decode(options.text("key")), decode(data)))
            "rsaEncrypt" -> bytes(ExtensionToolkit.rsaEncrypt(decode(options.text("key")), decode(data)))
            "rsaSign" -> bytes(ExtensionToolkit.rsaSign(decode(options.text("key")), decode(data), options.text("digest")))
            "pkcs12" -> ExtensionToolkit.openPkcs12(decode(data), options.text("password"), pkcs12Turns.getOrPut(manifest.id) { Semaphore(1) })?.let {
                value(buildJsonObject {
                    put("privateKeyDer", encodeBytes(it.privateKey))
                    put("certificateDer", encodeBytes(it.certificate))
                })
            }.orEmpty()
            "random" -> bytes(ExtensionToolkit.random(options.number("count")))
            "taskBytes" -> bytes(takeBytes(options.text("task")) ?: throw ExtensionDataException("the answer isn't there any more"))
            "inflateRaw" -> bytes(ExtensionToolkit.inflateRaw(decode(data)))
            "deflateRaw" -> bytes(ExtensionToolkit.deflateRaw(decode(data)))
            "file" -> bytes(readSettingFile(options.text("key")))
            "read" -> bytes(book().read(options.number("offset"), options.number("length")))
            "write" -> done { book().write(decode(data)) }
            "suggestName" -> done { book().suggestedName = ExtensionBookFile.fileNameOf(options.text("name")) }
            "addToWrittenZip" -> done { book().addToWrittenZip(options.text("name"), decode(data), options.isStored(), options.time()) }
            "zipOpen" -> done { book().openZip() }
            "zipNames" -> value(JsonArray(book().zipNames().map(::JsonPrimitive)))
            "zipEntry" -> book().zipEntry(options.text("name"))?.let { value(it.toJson()) }.orEmpty()
            "zipRead" -> bytes(book().readZip(options.text("name")))
            "zipCreate" -> done { book().createZip() }
            "zipAdd" -> done {
                book().addToZip(
                    name = options.text("name"),
                    data = decode(data),
                    isStored = options.isStored(),
                    time = options.time()
                )
            }
            "zipCopy" -> done { book().copyInZip(options.text("name")) }
            "zipClose" -> done { book().closeZip() }
            else -> throw ExtensionDataException("there is no \"${name.take(50)}\"")
        }
    }

    private fun readSettingFile(key: String): ByteArray? {
        if (manifest.files.none { it.key == key }) throw ExtensionDataException("there is no file setting \"${key.take(50)}\"")
        return try {
            readFile(key)
        } catch (e: IOException) {
            throw ExtensionDataException("the file of setting \"$key\" can't be read", e)
        }
    }

    private fun ZipEntry.toJson() = buildJsonObject {
        put("name", name)
        put("size", size)
        put("compressedSize", compressedSize)
        put("time", time.takeIf { it >= 0 })
        put("stored", method == ZipEntry.STORED)
    }

    private fun JsonObject.aes(data: String, run: (key: ByteArray, data: ByteArray, iv: ByteArray?, padding: String) -> ByteArray) =
        run(decode(text("key")), decode(data), textOrNull("iv")?.let(::decode), textOrNull("padding") ?: "none")

    private fun JsonObject.isStored() = (this["stored"] as? JsonPrimitive)?.booleanOrNull ?: false

    private fun JsonObject.time() = (this["time"] as? JsonPrimitive)?.longOrNull

    private fun decode(text: String) = decodeBytes(text)

    private fun bytes(data: ByteArray?): String {
        if (data == null) return ""
        // Without a copy only for the character at the start: this can be big
        val text = ByteArray(1 + (data.size + 2) / 3 * 4)
        text[0] = BYTES.code.toByte()
        Base64.encodeIntoByteArray(data, text, 1)
        return String(text, Charsets.ISO_8859_1)
    }

    private fun value(json: JsonElement): String = VALUE + json.toString()

    private inline fun done(block: () -> Unit): String {
        block()
        return ""
    }

    companion object {
        const val BYTES = '='
        const val VALUE = ":"
        const val ERROR = "!"

        /** One for each extension, so that none holds up the others with a file that takes hours. */
        private val pkcs12Turns = ConcurrentHashMap<String, Semaphore>()
    }
}

// Lengths are in characters
private const val MAX_OPTIONS_LENGTH = 100_000
private const val MAX_ENCODED_LENGTH = (ExtensionToolkit.MAX_BYTES + 2) / 3 * 4

internal fun missingPermission(permission: ExtensionPermission) =
    ExtensionDataException("the permission \"${permission.key}\" is missing in manifest.json")

internal fun parseOptions(options: String): JsonObject {
    if (options.length > MAX_OPTIONS_LENGTH) throw ExtensionDataException("there is too much data")
    return try {
        Json.parseToJsonElement(options) as? JsonObject
    } catch (_: SerializationException) {
        null
    } ?: throw ExtensionDataException("the message is not valid")
}

internal fun JsonObject.textOrNull(name: String): String? = when (val value = this[name]) {
    null, JsonNull -> null
    else -> (value as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: throw ExtensionDataException("$name has to be a text")
}

internal fun JsonObject.text(name: String): String = textOrNull(name) ?: throw ExtensionDataException("$name is missing")

internal fun JsonObject.number(name: String): Long =
    (this[name] as? JsonPrimitive)?.takeUnless { it.isString }?.longOrNull ?: throw ExtensionDataException("$name has to be a whole number")

internal fun decodeBytes(text: String): ByteArray {
    if (text.length > MAX_ENCODED_LENGTH) throw ExtensionDataException("there is too much data")
    return try {
        Base64.decode(text)
    } catch (e: IllegalArgumentException) {
        throw ExtensionDataException("the message is not valid", e)
    }
}

internal fun encodeBytes(data: ByteArray): String = Base64.encode(data)
