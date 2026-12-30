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

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.ui.components.book.BookmarkSlip
import org.eu.nl.syu.yareader.ui.components.book.NoBookmarks
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderBookmarksScreen(
    bookmarks: List<Bookmark>,
    onBack: () -> Unit,
    onAddBookmark: () -> Unit,
    onOpenBookmark: (Bookmark) -> Unit,
    onEditBookmark: (Bookmark) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit
) {
    // In the order of the book
    val sorted = remember(bookmarks) { bookmarks.sortedBy { it.percent } }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.action_bookmarks), fontFamily = Literata) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close))
                    }
                },
                actions = {
                    TextButton(onClick = onAddBookmark) {
                        Text(stringResource(Res.string.bookmark_add_new))
                    }
                    Spacer(Modifier.besideWindowButtons())
                }
            )
        }
    ) { paddingValues ->
        if (sorted.isEmpty()) {
            NoBookmarks(stringResource(Res.string.bookmarks_empty_message), Modifier.padding(paddingValues))
        } else {
            Box {
                val list = rememberLazyListState()
                LazyColumn(state = list, modifier = Modifier.fillMaxSize(), contentPadding = paddingValues) {
                    items(sorted, key = { it.uniqueKey }) { bookmark ->
                        BookmarkSlip(
                            bookmark = bookmark,
                            onOpen = { onOpenBookmark(bookmark) },
                            modifier = Modifier.animateItem(),
                            onEdit = { onEditBookmark(bookmark) },
                            onDelete = { onDeleteBookmark(bookmark) }
                        )
                    }
                }
                PageScrollbar(list)
            }
        }
    }
}
