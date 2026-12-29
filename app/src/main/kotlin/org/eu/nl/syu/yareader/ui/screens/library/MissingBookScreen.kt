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

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.library.FileState
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberLockMark
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.components.rememberStorageAccessRequest
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Serializable
data class MissingBookRoute(val filePath: String, val bookId: Long? = null)

private enum class FolderSearch { NotDone, Running, NotThere, Failed }

/**
 * For a book in the library whose file is gone: it can be searched for, another copy can take its place
 * with everything that was read, or the book can be given up.
 *
 * As long as the app only can't get to the file, nothing says that it is gone, and this page helps with that instead.
 *
 * @param state it can change while this page is open.
 * @param folderName the folder that can be searched, null if none has been set up.
 * @param onSearchFolder looks through the folder. It returns false if that was not possible.
 * @param onLookAgain finds out the [state] again.
 */
@Composable
internal fun MissingBookScreen(
    book: BookInfo,
    state: FileState,
    folderName: String?,
    libraryBooks: List<BookInfo>,
    bookCoverManager: BookCoverManager?,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onOpenBook: () -> Unit,
    onSearchFolder: suspend () -> Boolean,
    onLookAgain: () -> Unit,
    onChooseFolder: suspend (Uri) -> Unit,
    onTreatAsMissing: () -> Unit,
    onAddFile: () -> Unit,
    onForgetBook: () -> Unit,
    onUseBook: (BookInfo) -> Unit
) {
    val isFound = state == FileState.FOUND
    var isTreatedAsMissing by rememberSaveable { mutableStateOf(false) }
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var search by remember { mutableStateOf(FolderSearch.NotDone) }
    fun searchFolder() {
        scope.launch {
            search = FolderSearch.Running
            search = if (onSearchFolder()) FolderSearch.NotThere else FolderSearch.Failed
        }
    }
    val copies = remember(book.id, libraryBooks) { findReplacements(book, libraryBooks) }
    val look by rememberBookLook(book, bookCoverManager, with(LocalDensity.current) { COVER_WIDTH.roundToPx() })

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        if (state == FileState.NO_ACCESS && !isTreatedAsMissing) {
            OutOfReach(
                book, look, folderName, showIncognitoStrip, onBack, onLookAgain, onChooseFolder,
                onTreatAsMissing = {
                    isTreatedAsMissing = true
                    onTreatAsMissing()
                }
            )
        } else if (isChoosing && !isFound) {
            BackHandler { isChoosing = false }
            ChooseCopy(book, look, copies, bookCoverManager, showIncognitoStrip, onBack = { isChoosing = false }, onUseBook = onUseBook)
        } else {
            WhatNow(
                book, look, isFound, folderName, hasCopies = !copies.isEmpty, showIncognitoStrip = showIncognitoStrip,
                search = search, onBack = onBack, onOpenBook = onOpenBook, onSearchFolder = ::searchFolder, onAddFile = onAddFile,
                onChooseCopy = { isChoosing = true }, onForgetBook = onForgetBook
            )
        }
    }
}

@Composable
private fun WhatNow(
    book: BookInfo,
    look: BookLook?,
    isFound: Boolean,
    folderName: String?,
    hasCopies: Boolean,
    search: FolderSearch,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onOpenBook: () -> Unit,
    onSearchFolder: () -> Unit,
    onAddFile: () -> Unit,
    onChooseCopy: () -> Unit,
    onForgetBook: () -> Unit
) {
    var isForgetting by rememberSaveable { mutableStateOf(false) }
    ChapterScreen(
        title = stringResource(if (isFound) Res.string.missing_book_found_title else Res.string.missing_book_title),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        marble = look?.colors?.marble,
        seed = look?.colors?.seed ?: 0f
    ) {
        item {
            MissingBook(
                book, look, isFound,
                message = when {
                    isFound -> stringResource(Res.string.missing_book_found_message)
                    search == FolderSearch.NotThere && folderName != null -> stringResource(Res.string.missing_book_not_in_folder, folderName)
                    search == FolderSearch.Failed && folderName != null -> stringResource(Res.string.missing_book_search_failed, folderName)
                    else -> stringResource(Res.string.missing_book_message)
                }
            )
        }
        item {
            Column(
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN).padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (isFound) {
                    Option(Icons.AutoMirrored.Outlined.MenuBook, stringResource(Res.string.home_continue_reading), null, isMain = true, onClick = onOpenBook)
                    return@Column
                }
                Text(
                    text = stringResource(Res.string.missing_book_question),
                    modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (folderName != null) {
                    val isRunning = search == FolderSearch.Running
                    Option(
                        icon = Icons.Outlined.Search,
                        title = when (search) {
                            FolderSearch.NotDone -> stringResource(Res.string.missing_book_search_folder)
                            FolderSearch.Running -> stringResource(Res.string.missing_book_searching, folderName)
                            else -> stringResource(Res.string.missing_book_search_again)
                        },
                        text = stringResource(
                            if (search == FolderSearch.NotThere) Res.string.missing_book_search_again_summary else Res.string.missing_book_search_folder_summary,
                            folderName
                        ),
                        isMain = search == FolderSearch.NotDone || isRunning,
                        isRunning = isRunning,
                        onClick = onSearchFolder
                    )
                }
                // What is the next best thing once the folder has been searched
                if (folderName == null || search == FolderSearch.NotThere || search == FolderSearch.Failed) {
                    Option(
                        Icons.Outlined.FileOpen, stringResource(Res.string.missing_book_add), stringResource(Res.string.missing_book_add_summary),
                        opensPage = true, onClick = onAddFile
                    )
                }
                if (hasCopies) {
                    Option(
                        Icons.Outlined.SwapHoriz, stringResource(Res.string.missing_book_copy), stringResource(Res.string.missing_book_copy_summary),
                        opensPage = true, onClick = onChooseCopy
                    )
                }
                Option(
                    Icons.Outlined.Delete, stringResource(Res.string.missing_book_forget), stringResource(Res.string.missing_book_forget_summary),
                    onClick = { isForgetting = true }
                )
            }
        }
    }

    if (isForgetting) {
        AlertDialog(
            onDismissRequest = { isForgetting = false },
            title = { Text(stringResource(Res.string.missing_book_forget_question)) },
            text = { Text(stringResource(Res.string.missing_book_forget_summary)) },
            confirmButton = {
                TextButton(onClick = {
                    isForgetting = false
                    onForgetBook()
                }) { Text(stringResource(Res.string.missing_book_forget_action), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { isForgetting = false }) { Text(stringResource(Res.string.cancel)) } }
        )
    }
}

/** The file may well be where it was, but the app can't look there now. */
@Composable
private fun OutOfReach(
    book: BookInfo,
    look: BookLook?,
    folderName: String?,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onLookAgain: () -> Unit,
    onChooseFolder: suspend (Uri) -> Unit,
    onTreatAsMissing: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isInFolder = book.fileInfo.address?.isInLibrary == true
    val needsPermission = !isInFolder && !AndroidUtils.checkStoragePermissions(context)
    var isChoosing by remember { mutableStateOf(false) }
    val folders = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            isChoosing = true
            onChooseFolder(uri)
            isChoosing = false
        }
    }
    val requestAccess = rememberStorageAccessRequest(onLookAgain)

    ChapterScreen(
        title = stringResource(Res.string.book_out_of_reach_title),
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        marble = look?.colors?.marble,
        seed = look?.colors?.seed ?: 0f
    ) {
        item {
            MissingBook(
                book, look, isFound = true,
                message = when {
                    needsPermission -> stringResource(Res.string.book_out_of_reach_permission)
                    !isInFolder -> stringResource(Res.string.book_out_of_reach_message)
                    folderName == null -> stringResource(Res.string.book_out_of_reach_no_folder)
                    else -> stringResource(Res.string.book_out_of_reach_folder, folderName)
                }
            )
        }
        item {
            Column(
                modifier = Modifier.padding(horizontal = CHAPTER_MARGIN).padding(top = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (needsPermission) {
                    Option(Icons.Outlined.LockOpen, stringResource(Res.string.book_out_of_reach_allow), null, isMain = true, onClick = requestAccess)
                } else if (!isInFolder || folderName != null) {
                    Option(
                        Icons.Outlined.Refresh, stringResource(Res.string.startup_retry), stringResource(Res.string.book_out_of_reach_retry_summary),
                        isMain = true, onClick = onLookAgain
                    )
                }
                if (isInFolder) {
                    Option(
                        Icons.Outlined.FolderOpen, stringResource(Res.string.book_out_of_reach_choose), stringResource(Res.string.book_out_of_reach_choose_summary),
                        isMain = folderName == null, isRunning = isChoosing, onClick = { folders.launch(null) }
                    )
                }
                Option(
                    Icons.AutoMirrored.Outlined.HelpOutline, stringResource(Res.string.book_out_of_reach_missing),
                    stringResource(Res.string.book_out_of_reach_missing_summary), opensPage = true, onClick = onTreatAsMissing
                )
            }
        }
    }
}

/** A large button that says what it does. */
@Composable
private fun Option(
    icon: ImageVector,
    title: String,
    text: String?,
    isMain: Boolean = false,
    isRunning: Boolean = false,
    opensPage: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        enabled = !isRunning,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isMain) colors.primary else colors.surfaceContainerHigh,
        contentColor = if (isMain) colors.onPrimary else colors.onSurface
    ) {
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isRunning) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp), color = LocalContentColor.current, strokeWidth = 2.5.dp)
            } else {
                Icon(icon, contentDescription = null, tint = if (isMain) LocalContentColor.current else colors.primary)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                if (text != null) Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = .82f))
            }
            if (opensPage) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

/** The books of the library, to pick the one that is the same as [book]. */
@Composable
private fun ChooseCopy(
    book: BookInfo,
    look: BookLook?,
    copies: Replacements,
    covers: BookCoverManager?,
    showIncognitoStrip: Boolean,
    onBack: () -> Unit,
    onUseBook: (BookInfo) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    // Nothing is chosen beforehand: it can't be undone
    var chosenId by rememberSaveable { mutableStateOf<Long?>(null) }
    val matches = remember(copies, query) { copies.matching(query) }
    val chosen = remember(copies, chosenId) { (copies.likely + copies.others).firstOrNull { it.id == chosenId } }

    val list = rememberLazyListState()
    var isSearching by remember { mutableStateOf(false) }
    // Room for the back button, and for what is found above the keyboard
    val searchTop = with(LocalDensity.current) { (WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 60.dp).roundToPx() }
    LaunchedEffect(isSearching) { if (isSearching) list.animateScrollToItem(SEARCH_ITEM, -searchTop) }

    ChapterScreen(
        title = stringResource(Res.string.missing_book_choose_title),
        subtitle = stringResource(Res.string.missing_book_choose_message, book.name()),
        state = list,
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        marble = look?.colors?.marble,
        seed = look?.colors?.seed ?: 0f,
        bar = if (chosen == null) null else {
            { Ending(stringResource(Res.string.missing_book_moves, chosen.name()), stringResource(Res.string.missing_book_use)) { onUseBook(chosen) } }
        }
    ) {
        item(key = "search") {
            SearchField(
                query, stringResource(Res.string.missing_book_search), { query = it },
                Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp).onFocusChanged { isSearching = it.isFocused }
            )
        }
        if (matches.isEmpty) {
            item {
                Text(
                    text = stringResource(Res.string.missing_book_no_match),
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val choose = { copy: BookInfo -> chosenId = copy.id.takeIf { it != chosenId } }
        replacements(Res.string.missing_book_likely, matches.likely, covers, chosenId, choose)
        // On its own the list needs no name
        replacements(Res.string.missing_book_others.takeIf { matches.likely.isNotEmpty() }, matches.others, covers, chosenId, choose)
        // A short list must not pull the field down again
        if (isSearching || query.isNotEmpty()) item(key = "room") { Spacer(Modifier.fillParentMaxHeight(.8f)) }
    }
}

/** The book, and what is kept of it. */
@Composable
private fun MissingBook(book: BookInfo, look: BookLook?, isFound: Boolean, message: String) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            FlatBook(look, book.readFraction, Modifier.width(COVER_WIDTH), missing = rememberMissingMark(!isFound), lock = rememberLockMark(book.isEncrypted))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = book.name(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                val authors = book.authorsToString(", ").trim()
                if (authors.isNotEmpty()) Text(text = authors, style = MaterialTheme.typography.bodyLarge, color = quiet, maxLines = 2)
                val place = book.lastPosition?.posText?.split('/')?.mapNotNull { it.trim().toIntOrNull() }?.takeIf { it.size == 2 }
                val kept = listOfNotNull(
                    place?.let { stringResource(Res.string.home_page_of, it[0], it[1]) },
                    book.bookmarkCount.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.missing_book_bookmarks, it, it) }
                )
                if (kept.isNotEmpty()) Text(text = kept.joinToString(" · "), style = MaterialTheme.typography.bodyMedium, color = quiet)
            }
        }
        Text(
            text = message,
            modifier = Modifier.padding(top = 22.dp),
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun LazyListScope.replacements(
    title: StringResource?,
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
private fun Ending(text: String, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier.widthIn(max = 680.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Button(onClick = onAction, shape = MaterialTheme.shapes.small) { Text(action) }
    }
}

@Composable
private fun BookInfo.name(): String = title?.ifBlank { null } ?: fileInfo.fileName ?: stringResource(Res.string.untitled)

private val COVER_WIDTH = 104.dp

/** The place of the search field, below the title. */
private const val SEARCH_ITEM = 1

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
