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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.selected
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo

@Composable
internal fun LibraryBookCover(
    modifier: Modifier = Modifier,
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: Dp,
    selected: Boolean = false,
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
        Box(modifier = Modifier.fillMaxSize()) {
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

            if (selected) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.24f))
                )
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                )
            }
        }
    }
}

internal fun bookItemStableKey(book: BookInfo): String {
    return book.id?.toString() ?: (book.fileInfo.pathNameWA ?: book.fileInfo.fileName ?: "")
}
