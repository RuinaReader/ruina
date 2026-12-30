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
@file:Suppress("FunctionName")

package org.eu.nl.syu.yareader.desktop.window

import java.io.File
import java.net.URI
import java.util.UUID
import javax.swing.JFileChooser
import javax.swing.JOptionPane
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers.Choice
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.exceptions.DBusException
import org.freedesktop.dbus.exceptions.DBusExecutionException
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

/**
 * The file dialogs of the user's desktop, through its portal. Where there is none, the plain ones of Java.
 *
 * @param window tells the number of the window that the dialog belongs to, null if it isn't known
 */
class PortalPickers(private val window: () -> Long?) : DesktopPickers {

    override suspend fun pick(what: Choice): List<String> =
        ask(titleOf(what)) { parent, title, token -> OpenFile(parent, title, optionsFor(what, token)) } ?: withContext(Dispatchers.Main) { askJava(what) }

    override suspend fun save(name: String): String? {
        val options = mapOf("current_name" to Variant(name))
        val answer = ask(textOf(Res.string.pick_destination)) { parent, title, token -> SaveFile(parent, title, options + ("handle_token" to Variant(token))) }
        return if (answer != null) answer.firstOrNull() else withContext(Dispatchers.Main) { askJavaWhereToSave(name) }
    }

    /** @return null if there is no portal that could be asked */
    private suspend fun ask(title: String, question: PortalFileChooser.(parent: String, title: String, token: String) -> Unit): List<String>? =
        withContext(Dispatchers.IO) {
            try {
                askPortal(title, question)
            } catch (e: DBusException) {
                log.warn("there is no portal for files", e)
                null
            } catch (e: DBusExecutionException) {
                log.warn("the portal for files doesn't work", e)
                null
            }
        }

    private suspend fun askPortal(title: String, question: PortalFileChooser.(parent: String, title: String, token: String) -> Unit): List<String>? {
        val address = System.getenv("DBUS_SESSION_BUS_ADDRESS") ?: return null
        DBusConnectionBuilder.forAddress(address).withShared(false).build().use { bus ->
            val token = "ruina" + UUID.randomUUID().toString().replace("-", "")
            // Known before the question is asked, so that no answer is missed
            val request = "/org/freedesktop/portal/desktop/request/${bus.uniqueName.removePrefix(":").replace('.', '_')}/$token"
            val answer = CompletableDeferred<List<String>>()
            bus.addSigHandler(PortalRequest.Response::class.java) { if (it.path == request) answer.complete(it.files) }
            val portal = bus.getRemoteObject("org.freedesktop.portal.Desktop", "/org/freedesktop/portal/desktop", PortalFileChooser::class.java)
            portal.question(window()?.let { "x11:%x".format(it) }.orEmpty(), title, token)
            return answer.await()
        }
    }

    private fun optionsFor(what: Choice, token: String): Map<String, Variant<*>> = buildMap {
        put("handle_token", Variant(token))
        put("directory", Variant(what == Choice.FOLDER))
        put("multiple", Variant(what == Choice.BOOKS))
        val patterns = patternsFor(what).ifEmpty { return@buildMap }
        // Desktops look at the letters as they are
        val rules = patterns.flatMap { listOf("*.$it", "*.${it.uppercase()}") }.map { PortalRule(UInt32(0), it) }
        put("filters", Variant(listOf(PortalFilter(titleOf(what), rules), PortalFilter("*", listOf(PortalRule(UInt32(0), "*")))), "a(sa(us))"))
    }

    private fun askJava(what: Choice): List<String> {
        val chooser = JFileChooser().apply {
            dialogTitle = titleOf(what)
            isMultiSelectionEnabled = what == Choice.BOOKS
            if (what == Choice.FOLDER) fileSelectionMode = JFileChooser.DIRECTORIES_ONLY
            else if (what != Choice.ANY) fileFilter = FileNameExtensionFilter(titleOf(what), *patternsFor(what).map { it.substringAfterLast('.') }.distinct().toTypedArray())
        }
        if (chooser.showOpenDialog(null) != JFileChooser.APPROVE_OPTION) return emptyList()
        return (if (what == Choice.BOOKS) chooser.selectedFiles.toList() else listOf(chooser.selectedFile)).map(File::getPath)
    }

    private fun askJavaWhereToSave(name: String): String? {
        val chooser = JFileChooser().apply {
            dialogTitle = textOf(Res.string.pick_destination)
            selectedFile = File(currentDirectory, name)
        }
        if (chooser.showSaveDialog(null) != JFileChooser.APPROVE_OPTION) return null
        val file = chooser.selectedFile
        // This dialog doesn't ask by itself, as those of desktops do
        val mayReplace = !file.exists() ||
            JOptionPane.showConfirmDialog(null, textOf(Res.string.replace_file, file.name), chooser.dialogTitle, JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION
        return file.path.takeIf { mayReplace }
    }

    private fun titleOf(what: Choice) = textOf(
        when (what) {
            Choice.FOLDER -> Res.string.pick_folder
            Choice.PICTURE -> Res.string.pick_picture
            Choice.BOOKS -> Res.string.pick_books
            Choice.BACKUP -> Res.string.pick_backup
            Choice.PRONUNCIATIONS -> Res.string.pick_pronunciations
            Choice.EXTENSION -> Res.string.extensions_install_from_file_summary
            Choice.ANY -> Res.string.pick_file
        }
    )

    private fun patternsFor(what: Choice): List<String> = when (what) {
        Choice.FOLDER, Choice.ANY -> emptyList()
        Choice.PICTURE -> listOf("jpg", "jpeg", "png", "webp", "gif", "bmp")
        Choice.PRONUNCIATIONS -> listOf("txt", "json", "dic", "map")
        Choice.BOOKS -> DocumentFormat.entries.flatMap { it.extensions.toList() }.map { it.removePrefix(".") }.distinct()
        Choice.BACKUP -> listOf("json.gz", "json")
        Choice.EXTENSION -> listOf("yarx")
    }

    private companion object {
        val log = SRLog.create("pickers")
    }
}

/** What the portal of the desktop offers. Public, because the library uses it by reflection. */
@DBusInterfaceName("org.freedesktop.portal.FileChooser")
interface PortalFileChooser : DBusInterface {
    fun OpenFile(parent: String, title: String, options: Map<String, @JvmSuppressWildcards Variant<*>>): DBusPath
    fun SaveFile(parent: String, title: String, options: Map<String, @JvmSuppressWildcards Variant<*>>): DBusPath
}

@DBusInterfaceName("org.freedesktop.portal.Request")
interface PortalRequest : DBusInterface {
    class Response(path: String, status: UInt32, results: Map<String, @JvmSuppressWildcards Variant<*>>) : DBusSignal(path, status, results) {
        /** None if the user has changed their mind. */
        val files: List<String> = (results["uris"]?.value as? List<*>).orEmpty().mapNotNull { address ->
            URI(address.toString()).takeIf { it.scheme == "file" }?.path
        }
    }
}

class PortalFilter(@JvmField @field:Position(0) val name: String, @JvmField @field:Position(1) val rules: List<PortalRule>) : Struct()

/** @property kind 0 for a pattern of names */
class PortalRule(@JvmField @field:Position(0) val kind: UInt32, @JvmField @field:Position(1) val pattern: String) : Struct()
