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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.theme.Literata

/** For a book on the shelf whose file is gone. Another file can take its place, with everything that was read. */
@Composable
internal fun MissingBookDialog(
    book: BookInfo,
    libraryBooks: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    onDismiss: () -> Unit,
    onPortBookData: (BookInfo) -> Unit
) {
    val candidates = remember(book.id, libraryBooks) { rankReplacements(book, libraryBooks) }
    // Nothing is chosen beforehand: it can't be undone
    var chosenId by rememberSaveable(book.id) { mutableStateOf<Long?>(null) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.widthIn(max = 520.dp)) {
            Column(modifier = Modifier.padding(top = 24.dp)) {
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    item { MissingBookHeader(book, bookCoverManager) }
                    if (candidates.isNotEmpty()) {
                        item {
                            Text(
                                text = stringResource(R.string.missing_book_other_file),
                                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 18.dp, bottom = 10.dp),
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    items(candidates, key = { it.id ?: it.hashCode() }) { candidate ->
                        Replacement(candidate, bookCoverManager, isChosen = candidate.id == chosenId, onChoose = { chosenId = candidate.id })
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                    if (candidates.isNotEmpty()) {
                        Button(
                            onClick = { candidates.firstOrNull { it.id == chosenId }?.let(onPortBookData) },
                            enabled = chosenId != null,
                            shape = MaterialTheme.shapes.small
                        ) { Text(stringResource(R.string.missing_book_use)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissingBookHeader(book: BookInfo, covers: BookCoverManager?) {
    Column(modifier = Modifier.padding(horizontal = 24.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(book, covers, 84.dp)
            Column {
                Text(
                    text = stringResource(R.string.missing_book_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = book.title?.ifBlank { null } ?: book.fileInfo.fileName.orEmpty(),
                    modifier = Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = stringResource(R.string.missing_book_message),
            modifier = Modifier.padding(top = 20.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

@Composable
private fun Replacement(book: BookInfo, covers: BookCoverManager?, isChosen: Boolean, onChoose: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .clip(MaterialTheme.shapes.small)
            .selectable(selected = isChosen, role = Role.RadioButton, onClick = onChoose)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(book, covers, 40.dp, isChosen)
        Column {
            Text(
                text = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
                style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 19.sp),
                color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val authors = book.authorsToString(", ").trim()
            if (authors.isNotEmpty()) {
                Text(
                    text = authors,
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
private fun Cover(book: BookInfo, covers: BookCoverManager?, width: Dp, selected: Boolean = false) {
    val look by rememberBookLook(book, covers, with(LocalDensity.current) { width.roundToPx() })
    FlatBook(
        look, book.readFraction.takeIf { width > 60.dp }, Modifier.width(width),
        selected = selected, missing = rememberMissingMark(book.isGhostBook)
    )
}

/** The books that have a file, those first that are most likely the same one. */
internal fun rankReplacements(missing: BookInfo, books: List<BookInfo>): List<BookInfo> {
    val words = wordsOf(missing.title) + wordsOf(missing.fileInfo.fileName?.substringBeforeLast('.'))
    val authors = missing.authors.orEmpty().flatMap(::wordsOf).toSet()
    return books
        .filter { it.id != missing.id && !it.isGhostBook }
        .map { book ->
            val same = (wordsOf(book.title) + wordsOf(book.fileInfo.fileName?.substringBeforeLast('.'))).count { it in words }
            book to same * 2 + book.authors.orEmpty().flatMap(::wordsOf).toSet().count { it in authors }
        }
        .sortedWith(compareByDescending<Pair<BookInfo, Int>> { it.second }.thenBy { it.first.title.orEmpty().lowercase() })
        .map { it.first }
}

/** Words like "the" are in every title. */
private fun wordsOf(text: String?): Set<String> =
    text.orEmpty().lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filterTo(HashSet()) { it.length > 3 || it.any(Char::isDigit) }
