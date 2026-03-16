package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BookInfo
import org.eu.nl.syu.yareader.R

@Composable
internal fun LibraryBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    isSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LibraryBookCover(
                book = book,
                bookCoverManager = bookCoverManager,
                coverHeight = coverHeight,
                modifier = Modifier
                    .height(coverHeight)
                    .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val authorsText = book.authorsToString(", ").trim()

                Text(
                    text = book.title ?: book.fileInfo.fileName ?: "Unknown Title",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2
                )
                if (authorsText.isNotEmpty()) {
                    Text(
                        text = authorsText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                LibraryBookMetaInfo(book = book)
            }
            if (isSelectionMode) {
                Spacer(modifier = Modifier.width(8.dp))
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
        }
    }
}

@Composable
internal fun LibraryBookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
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
        tonalElevation = 1.dp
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
            Icon(
                imageVector = Icons.Default.Book,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        }
    }
}

@Composable
private fun LibraryBookMetaInfo(book: BookInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val percent = book.lastPosition?.percent
        if (percent != null) {
            val progress = (percent / 100f).roundToInt().coerceIn(0, 100)
            LibraryBookProgress(progress = progress)
        }
        if (book.rating in 1..5) {
            LibraryBookRating(rating = book.rating.toFloat())
        }
    }
}

@Composable
private fun LibraryBookProgress(progress: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LinearProgressIndicator(
            progress = { progress / 100f },
            modifier = Modifier
                .weight(1f)
                .height(6.dp),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "($progress%)",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LibraryBookRating(rating: Float) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in 0 until 5) {
            val fill = min(max(rating - index, 0f), 1f)
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = stringResource(R.string.rating),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                    modifier = Modifier.size(14.dp)
                )
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer {
                            scaleX = fill.coerceIn(0f, 1f)
                            scaleY = fill.coerceIn(0f, 1f)
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
                        }
                )
            }
        }
    }
}
