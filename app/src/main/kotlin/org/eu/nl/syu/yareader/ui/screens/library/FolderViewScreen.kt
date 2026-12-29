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

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.MainActivity
import org.eu.nl.syu.yareader.audio.naturalCompare
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** The folders of the device with the books in them, for opening one that isn't in the library. */
@Composable
fun FolderViewScreen(showIncognitoStrip: Boolean = false, onBack: () -> Unit) {
    val context = LocalContext.current
    val storages = remember { StorageEnumerator.storageEntries }
    var hasPermission by remember { mutableStateOf(AndroidUtils.checkStoragePermissions(context)) }
    var path by rememberSaveable { mutableStateOf(storages.firstOrNull()?.path.orEmpty()) }
    val root = storages.map { it.path }.filter { path.startsWith(it) }.maxByOrNull { it.length } ?: path
    val goUp = { path = File(path).parent ?: path }
    BackHandler(enabled = path != root, onBack = goUp)

    key(path) {
        var query by rememberSaveable { mutableStateOf("") }
        val files by produceState<List<File>?>(null, path, hasPermission) { value = withContext(Dispatchers.IO) { listBooks(File(path)) } }
        val shown = files.orEmpty().filter { it.name.contains(query.trim(), ignoreCase = true) }
        ChapterScreen(
            title = if (path == root) stringResource(Res.string.tab_browse) else File(path).name,
            subtitle = if (path == root) stringResource(Res.string.browse_hint) else File(path).parent,
            onBack = { if (path == root) onBack() else goUp() },
            showIncognitoStrip = showIncognitoStrip
        ) {
            if (!hasPermission) {
                item { AskForPermission(onChanged = { hasPermission = AndroidUtils.checkStoragePermissions(context) }) }
                return@ChapterScreen
            }
            if (storages.size > 1) {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = CHAPTER_MARGIN),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        storages.forEach { storage ->
                            FilterChip(selected = storage.path == root, onClick = { path = storage.path }, label = { Text(storage.label) })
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
                        text = stringResource(Res.string.browse_empty),
                        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            items(shown, key = { it.path }, contentType = { "file" }) { file ->
                FileRow(file, isFolder = remember(file) { file.isDirectory }) { isFolder ->
                    if (isFolder) path = file.path else openBook(context, file)
                }
            }
        }
    }
}

/** Folders first, then the books; other files are left out. */
private fun listBooks(folder: File): List<File> = folder.listFiles().orEmpty()
    .filter { !it.isHidden && (it.isDirectory || DocumentFormat.byExtension(it.name) != null) }
    .sortedWith(compareByDescending<File> { it.isDirectory }.then { a, b -> naturalCompare(a.name, b.name) })

private fun openBook(context: Context, file: File) {
    context.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.fromFile(file), context, MainActivity::class.java).setPackage(context.packageName)
    )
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
private fun AskForPermission(onChanged: () -> Unit) {
    val context = LocalContext.current
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { onChanged() }
    val allFiles = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { onChanged() }
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text(
            text = stringResource(Res.string.for_this_to_work_you_must_grant_permission_to_access_external_storage),
            style = MaterialTheme.typography.bodyLarge
        )
        Button(
            onClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        val address = Uri.parse("package:${context.packageName}")
                        allFiles.launch(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, address))
                    } catch (_: ActivityNotFoundException) {
                        allFiles.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                } else {
                    storage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            shape = MaterialTheme.shapes.small
        ) { Text(stringResource(Res.string.request_permissions), style = MaterialTheme.typography.titleMedium) }
    }
}
