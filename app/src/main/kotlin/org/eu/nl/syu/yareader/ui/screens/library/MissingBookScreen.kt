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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata

@Serializable
data class MissingBookRoute(val filePath: String, val bookId: Long? = null)

/**
 * For a book in the library whose file is gone. The file can be looked for, another one can take its
 * place with everything that was read, or the book can be given up.
 *
 * @param isFound the file is there again, which happens while this page is open.
 */
@Composable
internal fun MissingBookScreen(
    book: BookInfo,
    isFound: Boolean,
    libraryBooks: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onOpenBook: () -> Unit,
    onFindFile: () -> Unit,
    onForgetBook: () -> Unit,
    onUseBook: (BookInfo) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Nothing is chosen beforehand: it can't be undone
    var chosenId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isForgetting by rememberSaveable { mutableStateOf(false) }
    val candidates = remember(book.id, libraryBooks) { findReplacements(book, libraryBooks) }
    val matches = remember(candidates, query) { candidates.matching(query) }
    val chosen = remember(candidates, chosenId) { (candidates.likely + candidates.others).firstOrNull { it.id == chosenId } }
    val look by rememberBookLook(book, bookCoverManager, with(LocalDensity.current) { COVER_WIDTH.roundToPx() })

    val list = rememberLazyListState()
    var isSearching by remember { mutableStateOf(false) }
    // Room for the back button, and for what is found above the keyboard
    val searchTop = with(LocalDensity.current) { (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 60.dp).roundToPx() }
    LaunchedEffect(isSearching) { if (isSearching) list.animateScrollToItem(SEARCH_ITEM, -searchTop) }

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        ChapterScreen(
            state = list,
            title = stringResource(if (isFound) R.string.missing_book_found_title else R.string.missing_book_title),
            onBack = onBack,
            showIncognitoStrip = showIncognitoStrip,
            marble = look?.colors?.marble,
            seed = look?.colors?.seed ?: 0f,
            bar = when {
                isFound -> { { Ending(null, stringResource(R.string.home_continue_reading), onOpenBook) } }
                chosen != null -> {
                    { Ending(stringResource(R.string.missing_book_moves, chosen.name()), stringResource(R.string.missing_book_use)) { onUseBook(chosen) } }
                }
                else -> null
            }
        ) {
            item { MissingBook(book, look, isFound) }
            if (isFound) return@ChapterScreen
            item {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    ClickablePreference(
                        title = stringResource(R.string.missing_book_find),
                        summary = stringResource(R.string.missing_book_find_summary),
                        onClick = onFindFile
                    )
                    ClickablePreference(
                        title = stringResource(R.string.missing_book_forget),
                        summary = stringResource(R.string.missing_book_forget_summary),
                        onClick = { isForgetting = true }
                    )
                }
            }
            if (candidates.isEmpty) return@ChapterScreen
            item {
                ChapterSection(stringResource(R.string.missing_book_other_title))
                Text(
                    text = stringResource(R.string.missing_book_other_file),
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN),
                    style = MaterialTheme.typography.bodyLarge
                )
            }
            item(key = "search") {
                SearchField(
                    query, stringResource(R.string.missing_book_search), { query = it },
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp).onFocusChanged { isSearching = it.isFocused }
                )
            }
            if (matches.isEmpty) {
                item {
                    Text(
                        text = stringResource(R.string.missing_book_no_match),
                        modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            val choose = { candidate: BookInfo -> chosenId = candidate.id.takeIf { it != chosenId } }
            replacements(R.string.missing_book_likely, matches.likely, bookCoverManager, chosenId, choose)
            // On its own the list needs no name
            replacements(R.string.missing_book_others.takeIf { matches.likely.isNotEmpty() }, matches.others, bookCoverManager, chosenId, choose)
            // A short list must not pull the field down again
            if (isSearching || query.isNotEmpty()) item(key = "room") { Spacer(Modifier.fillParentMaxHeight(.8f)) }
        }

        if (isForgetting) {
            AlertDialog(
                onDismissRequest = { isForgetting = false },
                title = { Text(stringResource(R.string.missing_book_forget_question)) },
                text = { Text(stringResource(R.string.missing_book_forget_summary)) },
                confirmButton = {
                    TextButton(onClick = {
                        isForgetting = false
                        onForgetBook()
                    }) { Text(stringResource(R.string.missing_book_forget_action), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { isForgetting = false }) { Text(stringResource(R.string.cancel)) } }
            )
        }
    }
}

/** The book, and what is kept of it. */
@Composable
private fun MissingBook(book: BookInfo, look: BookLook?, isFound: Boolean) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            FlatBook(look, book.readFraction, Modifier.width(COVER_WIDTH), missing = rememberMissingMark(!isFound))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = book.name(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                val authors = book.authorsToString(", ").trim()
                if (authors.isNotEmpty()) Text(text = authors, style = MaterialTheme.typography.bodyLarge, color = quiet, maxLines = 2)
                val place = book.lastPosition?.posText?.split('/')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
                val kept = listOfNotNull(
                    place?.let { stringResource(R.string.home_page_of, it[0], it[1]) },
                    book.bookmarkCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.missing_book_bookmarks, it, it) }
                )
                if (kept.isNotEmpty()) Text(text = kept.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = quiet)
            }
        }
        Text(
            text = stringResource(if (isFound) R.string.missing_book_found_message else R.string.missing_book_message),
            modifier = Modifier.padding(top = 22.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun LazyListScope.replacements(
    title: Int?,
    books: List<BookInfo>,
    covers: BookCoverManager?,
    chosenId: Long?,
    onChoose: (BookInfo) -> Unit
) {
    if (books.isEmpty()) return
    if (title != null) {
        item(key = "title$title") {
            Text(
                text = stringResource(title),
                modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 16.dp, bottom = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    items(books, key = { it.id ?: it.hashCode() }, contentType = { "book" }) { Replacement(it, covers, it.id == chosenId) { onChoose(it) } }
}

@Composable
private fun Replacement(book: BookInfo, covers: BookCoverManager?, isChosen: Boolean, onChoose: () -> Unit) {
    val look by rememberBookLook(book, covers, with(LocalDensity.current) { 46.dp.roundToPx() })
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CHAPTER_MARGIN - 10.dp)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onChoose)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlatBook(look, readFraction = null, modifier = Modifier.width(46.dp), selected = isChosen)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = book.name(),
                style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 21.sp),
                color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            // Two copies of the same book only differ in the name of the file
            for (line in listOf(book.authorsToString(", ").trim(), book.fileInfo.fileName.orEmpty())) {
                if (line.isEmpty()) continue
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun Ending(text: String?, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (text != null) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(action) }
    }
}

@Composable
private fun BookInfo.name(): String = title?.ifBlank { null } ?: fileInfo.fileName ?: stringResource(R.string.untitled)

private val COVER_WIDTH = 104.dp

/** The place of the search field: below the title, the book, what can be done, and the heading of the list. */
private const val SEARCH_ITEM = 4

/** @property likely may be the same book: something in its name is the same. */
internal class Replacements(val likely: List<BookInfo>, val others: List<BookInfo>) {
    val isEmpty get() = likely.isEmpty() && others.isEmpty()

    /** The books in which each word of [query] can be found. */
    fun matching(query: String): Replacements {
        val words = query.trim().lowercase().split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return this
        fun List<BookInfo>.matching() = filter { book ->
            val text = "${book.title} ${book.authorsToString(" ")} ${book.series.orEmpty()} ${book.fileInfo.fileName}".lowercase()
            words.all { it in text }
        }
        return Replacements(likely.matching(), others.matching())
    }
}

/** The books that have a file, those apart that are most likely the same one. */
internal fun findReplacements(missing: BookInfo, books: List<BookInfo>): Replacements {
    val words = wordsOf(missing.title) + wordsOf(missing.fileInfo.fileName?.substringBeforeLast('.'))
    val authors = missing.authors.orEmpty().flatMap(::wordsOf).toSet()
    val (likely, others) = books
        .filter { it.id != missing.id && !it.isGhostBook }
        .map { book -> book to (wordsOf(book.title) + wordsOf(book.fileInfo.fileName?.substringBeforeLast('.'))).count { it in words } }
        .partition { it.second > 0 }
    fun byAuthor(book: BookInfo) = book.authors.orEmpty().flatMap(::wordsOf).toSet().count { it in authors }
    return Replacements(
        likely.sortedWith(compareByDescending<Pair<BookInfo, Int>> { it.second * 2 + byAuthor(it.first) }.thenBy { it.first.title.orEmpty().lowercase() }).map { it.first },
        others.map { it.first }.sortedBy { (it.title ?: it.fileInfo.fileName).orEmpty().lowercase() }
    )
}

/** Words like "the" are in every title. */
private fun wordsOf(text: String?): Set<String> =
    text.orEmpty().lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filterTo(HashSet()) { it.length > 3 || it.any(Char::isDigit) }
