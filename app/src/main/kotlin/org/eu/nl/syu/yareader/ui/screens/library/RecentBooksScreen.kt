package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book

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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        when (tapAction) {
                            LibraryBookTapAction.OpenBook -> onOpenBook()
                            LibraryBookTapAction.OpenBookInfo -> onOpenBookInfo()
                        }
                    },
                    onLongClick = { menuExpanded = true }
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCover(
                book = book,
                bookCoverManager = bookCoverManager,
                coverHeight = LibraryUiDefaults.RECENT_COVER_HEIGHT,
                modifier = Modifier
                    .height(LibraryUiDefaults.RECENT_COVER_HEIGHT)
                    .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title ?: book.fileInfo.fileName ?: "Unknown Title",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )
                Text(
                    text = book.authorsToString(", ") ?: "Unknown Author",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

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

@Composable
fun BookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: androidx.compose.ui.unit.Dp = LibraryUiDefaults.RECENT_COVER_HEIGHT,
    modifier: Modifier = Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    val density = LocalDensity.current
    val (coverWidthPx, coverHeightPx) = remember(density, coverHeight) {
        LibraryUiDefaults.coverRequestSizePx(density, coverHeight)
    }
    
    LaunchedEffect(book.id, bookCoverManager, coverWidthPx, coverHeightPx) {
        if (bookCoverManager != null) {
            bookCoverManager.getBookCoverDrawable(
                book,
                coverWidthPx,
                coverHeightPx,
                object : BookCoverManager.BookCoverDrawableResultCallback {
                    override fun onResult(drawable: android.graphics.drawable.Drawable?) {
                        if (drawable is BitmapDrawable) {
                            bitmap = drawable.bitmap
                        }
                    }
                }
            )
        }
    }

    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant,
        tonalElevation = 2.dp
    ) {
        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } ?: Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            // Placeholder or icon
            Icon(
                imageVector = Icons.Default.Book,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}
