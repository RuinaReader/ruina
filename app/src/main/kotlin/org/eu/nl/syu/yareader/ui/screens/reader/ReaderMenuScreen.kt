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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.BookmarkAdd
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TextFormat
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.ui.components.ExtensionActionButton
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.ui.components.book.ChapterMark
import org.eu.nl.syu.yareader.ui.components.book.PageScrubber
import org.eu.nl.syu.yareader.ui.components.rememberExtensionActions

private class ReaderMenuAction(val name: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * The menu of the reader: where you are in the book, the four things that are done most, and the
 * others in a plain list.
 */
@Composable
internal fun ReaderMenuScreen(
    page: Int,
    pageCount: Int,
    chapters: List<ReaderTocItemUi>,
    onGoToPage: (Int) -> Unit,
    onNewBookmark: () -> Unit,
    onBookInfo: () -> Unit,
    onTtsPlay: () -> Unit,
    onToc: () -> Unit,
    onBookmarks: () -> Unit,
    onStyle: () -> Unit,
    onStartSelection: () -> Unit,
    onSearch: () -> Unit,
    onOptions: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenBook: () -> Unit,
    onRecentBooks: () -> Unit,
    onOpenLibrary: () -> Unit,
    onShowTapZones: () -> Unit,
    onSaveAllImages: () -> Unit,
    onExit: () -> Unit,
    onExtensionAction: (ExtensionActionButton) -> Unit
) {
    val context = LocalContext.current
    val incognito = LocalIncognito.current
    val main = listOf(
        ReaderMenuAction(stringResource(R.string.action_toc), Icons.AutoMirrored.Outlined.FormatListBulleted, onToc),
        ReaderMenuAction(stringResource(R.string.reader_text_settings), Icons.Outlined.TextFormat, onStyle),
        ReaderMenuAction(stringResource(R.string.reader_add_bookmark), Icons.Outlined.BookmarkAdd, onNewBookmark),
        ReaderMenuAction(stringResource(R.string.action_read_aloud), Icons.Outlined.RecordVoiceOver, onTtsPlay)
    )
    val others = listOfNotNull(
        listOfNotNull(
            ReaderMenuAction(stringResource(R.string.action_search), Icons.Outlined.Search, onSearch),
            ReaderMenuAction(stringResource(R.string.reader_see_bookmarks), Icons.Outlined.Bookmarks, onBookmarks),
            ReaderMenuAction(stringResource(R.string.action_select_text), Icons.Outlined.SelectAll, onStartSelection),
            ReaderMenuAction(stringResource(R.string.action_toggle_fullscreen), Icons.Outlined.Fullscreen, onToggleFullscreen),
            ReaderMenuAction(stringResource(R.string.save_all_images), Icons.Outlined.PhotoLibrary, onSaveAllImages),
            ReaderMenuAction(stringResource(R.string.action_show_tap_zones), Icons.Outlined.TouchApp, onShowTapZones),
            ReaderMenuAction(stringResource(incognito.action), incognito.icon) { incognito.toggle(context) }.takeIf { incognito.hasEye }
        ),
        listOf(
            ReaderMenuAction(stringResource(R.string.dlg_book_info), Icons.Outlined.Info, onBookInfo),
            ReaderMenuAction(stringResource(R.string.action_recent_books_list), Icons.Outlined.History, onRecentBooks),
            ReaderMenuAction(stringResource(R.string.action_open_book), Icons.Outlined.FolderOpen, onOpenBook),
            ReaderMenuAction(stringResource(R.string.action_open_library), Icons.AutoMirrored.Outlined.LibraryBooks, onOpenLibrary),
            ReaderMenuAction(stringResource(R.string.action_settings), Icons.Outlined.Settings, onOptions),
            ReaderMenuAction(stringResource(R.string.action_exit), Icons.AutoMirrored.Outlined.ExitToApp, onExit)
        ),
        rememberExtensionActions(ExtensionPlace.READER_MENU).takeIf { it.isNotEmpty() }?.map { button ->
            ReaderMenuAction(button.title, Icons.Outlined.Extension) { onExtensionAction(button) }
        }
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp)
    ) {
        if (pageCount > 0) {
            PageScrubber(page = page, pageCount = pageCount, chapters = chapters.asMarks(), onGoToPage = onGoToPage)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp).height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            main.forEach { MainAction(it, Modifier.weight(1f).fillMaxHeight()) }
        }
        others.forEachIndexed { index, group ->
            if (index > 0) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
            group.chunked(2).forEach { pair ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    pair.forEach { OtherAction(it, Modifier.weight(1f)) }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

internal fun List<ReaderTocItemUi>.asMarks(): List<ChapterMark> = map { ChapterMark(it.page, it.title) }

@Composable
private fun MainAction(action: ReaderMenuAction, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(role = Role.Button, onClick = action.onClick)
            .padding(horizontal = 6.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        // From the top, so that the icons stay in one row when only some of the names need two lines
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(
            text = action.name,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun OtherAction(action: ReaderMenuAction, modifier: Modifier) {
    Row(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = action.onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            action.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
