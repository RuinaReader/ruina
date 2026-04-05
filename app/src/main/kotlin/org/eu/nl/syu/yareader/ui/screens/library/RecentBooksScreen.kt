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
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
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
    var menuExpanded by remember { mutableStateOf(false) }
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

    Box(modifier = Modifier.fillMaxWidth()) {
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
            onLongClick = { menuExpanded = true }
        )

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_open_book)) },
                onClick = {
                    menuExpanded = false
                    onOpenBook()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.book_info)) },
                onClick = {
                    menuExpanded = false
                    onOpenBookInfo()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_book)) },
                onClick = {
                    menuExpanded = false
                    showRemoveDialog = true
                }
            )
        }
    }
}
