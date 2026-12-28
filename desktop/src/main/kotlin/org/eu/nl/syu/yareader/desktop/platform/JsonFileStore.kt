/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive

/**
 * A small store in a JSON file, which is always in memory. Values are texts, numbers, yes or no, or sets of texts.
 *
 * It has the functions of `settings.KeyValueStore`, and will implement it as soon as that is in :core.
 *
 * Get it from [open]: two stores of one file would undo each other's changes.
 */
class JsonFileStore internal constructor(file: File) {

    // The user may keep the real file elsewhere and have a link here. Replacing the link would break that
    private val file: Path = file.canonicalFile.toPath()
    private val listeners = CopyOnWriteArrayList<(Set<String>) -> Unit>()
    private val values = LinkedHashMap<String, Any>()
    private var isSaved = true

    /**
     * Where the file is now if it was damaged when it was opened. The store is empty then, and the user should be told.
     */
    var damagedFile: File? = null
        private set

    init {
        load()
    }

    /** A copy: later changes don't show in it. */
    val all: Map<String, Any?>
        // Values of an unknown kind are only kept for the version of the app that knows them
        get() = synchronized(values) { values.filterValues { it !is JsonElement } }

    operator fun contains(key: String): Boolean = synchronized(values) { key in values }

    /** Null also if the value isn't a text. */
    fun getString(key: String): String? = synchronized(values) { values[key] as? String }

    /**
     * Changes the given keys and no others, all at once; null removes one. Never give it everything from an older copy:
     * other parts of the app save on their own, and that would be undone.
     * @return false if it could not be written. The change is still in memory, and the next one writes it too
     */
    fun change(values: Map<String, Any?>): Boolean {
        val changed = HashSet<String>()
        val result = synchronized(this.values) {
            for ((key, value) in values) {
                val new = value?.let(::storable)
                val old = if (new == null) this.values.remove(key) else this.values.put(key, new)
                if (new != old) changed += key
            }
            if (changed.isNotEmpty()) isSaved = false
            isSaved || save()
        }
        if (changed.isNotEmpty()) listeners.forEach { it(changed) }
        return result
    }

    fun change(vararg values: Pair<String, Any?>): Boolean = change(values.toMap())

    /**
     * Is told which keys have changed, on the thread that changed them, after they were written. Close the result to
     * stop that.
     */
    fun addListener(listener: (Set<String>) -> Unit): AutoCloseable {
        // An object of its own, so that the same listener can be added twice
        val entry: (Set<String>) -> Unit = { listener(it) }
        listeners += entry
        return AutoCloseable { listeners -= entry }
    }

    private fun storable(value: Any): Any = when (value) {
        is Boolean, is Int, is Long, is Float, is String -> value
        is Set<*> -> value.filterIsInstanceTo(LinkedHashSet<String>())
        else -> value.toString()
    }

    /** A file that can't be read, for whatever other reason than damage, is an error and not an empty store. */
    private fun load() {
        val bytes = try {
            Files.readAllBytes(file)
        } catch (_: NoSuchFileException) {
            return
        }
        try {
            val content = Json.parseToJsonElement(bytes.decodeToString(throwOnInvalidSequence = true)) as JsonObject
            for ((key, element) in content) values[key] = decode(element) ?: continue
        } catch (_: Exception) {
            values.clear()
            damagedFile = moveAside()
        }
    }

    private fun moveAside(): File {
        val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        val name = "${file.fileName}.damaged-$time"
        val target = generateSequence(1) { it + 1 }
            .map { file.resolveSibling(if (it == 1) name else "$name-$it") }
            .first { Files.notExists(it) }
        return Files.move(file, target).toFile()
    }

    private fun save(): Boolean {
        val content = JsonObject(values.mapValues { encode(it.value) })
        return try {
            replace(PRETTY.encodeToString(JsonElement.serializer(), content).encodeToByteArray())
            isSaved = true
            true
        } catch (_: IOException) {
            false
        }
    }

    /** At any moment, either the old or the new file is there and complete. */
    private fun replace(bytes: ByteArray) {
        createPrivateFolder(file.parent.toFile())
        val unfinished = file.resolveSibling(".${file.fileName}.new")
        Files.deleteIfExists(unfinished)
        // Extensions may keep passwords in their settings
        if (hasPosixPermissions(file)) Files.createFile(unfinished, PosixFilePermissions.asFileAttribute(ONLY_OWNER))
        else Files.createFile(unfinished)
        FileChannel.open(unfinished, StandardOpenOption.WRITE).use { channel ->
            val buffer = ByteBuffer.wrap(bytes)
            while (buffer.hasRemaining()) channel.write(buffer)
            channel.force(true)
        }
        Files.move(unfinished, file, StandardCopyOption.ATOMIC_MOVE)
        // The new name also has to reach the disk
        FileChannel.open(file.parent, StandardOpenOption.READ).use { it.force(true) }
    }

    companion object {
        private val stores = ConcurrentHashMap<File, JsonFileStore>()
        private val ONLY_OWNER = PosixFilePermissions.fromString("rw-------")
        private val PRETTY = Json { prettyPrint = true }

        /**
         * The same store for each call with the same file.
         * @throws IOException if the file is there, but can't be read
         */
        @Throws(IOException::class)
        fun open(file: File): JsonFileStore = stores.computeIfAbsent(file.canonicalFile, ::JsonFileStore)

        // JSON doesn't tell the kinds of numbers apart, but the app does. Int is by far the most common one
        private fun encode(value: Any): JsonElement = when (value) {
            is JsonElement -> value
            is Boolean -> JsonPrimitive(value)
            is Int -> JsonPrimitive(value)
            is Long -> JsonObject(mapOf("long" to JsonPrimitive(value.toString())))
            is Float -> JsonObject(mapOf("float" to JsonPrimitive(value.toString())))
            is Set<*> -> JsonArray(value.map { JsonPrimitive(it as String) })
            else -> JsonPrimitive(value.toString())
        }

        private fun decode(element: JsonElement): Any? = when (element) {
            JsonNull -> null
            is JsonPrimitive -> when {
                element.isString -> element.content
                element.content == "true" -> true
                element.content == "false" -> false
                else -> element.content.toIntOrNull() ?: element.content.toLongOrNull() ?: element.content.toFloat()
            }
            is JsonArray -> if (element.all { it is JsonPrimitive && it.isString }) element.mapTo(LinkedHashSet()) { it.jsonPrimitive.content } else element
            is JsonObject -> when (element.keys.singleOrNull()) {
                "long" -> (element["long"] as? JsonPrimitive)?.content?.toLongOrNull()
                "float" -> (element["float"] as? JsonPrimitive)?.content?.toFloatOrNull()
                else -> null
            } ?: element
        }
    }
}
