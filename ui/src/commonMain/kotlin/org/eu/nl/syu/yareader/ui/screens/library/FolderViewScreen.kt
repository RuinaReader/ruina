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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.audio.naturalCompare
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.platform.StorageAccess
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.platform.rememberStorageAccess
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** The folders of a device, and what happens to a book in one of them. */
interface DeviceFolders {
    /** Where one can begin. The first one is shown first. */
    val roots: List<Root>

    fun open(book: File)

    class Root(val name: String, val path: String)
}

/** The folders of the device with the books in them, for opening one that isn't in the library. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun FolderViewScreen(folders: DeviceFolders, showIncognitoStrip: Boolean = false, onBack: () -> Unit) {
    val roots = remember { folders.roots }
    var answers by remember { mutableIntStateOf(0) }
    val access = rememberStorageAccess { answers++ }
    val hasPermission = remember(answers) { access.isGranted }
    var root by rememberSaveable { mutableStateOf(roots.firstOrNull()?.path.orEmpty()) }
    var path by rememberSaveable { mutableStateOf(root) }
    val goUp = { path = File(path).parent ?: path }
    BackHandler(enabled = path != root, onBack = goUp)

    key(path) {
        var query by rememberSaveable { mutableStateOf("") }
        val contents by produceState<Contents?>(null, path, hasPermission) { value = withContext(Dispatchers.IO) { listBooks(File(path)) } }
        val files = contents?.files
        val shown = files.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
        ChapterScreen(
            title = if (path == root) stringResource(Res.string.tab_browse) else File(path).name,
            subtitle = if (path == root) stringResource(if (hasMouse) Res.string.browse_hint_mouse else Res.string.browse_hint) else File(path).parent,
            onBack = { if (path == root) onBack() else goUp() },
            showIncognitoStrip = showIncognitoStrip
        ) {
            if (!hasPermission) {
                item { AskForPermission(access) }
                return@ChapterScreen
            }
            if (roots.size > 1) {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CHAPTER_MARGIN),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        roots.forEach { place ->
                            FilterChip(
                                selected = place.path == root,
                                onClick = {
                                    root = place.path
                                    path = place.path
                                },
                                label = { Text(place.name) }
                            )
                        }
                    }
                }
            }
            if (files.orEmpty().size > 12) {
                item(key = "search") {
                    SearchField(query, stringResource(Res.string.action_search), { query = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
            if (files != null && shown.isEmpty()) {
                item {
                    Text(
                        text = stringResource(if (contents?.isReadable == false && hasMouse) Res.string.browse_closed else Res.string.browse_empty),
                        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(shown, key = { it.path }, contentType = { "file" }) { file ->
                FileRow(file, isFolder = remember(file) { file.isDirectory }) { isFolder ->
                    if (isFolder) path = file.path else folders.open(file)
                }
            }
        }
    }
}

private class Contents(val files: List<File>, val isReadable: Boolean)

/** Folders first, then the books; other files are left out. */
private fun listBooks(folder: File): Contents {
    val files = folder.listFiles()
    val shown = files.orEmpty()
        .filter { !it.isHidden && (it.isDirectory || DocumentFormat.byExtension(it.name) != null) }
        .sortedWith(compareByDescending<File> { it.isDirectory }.then { a, b -> naturalCompare(a.name, b.name) })
    return Contents(shown, isReadable = files != null)
}

@Composable
private fun FileRow(file: File, isFolder: Boolean, onOpen: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(isFolder) }
            .heightIn(min = 56.dp)
            .padding(horizontal = CHAPTER_MARGIN, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (isFolder) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = if (isFolder) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
        )
        Text(
            text = file.name,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = if (isFolder) null else Literata,
            fontWeight = if (isFolder) FontWeight.Normal else FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AskForPermission(access: StorageAccess) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            text = stringResource(Res.string.for_this_to_work_you_must_grant_permission_to_access_external_storage),
            style = MaterialTheme.typography.bodyLarge
        )
        Button(onClick = access::request, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = MaterialTheme.shapes.small) {
            Text(stringResource(Res.string.request_permissions), style = MaterialTheme.typography.titleMedium)
        }
    }
}
