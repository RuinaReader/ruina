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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

@Composable
fun RecentBooksScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBook: (BookInfo) -> Unit
) {
    val books by viewModel.recentBooks.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val density = LocalDensity.current

    LaunchedEffect(books, bookCoverManager, density) {
        val manager = bookCoverManager ?: return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.RECENT_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            books,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    if (isLoading && books.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(books) { book ->
                RecentBookItem(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    tapAction = tapAction,
                    onOpenBook = { onOpenBook(book) },
                    onOpenBookInfo = { onOpenBookInfo(book) },
                    onRemoveBookFromRecent = { onRemoveBookFromRecent(book) },
                    onDeleteBook = { onDeleteBook(book) }
                )
            }
        }
    }
}

@Composable
fun RecentBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: () -> Unit,
    onOpenBookInfo: () -> Unit,
    onRemoveBookFromRecent: () -> Unit,
    onDeleteBook: () -> Unit
) {
    var showRemoveDialog by remember { mutableStateOf(false) }

    if (showRemoveDialog) {
        AlertDialog(
            onDismissRequest = { showRemoveDialog = false },
            title = { Text(text = stringResource(R.string.remove_book)) },
            text = { Text(text = stringResource(R.string.remove_book_from_recents_or_delete_it_)) },
            confirmButton = {
                TextButton(onClick = {
                    showRemoveDialog = false
                    onDeleteBook()
                }) {
                    Text(stringResource(R.string.delete_book))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRemoveDialog = false
                    onRemoveBookFromRecent()
                }) {
                    Text(stringResource(R.string.remove_from_recents))
                }
            }
        )
    }

    LibraryBookItem(
        book = book,
        bookCoverManager = bookCoverManager,
        coverHeight = LibraryUiDefaults.RECENT_COVER_HEIGHT,
        isSelectionMode = false,
        selected = false,
        onClick = {
            when (tapAction) {
                LibraryBookTapAction.OpenBook -> onOpenBook()
                LibraryBookTapAction.OpenBookInfo -> onOpenBookInfo()
            }
        },
        onLongClick = { },
        seriesBooks = null
    )
}
