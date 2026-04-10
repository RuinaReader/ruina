/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SdCard
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DividerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.core.Utils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderViewScreen(
    activity: FragmentActivity,
    bookCoverManager: BookCoverManager?,
    showIncognitoStrip: Boolean = false,
) {
    val context = LocalContext.current
    val lazyListState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }
    var hasStoragePermission by remember { mutableStateOf(Utils.checkStoragePermissions(context)) }

    val requestStorageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        hasStoragePermission = Utils.checkStoragePermissions(context)
    }
    val requestAllFilesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        hasStoragePermission = Utils.checkStoragePermissions(context)
    }

    var currentPath by rememberSaveable { mutableStateOf(StorageEnumerator.storageEntries.firstOrNull()?.path.orEmpty()) }
    var sortType by rememberSaveable { mutableStateOf(FileSortType.SortByName) }
    var sortDescending by rememberSaveable { mutableStateOf(false) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var showStorageMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val browseViewModel: FolderBrowseViewModel = viewModel()
    val browseState by browseViewModel.state.collectAsState()

    BackHandler(enabled = isSearching) { isSearching = false }

    LaunchedEffect(currentPath, sortType, sortDescending, hasStoragePermission) {
        if (hasStoragePermission && currentPath.isNotEmpty()) {
            browseViewModel.load(
                context = context,
                rootPath = currentPath,
                sortType = sortType,
                sortDescending = sortDescending,
                query = searchQuery.text
            )
        }
    }

    LaunchedEffect(searchQuery.text, isSearching) {
        if (isSearching) {
            browseViewModel.load(
                context = context,
                rootPath = currentPath,
                sortType = sortType,
                sortDescending = sortDescending,
                query = searchQuery.text
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = lazyListState,
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Column(modifier = Modifier.background(MaterialTheme.colorScheme.background)) {
                    if (!hasStoragePermission) {
                        TextButton(
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    try {
                                        requestAllFilesLauncher.launch(
                                            Intent(
                                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                Uri.parse("package:${context.packageName}")
                                            )
                                        )
                                    } catch (_: ActivityNotFoundException) {
                                        requestAllFilesLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                    }
                                } else {
                                    requestStorageLauncher.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE, android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
                                }
                                hasStoragePermission = Utils.checkStoragePermissions(context)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(stringResource(R.string.request_permissions), color = MaterialTheme.colorScheme.error)
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    ) {
                        IconButton(onClick = { isSearching = true }) {
                            Icon(Icons.Rounded.Search, contentDescription = null)
                        }
                        if (isSearching) {
                            TextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                placeholder = { Text(stringResource(R.string.action_search)) },
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                ),
                                modifier = Modifier.fillMaxWidth().focusRequester(focusRequester)
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Icon(painterResource(R.drawable.ic_action_select_storage_device), contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(stringResource(R.string.select_folder))
                            }
                        }
                        IconButton(onClick = { showStorageMenu = true }) { Icon(Icons.Rounded.SdCard, contentDescription = null) }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 8.dp)) {
                        TextButton(onClick = { showSortMenu = true }) { Text(stringResource(R.string.sort_by_name_asc)) }
                        Spacer(Modifier.weight(1f))
                        Text(text = stringResource(R.string._n_items, browseState.items.size), color = MaterialTheme.colorScheme.secondary)
                    }
                }
            }

            if (showStorageMenu) {
                item {
                    androidx.compose.material3.DropdownMenu(expanded = true, onDismissRequest = { showStorageMenu = false }) {
                        StorageEnumerator.storageEntries.forEach { entry ->
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text(entry.label) },
                                onClick = {
                                    currentPath = entry.path
                                    showStorageMenu = false
                                }
                            )
                        }
                    }
                }
            }

            if (showSortMenu) {
                item {
                    androidx.compose.material3.DropdownMenu(expanded = true, onDismissRequest = { showSortMenu = false }) {
                        androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_name_asc)) }, onClick = { sortType = FileSortType.SortByName; sortDescending = false; showSortMenu = false })
                        androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_name_desc)) }, onClick = { sortType = FileSortType.SortByName; sortDescending = true; showSortMenu = false })
                        androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_type_asc)) }, onClick = { sortType = FileSortType.SortByType; sortDescending = false; showSortMenu = false })
                        androidx.compose.material3.DropdownMenuItem(text = { Text(stringResource(R.string.sort_by_type_desc)) }, onClick = { sortType = FileSortType.SortByType; sortDescending = true; showSortMenu = false })
                    }
                }
            }

            if (browseState.parentPath != null) {
                item {
                    BrowseFolderRow(
                        title = stringResource(R.string.back),
                        subtitle = browseState.parentPath.orEmpty(),
                        onClick = { currentPath = browseState.parentPath.orEmpty() }
                    )
                }
            }

            itemsIndexed(browseState.items, key = { _, item -> item.key }) { _, item ->
                if (item.isDirectory) {
                    BrowseFolderRow(
                        title = item.displayName,
                        subtitle = item.subtitle,
                        onClick = { currentPath = item.path }
                    )
                } else {
                    BrowseFileRow(item = item, onClick = {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.fromFile(File(item.path)), context, org.eu.nl.syu.yareader.StartupActivity::class.java).apply {
                                setPackage(context.packageName)
                            }
                        )
                    })
                }
                HorizontalDivider(thickness = DividerDefaults.Thickness)
            }
        }

        TopAppBar(
            title = {
                Column {
                    Text(browseState.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (!browseState.subtitle.isNullOrBlank()) {
                        Text(browseState.subtitle!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = {
                    if (isSearching) {
                        isSearching = false
                        searchQuery = TextFieldValue()
                    } else {
                        currentPath = browseState.parentPath ?: currentPath
                    }
                }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                }
            }
            , modifier = Modifier.statusBarPaddingIfHidden(showIncognitoStrip)
        )
    }
}

enum class FileSortType { SortByName, SortByType, SortBySize, SortByDate }

data class BrowseItem(
    val key: String,
    val path: String,
    val displayName: String,
    val subtitle: String? = null,
    val isDirectory: Boolean,
    val size: Long = 0L,
    val modified: Long = 0L
)

data class BrowseState(
    val title: String = "",
    val subtitle: String? = null,
    val parentPath: String? = null,
    val items: List<BrowseItem> = emptyList()
)

class FolderBrowseViewModel : androidx.lifecycle.ViewModel() {
    private val _state = kotlinx.coroutines.flow.MutableStateFlow(BrowseState())
    val state: StateFlow<BrowseState> = _state.asStateFlow()

    fun load(context: android.content.Context, rootPath: String, sortType: FileSortType, sortDescending: Boolean, query: String) {
        BackgroundThread.postBackground {
            val root = java.io.File(rootPath)
            val children = root.listFiles()?.map { file ->
                BrowseItem(
                    key = file.absolutePath,
                    path = file.absolutePath,
                    displayName = file.name,
                    subtitle = if (file.isDirectory) context.getString(R.string._dir_) else null,
                    isDirectory = file.isDirectory,
                    size = file.length(),
                    modified = file.lastModified()
                )
            }.orEmpty().filter {
                query.isBlank() || it.displayName.contains(query, ignoreCase = true)
            }.sortedWith(compareBy<BrowseItem> { !it.isDirectory }
                .thenBy { when (sortType) {
                    FileSortType.SortByName -> it.displayName.lowercase()
                    FileSortType.SortByType -> java.io.File(it.displayName).extension.lowercase()
                    FileSortType.SortBySize -> it.size.toString()
                    FileSortType.SortByDate -> it.modified.toString()
                } })

            val items = if (sortDescending) children.asReversed() else children
            _state.value = BrowseState(
                title = root.name.ifBlank { rootPath },
                subtitle = root.parent,
                parentPath = root.parent,
                items = items
            )
        }
    }
}

@Composable
private fun BrowseFolderRow(title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.AutoMirrored.Rounded.List, contentDescription = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = MaterialTheme.colorScheme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

@Composable
private fun BrowseFileRow(item: BrowseItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Rounded.MoreVert, contentDescription = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(item.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.path, color = MaterialTheme.colorScheme.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
