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

import org.eu.nl.syu.yareader.models.BookInfo

/** What an action works with. What isn't there is null. */
data class ExtensionActionInput(val place: ExtensionPlace, val text: String? = null, val book: BookInfo? = null)

/** Runs the script of one extension. All functions can be called from any thread. */
interface ExtensionScript {
    /** Starts the script, so that the next call doesn't wait for that. Throws like [runAction]. */
    suspend fun prepare()

    /**
     * Runs an action and waits until its handler is done.
     *
     * @throws ExtensionScriptException if it fails or takes too long.
     */
    suspend fun runAction(actionId: String, input: ExtensionActionInput)

    /** Lets the extension change [text] before it is read aloud. Throws like [runAction]. */
    suspend fun changeSpeech(text: String): String

    /**
     * Lets the extension write a decrypted copy of [book]. Throws like [runAction].
     *
     * @param encryption the name of the encryption, as the app has it.
     * @param info what the library knows about the book, or null.
     */
    suspend fun decrypt(encryption: String, book: ExtensionBookFile, info: BookInfo?): ExtensionDecryptAnswer

    /**
     * Lets the extension get the book that a ticket is for, and write it to [ticket]. Throws like [runAction].
     *
     * @param kind the name of the kind of ticket, as the app has it.
     */
    suspend fun fulfill(kind: String, ticket: ExtensionBookFile): ExtensionFulfillAnswer

    /** Ends the script. It can't be used after that. */
    fun close()
}

/** How a script says that its work on a book has ended. */
enum class ExtensionDecryptAnswer(val key: String) {
    DONE("done"),

    /** The book isn't for this extension. */
    NOT_HANDLED("notHandled"),
    MISSING_KEY("missingKey"),
    WRONG_KEY("wrongKey"),
    DAMAGED("damaged"),
    UNSUPPORTED("unsupported")
}

/** How a script says that its work on a ticket has ended. */
enum class ExtensionFulfillAnswer(val key: String) {
    DONE("done"),

    /** The ticket isn't for this extension. */
    NOT_HANDLED("notHandled"),
    MISSING_KEY("missingKey"),
    WRONG_KEY("wrongKey"),
    DAMAGED("damaged"),
    UNSUPPORTED("unsupported"),
    EXPIRED("expired"),
    NETWORK("network")
}

/** A script that failed. The message comes from the script or is about it, so it isn't translated. */
open class ExtensionScriptException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A script that was ended for a reason that may lie elsewhere: on Android all scripts share one process of WebView. */
class ExtensionScriptLostException : ExtensionScriptException("the system has ended the script")

/** There is nothing on this device that can run scripts. */
class ExtensionEngineMissingException(cause: Throwable? = null) : ExtensionScriptException("there is nothing that can run scripts", cause)

/** What a script asks of the app. The functions are called on the main thread, except for [readFile]. */
interface ExtensionHost {
    /** The values of all settings of the extension, by key. */
    fun settings(): Map<String, String>

    /** @return whether the setting exists and can have the value. */
    fun setSetting(key: String, value: String): Boolean

    /** What the script has stored for itself, a JSON object as text. */
    fun loadStorage(): String
    fun saveStorage(json: String)

    /**
     * What is in the file that the user has chosen for a setting, or null if there is none.
     * This is called on a thread of the runner.
     */
    fun readFile(key: String): ByteArray?

    fun showToast(text: String)
    fun showText(title: String, text: String)
    fun copy(text: String)
    fun share(text: String)
    fun openLink(url: String)
}
