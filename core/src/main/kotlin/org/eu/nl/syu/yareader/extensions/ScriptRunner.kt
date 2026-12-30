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

import kotlinx.serialization.json.JsonPrimitive

/**
 * The place where one script runs, shut in: a WebView on Android, a process of its own on the desktop. It only passes on what
 * the script says; [SandboxedExtensionScript] decides what comes of it. The functions are called on the main queue, and so are
 * the callbacks, never while one of these functions runs.
 */
interface ScriptRunner {
    /** Set at once when the script tries to get out: nothing it says is answered any more. Read on any thread. */
    val isLeaving: Boolean

    /**
     * Runs runtime.js and then the script, once, after [Listener.onReady].
     *
     * @param onResult gets the mistake of the script, an empty text if it has none, or null if scripts can't run here
     */
    fun load(runtime: String, config: String, script: String, onResult: (String?) -> Unit)

    /** @param onResult gets the value as JSON, or null if there is none */
    fun evaluate(code: String, onResult: ((String?) -> Unit)?)

    /**
     * After this, no callback comes any more. It is called only once.
     *
     * @param isHanging whether the script may be in an endless loop
     */
    fun end(isHanging: Boolean)

    /** Called on the main queue, except for [bridge]. */
    interface Listener {
        val bridge: Bridge

        /** Whether the script reads or writes a book now. */
        val isWorkingOnBook: Boolean

        fun onReady()

        /** An error that nobody has caught, for the log. */
        fun onProblem(text: String)

        /** The runner has ended by itself. @param isFinal whether the script must not be started again */
        fun onLost(reason: ExtensionScriptException, isFinal: Boolean = false)
    }

    /** What the script can call. It waits for the answers. The runner calls these on a thread of its own, one after the other. */
    interface Bridge {
        /** @return what is wrong, or an empty text */
        fun send(name: String, first: String, second: String): String

        /** For all with bytes, see [ExtensionDataCalls]. */
        fun data(name: String, options: String, data: String): String

        /** For all that takes long, see [ExtensionTasks]. @return what is wrong, or an empty text */
        fun start(name: String, options: String, data: String): String
    }

    fun interface Factory {
        /** @throws ExtensionScriptException if there is nothing here that can run scripts */
        fun start(extensionId: String, listener: Listener): ScriptRunner
    }

    companion object {
        /** A text as it is written in JavaScript. JSON allows two line ends in texts that old JavaScript doesn't. */
        fun quote(text: String): String =
            JsonPrimitive(text).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    }
}
