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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpCenter
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

data class ReaderMenuAction(
    val id: String,
    val nameResId: Int,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun ReaderMenuScreen(
    onNewBookmark: () -> Unit,
    onBookInfo: () -> Unit,
    onTtsPlay: () -> Unit,
    onToc: () -> Unit,
    onBookmarks: () -> Unit,
    onShowGoPanel: () -> Unit,
    onStyle: () -> Unit,
    onStartSelection: () -> Unit,
    onSearch: () -> Unit,
    onOptions: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenBook: () -> Unit,
    onRecentBooks: () -> Unit,
    onOpenLibrary: () -> Unit,
    onShowTapZones: () -> Unit,
    onSaveAllImages: () -> Unit = {},
    onAbout: () -> Unit,
    onExit: () -> Unit
) {
    val headerItems = listOf(
        ReaderMenuAction("new_bookmark", R.string.add_bookmark_to_page, Icons.Default.BookmarkAdd, onNewBookmark),
        ReaderMenuAction("search", R.string.action_search, Icons.Default.Search, onSearch),
        ReaderMenuAction("book_info", R.string.dlg_book_info, Icons.Default.Info, onBookInfo)
    )

    val middleItems = listOf(
        ReaderMenuAction("style", R.string.action_style, Icons.Default.Tune, onStyle),
        ReaderMenuAction("tts_play", R.string.action_read_aloud, Icons.Default.Mic, onTtsPlay),
        ReaderMenuAction("toc", R.string.action_toc, Icons.AutoMirrored.Filled.List, onToc),
        ReaderMenuAction("bookmarks", R.string.action_bookmarks, Icons.Default.Bookmark, onBookmarks),
        ReaderMenuAction("go_panel", R.string.action_goto, Icons.Default.CropRotate, onShowGoPanel),
        ReaderMenuAction("select_text", R.string.action_select_text, Icons.Default.SelectAll, onStartSelection),
        ReaderMenuAction("show_tap_zones", R.string.action_show_tap_zones, Icons.Default.TouchApp, onShowTapZones),
        ReaderMenuAction("save_all_images", R.string.save_all_images, Icons.Default.PhotoLibrary, onSaveAllImages),
        ReaderMenuAction("fullscreen", R.string.action_toggle_fullscreen, Icons.Default.Fullscreen, onToggleFullscreen),
        ReaderMenuAction("open_book", R.string.action_open_book, Icons.Default.FolderOpen, onOpenBook),
        ReaderMenuAction("recent_books", R.string.action_recent_books_list, Icons.Default.History, onRecentBooks),
        ReaderMenuAction("about", R.string.dlg_about, Icons.AutoMirrored.Filled.HelpCenter, onAbout)
    )

    val footerItems = listOf(
        ReaderMenuAction("library", R.string.action_open_library, Icons.Default.Home, onOpenLibrary),
        ReaderMenuAction("settings", R.string.action_settings, Icons.Default.Settings, onOptions),
        ReaderMenuAction("exit", R.string.action_exit, Icons.AutoMirrored.Filled.ExitToApp, onExit)
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ReaderMenuRow(items = headerItems)

        ReaderMenuGrid(
            menuItems = middleItems,
            modifier = Modifier.weight(1f)
        )

        ReaderMenuRow(items = footerItems)
    }
}

@Composable
private fun ReaderMenuRow(
    items: List<ReaderMenuAction>
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items.forEach { item ->
            ReaderMenuButton(
                action = item,
                modifier = Modifier
                    .weight(1f)
                    .height(88.dp)
            )
        }
    }
}

@Composable
private fun ReaderMenuGrid(
    menuItems: List<ReaderMenuAction>,
    modifier: Modifier = Modifier
) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(menuItems, key = { it.id }) { item ->
            Box(
                modifier = Modifier
                    .aspectRatio(1f)
            ) {
                ReaderMenuButton(
                    action = item,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun ReaderMenuButton(
    action: ReaderMenuAction,
    modifier: Modifier = Modifier
) {
    val label = stringResource(action.nameResId)
    val isExit = action.id == "exit"
    val containerColor = if (isExit) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val contentColor = if (isExit) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }

    Button(
        onClick = action.onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        shape = RoundedCornerShape(16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = label
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
