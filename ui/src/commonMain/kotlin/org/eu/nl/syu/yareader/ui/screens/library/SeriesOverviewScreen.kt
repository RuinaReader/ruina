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

import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.backhandler.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import org.eu.nl.syu.yareader.ui.components.besideWindowButtons
import org.eu.nl.syu.yareader.ui.components.bookMenu
import org.eu.nl.syu.yareader.ui.components.WithMenu
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.BookInfo.Companion.formatAuthors
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.ui.components.book.ENDPAPER_TAIL
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.book.BackButtonGround
import org.eu.nl.syu.yareader.ui.components.book.CoverButton
import org.eu.nl.syu.yareader.ui.components.book.LiftIndication
import org.eu.nl.syu.yareader.ui.components.book.MISSING_COVER_ALPHA
import org.eu.nl.syu.yareader.ui.components.book.SHELF_RATIO
import org.eu.nl.syu.yareader.ui.components.book.ShelfBook
import org.eu.nl.syu.yareader.ui.components.book.ShelfCover
import org.eu.nl.syu.yareader.ui.components.book.StatusBarGround
import org.eu.nl.syu.yareader.ui.components.book.bookPlace
import org.eu.nl.syu.yareader.ui.components.book.drawCover
import org.eu.nl.syu.yareader.ui.components.book.fillPast
import org.eu.nl.syu.yareader.ui.components.book.hingeBrush
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberLockMark
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.components.book.rememberSeriesPicture
import org.eu.nl.syu.yareader.ui.components.book.rememberShelfCover
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The books of a series, held like a hand of cards with the one to read next in front, and below that
 * on a shelf of their own.
 *
 * @param seriesBooks in the order of the series; null while they are being looked up.
 * @param icon what was chosen to stand for the series. It is in front then.
 */
@Composable
fun SeriesOverviewScreen(
    seriesName: String,
    seriesBooks: List<BookInfo>?,
    icon: SeriesIcon?,
    bookCoverManager: BookCovers?,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onAction: (SeriesAction) -> Unit,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit
) {
    PredictiveBackHandler { progress ->
        progress.collect { }
        onBack()
    }
    val isWide = isWideWindow
    val coverWidth = LibraryUiDefaults.shelfCoverWidth(isWide)
    val widthPx = with(LocalDensity.current) { coverWidth.roundToPx() }
    val books = seriesBooks.orEmpty()
    val next = remember(books) { nextInSeries(books) }
    val front = books.chosenFor(icon) ?: next ?: books.firstOrNull()
    val held = remember(books, front) { booksAround(books, front) }
    val inFront = held.indexOf(front)
    var covers = held.map { key(it.id) { rememberShelfCover(it, bookCoverManager, widthPx) } }
    var strengths = held.map { if (it.isGhostBook) MISSING_COVER_ALPHA else 1f }
    if (icon != null && icon.isPicture && front != null) {
        val picture = rememberSeriesPicture(seriesName, icon, front, bookCoverManager, widthPx)
        covers = covers.take(inFront) + picture + covers.drop(inFront)
        strengths = strengths.take(inFront) + 1f + strengths.drop(inFront)
    }
    val look = covers.getOrNull(inFront)?.look

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        val side = if (isWide) 40.dp else 20.dp
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val state = rememberLazyGridState()
            LazyVerticalGrid(
                state = state,
                columns = GridCells.Adaptive(if (isWide) 132.dp else 100.dp),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = side, end = side, bottom = 40.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                ),
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 28.dp else 18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                    SeriesHeader(
                        name = seriesName,
                        books = books,
                        next = next,
                        isWide = isWide,
                        side = side,
                        fan = { modifier -> BookFan(strengths, covers, inFront, modifier) },
                        marble = look?.colors?.marble,
                        seed = look?.colors?.seed ?: 0f,
                        onOpenBook = onOpenBook
                    )
                }
                if (seriesBooks != null && books.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(stringResource(Res.string.series_overview_empty_message), style = MaterialTheme.typography.bodyLarge)
                    }
                }
                items(books, key = { it.id ?: it.fileInfo.pathNameWA ?: it.hashCode() }, contentType = { "book" }) { book ->
                    WithMenu(entries = { bookMenu({ onOpenBook(book) }, { onOpenBookInfo(book) }) }) {
                        SeriesBook(
                            book = book,
                            cover = rememberShelfCover(book, bookCoverManager, widthPx),
                            onClick = { onOpenBookInfo(book) },
                            onLongClick = { onOpenBook(book) }
                        )
                    }
                }
            }
            PageScrollbar(state)
            if (!showIncognitoStrip) StatusBarGround { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 }
            BackButtonGround(showIncognitoStrip) { state.firstVisibleItemIndex > 0 }
            BackButton(onBack, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = 12.dp, top = 8.dp))
            Row(
                modifier = Modifier.align(Alignment.TopEnd).statusBarPaddingIfHidden(showIncognitoStrip).padding(top = 8.dp).besideWindowButtons(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IncognitoButton()
                if (books.isNotEmpty()) SeriesMenu(onAction)
            }
        }
    }
}

@Composable
private fun SeriesMenu(onAction: (SeriesAction) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        CoverButton(Icons.Filled.MoreVert, stringResource(Res.string.more), { isOpen = true })
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            SeriesMenuItems {
                isOpen = false
                onAction(it)
            }
        }
    }
}

@Composable
private fun SeriesHeader(
    name: String,
    books: List<BookInfo>,
    next: BookInfo?,
    isWide: Boolean,
    side: Dp,
    fan: @Composable (Modifier) -> Unit,
    marble: IntArray?,
    seed: Float,
    onOpenBook: (BookInfo) -> Unit
) {
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val band = (if (isWide) 300.dp else 210.dp) + statusBar
    Column(modifier = Modifier.padding(bottom = if (isWide) 18.dp else 10.dp)) {
        Box {
            Endpaper(
                marble, seed,
                // As wide as the screen, although the shelf has margins
                modifier = Modifier
                    .fillPast(side)
                    .fillMaxWidth()
                    .height(band + ENDPAPER_TAIL)
            )
            if (isWide) {
                // The first book of the fan leans out of it, which is no harm beside the edge of a screen
                Row(modifier = Modifier.padding(top = band - 200.dp, start = if (hasMouse) 28.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                    fan(Modifier.width(330.dp))
                    SeriesTitle(name, books, next, 36f, onOpenBook, Modifier.weight(1f).padding(top = 224.dp))
                }
            } else {
                fan(Modifier.align(Alignment.TopCenter).padding(top = band - 128.dp).width(252.dp))
            }
        }
        if (!isWide) SeriesTitle(name, books, next, 28f, onOpenBook, Modifier.padding(top = 26.dp))
    }
}

@Composable
private fun SeriesTitle(
    name: String,
    books: List<BookInfo>,
    next: BookInfo?,
    size: Float,
    onOpenBook: (BookInfo) -> Unit,
    modifier: Modifier
) {
    Column(modifier = modifier) {
        val scaled = if (name.length > 38) size * .78f else size
        Text(
            text = name,
            style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = scaled.sp, lineHeight = (scaled * 1.18f).sp),
            maxLines = 4,
            overflow = TextOverflow.Ellipsis
        )
        if (books.isEmpty()) return@Column
        val authors = remember(books) { books.flatMap { it.authors.orEmpty() }.filter { it.isNotBlank() }.distinct() }
        if (authors.isNotEmpty()) {
            Text(
                text = formatAuthors(authors),
                modifier = Modifier.padding(top = 8.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        val finished = books.count { it.isFinished }
        Text(
            text = if (finished > 0) {
                stringResource(Res.string.series_books_read, finished, books.size)
            } else {
                pluralStringResource(Res.plurals.library_series_books, books.size, books.size)
            },
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (next != null) {
            val isBegun = (next.readFraction ?: 0f) > 0f
            val number = next.seriesNumber
            Button(
                onClick = { onOpenBook(next) },
                modifier = Modifier.padding(top = 20.dp).widthIn(max = if (hasMouse) 320.dp else Dp.Unspecified).fillMaxWidth().heightIn(min = 54.dp),
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text = when {
                        number != null && isBegun -> stringResource(Res.string.series_continue_with, number)
                        number != null -> stringResource(Res.string.series_start_with, number)
                        isBegun -> stringResource(Res.string.home_continue_reading)
                        else -> stringResource(Res.string.book_start_reading)
                    },
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
private fun SeriesBook(book: BookInfo, cover: ShelfCover, onClick: () -> Unit, onLongClick: () -> Unit) {
    val read = book.readFraction ?: 0f
    val number = book.seriesNumber?.let { stringResource(Res.string.series_book_number, it) }
    val state = when {
        book.isGhostBook -> stringResource(Res.string.book_file_missing)
        book.isFinished -> stringResource(Res.string.series_book_finished)
        read > 0f -> "${(read * 100).roundToInt()} %"
        else -> null
    }
    ShelfBook(
        cover = cover,
        behind = emptyList(),
        title = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(Res.string.untitled),
        subtitle = listOfNotNull(number, state).joinToString(" · "),
        readFraction = book.readFraction,
        selected = false,
        missing = rememberMissingMark(book.isGhostBook),
        lock = rememberLockMark(book.isEncrypted),
        modifier = Modifier
            .bookPlace(book, cover, SHELF_RATIO)
            .combinedClickable(
                interactionSource = null,
                indication = LiftIndication,
                onLongClickLabel = stringResource(Res.string.home_continue_reading),
                onLongClick = onLongClick,
                onClick = onClick
            )
            .semantics(mergeDescendants = true) { }
    )
}

/** Books held in a hand: they spread when they come into view. */
@Composable
private fun BookFan(strengths: List<Float>, covers: List<ShelfCover>, front: Int, modifier: Modifier) {
    val spread = remember { Animatable(0f) }
    val isReady = covers.getOrNull(front)?.look != null
    LaunchedEffect(isReady) { if (isReady) spread.animateTo(1f, tween(700, easing = FastOutSlowInEasing)) }
    val blank = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier = modifier.aspectRatio(1.12f).drawWithCache {
            val width = size.width * .52f
            val ground = size.height * .92f
            val hinge = hingeBrush(width - 4.dp.toPx())
            val shade = Brush.verticalGradient(listOf(Color.Black.copy(alpha = .34f), Color.Transparent), startY = 0f, endY = 12.dp.toPx())
            // The one in front last
            val order = covers.indices.sortedByDescending { abs(it - front) }
            // A longer hand is held closer together
            val step = if (covers.size <= 3) 14f else 11f
            onDrawBehind {
                translate((size.width - width) / 2) {
                    for (i in order) {
                        val steps = i - front - (covers.size - 1 - 2 * front) * .5f * (1f - FRONT_IS_UPRIGHT)
                        rotate(steps * step * spread.value, Offset(width / 2, ground + width * .75f)) {
                            drawCover(
                                covers[i], width, ground, hinge, shade, blank,
                                strength = strengths[i]
                            )
                        }
                    }
                }
            }
        }
    )
}

/** How much the front book keeps standing straight when there are more books on one side of it. */
private const val FRONT_IS_UPRIGHT = .15f

private const val MOST_HELD = 5

/** The books next to [front], so that it is in the middle if there are enough on both sides. */
fun <T> booksAround(books: List<T>, front: T?): List<T> {
    if (books.size <= MOST_HELD) return books
    val start = (books.indexOf(front) - MOST_HELD / 2).coerceIn(0, books.size - MOST_HELD)
    return books.subList(start, start + MOST_HELD)
}

/** The book that was begun, or else the first one after those that were finished; null if all were. */
fun nextInSeries(books: List<BookInfo>): BookInfo? {
    val open = books.filter { !it.isGhostBook && !it.isEncrypted }
    open.firstOrNull { (it.readFraction ?: 0f) > 0f && !it.isFinished }?.let { return it }
    val last = open.indexOfLast { it.isFinished }
    return open.drop(last + 1).firstOrNull() ?: open.firstOrNull { !it.isFinished }
}

private val BookInfo.isFinished: Boolean
    get() = (readFraction ?: 0f) >= .995f
