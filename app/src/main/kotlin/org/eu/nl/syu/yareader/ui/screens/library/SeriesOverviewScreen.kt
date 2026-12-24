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
import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.ui.components.overview.OverviewEmptyState
import org.eu.nl.syu.yareader.ui.components.overview.OverviewScreen
import org.eu.nl.syu.yareader.ui.components.overview.OverviewSectionTitle
import org.eu.nl.syu.yareader.ui.components.overview.deriveThemeColors
import org.eu.nl.syu.yareader.models.BookInfo.Companion.formatAuthors

@Composable
fun SeriesOverviewScreen(
    seriesName: String,
    firstBook: BookInfo?,
    seriesBooks: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    dbServiceAccessor: DBServiceAccessor? = null,
    onBack: () -> Unit,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit
) {
    val context = LocalContext.current
    val isDarkTheme = LocalIsDarkTheme.current
    val appPrefs = remember(context) { context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE) }
    val swatchCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_SWATCH, SettingsManager.OverviewPaletteSwatch.MUTED.code)
        ?: SettingsManager.OverviewPaletteSwatch.MUTED.code
    val brightnessCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS, SettingsManager.OverviewPaletteBrightness.AUTO.code)
        ?: SettingsManager.OverviewPaletteBrightness.AUTO.code
    val density = LocalDensity.current
    val coverBook = remember(seriesBooks) { findSeriesCoverBook(seriesBooks) }
    val (coverWidthPx, coverHeightPx) = remember(density) {
        LibraryUiDefaults.coverRequestSizePx(density, LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT)
    }
    val seriesAnchorBook = remember(seriesBooks) { coverBook ?: firstBook ?: seriesBooks.firstOrNull() }
    var cachedSnapshot by remember(
        seriesAnchorBook?.id,
        seriesAnchorBook?.fileInfo?.pathNameWA,
        seriesAnchorBook?.fileInfo?.modificationTime,
        bookCoverManager,
        isDarkTheme,
        swatchCode,
        brightnessCode
    ) {
        mutableStateOf<SeriesOverviewSnapshot?>(null)
    }
    var loadingReady by remember(seriesAnchorBook?.id, seriesAnchorBook?.fileInfo?.pathNameWA, seriesAnchorBook?.fileInfo?.modificationTime, bookCoverManager, isDarkTheme, swatchCode, brightnessCode) {
        mutableStateOf(false)
    }

    LaunchedEffect(seriesAnchorBook?.id, seriesAnchorBook?.fileInfo?.pathNameWA, bookCoverManager, coverWidthPx, coverHeightPx, isDarkTheme, swatchCode, brightnessCode) {
        val book = seriesAnchorBook ?: return@LaunchedEffect
        loadingReady = false
        val cached = SeriesOverviewCache.getOrLoad(dbServiceAccessor, book, isDarkTheme, swatchCode, brightnessCode)
        if (cached != null) {
            cachedSnapshot = cached
            delay(80)
            loadingReady = true
            return@LaunchedEffect
        }
        val manager = bookCoverManager ?: return@LaunchedEffect
        val coverBitmap = loadSeriesCoverBitmap(book, manager, coverWidthPx, coverHeightPx)
        val themeColors = coverBitmap?.let { deriveThemeColors(it, swatchCode, brightnessCode, isDarkTheme) }
        val snapshot = SeriesOverviewSnapshot(
            coverColorArgb = themeColors?.backgroundColor ?: bookCoverFallbackBackgroundArgb(book),
            textColorArgb = themeColors?.textColor ?: android.graphics.Color.WHITE,
            coverBitmap = coverBitmap
        )
        SeriesOverviewCache.put(dbServiceAccessor, book, isDarkTheme, swatchCode, brightnessCode, snapshot)
        cachedSnapshot = snapshot
        delay(80)
        loadingReady = true
    }

    val isLoading = seriesAnchorBook != null && (!loadingReady || cachedSnapshot == null)

    val coverColor = cachedSnapshot?.coverColorArgb?.let { Color(it) }
        ?: Color(bookCoverFallbackBackgroundArgb(seriesAnchorBook ?: BookInfo()))
    val contentColor = cachedSnapshot?.textColorArgb?.let { Color(it) } ?: MaterialTheme.colorScheme.onSurface
    val headerAuthors = remember(seriesBooks) {
        seriesBooks.asSequence()
            .flatMap { it.authors.orEmpty().asSequence() }
            .filter { it.isNotBlank() }
            .distinct()
            .toList()
    }

    OverviewScreen(
        coverColor = coverColor,
        contentColor = contentColor,
        onBack = onBack,
        loading = isLoading,
        topContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = seriesName,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                if (headerAuthors.isNotEmpty()) {
                    Text(
                        text = formatAuthors(headerAuthors),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.series_books_count, seriesBooks.size),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        body = {
            item { OverviewSectionTitle(title = stringResource(R.string.series_books)) }
            if (seriesBooks.isEmpty()) {
                item {
                    OverviewEmptyState(
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = stringResource(R.string.series_overview_empty_title),
                        message = stringResource(R.string.series_overview_empty_message),
                        contentColor = contentColor
                    )
                }
            } else {
                items(seriesBooks, key = { it.id ?: it.fileInfo.pathNameWA ?: it.fileInfo.fileName ?: it.hashCode() }) { book ->
                    LibraryBookItem(
                        book = book,
                        bookCoverManager = bookCoverManager,
                        coverHeight = LibraryUiDefaults.RECENT_COVER_HEIGHT,
                        isSelectionMode = false,
                        selected = false,
                        onClick = { onOpenBookInfo(book) },
                        onLongClick = { onOpenBook(book) },
                        seriesBooks = null
                    )
                }
            }
        }
    )
}

private suspend fun loadSeriesCoverBitmap(
    book: BookInfo,
    bookCoverManager: BookCoverManager,
    widthPx: Int,
    heightPx: Int
): Bitmap? = withContext(Dispatchers.IO) {
    val deferred = CompletableDeferred<ByteArray?>()
    try {
        bookCoverManager.getBookCoverImageData(
            book,
            widthPx,
            heightPx,
            object : DBService.BookCoverDataResultCallback {
                override fun onResult(data: ByteArray?) {
                    deferred.complete(data)
                }
            }
        )
        val bytes = deferred.await() ?: return@withContext null
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.copy(Bitmap.Config.ARGB_8888, false)
    } catch (_: Exception) {
        null
    }
}
