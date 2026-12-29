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

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.MarbledPaper
import org.eu.nl.syu.yareader.ui.components.book.StandingBook
import org.eu.nl.syu.yareader.ui.components.book.bookPlace
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberLockMark
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncQuestionsNotice
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncStatus
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.ui.theme.LocalMarble
import org.eu.nl.syu.yareader.ui.theme.gray
import org.eu.nl.syu.yareader.ui.components.IncognitoButton
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/** The first tab: the book you are in, the others you have begun, and how much you read this week. */
@Composable
internal fun HomeScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onShowHistory: () -> Unit,
    onShowBooks: () -> Unit,
    onOpenImport: () -> Unit,
    onShowSyncQuestions: () -> Unit,
    layout: HomeLayout,
    onCustomize: () -> Unit,
    onShowDevices: () -> Unit
) {
    val currentBook by viewModel.currentBook.collectAsState()
    val recentBooks by viewModel.recentBooks.collectAsState()
    val allBooks by viewModel.allBooks.collectAsState()
    val isLoading by viewModel.homeLoading.collectAsState()
    val isLibraryLoading by viewModel.isLoading.collectAsState()
    val week by viewModel.readingWeek.collectAsState()
    val book = currentBook
    val alsoOpen = remember(recentBooks, book) {
        recentBooks.filter { other ->
            val read = other.readFraction ?: 0f
            other.id != book?.id && read > 0f && read < .995f && !other.isGhostBook && !other.isEncrypted
        }.take(12)
    }
    val showsNew = layout.shows(HomePart.NewBooks)
    val newBooks = remember(allBooks, book, showsNew) {
        if (!showsNew) return@remember emptyList()
        // The database counts up
        allBooks.filter { (it.readFraction ?: 0f) <= 0f && it.readingStatus != BookInfo.ReadingStatus.DONE && it.id != book?.id && !it.isGhostBook && !it.isEncrypted }
            .sortedByDescending { it.id ?: 0L }.take(12)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        val side = if (wide) 40.dp else 20.dp
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Column {
                    // An empty library always says what to do
                    if (!layout.shows(HomePart.CurrentBook) && (book != null || allBooks.isNotEmpty() || isLoading || isLibraryLoading)) {
                        Spacer(Modifier.height(36.dp))
                    } else if (book != null) {
                        CurrentBook(book, bookCoverManager, wide, side, layout.shows(HomePart.Passage), onOpenBook, onOpenBookInfo)
                    } else if (!isLoading && !isLibraryLoading) {
                        NoCurrentBook(hasBooks = allBooks.isNotEmpty(), side = side, onShowBooks = onShowBooks, onOpenImport = onOpenImport)
                    }
                }
                Row(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = if (wide) 20.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IncognitoButton(isHome = true)
                    if (layout.shows(HomePart.SyncStatus)) SyncStatus(onShowDevices)
                }
            }
            SyncQuestionsNotice(onShowSyncQuestions, Modifier.padding(start = side, end = side, top = 24.dp))
            layout.movable.filter(layout::shows).forEach { part ->
                key(part) {
                    when (part) {
                        HomePart.AlsoOpen -> BookRow(part, alsoOpen, bookCoverManager, wide, side, onOpenBook, onOpenBookInfo)
                        HomePart.NewBooks -> BookRow(part, newBooks, bookCoverManager, wide, side, onOpenBook, onOpenBookInfo)
                        HomePart.ThisWeek -> week?.let { reading ->
                            ReadingWeekSection(reading, Modifier.padding(start = side - 12.dp, end = side - 12.dp, top = 28.dp), onShowHistory)
                        }
                        else -> Unit
                    }
                }
            }
            TextButton(
                onClick = onCustomize,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp, bottom = 20.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
            ) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.home_customize), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun BookRow(
    part: HomePart,
    books: List<BookInfo>,
    covers: BookCoverManager?,
    wide: Boolean,
    side: Dp,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit
) {
    if (books.isEmpty()) return
    SectionTitle(stringResource(part.title), Modifier.padding(start = side, end = side, top = 28.dp))
    LazyRow(
        contentPadding = PaddingValues(start = side, end = side, top = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(if (wide) 24.dp else 16.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        items(books, key = { it.id ?: it.fileInfo.pathNameWA ?: it.hashCode() }) { book ->
            SmallBook(book, covers, if (wide) 150.dp else 112.dp, onOpenBook, onOpenBookInfo)
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = MaterialTheme.typography.titleLarge,
        fontFamily = Literata,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun CurrentBook(
    book: BookInfo,
    covers: BookCoverManager?,
    wide: Boolean,
    side: Dp,
    showsPassage: Boolean,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit
) {
    val context = LocalContext.current
    val coverWidth = if (wide) 250.dp else 132.dp
    val look by rememberBookLook(book, covers, with(LocalDensity.current) { coverWidth.roundToPx() })
    val quoteVersion by LastBookSnapshot.quoteVersion.collectAsState()
    val quote by produceState("", book.id, quoteVersion) {
        value = withContext(Dispatchers.IO) {
            LastBookSnapshot.readQuote(context, book)
        }
    }
    LaunchedEffect(book.id, look) { look?.let { LastBookSnapshot.dress(context, book, it) } }
    // It turns towards you when it comes into view
    val turn = remember(book.id) { Animatable(52f) }
    LaunchedEffect(book.id, look != null) { if (look != null) turn.animateTo(24f, tween(900, easing = FastOutSlowInEasing)) }

    Box {
        Endpaper(look?.colors?.marble, look?.colors?.seed ?: 0f, strength = .3f, modifier = Modifier.matchParentSize())
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = side, end = side, top = if (wide) 44.dp else 24.dp, bottom = if (wide) 28.dp else 12.dp),
            horizontalArrangement = Arrangement.spacedBy(if (wide) 48.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val bookModifier = Modifier
                .width(coverWidth)
                .bookPlace(book, look)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.home_continue_reading),
                    onLongClickLabel = stringResource(R.string.book_info),
                    onLongClick = { onOpenBookInfo(book) },
                    onClick = { onOpenBook(book) }
                )
                .semantics { contentDescription = book.title.orEmpty() }
            if (book.isGhostBook || book.isEncrypted) {
                FlatBook(
                    look, readFraction = null, modifier = bookModifier,
                    missing = rememberMissingMark(book.isGhostBook), lock = rememberLockMark(book.isEncrypted)
                )
            } else {
                StandingBook(look = look, readFraction = book.readFraction, angle = { turn.value }, modifier = bookModifier)
            }
            Column(modifier = Modifier.weight(1f)) {
                BookName(book, if (wide) 28f else 19f)
                if (wide && showsPassage && quote.isNotEmpty()) {
                    Quote(quote, 22f, Modifier.padding(top = 20.dp))
                }
                if (wide) ContinueRow(book, onOpenBook, Modifier.padding(top = 24.dp))
            }
        }
    }
    if (!wide) {
        Column(modifier = Modifier.padding(horizontal = side)) {
            if (showsPassage && quote.isNotEmpty()) Quote(quote, 22f, Modifier.padding(top = 12.dp))
            ContinueRow(book, onOpenBook, Modifier.padding(top = 18.dp))
        }
    }
}

@Composable
private fun BookName(book: BookInfo, size: Float) {
    Text(
        text = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = size.sp, lineHeight = (size * 1.25f).sp),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
    val authors = book.authorsToString(", ").trim()
    if (authors.isNotEmpty()) {
        Text(
            text = authors,
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun Quote(text: String, size: Float, modifier: Modifier = Modifier) {
    // The longer it is, the smaller it is set
    val scaled = if (text.length > 110) size * .82f else size
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(fontFamily = Literata, fontSize = scaled.sp, lineHeight = (scaled * 1.32f).sp),
        maxLines = 7,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun ContinueRow(book: BookInfo, onOpenBook: (BookInfo) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(
        modifier = modifier,
        itemVerticalAlignment = Alignment.CenterVertically,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Button(
            onClick = { onOpenBook(book) },
            shape = MaterialTheme.shapes.small,
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
        ) {
            Text(stringResource(R.string.home_continue_reading), style = MaterialTheme.typography.titleMedium)
        }
        val position = remember(book.lastPosition?.posText) {
            book.lastPosition?.posText?.split('/')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
        }
        val label = when {
            position != null -> stringResource(R.string.home_page_of, position[0], position[1])
            book.readFraction != null -> "${(book.readFraction!! * 100).roundToInt()} %"
            else -> null
        }
        if (label != null) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The papers of the last few books. */
private object Endpapers {
    private val papers = LruCache<Int, ImageBitmap>(4)

    fun cached(colors: IntArray): ImageBitmap? = papers.get(colors.contentHashCode())

    suspend fun load(colors: IntArray, seed: Float): ImageBitmap = cached(colors) ?: withContext(Dispatchers.Default) {
        MarbledPaper.paint(colors, seed, 800, 616).asImageBitmap().also { papers.put(colors.contentHashCode(), it) }
    }
}

/** How far the paper behind a book reaches below the place where it would end without fading. */
internal val ENDPAPER_TAIL = 44.dp

/** Marbled paper that goes over into the background of the screen. A book in its colors still has to stand out from it. */
@Composable
internal fun Endpaper(
    colors: IntArray?,
    seed: Float,
    modifier: Modifier = Modifier,
    strength: Float = if (LocalIsDarkTheme.current) .5f else .75f
) {
    val isGray = LocalIncognito.current.let { it.isOn && it.isGray }
    val inks = remember(colors, isGray) { colors?.takeIf { it.isNotEmpty() }?.let { if (isGray) it.gray() else it } }
    val paper by produceState(inks?.let { Endpapers.cached(it) }, inks, seed) {
        value = inks?.let { Endpapers.load(it, seed) }
    }
    val shown = remember { Animatable(if (paper == null) 0f else 1f) }
    LaunchedEffect(paper != null) { if (paper != null) shown.animateTo(1f, tween(600)) }
    val ground = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.drawWithCache {
            val fade = Brush.verticalGradient(0f to ground.copy(alpha = 0f), .55f to ground.copy(alpha = .25f), 1f to ground)
            onDrawBehind {
                val image = paper ?: return@onDrawBehind
                // Fill the width; what doesn't fit in height is cut off by the crop below
                val scale = max(size.width / image.width, size.height / image.height)
                val part = IntSize((size.width / scale).roundToInt(), (size.height / scale).roundToInt())
                drawImage(
                    image, srcOffset = IntOffset.Zero, srcSize = part,
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), alpha = strength * shown.value
                )
                drawRect(fade)
            }
        }
    )
}

@Composable
private fun SmallBook(
    book: BookInfo,
    covers: BookCoverManager?,
    width: Dp,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit
) {
    val look by rememberBookLook(book, covers, with(LocalDensity.current) { width.roundToPx() })
    Column(
        modifier = Modifier
            .width(width)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = { onOpenBookInfo(book) },
                onClick = { onOpenBook(book) }
            )
    ) {
        Box(modifier = Modifier.padding(top = 4.dp)) { FlatBook(look, book.readFraction, Modifier.bookPlace(book, look)) }
        BookCaption(book, Modifier.padding(top = 14.dp))
    }
}

@Composable
internal fun BookCaption(book: BookInfo, modifier: Modifier = Modifier) {
    Column(modifier = modifier.heightIn(min = 62.dp)) {
        Text(
            text = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
            style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val authors = book.authorsToString(", ").trim()
        if (authors.isNotEmpty()) {
            Text(
                text = authors,
                modifier = Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Every day is a pile of pages: one page for every few minutes. */
@Composable
private fun ReadingWeekSection(week: LibraryViewModel.ReadingWeek, modifier: Modifier, onShowHistory: () -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClickLabel = stringResource(R.string.reading_history), onClick = onShowHistory)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(stringResource(R.string.home_this_week), Modifier.weight(1f))
            Text(
                text = readingTime(week.days.sum()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val names = remember(week.firstDay) {
            val format = SimpleDateFormat("EEE", Locale.getDefault())
            val day = Calendar.getInstance().apply { timeInMillis = week.firstDay }
            List(7) { format.format(day.time).also { day.add(Calendar.DAY_OF_YEAR, 1) } }
        }
        val most = week.days.max()
        // At least an hour high, so that a short day looks like a short day
        val perPage = max(most / MOST_PAGES, 60_000L * 4)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            week.days.forEachIndexed { index, duration ->
                val isToday = index == week.today
                val pages = if (duration <= 0) 0 else (duration / perPage).toInt().coerceIn(1, MOST_PAGES)
                val time = readingTime(duration)
                Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "${names[index]}: $time" }) {
                    PagePile(pages, isToday, index > week.today)
                    Text(
                        text = names[index],
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                        color = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private const val MOST_PAGES = 15

@Composable
private fun PagePile(pages: Int, isToday: Boolean, isFuture: Boolean) {
    val page = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val line = MaterialTheme.colorScheme.outlineVariant
    val grown = remember { Animatable(0f) }
    LaunchedEffect(pages) { grown.animateTo(pages.toFloat(), tween(180 + pages * 35)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height((MOST_PAGES * 5).dp)
            .drawBehind {
                val step = 5.dp.toPx()
                val thickness = 3.dp.toPx()
                val bottom = size.height - thickness
                if (pages == 0) drawRect(line, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()), alpha = if (isFuture) .5f else 1f)
                for (i in 0 until grown.value.roundToInt()) {
                    // Not quite straight, like a real pile
                    val shift = ((i * 37 + pages * 11) % 7 - 3) * .8f.dp.toPx()
                    drawRect(page, Offset(shift, bottom - i * step), Size(size.width - 3.dp.toPx(), thickness), alpha = if (isToday) 1f else .62f)
                }
            }
    )
}

@Composable
private fun readingTime(duration: Long): String {
    val minutes = duration / 60_000
    return when {
        minutes >= 60 -> stringResource(R.string.reading_time_hours_minutes, (minutes / 60).toInt(), (minutes % 60).toInt())
        else -> stringResource(R.string.reading_time_minutes, minutes.toInt())
    }
}

@Composable
private fun NoCurrentBook(hasBooks: Boolean, side: Dp, onShowBooks: () -> Unit, onOpenImport: () -> Unit) {
    Box {
        Endpaper(LocalMarble.current, 2f, strength = .3f, modifier = Modifier.matchParentSize())
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = side, vertical = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.startup_cover),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.width(150.dp).height(214.dp)
            )
            Text(
                text = stringResource(if (hasBooks) R.string.home_no_active_book_title else R.string.library_empty_title),
                modifier = Modifier.padding(top = 28.dp),
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = Literata,
                textAlign = TextAlign.Center
            )
            Text(
                text = stringResource(if (hasBooks) R.string.home_no_active_book_message else R.string.library_empty_message),
                modifier = Modifier.padding(top = 10.dp).widthIn(max = 420.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = if (hasBooks) onShowBooks else onOpenImport,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
            ) {
                Text(
                    text = stringResource(if (hasBooks) R.string.home_choose_book else R.string.library_empty_action),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}
