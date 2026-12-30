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

package org.eu.nl.syu.yareader.desktop.extensions

import java.io.File
import java.nio.file.Files
import javax.net.ssl.SSLSocket
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.desktop.platform.createPrivateFolder
import org.eu.nl.syu.yareader.desktop.window.DesktopActions
import org.eu.nl.syu.yareader.extensions.ExtensionEngineMissingException
import org.eu.nl.syu.yareader.extensions.ExtensionPlatform
import org.eu.nl.syu.yareader.extensions.ExtensionScriptException
import org.eu.nl.syu.yareader.extensions.ExtensionStore
import org.eu.nl.syu.yareader.extensions.TlsHandshake
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

class DesktopExtensionStore private constructor(folders: XdgFolders, chosenFiles: File) :
    ExtensionStore(File(folders.data, "extensions"), chosenFiles, JsonFileStore.open(File(folders.state, "extensions.json"))) {

    /** What was chosen for them may be secret, such as a key. Only the user may look into the folder. */
    constructor(folders: XdgFolders) : this(folders, File(folders.state, "extension-files").also(::createPrivateFolder))

    private val settings = File(folders.state, "extension-settings")

    private fun fileOf(id: String) = File(settings, "$id.json")

    override fun values(id: String): KeyValueStore = JsonFileStore.open(fileOf(id))

    override fun removeValues(id: String) {
        Files.deleteIfExists(fileOf(id).toPath())
    }
}

/** Java checks the name itself during the handshake if it is told to. Its verifier for the time after it says no to everything. */
internal object NamedHandshake : TlsHandshake {
    override fun shake(socket: SSLSocket, host: String) {
        socket.sslParameters = socket.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        socket.startHandshake()
    }
}

class DesktopExtensionPlatform(override val runners: ScriptHosts, private val showMessage: (String) -> Unit) : ExtensionPlatform {
    override val tls: TlsHandshake = NamedHandshake
    override val failureTitle get() = textOf(Res.string.extension_action_failed)

    override fun describe(error: ExtensionScriptException) =
        if (error is ExtensionEngineMissingException) textOf(Res.string.extension_error_no_sandbox) else error.message.orEmpty()

    override fun showToast(text: String) = showMessage(text)

    override fun copy(label: String?, text: String, isByUser: Boolean) {
        if (DesktopActions.current.copy(text) && isByUser) showMessage(textOf(Res.string.extension_text_copied))
    }

    /** Linux has no list of programs that take a text, but all take it from the clipboard. */
    override fun share(text: String) {
        if (DesktopActions.current.copy(text)) showMessage(textOf(Res.string.extension_shared_by_copy))
    }

    override fun openLink(url: String) {
        if (!DesktopActions.current.browse(url)) showMessage(textOf(Res.string.extension_no_app))
    }
}
