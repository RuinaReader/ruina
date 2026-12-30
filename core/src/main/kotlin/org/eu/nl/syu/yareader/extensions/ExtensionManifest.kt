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

import java.util.Locale
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull

/** The version of what extensions can do. It goes up when something is added. */
const val EXTENSION_API_VERSION = 3

/** An extension that can't be used. The message is for its author, so it isn't translated. */
open class ExtensionFormatException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** An extension for a newer version of the app. */
class ExtensionTooNewException : ExtensionFormatException("it needs a newer version of Ruina")

/** A text of an extension, in one language or in several. */
data class ExtensionText(private val byLanguage: Map<String, String>) {
    /** Texts can be for a language, for one in a country (pt-BR) or for one in a script (zh-Hant). */
    fun get(locale: Locale = Locale.getDefault()): String {
        val language = currentCode(locale.language)
        return sequenceOf("$language-${locale.country}", "$language-${locale.script}", language, "en")
            .firstNotNullOfOrNull { byLanguage[it.lowercase(Locale.ROOT)] }
            ?: byLanguage.values.first()
    }

    companion object {
        /** Android still has old codes for some languages. */
        internal fun currentCode(language: String): String = when (language) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> language
        }
    }
}

/** What an extension may do beyond working with what it is given. It has to ask for it in its manifest. */
enum class ExtensionPermission(val key: String) {
    CLIPBOARD("clipboard"),
    SHARE("share"),
    LINKS("links"),

    /** To read an encrypted book and to write a decrypted copy, but only while the app asks for that. */
    BOOKS("books"),

    /** To send requests to servers on the internet, but only while the user waits for an action or for a book. */
    NETWORK("network")
}

/** Where the button of an action is. */
enum class ExtensionPlace(val key: String) {
    /** In the panel for selected text. The action gets the text. */
    SELECTION("selection"),

    /** In the menu of the reader. */
    READER_MENU("readerMenu"),

    /** In the menu "More" on the page of a book. */
    BOOK("book"),

    /** On the page of the extension in the settings. */
    SETTINGS("settings")
}

/** What the app asks extensions while it works. */
enum class ExtensionHook(val key: String) {
    /** Changes a sentence before it is read aloud. */
    SPEECH("speech"),

    /** Writes a decrypted copy of an encrypted book. */
    DECRYPT("decrypt"),

    /** Gets the book that a ticket is for, such as those that some shops and libraries give out. */
    FULFILL("fulfill")
}

data class ExtensionAction(val id: String, val title: ExtensionText, val summary: ExtensionText?, val places: Set<ExtensionPlace>)

/** A setting that an extension adds. Its value is kept as text, as all settings of the app are. */
sealed interface ExtensionSetting {
    val title: ExtensionText
    val summary: ExtensionText?

    /** A setting that the user can change, which is all but headings. */
    sealed interface Keyed : ExtensionSetting {
        val key: String

        /** The key of a switch that has to be on for this setting to matter. */
        val dependsOn: String?
    }

    /** A setting with a value. */
    sealed interface Value : Keyed {
        val default: String

        fun accepts(value: String): Boolean
    }

    /** A heading above the settings that follow. */
    data class Section(override val title: ExtensionText) : ExtensionSetting {
        override val summary: ExtensionText? get() = null
    }

    /** "1" is on and "0" is off. */
    data class Switch(
        override val key: String,
        override val title: ExtensionText,
        override val summary: ExtensionText?,
        override val default: String,
        override val dependsOn: String?
    ) : Value {
        override fun accepts(value: String) = value == "0" || value == "1"
    }

    data class Choice(
        override val key: String,
        override val title: ExtensionText,
        override val summary: ExtensionText?,
        override val default: String,
        override val dependsOn: String?,
        /** The names of the values, in the order of the manifest. */
        val options: Map<String, ExtensionText>
    ) : Value {
        override fun accepts(value: String) = value in options
    }

    /** A whole number. */
    data class Number(
        override val key: String,
        override val title: ExtensionText,
        override val summary: ExtensionText?,
        override val default: String,
        override val dependsOn: String?,
        val min: Int,
        val max: Int
    ) : Value {
        override fun accepts(value: String) = value.toIntOrNull()?.let { it in min..max && it.toString() == value } == true
    }

    data class Text(
        override val key: String,
        override val title: ExtensionText,
        override val summary: ExtensionText?,
        override val default: String,
        override val dependsOn: String?,
        val isMultiline: Boolean
    ) : Value {
        override fun accepts(value: String) = value.length <= MAX_LENGTH
    }

    /** A file that the user chooses. The app keeps a copy of it, which scripts can read but not find. */
    data class File(
        override val key: String,
        override val title: ExtensionText,
        override val summary: ExtensionText?,
        override val dependsOn: String?,
        val maxBytes: Int
    ) : Keyed

    companion object {
        const val MAX_LENGTH = 20_000
        const val DEFAULT_FILE_BYTES = 64 * 1024
        const val MAX_FILE_BYTES = 1024 * 1024
    }
}

/** What an extension says about itself in its manifest.json. */
data class ExtensionManifest(
    val id: String,
    val name: ExtensionText,
    val version: String,
    val author: String?,
    val description: ExtensionText?,
    /** The path of the script in the extension. An extension without one only has settings, which do nothing yet. */
    val main: String?,
    val permissions: Set<ExtensionPermission>,
    val settings: List<ExtensionSetting>,
    val actions: List<ExtensionAction>,
    val hooks: Set<ExtensionHook>,
    /** The kinds of encryption that [ExtensionHook.DECRYPT] is for. It is asked about no others. */
    val decrypts: Set<String> = emptySet(),
    /** The kinds of tickets that [ExtensionHook.FULFILL] is for. It is asked about no others. */
    val fulfills: Set<String> = emptySet(),
    /** The servers that a script may exchange data with, see [ExtensionHosts]. They aren't for downloads. */
    val hosts: Set<String> = emptySet(),
    /** The servers that the book for a ticket may come from, see [ExtensionHosts]. They are for nothing else. */
    val downloads: Set<String> = emptySet()
) {
    val values: List<ExtensionSetting.Value> get() = settings.filterIsInstance<ExtensionSetting.Value>()

    val files: List<ExtensionSetting.File> get() = settings.filterIsInstance<ExtensionSetting.File>()

    fun actionsIn(place: ExtensionPlace): List<ExtensionAction> = actions.filter { place in it.places }

    companion object {
        private val ID = Regex("[a-z][a-z0-9_]*(\\.[a-z0-9_]+)+")
        private val KEY = Regex("[A-Za-z][A-Za-z0-9_.-]{0,63}")
        private const val MAX_ID_LENGTH = 100
        private const val MAX_TEXT_LENGTH = 1000
        private const val LINE_ENDS = "\u2028\u2029"
        private const val TURNING = "\u202A\u202B\u202C\u202D\u202E\u2066\u2067\u2068\u2069"

        // Longer ones would push what the extension can do out of the dialog that asks the user
        private const val MAX_NAME_LENGTH = 60
        private const val MAX_TITLE_LENGTH = 100
        private const val MAX_ITEMS = 100
        private const val MAX_LENGTH = 256 * 1024
        private const val MAX_DEPTH = 20

        /** @throws ExtensionFormatException if the manifest can't be used. */
        fun parse(json: String): ExtensionManifest {
            // The parser needs memory for each value and a part of the stack for each level
            if (json.length > MAX_LENGTH) fail("manifest.json is too big")
            if (depthOf(json) > MAX_DEPTH) fail("manifest.json has too many levels")
            val root = try {
                Json.parseToJsonElement(json) as? JsonObject
            } catch (e: SerializationException) {
                throw ExtensionFormatException("manifest.json is not valid JSON", e)
            } ?: fail("manifest.json has to be a JSON object")

            val api = (root["api"] as? JsonPrimitive)?.takeUnless { it.isString }?.intOrNull ?: fail("\"api\" is missing")
            if (api < 1) fail("\"api\" has to be 1 or more")
            if (api > EXTENSION_API_VERSION) throw ExtensionTooNewException()

            val id = root.string("id") ?: fail("\"id\" is missing")
            if (!ID.matches(id) || id.length > MAX_ID_LENGTH) fail("\"id\" has to look like org.example.name, in lower case")

            val settings = root.objects("settings").map(::parseSetting)
            val keyed = settings.filterIsInstance<ExtensionSetting.Keyed>()
            keyed.map { it.key }.failIfRepeated("setting")
            for (setting in keyed) {
                val switch = setting.dependsOn ?: continue
                if (keyed.none { it.key == switch && it is ExtensionSetting.Switch }) fail("setting \"${setting.key}\" depends on \"$switch\", which is not a switch")
            }
            val actions = root.objects("actions").map(::parseAction)
            actions.map { it.id }.failIfRepeated("action")
            val hooks = root.strings("hooks").map { key ->
                ExtensionHook.entries.find { it.key == key } ?: fail("there is no hook \"$key\"")
            }.toSet()

            val permissions = root.strings("permissions").map { key ->
                ExtensionPermission.entries.find { it.key == key } ?: fail("there is no permission \"$key\"")
            }.toSet()
            if (ExtensionHook.DECRYPT in hooks && ExtensionPermission.BOOKS !in permissions) fail("the hook \"decrypt\" needs the permission \"books\"")
            if (ExtensionHook.FULFILL in hooks && ExtensionPermission.NETWORK !in permissions) fail("the hook \"fulfill\" needs the permission \"network\"")
            fun kinds(name: String, hook: ExtensionHook, what: String): Set<String> {
                val kinds = root.strings(name).toSet()
                kinds.find { !KEY.matches(it) }?.let { fail("\"$it\" can't be a kind of $what") }
                if (kinds.isNotEmpty() && hook !in hooks) fail("\"$name\" needs the hook \"${hook.key}\"")
                if (kinds.isEmpty() && hook in hooks) fail("the hook \"${hook.key}\" needs \"$name\", a list with at least one kind of $what")
                return kinds
            }
            fun servers(name: String) = root.strings(name).map { host ->
                ExtensionHosts.entryOf(host) ?: fail("\"$host\" can't be in \"$name\": it has to be a host such as \"example.org\", \"*.example.org\", \"*\" or \"fromTicket\"")
            }.toSet()
            val hosts = servers("hosts")
            val downloads = servers("downloads")
            if (hosts.isNotEmpty() && ExtensionPermission.NETWORK !in permissions) fail("\"hosts\" needs the permission \"network\"")
            if (hosts.isEmpty() && ExtensionPermission.NETWORK in permissions) fail("the permission \"network\" needs \"hosts\", a list with at least one server")
            if (downloads.isNotEmpty() && ExtensionHook.FULFILL !in hooks) fail("\"downloads\" needs the hook \"fulfill\"")
            if (downloads.isEmpty() && ExtensionHook.FULFILL in hooks) fail("the hook \"fulfill\" needs \"downloads\", a list with at least one server")

            val main = root.string("main")
            if (main != null && !isSafePath(main)) fail("\"main\" is not a path in the extension")
            if (main == null && (actions.isNotEmpty() || hooks.isNotEmpty())) fail("actions and hooks need a script: \"main\" is missing")

            return ExtensionManifest(
                id = id,
                name = root.text("name", MAX_NAME_LENGTH) ?: fail("\"name\" is missing"),
                version = root.string("version", MAX_NAME_LENGTH) ?: fail("\"version\" is missing"),
                author = root.string("author", MAX_NAME_LENGTH),
                description = root.text("description"),
                main = main,
                permissions = permissions,
                settings = settings,
                actions = actions,
                hooks = hooks,
                decrypts = kinds("decrypts", ExtensionHook.DECRYPT, "encryption"),
                fulfills = kinds("fulfills", ExtensionHook.FULFILL, "ticket"),
                hosts = hosts,
                downloads = downloads
            )
        }

        /** Whether a path stays in the folder of the extension. */
        fun isSafePath(path: String): Boolean =
            path.isNotEmpty() && path.length <= 200 && '\\' !in path && ':' !in path && path.none { it.isISOControl() } &&
                path.split('/').none { it.isEmpty() || it == "." || it == ".." }

        private fun depthOf(json: String): Int {
            var depth = 0
            var deepest = 0
            var isInText = false
            var i = 0
            while (i < json.length) {
                when (json[i]) {
                    '\\' -> if (isInText) i++
                    '"' -> isInText = !isInText
                    '[', '{' -> if (!isInText) deepest = maxOf(deepest, ++depth)
                    ']', '}' -> if (!isInText) depth--
                }
                i++
            }
            return deepest
        }

        private fun parseSetting(json: JsonObject): ExtensionSetting {
            val title = json.text("title", MAX_TITLE_LENGTH) ?: fail("a setting has no \"title\"")
            val type = json.string("type") ?: fail("a setting has no \"type\"")
            if (type == "section") return ExtensionSetting.Section(title)

            val key = json.string("key") ?: fail("a setting has no \"key\"")
            if (!KEY.matches(key)) fail("\"$key\" can't be the key of a setting")
            val summary = json.text("summary")
            val dependsOn = json.string("dependsOn")
            if (type == "file") {
                if ("default" in json) fail("file \"$key\" can't have a default")
                val maxBytes = json.int("maxBytes") ?: ExtensionSetting.DEFAULT_FILE_BYTES
                if (maxBytes !in 1..ExtensionSetting.MAX_FILE_BYTES) fail("\"maxBytes\" of file \"$key\" has to be from 1 to ${ExtensionSetting.MAX_FILE_BYTES}")
                return ExtensionSetting.File(key, title, summary, dependsOn, maxBytes)
            }
            val given = json["default"]?.let { it as? JsonPrimitive ?: fail("the default of setting \"$key\" has to be a single value") }
            val setting = when (type) {
                "switch" -> {
                    val isOn = if (given == null) false else given.booleanOrNull ?: fail("the default of switch \"$key\" has to be true or false")
                    ExtensionSetting.Switch(key, title, summary, if (isOn) "1" else "0", dependsOn)
                }
                "choice" -> {
                    val options = json.objects("options").map { option ->
                        val value = option.string("value") ?: fail("an option of setting \"$key\" has no \"value\"")
                        value to (option.text("title", MAX_TITLE_LENGTH) ?: fail("option \"$value\" of setting \"$key\" has no \"title\""))
                    }
                    if (options.isEmpty()) fail("setting \"$key\" has no \"options\"")
                    options.map { it.first }.failIfRepeated("option")
                    ExtensionSetting.Choice(key, title, summary, given?.contentOrNull ?: options.first().first, dependsOn, options.toMap())
                }
                "number" -> {
                    val min = json.int("min") ?: 0
                    val max = json.int("max") ?: 100
                    if (min >= max) fail("\"min\" of setting \"$key\" has to be less than \"max\"")
                    ExtensionSetting.Number(key, title, summary, given?.contentOrNull ?: min.toString(), dependsOn, min, max)
                }
                "text" -> ExtensionSetting.Text(
                    key, title, summary, given?.contentOrNull.orEmpty(), dependsOn,
                    isMultiline = (json["multiline"] as? JsonPrimitive)?.booleanOrNull ?: false
                )
                else -> fail("there is no type of setting \"$type\"")
            }
            if (!setting.accepts(setting.default)) fail("setting \"$key\" can't have the default \"${setting.default}\"")
            return setting
        }

        private fun parseAction(json: JsonObject): ExtensionAction {
            val id = json.string("id") ?: fail("an action has no \"id\"")
            if (!KEY.matches(id)) fail("\"$id\" can't be the id of an action")
            val places = json.strings("places").map { key ->
                ExtensionPlace.entries.find { it.key == key } ?: fail("there is no place \"$key\" for actions")
            }.toSet()
            if (places.isEmpty()) fail("action \"$id\" has no \"places\"")
            return ExtensionAction(id, json.text("title", MAX_TITLE_LENGTH) ?: fail("action \"$id\" has no \"title\""), json.text("summary"), places)
        }

        private fun fail(message: String): Nothing = throw ExtensionFormatException(message)

        private fun List<String>.failIfRepeated(what: String) {
            groupBy { it }.values.find { it.size > 1 }?.let { fail("there are two of $what \"${it.first()}\"") }
        }

        private fun JsonObject.string(name: String, limit: Int = MAX_TEXT_LENGTH): String? {
            val value = (this[name] ?: return null) as? JsonPrimitive
            if (value == null || !value.isString) fail("\"$name\" has to be a text")
            return value.content.checked(name, limit)
        }

        private fun JsonObject.int(name: String): Int? {
            val value = this[name] ?: return null
            // 5.0 is a whole number too
            return (value as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull
                ?.takeIf { it % 1.0 == 0.0 && it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()
                ?: fail("\"$name\" has to be a whole number")
        }

        private fun JsonObject.text(name: String, limit: Int = MAX_TEXT_LENGTH): ExtensionText? = when (val value = this[name]) {
            null -> null
            is JsonObject -> {
                if (value.isEmpty()) fail("\"$name\" has no text")
                ExtensionText(value.entries.associate { (language, _) -> ExtensionText.currentCode(language.lowercase(Locale.ROOT)) to value.string(language, limit)!! })
            }
            else -> ExtensionText(mapOf("en" to string(name, limit)!!))
        }

        private fun String.checked(name: String, limit: Int): String = when {
            isBlank() -> fail("\"$name\" is empty")
            length > limit -> fail("\"$name\" is longer than $limit characters")
            limit < MAX_TEXT_LENGTH && any { it.isISOControl() || it in LINE_ENDS } -> fail("\"$name\" has to be one line")
            // They could make it look as if another text stood there when somebody decides whether to install it
            any { it in TURNING } -> fail("\"$name\" has characters that turn the direction of the text")
            else -> this
        }

        private fun JsonObject.list(name: String): List<JsonElement> {
            val list = (this[name] ?: return emptyList()) as? JsonArray ?: fail("\"$name\" has to be a list")
            if (list.size > MAX_ITEMS) fail("\"$name\" is too long")
            return list
        }

        private fun JsonObject.objects(name: String): List<JsonObject> =
            list(name).map { it as? JsonObject ?: fail("\"$name\" has to be a list of objects") }

        private fun JsonObject.strings(name: String): List<String> =
            list(name).map { item -> (item as? JsonPrimitive)?.takeIf { it.isString }?.content ?: fail("\"$name\" has to be a list of texts") }
    }
}
