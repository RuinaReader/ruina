package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book

@Composable
fun RecentBooksScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onBookClick: (BookInfo) -> Unit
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
                    onClick = { onBookClick(book) }
                )
            }
        }
    }
}

@Composable
fun RecentBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BookCover(
            book = book,
            bookCoverManager = bookCoverManager,
            modifier = Modifier.size(60.dp, 90.dp)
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
}

@Composable
fun BookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    modifier: Modifier = Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    
    LaunchedEffect(book.id, bookCoverManager) {
        if (bookCoverManager != null) {
            bookCoverManager.getBookCoverDrawable(
                book,
                120, // maxWidth
                180, // maxHeight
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
