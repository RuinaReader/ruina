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

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.R

@Composable
internal fun LibraryBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    isSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSeriesClick: (() -> Unit)? = null,
    seriesBooks: List<BookInfo>? = null
) {
    val isGhost = book.isGhostBook
    val seriesItem = seriesBooks != null && seriesBooks.size > 1
    val clickHandler = if (seriesItem && !isSelectionMode) (onSeriesClick ?: onClick) else onClick
    if (seriesItem) {
        LibrarySeriesBookItem(
            book = book,
            seriesBooks = seriesBooks,
            bookCoverManager = bookCoverManager,
            coverHeight = coverHeight,
            isSelectionMode = isSelectionMode,
            selected = selected,
            isGhost = isGhost,
            onClick = clickHandler,
            onLongClick = onLongClick
        )
    } else {
        LibraryStandaloneBookItem(
            book = book,
            bookCoverManager = bookCoverManager,
            coverHeight = coverHeight,
            isSelectionMode = isSelectionMode,
            selected = selected,
            isGhost = isGhost,
            onClick = clickHandler,
            onLongClick = onLongClick
        )
    }
}

@Composable
private fun LibrarySeriesBookItem(
    book: BookInfo,
    seriesBooks: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    isSelectionMode: Boolean,
    selected: Boolean,
    isGhost: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val clickHandler = if (isSelectionMode) onClick else onClick
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isGhost) 0.58f else 1f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(0.dp, 0.dp, 8.dp, 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(width = coverHeight * LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO, height = coverHeight)) {
                LibrarySeriesStackedCovers(
                    books = seriesBooks.take(2),
                    bookCoverManager = bookCoverManager,
                    coverHeight = coverHeight,
                    modifier = Modifier
                        .height(coverHeight)
                        .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                LibrarySeriesMetaInfo(seriesBooks = seriesBooks)
                if (isGhost) {
                    AssistChip(
                        onClick = onClick,
                        label = { Text(text = stringResource(R.string.file_is_missing_it_may_have_been_deleted)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null
                            )
                        }
                    )
                }
                if (isSelectionMode) {
                    Checkbox(checked = selected, onCheckedChange = { onClick() })
                }
            }
        }
    }
}

@Composable
private fun LibraryStandaloneBookItem(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    isSelectionMode: Boolean,
    selected: Boolean,
    isGhost: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (isGhost) 0.58f else 1f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = MaterialTheme.shapes.medium,
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(0.dp, 0.dp, 8.dp, 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(width = coverHeight * LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO, height = coverHeight)) {
                LibraryBookCover(
                    book = book,
                    bookCoverManager = bookCoverManager,
                    coverHeight = coverHeight,
                    modifier = Modifier
                        .height(coverHeight)
                        .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val authorsText = book.authorsToString(", ").trim()
                Text(
                    text = book.title ?: book.fileInfo.fileName ?: "Unknown Title",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                if (isGhost) {
                    AssistChip(
                        onClick = onClick,
                        label = { Text(text = stringResource(R.string.file_is_missing_it_may_have_been_deleted)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.WarningAmber,
                                contentDescription = null
                            )
                        }
                    )
                }
            }
            if (isSelectionMode) {
                Spacer(modifier = Modifier.width(8.dp))
                Checkbox(checked = selected, onCheckedChange = { onClick() })
            }
        }
    }
}

@Composable
internal fun LibrarySeriesStackedCovers(
    books: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    modifier: Modifier = Modifier
) {
    if (books.isEmpty()) return

    Box(modifier = modifier) {
        // First book cover (smaller, in back)
        if (books.size > 1) {
            LibraryBookCover(
                book = books[1],
                bookCoverManager = bookCoverManager,
                coverHeight = coverHeight * 0.7f,
                modifier = Modifier
                    .height(coverHeight * 0.7f)
                    .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
                    .offset(x = 8.dp)
                    .align(Alignment.BottomEnd)
            )
        }
        
        // Second book cover (larger, in front)
        LibraryBookCover(
            book = books[0],
            bookCoverManager = bookCoverManager,
            coverHeight = coverHeight * 0.85f,
            modifier = Modifier
                .height(coverHeight * 0.85f)
                .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
                .align(Alignment.TopStart)
        )
    }
}

@Composable
internal fun LibraryBookCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    modifier: Modifier = Modifier,
    onBitmapLoaded: ((Bitmap?) -> Unit)? = null
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    val density = LocalDensity.current
    val (coverWidthPx, coverHeightPx) = remember(density, coverHeight) {
        LibraryUiDefaults.coverRequestSizePx(density, coverHeight)
    }

    LaunchedEffect(book.id, bookCoverManager, coverWidthPx, coverHeightPx) {
        bookCoverManager?.getBookCoverDrawable(
            book,
            coverWidthPx,
            coverHeightPx,
            object : BookCoverManager.BookCoverDrawableResultCallback {
                override fun onResult(drawable: android.graphics.drawable.Drawable?) {
                    val loadedBitmap = if (drawable is BitmapDrawable) {
                        drawable.bitmap
                    } else {
                        null
                    }
                    bitmap = loadedBitmap
                    onBitmapLoaded?.invoke(loadedBitmap)
                }
            }
        )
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
            // Prefer glyph computed by BookCoverManager when available to keep
            // generated fallback bitmaps and UI fallback glyphs consistent.
            val fallbackGlyph = bookCoverManager?.getFallbackGlyph(book)
            BookCoverFallback(bookInfo = book, fallbackGlyphOverride = fallbackGlyph, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun LibraryBookMetaInfo(book: BookInfo) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val percent = book.lastPosition?.percent
        if (percent != null) {
            LibraryBookProgress(percentHundredths = percent.coerceIn(0, 10000))
        }
        if (book.rating in 1..5) {
            LibraryBookRating(rating = book.rating.toFloat())
        }
    }
}

@Composable
private fun LibrarySeriesMetaInfo(seriesBooks: List<BookInfo>) {
    val seriesProgress = calculateSeriesProgress(seriesBooks)
    val totalBooks = seriesBooks.size
    val seriesName = seriesBooks.firstOrNull()?.series.orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = seriesName.ifEmpty { stringResource(R.string.series) },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        ProgressBarWithPercentage(
            percentHundredths = seriesProgress.percentHundredths,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "$totalBooks books",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

internal fun bookItemStableKey(book: BookInfo): String {
    return book.id?.toString() ?: (book.fileInfo.pathNameWA ?: book.fileInfo.fileName ?: "")
}

internal fun findSeriesCoverBook(seriesBooks: List<BookInfo>): BookInfo? {
    return seriesBooks.firstOrNull { !it.isGhostBook } ?: seriesBooks.firstOrNull()
}

@Composable
private fun LibraryBookProgress(percentHundredths: Int) {
    ProgressBarWithPercentage(
        percentHundredths = percentHundredths,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ProgressBarWithPercentage(
    percentHundredths: Int,
    modifier: Modifier = Modifier
) {
    val progress = (percentHundredths.toFloat() / 10000f).coerceIn(0f, 1f)
    val progressLabel = "${formatProgressPercent(percentHundredths)}%"
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold)
    val fillColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val fillTextColor = MaterialTheme.colorScheme.onPrimary
    val trackTextColor = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(
        modifier = modifier.height(18.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        val density = LocalDensity.current
        val barWidthPx = with(density) { maxWidth.toPx() }
        val fillWidthPx = barWidthPx * progress

        androidx.compose.foundation.Canvas(modifier = Modifier.matchParentSize()) {
            val cornerRadius = size.height / 2f
            drawRoundRect(color = trackColor, cornerRadius = CornerRadius(cornerRadius, cornerRadius))
            val fillWidth = size.width * progress
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = fillColor,
                    size = androidx.compose.ui.geometry.Size(fillWidth, size.height),
                    cornerRadius = CornerRadius(cornerRadius, cornerRadius)
                )
            }
        }

        Box(modifier = Modifier.matchParentSize(), contentAlignment = Alignment.Center) {
            Text(
                text = progressLabel,
                style = labelStyle,
                color = fillTextColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        clipRect(left = 0f, top = 0f, right = fillWidthPx, bottom = size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )
            Text(
                text = progressLabel,
                style = labelStyle,
                color = trackTextColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        clipRect(left = fillWidthPx, top = 0f, right = size.width, bottom = size.height) {
                            this@drawWithContent.drawContent()
                        }
                    }
            )
        }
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
                        .drawWithContent {
                            clipRect(right = size.width * fill.coerceIn(0f, 1f)) {
                                this@drawWithContent.drawContent()
                            }
                        }
                )
            }
        }
    }
}

private fun formatProgressPercent(percentHundredths: Int): String {
    val normalized = percentHundredths.coerceIn(0, 10000)
    val value = normalized / 100f
    return if (normalized % 100 == 0) {
        (normalized / 100).toString()
    } else {
        String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}
