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

@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.engine.EngineDocument
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.library.BookDecryptOutcome
import org.eu.nl.syu.yareader.library.DecryptFailure
import org.eu.nl.syu.yareader.library.canDecryptBooks
import org.eu.nl.syu.yareader.library.decryptLibraryBook
import org.eu.nl.syu.yareader.library.getReadableUri
import org.eu.nl.syu.yareader.library.loadDocument
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.ui.components.book.BackButton
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.StatusBarGround
import org.eu.nl.syu.yareader.ui.components.book.bookPlace
import org.eu.nl.syu.yareader.ui.components.book.readFraction
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberLockMark
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.components.message
import org.eu.nl.syu.yareader.ui.components.overview.CoverPreviewDialog
import org.eu.nl.syu.yareader.ui.components.rememberExtensionActions
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.Literata

private val overviewLog = SRLog.create("BookOverview")

internal data class BookOverviewChapterUi(
    val page: Int,
    val title: String,
    val level: Int
)

@Composable
fun BookOverviewScreen(
    initialBookInfo: BookInfo,
    bookCoverManager: BookCoverManager?,
    showIncognitoStrip: Boolean = false,
    isCurrentScreen: Boolean = true,
    onClose: () -> Unit,
    onOpenBook: (BookInfo) -> Unit,
    onEditBookInfo: (BookInfo) -> Unit,
    onShowReadingHistory: (BookInfo) -> Unit,
    onShowBookmarks: (BookInfo) -> Unit,
    onOpenChapter: (BookInfo, Int) -> Unit,
    onDeleteBook: (BookInfo) -> Unit,
    dbServiceAccessor: DBServiceAccessor? = null,
    onBookDecrypted: (BookInfo) -> Unit = {}
) {
    val context = LocalContext.current
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val coverWidth = if (isWide) 260.dp else 148.dp
    var decryptedBook by remember(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA) { mutableStateOf<BookInfo?>(null) }
    val book = decryptedBook ?: initialBookInfo
    val look by rememberBookLook(book, bookCoverManager, with(LocalDensity.current) { coverWidth.roundToPx() })
    val genresCollection by rememberGenresCollectionAsync(context)
    val chapters by produceState<List<BookOverviewChapterUi>?>(null, book.id, book.fileInfo.pathNameWA, book.isEncrypted, bookCoverManager) {
        // The covers come from the engine: without them it isn't there yet
        if (book.isEncrypted) value = emptyList()
        else if (bookCoverManager != null) value = loadCachedChapters(context, book, dbServiceAccessor)
    }
    val quoteVersion by LastBookSnapshot.quoteVersion.collectAsState()
    val quote by produceState("", book.id, book.isEncrypted, quoteVersion) {
        value = if (book.isEncrypted) "" else withContext(Dispatchers.IO) {
            LastBookSnapshot.readQuote(context, book)
        }
    }
    var showCoverPreview by rememberSaveable(book.id) { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var showDecryptDialog by rememberSaveable(book.id, book.fileInfo.pathNameWA) { mutableStateOf(false) }

    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        onClose()
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.are_you_sure_you_want_to_delete_this_book_)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeleteBook(book)
                }) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showCoverPreview) {
        CoverPreviewDialog(
            bitmap = look?.cover?.asAndroidBitmap(),
            contentDescription = stringResource(R.string.book_cover),
            onDismiss = { showCoverPreview = false },
            showIncognitoStrip = showIncognitoStrip,
            aspectRatio = look?.aspectRatio ?: LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO
        ) {}
    }

    val encryption = book.encryption?.takeIf { it.isEncrypted }
    if (showDecryptDialog && encryption != null) {
        DecryptBookDialog(
            book = book,
            encryption = encryption,
            dbServiceAccessor = dbServiceAccessor,
            onDismiss = { showDecryptDialog = false },
            onDecrypted = { saved ->
                decryptedBook = saved
                onBookDecrypted(saved)
            }
        )
    }

    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        val side = if (isWide) 40.dp else 20.dp
        Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val state = rememberLazyListState()
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = 40.dp)
            ) {
                item {
                    BookHeader(
                        book = book,
                        look = look,
                        isWide = isWide,
                        coverWidth = coverWidth,
                        side = side,
                        onCoverClick = { showCoverPreview = true },
                        onOpenBook = { onOpenBook(book) },
                        tools = {
                            BookTools(
                                book = book,
                                onShowBookmarks = { onShowBookmarks(book) },
                                onShowHistory = { onShowReadingHistory(book) },
                                onEdit = { onEditBookInfo(book) },
                                onShowCover = { showCoverPreview = true },
                                onDelete = { showDeleteConfirm = true }
                            )
                        }
                    )
                }
                book.encryption?.takeIf { it.isEncrypted }?.let { bookEncryption ->
                    item {
                        // Re-read once the extensions have been loaded, which takes a moment at start
                        val installed by ExtensionManager.get(context).extensions.collectAsState()
                        val canDecrypt = remember(installed, bookEncryption) { canDecryptBooks(context, bookEncryption) }
                        Column(modifier = Modifier.padding(start = side, end = side, top = 28.dp)) {
                            BookSectionTitle(stringResource(R.string.encrypted_book_title))
                            Text(
                                text = bookEncryption.message(context),
                                modifier = Modifier.padding(top = 10.dp),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (canDecrypt) {
                                Button(
                                    onClick = { showDecryptDialog = true },
                                    modifier = Modifier.padding(top = 14.dp)
                                ) {
                                    Text(stringResource(R.string.decrypt_book))
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.decrypt_book_needs_extension),
                                    modifier = Modifier.padding(top = 10.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item { BookDescription(book.description.orEmpty(), Modifier.padding(start = side, end = side, top = 28.dp)) }
                val genres = genresCollection?.let { buildGenreLabels(book, it) }.orEmpty()
                if (genres.isNotEmpty()) {
                    item { BookGenres(genres, Modifier.padding(start = side, end = side, top = 20.dp)) }
                }
                if (quote.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.padding(start = side, end = side, top = 28.dp)) {
                            BookSectionTitle(stringResource(R.string.book_where_you_stopped))
                            Text(
                                text = quote,
                                modifier = Modifier.padding(top = 10.dp),
                                style = TextStyle(fontFamily = Literata, fontSize = 19.sp, lineHeight = 29.sp)
                            )
                        }
                    }
                }
                val list = chapters
                if (list == null || list.isNotEmpty()) {
                    item { BookSectionTitle(stringResource(R.string.action_toc), Modifier.padding(start = side, end = side, top = 32.dp, bottom = 6.dp)) }
                }
                if (list == null) {
                    item {
                        LinearProgressIndicator(modifier = Modifier.padding(horizontal = side, vertical = 12.dp).width(120.dp))
                    }
                } else {
                    itemsIndexed(list, contentType = { _, _ -> "chapter" }) { index, chapter ->
                        ChapterRow(chapter, side, onClick = { onOpenChapter(book, index) })
                    }
                }
            }
            if (!showIncognitoStrip) StatusBarGround { state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0 }
            BackButton(onClose, Modifier.statusBarPaddingIfHidden(showIncognitoStrip).padding(start = side - 8.dp, top = 8.dp))
        }
    }
}

@Composable
private fun DecryptBookDialog(
    book: BookInfo,
    encryption: BookEncryption,
    dbServiceAccessor: DBServiceAccessor?,
    onDismiss: () -> Unit,
    onDecrypted: (BookInfo) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isDecrypting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<DecryptFailure?>(null) }

    fun startDecryption() {
        if (dbServiceAccessor == null) {
            error = DecryptFailure.Damaged
            return
        }
        error = null
        isDecrypting = true
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                decryptLibraryBook(context, dbServiceAccessor, book)
            }
            isDecrypting = false
            when (outcome) {
                is BookDecryptOutcome.Success -> {
                    onDecrypted(outcome.book)
                    onDismiss()
                }
                is BookDecryptOutcome.Failure -> error = outcome.reason
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!isDecrypting) onDismiss() },
        title = { Text(stringResource(R.string.decrypt_book_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.decrypt_book_message, encryption.scheme ?: "").replace("  ", " "),
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = stringResource(R.string.decrypt_book_keys_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isDecrypting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.height(20.dp).width(20.dp),
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = stringResource(R.string.decrypt_book_working),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                error?.let { reason ->
                    Text(
                        text = stringResource(when (reason) {
                            DecryptFailure.NoExtension -> R.string.decrypt_book_needs_extension
                            DecryptFailure.MissingKey -> R.string.decrypt_book_error_missing_key
                            DecryptFailure.WrongKey -> R.string.decrypt_book_error_wrong_key
                            DecryptFailure.Unsupported -> R.string.decrypt_book_error_unsupported
                            DecryptFailure.Damaged -> R.string.decrypt_book_error_damaged
                        }),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !isDecrypting, onClick = { startDecryption() }) {
                Text(stringResource(R.string.decrypt_book))
            }
        },
        dismissButton = {
            TextButton(enabled = !isDecrypting, onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/** The book lies half on its own endpaper. */
@Composable
private fun BookHeader(
    book: BookInfo,
    look: BookLook?,
    isWide: Boolean,
    coverWidth: Dp,
    side: Dp,
    onCoverClick: () -> Unit,
    onOpenBook: () -> Unit,
    tools: @Composable () -> Unit
) {
    // The back button stands between the status bar and the book
    val band = (if (isWide) 300.dp else 184.dp) + WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val overlap = if (isWide) 170.dp else 104.dp
    Column {
        Box {
            Endpaper(
                look?.colors?.marble, look?.colors?.seed ?: 0f,
                modifier = Modifier.fillMaxWidth().height(band + ENDPAPER_TAIL)
            )
            Row(
                modifier = Modifier.padding(start = side, end = side, top = band - overlap),
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 36.dp else 20.dp)
            ) {
                FlatBook(
                    look = look,
                    readFraction = book.readFraction,
                    missing = rememberMissingMark(book.isGhostBook),
                    lock = rememberLockMark(book.isEncrypted),
                    modifier = Modifier
                        .width(coverWidth)
                        .bookPlace(book, look)
                        .clickable(onClickLabel = stringResource(R.string.expand_book_cover), onClick = onCoverClick)
                )
                Column(modifier = Modifier.weight(1f).padding(top = overlap + if (isWide) 24.dp else 14.dp)) {
                    BookTitle(book, if (isWide) 36f else 23f)
                    if (isWide) {
                        ReadButton(book, onOpenBook, Modifier.padding(top = 22.dp))
                        Box(modifier = Modifier.padding(top = 14.dp)) { tools() }
                    }
                }
            }
        }
        if (!isWide) {
            Column(modifier = Modifier.padding(start = side, end = side, top = 24.dp)) {
                ReadButton(book, onOpenBook)
                Box(modifier = Modifier.padding(top = 10.dp)) { tools() }
            }
        }
    }
}

@Composable
private fun BookTitle(book: BookInfo, size: Float) {
    val title = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(R.string.untitled)
    val scaled = if (title.length > 38) size * .78f else size
    Text(
        text = title,
        style = TextStyle(fontFamily = Literata, fontWeight = FontWeight.SemiBold, fontSize = scaled.sp, lineHeight = (scaled * 1.18f).sp),
        maxLines = 5,
        overflow = TextOverflow.Ellipsis
    )
    val authors = book.authorsToString(", ").trim()
    if (authors.isNotBlank()) {
        Text(
            text = authors,
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    val series = buildSeriesText(book)
    if (series.isNotBlank()) {
        Text(
            text = series,
            modifier = Modifier.padding(top = 2.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ReadButton(book: BookInfo, onOpenBook: () -> Unit, modifier: Modifier = Modifier) {
    val read = book.readFraction ?: 0f
    val page = book.lastPosition?.posText?.substringBefore('/')?.trim()?.toIntOrNull()
    Button(
        onClick = onOpenBook,
        modifier = modifier.fillMaxWidth().heightIn(min = 54.dp),
        shape = MaterialTheme.shapes.small
    ) {
        Text(
            text = when {
                read >= .995f -> stringResource(R.string.book_read_again)
                read > 0f && page != null -> stringResource(R.string.book_continue_from_page, page)
                read > 0f -> stringResource(R.string.home_continue_reading)
                else -> stringResource(R.string.book_start_reading)
            },
            style = MaterialTheme.typography.titleMedium
        )
    }
}

@Composable
private fun BookTools(
    book: BookInfo,
    onShowBookmarks: () -> Unit,
    onShowHistory: () -> Unit,
    onEdit: () -> Unit,
    onShowCover: () -> Unit,
    onDelete: () -> Unit
) {
    var showMore by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val extensionActions = rememberExtensionActions(ExtensionPlace.BOOK)
    Row(modifier = Modifier.fillMaxWidth()) {
        BookTool(Icons.Outlined.BookmarkBorder, stringResource(R.string.action_bookmarks), onShowBookmarks, Modifier.weight(1f))
        BookTool(Icons.Outlined.History, stringResource(R.string.action_history), onShowHistory, Modifier.weight(1f))
        BookTool(Icons.Outlined.Edit, stringResource(R.string.book_edit), onEdit, Modifier.weight(1f))
        Box(modifier = Modifier.weight(1f)) {
            BookTool(Icons.Outlined.MoreHoriz, stringResource(R.string.tab_more), { showMore = true }, Modifier.fillMaxWidth())
            DropdownMenu(expanded = showMore, onDismissRequest = { showMore = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.expand_book_cover)) },
                    leadingIcon = { Icon(Icons.Outlined.Image, contentDescription = null) },
                    onClick = {
                        showMore = false
                        onShowCover()
                    }
                )
                for (button in extensionActions) {
                    DropdownMenuItem(
                        text = { Text(button.title) },
                        leadingIcon = { Icon(Icons.Outlined.Extension, contentDescription = null) },
                        onClick = {
                            showMore = false
                            button.run(context, book = book)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        showMore = false
                        onDelete()
                    }
                )
            }
        }
    }
}

@Composable
internal fun BookTool(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier) {
    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null)
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun BookSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(text = text, modifier = modifier, style = MaterialTheme.typography.titleLarge, fontFamily = Literata, fontWeight = FontWeight.SemiBold)
}

@Composable
internal fun BookDescription(description: String, modifier: Modifier = Modifier) {
    val text = remember(description) { AndroidUtils.sanitizeHtmlText(description).orEmpty().trim() }
    if (text.isEmpty()) return
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    var isCut by remember(text) { mutableStateOf(false) }
    Column(modifier = modifier.clickable(enabled = isCut || isExpanded) { isExpanded = !isExpanded }) {
        Text(
            text = text,
            style = TextStyle(fontFamily = Literata, fontSize = 17.sp, lineHeight = 26.sp),
            maxLines = if (isExpanded) Int.MAX_VALUE else 5,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { if (!isExpanded) isCut = it.hasVisualOverflow }
        )
        if (isCut || isExpanded) {
            Text(
                text = stringResource(if (isExpanded) R.string.less else R.string.more),
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun BookGenres(genres: List<String>, modifier: Modifier = Modifier) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    FlowRow(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        (if (isExpanded) genres else genres.take(5)).forEach { label -> GenreChip(label = label, selected = false, onClick = {}) }
        if (genres.size > 5) {
            FilterChip(
                selected = isExpanded,
                onClick = { isExpanded = !isExpanded },
                label = { Text(stringResource(if (isExpanded) R.string.less else R.string.more)) }
            )
        }
    }
}

@Composable
private fun ChapterRow(chapter: BookOverviewChapterUi, side: Dp, onClick: () -> Unit) {
    Column(modifier = Modifier.clickable(onClick = onClick)) {
        Text(
            text = chapter.title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = side + ((chapter.level - 1).coerceIn(0, 4) * 18).dp, end = side, top = 15.dp, bottom = 15.dp),
            style = TextStyle(fontFamily = Literata, fontSize = 17.sp, lineHeight = 23.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = side), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

private suspend fun loadCachedChapters(
    context: android.content.Context,
    book: BookInfo,
    dbServiceAccessor: DBServiceAccessor?
): List<BookOverviewChapterUi> {
    BookOverviewCache.load(dbServiceAccessor, book)?.let { return it }
    val chapters = loadChapters(context, book)
    if (dbServiceAccessor != null) BookOverviewCache.save(dbServiceAccessor, book, chapters)
    return chapters
}

private fun buildSeriesText(book: BookInfo): String {
    val series = book.series?.trim().orEmpty()
    if (series.isEmpty()) return ""
    return book.seriesNumber?.let { "$series, #$it" } ?: series
}

private fun buildGenreLabels(book: BookInfo, genresCollection: GenresCollection): List<String> {
    val labels = ArrayList<String>()
    book.genresIds.orEmpty().sorted().forEach { id ->
        genresCollection.byId(id)?.name?.let(labels::add)
    }
    book.unsupportedGenres.orEmpty().sorted().forEach(labels::add)
    return labels.distinct()
}

private suspend fun loadChapters(context: android.content.Context, book: BookInfo): List<BookOverviewChapterUi> {
    val deferred = CompletableDeferred<List<BookOverviewChapterUi>>()
    BackgroundThread.postBackground(Runnable {
        try {
            val wrapper = ReaderEngines.active.createDocument()
            wrapper.createDocView()
            try {
                val path = book.fileInfo.pathNameWA ?: run {
                    deferred.complete(emptyList())
                    return@Runnable
                }
                overviewLog.info("loadChapters path=$path")
                val loaded = loadOverviewMetadata(wrapper, context, book.fileInfo, path)
                if (!loaded) {
                    deferred.complete(emptyList())
                    return@Runnable
                }
                val toc = wrapper.getTOC()
                deferred.complete(if (toc != null) flattenToc(toc) else emptyList())
            } finally {
                wrapper.recycle()
            }
        } catch (e: Exception) {
            overviewLog.debug("chapter load failed: $e")
            deferred.complete(emptyList())
        }
    })
    return deferred.await()
}

private fun loadOverviewMetadata(
    wrapper: EngineDocument,
    context: android.content.Context,
    fileInfo: FileInfo,
    path: String
): Boolean {
    val uri = fileInfo.getReadableUri(context) ?: path.toUri()
    return when (uri.scheme) {
        "content" -> {
            val stream = context.contentResolver.openInputStream(uri) ?: return false
            stream.use {
                wrapper.loadDocument(it.readBytes(), uri.lastPathSegment ?: "book_overview", metadataOnly = true)
            }
        }
        else -> wrapper.loadDocument(path, metadataOnly = true)
    }
}

private fun flattenToc(root: DocumentTOCItem): List<BookOverviewChapterUi> {
    val result = ArrayList<BookOverviewChapterUi>()
    fun walk(node: DocumentTOCItem) {
        val title = node.name?.trim().orEmpty()
        if (title.isNotEmpty()) {
            result.add(BookOverviewChapterUi(page = node.page + 1, title = title, level = node.level))
        }
        node.children?.forEach { walk(it) }
    }
    walk(root)
    return result
}
