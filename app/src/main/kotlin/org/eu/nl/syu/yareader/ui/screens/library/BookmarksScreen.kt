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

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.book.BookmarkSlip
import org.eu.nl.syu.yareader.ui.components.book.NoBookmarks
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksScreen(
    viewModel: LibraryViewModel,
    bookId: Long? = null,
    showIncognitoStrip: Boolean = false,
    onBack: () -> Unit,
    onOpenBookmark: (LibraryViewModel.BookmarkEntry) -> Unit
) {
    val entries by viewModel.bookmarkEntries.collectAsState()
    val books = remember(entries, bookId) {
        entries.filter { bookId == null || it.bookInfo.id == bookId }
            .groupBy { it.bookInfo.id ?: it.bookInfo.fileInfo.pathNameWA }
            .values.map { ofBook -> ofBook.sortedBy { it.bookmark.percent } }
    }
    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.action_bookmarks), fontFamily = Literata) },
                windowInsets = statusBarTopAppBarWindowInsets(showIncognitoStrip),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.close))
                    }
                }
            )
        }
    ) { paddingValues ->
        if (books.isEmpty()) {
            NoBookmarks(
                message = stringResource(if (bookId == null) Res.string.bookmarks_empty_all_message else Res.string.bookmarks_empty_message),
                modifier = Modifier.padding(paddingValues)
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
                for (ofBook in books) {
                    stickyHeader(contentType = "book") { BookHeading(ofBook.first().bookInfo) }
                    items(ofBook, contentType = { "bookmark" }) { entry ->
                        BookmarkSlip(bookmark = entry.bookmark, onOpen = { onOpenBookmark(entry) })
                    }
                }
            }
        }
    }
}

@Composable
private fun BookHeading(book: BookInfo) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 14.dp)
            .semantics { heading() }
    ) {
        Text(
            text = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(Res.string.untitled),
            style = MaterialTheme.typography.titleLarge,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val author = book.authorsToString(", ").trim()
        if (author.isNotEmpty()) {
            Text(
                text = author,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
