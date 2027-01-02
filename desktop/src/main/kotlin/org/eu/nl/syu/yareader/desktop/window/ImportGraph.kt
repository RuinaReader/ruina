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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.desktop.library.LibraryImports
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers.Choice
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.copy_fonts
import org.eu.nl.syu.yareader.ui.resources.copy_process
import org.eu.nl.syu.yareader.ui.resources.indexing_process
import org.eu.nl.syu.yareader.ui.resources.sync_folder
import org.eu.nl.syu.yareader.ui.screens.importexport.ImportChoices
import org.eu.nl.syu.yareader.ui.screens.importexport.ImportProgressScreen
import org.eu.nl.syu.yareader.ui.screens.library.DeviceFolders
import org.eu.nl.syu.yareader.ui.screens.library.FolderViewScreen
import org.jetbrains.compose.resources.StringResource

private class Import(val title: StringResource, val start: () -> Unit)

/** Where books come from. */
fun NavGraphBuilder.importGraph(app: AppScreens, imports: LibraryImports, folders: DeviceFolders) {
    composable(LibraryRoutes.Browse) { FolderViewScreen(folders, app.hasStatusStrip, onBack = app::back) }

    composable(LibraryRoutes.Import) {
        val scope = rememberCoroutineScope()
        // record-start.sh has to see the page of an import, so that Java prepares it
        val isRecording = System.getProperty("ruina.recording") != null
        var running by remember { mutableStateOf(if (isRecording) Import(Res.string.sync_folder) { imports.searchLibrary() } else null) }
        val counts by produceState(0 to 0, running) { value = withContext(Dispatchers.IO) { imports.countOwn() } }

        fun pick(what: Choice, title: StringResource, use: suspend (List<File>) -> (() -> Unit)?) {
            scope.launch {
                val picked = DesktopPickers.current.pick(what).ifEmpty { return@launch }
                use(picked.map(::File))?.let { running = Import(title, it) }
            }
        }

        val now = running
        if (now != null) {
            ImportProgressScreen(
                progress = imports.progress,
                task = now.title,
                onStart = now.start,
                showIncognitoStrip = app.hasStatusStrip,
                onBack = app::back,
                onClose = {
                    running = null
                    app.library.requestLibraryRefresh()
                }
            )
        } else {
            ImportChoices(
                folderName = app.window.libraryFolderName,
                isPermissionGranted = true,
                isAutoImportEnabled = app.settings.getBool(PropNames.App.SYNC_AUTO_IMPORT, true),
                onAutoImportChanged = {
                    app.main.updateSetting(PropNames.App.SYNC_AUTO_IMPORT, if (it) "1" else "0")
                    imports.watch()
                },
                onRequestPermission = {},
                onSelectFolder = {
                    pick(Choice.FOLDER, Res.string.sync_folder) { folders ->
                        if (app.window.chooseLibraryFolder(folders.first().path)) ({ imports.searchLibrary() }) else null
                    }
                },
                onSync = { running = Import(Res.string.sync_folder) { imports.searchLibrary() } },
                onForceImport = { running = Import(Res.string.sync_folder) { imports.searchLibrary(isForced = true) } },
                booksFound = counts.first,
                onCopyFolder = { pick(Choice.FOLDER, Res.string.copy_process) { { imports.copyFolder(it.first()) } } },
                onCopyFiles = { pick(Choice.BOOKS, Res.string.copy_process) { { imports.copyFiles(it) } } },
                onLinkFolder = { pick(Choice.FOLDER, Res.string.indexing_process) { { imports.linkFolder(it.first()) } } },
                fontsFound = counts.second,
                onImportFonts = { pick(Choice.FOLDER, Res.string.copy_fonts) { { imports.importFonts(it.first()) } } },
                onBack = app::back,
                showIncognitoStrip = app.hasStatusStrip
            )
        }
    }
}
