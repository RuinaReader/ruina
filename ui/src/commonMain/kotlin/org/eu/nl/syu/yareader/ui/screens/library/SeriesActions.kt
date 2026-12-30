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

@file:OptIn(ExperimentalMaterial3Api::class)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.fullWindowDialog
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.audio.naturalCompare
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.image.PictureFrame
import org.eu.nl.syu.yareader.image.PictureFraming
import org.eu.nl.syu.yareader.image.cut
import org.eu.nl.syu.yareader.image.loadPicture
import org.eu.nl.syu.yareader.ui.platform.rememberPicturePicker
import org.eu.nl.syu.yareader.library.SeriesDetector
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.book.ShelfBook
import org.eu.nl.syu.yareader.ui.components.book.rememberSeriesPicture
import org.eu.nl.syu.yareader.ui.components.book.rememberShelfCover
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** What can be done with a whole series. */
enum class SeriesAction(val label: StringResource, val icon: ImageVector) {
    Rename(Res.string.series_rename, Icons.Outlined.Edit),
    ChangeIcon(Res.string.series_icon, Icons.Outlined.Image),
    Disband(Res.string.series_disband, Icons.Outlined.LinkOff),
    Delete(Res.string.delete, Icons.Outlined.Delete)
}

/** The actions next to each other, for a bar. */
@Composable
fun SeriesTools(onAction: (SeriesAction) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth()) {
        for (action in SeriesAction.entries) {
            BookTool(action.icon, stringResource(action.label), { onAction(action) }, Modifier.weight(1f))
        }
    }
}

/** The actions below each other, for a menu. */
@Composable
fun SeriesMenuItems(onAction: (SeriesAction) -> Unit) {
    for (action in SeriesAction.entries) {
        val color = if (action == SeriesAction.Delete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        DropdownMenuItem(
            text = { Text(stringResource(action.label), color = color) },
            leadingIcon = { Icon(action.icon, contentDescription = null, tint = color) },
            onClick = { onAction(action) }
        )
    }
}

/**
 * Asks what is needed for the [action], and does it.
 *
 * This has to stay in the composition while there is no action too: a picture is chosen in another app,
 * and this one can be started again before there is an answer.
 *
 * @param onDone gets the name that the series has now; null if there is no such series any more.
 */
@Composable
fun SeriesActionDialogs(
    action: SeriesAction?,
    seriesName: String,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCovers?,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onDone: (String?) -> Unit
) {
    val allBooks by viewModel.allBooks.collectAsState()
    val icons by viewModel.seriesIcons.collectAsState()
    // This is always in the composition, and grouping a large library takes a while
    val library = remember(allBooks, action == null) { if (action == null) emptyMap() else groupBooksBySeries(allBooks) }
    val books = library[seriesName].orEmpty()
    var pictureUri by rememberSaveable { mutableStateOf<String?>(null) }
    val pickPicture = rememberPicturePicker { pictureUri = it }

    fun finish(isDone: Boolean, name: String?) {
        if (isDone) onDone(name) else {
            AppServices.current.showMessage(textOf(Res.string.series_change_failed))
            onDismiss()
        }
    }

    fun setIcon(bookId: Long?, picture: ByteArray? = null) =
        viewModel.setSeriesIcon(seriesName, bookId, picture) {
            pictureUri = null
            finish(it, seriesName)
        }

    when (action) {
        null -> Unit
        SeriesAction.Rename -> SeriesNameDialog(
            title = stringResource(Res.string.series_rename_title),
            suggested = seriesName,
            current = seriesName,
            confirm = stringResource(Res.string.save),
            takenTitle = stringResource(Res.string.series_merge_title),
            takenMessage = { stringResource(Res.string.series_merge_message, it, seriesName) },
            takenConfirm = stringResource(Res.string.series_merge),
            isTaken = { it in library },
            onDismiss = onDismiss,
            onAccept = { newName, _ -> viewModel.renameSeries(seriesName, newName) { finish(it, newName) } }
        )
        SeriesAction.ChangeIcon -> {
            val uri = pictureUri
            if (uri == null) {
                SeriesIconSheet(
                    books = books,
                    icon = icons[seriesName],
                    bookCoverManager = bookCoverManager,
                    onDismiss = onDismiss,
                    onPickPicture = {
                        pickPicture()
                    },
                    onReset = { setIcon(null) },
                    onChoose = { setIcon(it.id) }
                )
            } else {
                PositionPictureDialog(
                    uri = uri,
                    onDismiss = { pictureUri = null },
                    onAccept = { setIcon(null, it) }
                )
            }
        }
        SeriesAction.Disband -> ConfirmDialog(
            title = stringResource(Res.string.series_disband_title, seriesName),
            text = stringResource(Res.string.series_disband_message),
            confirm = stringResource(Res.string.series_disband),
            onDismiss = onDismiss,
            onConfirm = { viewModel.disbandSeries(seriesName) { finish(it, null) } }
        )
        SeriesAction.Delete -> DeleteSeriesDialog(
            seriesName = seriesName,
            bookCount = books.size,
            onDismiss = onDismiss,
            onDisband = { viewModel.disbandSeries(seriesName) { finish(it, null) } },
            onDelete = { isEverywhere ->
                onDeleteBooks(books, isEverywhere)
                onDone(null)
            }
        )
    }
}

/** Offers to disband the series first, because whoever only wants to ungroup the books may look for that under Delete. */
@Composable
private fun DeleteSeriesDialog(
    seriesName: String, bookCount: Int, onDismiss: () -> Unit, onDisband: () -> Unit, onDelete: (isEverywhere: Boolean) -> Unit
) {
    // Until it is done the dialog is still there, but it must not be done twice
    var isDecided by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.series_delete_title, seriesName)) },
        text = { Text(pluralStringResource(Res.plurals.series_delete_message, bookCount, bookCount)) },
        confirmButton = {
            fun delete(label: String, isEverywhere: Boolean, color: Color, textColor: Color) = Choice(label, color, textColor, !isDecided && bookCount > 0) {
                isDecided = true
                onDelete(isEverywhere)
            }
            val reach = deletionReach()
            val disband = Choice(stringResource(Res.string.series_delete_disband), colors.primary, colors.onPrimary, !isDecided) {
                isDecided = true
                onDisband()
            }
            val cancel = Choice(stringResource(Res.string.cancel), colors.onSurface.copy(alpha = .12f), colors.onSurface, onClick = onDismiss)
            if (reach == DeletionReach.Choice) ChoiceBlock(
                disband,
                delete(stringResource(Res.string.delete_books_everywhere), true, colors.errorContainer, colors.onErrorContainer),
                delete(stringResource(Res.string.delete_books_here), false, colors.errorContainer, colors.onErrorContainer),
                cancel
            ) else ChoiceBlock(
                disband,
                delete(pluralStringResource(Res.plurals.series_delete_books, bookCount, bookCount), reach == DeletionReach.Everywhere, colors.errorContainer, colors.onErrorContainer),
                cancel
            )
        }
    )
}

@Composable
private fun ConfirmDialog(
    title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit, isReady: Boolean = true
) {
    // Until it is done the dialog is still there, but it must not be done twice
    var isConfirmed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                enabled = isReady && !isConfirmed,
                onClick = {
                    isConfirmed = true
                    onConfirm()
                }
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

/**
 * Asks for the name of a series. If there is one of that name already, it asks whether that is meant.
 *
 * @param current the name that wouldn't change anything.
 * @param onAccept also gets whether there is a series of that name.
 */
@Composable
private fun SeriesNameDialog(
    title: String,
    suggested: String,
    current: String?,
    confirm: String,
    takenTitle: String,
    takenMessage: @Composable (String) -> String,
    takenConfirm: String,
    isTaken: (String) -> Boolean,
    onDismiss: () -> Unit,
    onAccept: (String, Boolean) -> Unit
) {
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(suggested, TextRange(0, suggested.length)))
    }
    var askIfTaken by rememberSaveable { mutableStateOf(false) }
    // Until it is done the dialog is still there, but it must not be done twice
    var isAccepted by remember { mutableStateOf(false) }
    val name = text.text.trim()

    if (askIfTaken) {
        ConfirmDialog(
            title = takenTitle,
            text = takenMessage(name),
            confirm = takenConfirm,
            onDismiss = { askIfTaken = false },
            onConfirm = { onAccept(name, true) }
        )
        return
    }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val isReady = name.isNotEmpty() && name != current && !isAccepted
    fun accept() {
        if (!isReady) return
        if (isTaken(name)) askIfTaken = true else {
            isAccepted = true
            onAccept(name, false)
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                label = { Text(stringResource(Res.string.audiobooks_series_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { accept() })
            )
        },
        confirmButton = { TextButton(onClick = { accept() }, enabled = isReady) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) } }
    )
}

/** Makes a series of the [books], wherever they are now. */
@Composable
fun NewSeriesDialog(books: List<BookInfo>, viewModel: LibraryViewModel, onDismiss: () -> Unit, onDone: () -> Unit) {
    val allBooks by viewModel.allBooks.collectAsState()
    val library = remember(allBooks) { groupBooksBySeries(allBooks) }
    val draft = remember(books) { SeriesDetector.draft(books) }

    fun finish(isDone: Boolean, message: String) {
        AppServices.current.showMessage(if (isDone) message else textOf(Res.string.series_change_failed))
        if (isDone) onDone() else onDismiss()
    }

    SeriesNameDialog(
        title = stringResource(Res.string.series_new),
        // With a name that is there already it would not be a new one
        suggested = draft.name?.takeIf { it !in library }.orEmpty(),
        current = null,
        confirm = stringResource(Res.string.series_new_create),
        takenTitle = stringResource(Res.string.series_new_taken_title),
        takenMessage = { stringResource(Res.string.series_new_taken_message, it) },
        takenConfirm = stringResource(Res.string.series_found_add),
        isTaken = { it in library },
        onDismiss = onDismiss,
        onAccept = { name, isTaken ->
            if (isTaken) viewModel.addToSeries(books, name) { finish(it, textOf(Res.string.series_books_added, name)) }
            else viewModel.createSeries(name, draft.numbers) { finish(it, textOf(Res.string.series_new_created, name)) }
        }
    )
}

/** The covers of the series to choose from, and the way to the pictures on the phone. */
@Composable
private fun SeriesIconSheet(
    books: List<BookInfo>,
    icon: SeriesIcon?,
    bookCoverManager: BookCovers?,
    onDismiss: () -> Unit,
    onPickPicture: () -> Unit,
    onReset: () -> Unit,
    onChoose: (BookInfo) -> Unit
) {
    val isWide = isWideWindow
    // The size of the shelf, so that the covers are there already
    val widthPx = with(LocalDensity.current) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // A wheel would drag the sheet down
        sheetGesturesEnabled = !hasMouse
    ) {
        Text(
            text = stringResource(Res.string.series_icon_title),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(onClick = onPickPicture) { Text(stringResource(Res.string.series_icon_from_phone)) }
            if (icon != null) TextButton(onClick = onReset) { Text(stringResource(Res.string.series_icon_reset)) }
        }
        Box {
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(if (isWide) 132.dp else 100.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(books, key = { bookItemStableKey(it) }) { book ->
                    val isChosen = icon?.bookId != null && icon.bookId == book.id
                    ShelfBook(
                        cover = rememberShelfCover(book, bookCoverManager, widthPx),
                        behind = emptyList(),
                        title = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(Res.string.untitled),
                        subtitle = book.seriesNumber?.let { stringResource(Res.string.series_book_number, it) }.orEmpty(),
                        readFraction = null,
                        selected = isChosen,
                        modifier = Modifier
                            .clickable { onChoose(book) }
                            .semantics(mergeDescendants = true) { selected = isChosen }
                    )
                }
            }
            PageScrollbar(grid)
        }
    }
}

/** Series that can take in the [books]: all but the one that they all belong to already. */
fun seriesToAddTo(allBooks: List<BookInfo>, books: List<BookInfo>): Map<String, List<BookInfo>> {
    val own = books.mapTo(HashSet()) { normalizeSeriesName(it.series) }.singleOrNull()
    return groupBooksBySeries(allBooks).filterKeys { it != own }.toSortedMap { a, b -> naturalCompare(a, b).takeIf { it != 0 } ?: a.compareTo(b) }
}

/** The series of the library, to choose the one to which the [books] are added. */
@Composable
fun AddToSeriesSheet(
    books: List<BookInfo>,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCovers?,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    val allBooks by viewModel.allBooks.collectAsState()
    val icons by viewModel.seriesIcons.collectAsState()
    val series = remember(allBooks, books) { seriesToAddTo(allBooks, books).toList() }
    val isWide = isWideWindow
    val widthPx = with(LocalDensity.current) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
    var isAdding by remember { mutableStateOf(false) }

    fun add(name: String) {
        if (isAdding) return
        isAdding = true
        viewModel.addToSeries(books, name) { isDone ->
            isAdding = false
            val message = if (isDone) textOf(Res.string.series_books_added, name) else textOf(Res.string.series_change_failed)
            AppServices.current.showMessage(message)
            if (isDone) onDone() else onDismiss()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // A wheel would drag the sheet down
        sheetGesturesEnabled = !hasMouse
    ) {
        Text(
            text = stringResource(Res.string.series_add_books),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = pluralStringResource(Res.plurals.series_add_books_hint, books.size, books.size),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            val grid = rememberLazyGridState()
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Adaptive(if (isWide) 132.dp else 100.dp),
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(series, key = { it.first }) { (name, booksOfSeries) ->
                    val first = booksOfSeries.representative() ?: return@items
                    val icon = icons[name]
                    val front = booksOfSeries.chosenFor(icon) ?: first
                    ShelfBook(
                        cover = if (icon?.isPicture == true) rememberSeriesPicture(name, icon, first, bookCoverManager, widthPx)
                            else rememberShelfCover(front, bookCoverManager, widthPx),
                        behind = emptyList(),
                        title = name,
                        subtitle = pluralStringResource(Res.plurals.library_series_books, booksOfSeries.size, booksOfSeries.size),
                        readFraction = null,
                        selected = false,
                        modifier = Modifier
                            .clickable(enabled = !isAdding, role = Role.Button) { add(name) }
                            .semantics(mergeDescendants = true) { }
                    )
                }
            }
            PageScrollbar(grid)
        }
    }
}

private val FrameSaver = listSaver<PictureFrame?, Float>(
    save = { frame -> frame?.let { listOf(it.centerX, it.centerY, it.zoom) }.orEmpty() },
    restore = { if (it.size == 3) PictureFrame(it[0], it[1], it[2]) else null }
)

/** A picture behind a frame of the shape of a cover, to be moved until the right part is in it. */
@Composable
private fun PositionPictureDialog(uri: String, onDismiss: () -> Unit, onAccept: (ByteArray) -> Unit) {
    val scope = rememberCoroutineScope()
    val leave by rememberUpdatedState(onDismiss)
    var isCutting by remember { mutableStateOf(false) }
    var saved by rememberSaveable(uri, stateSaver = FrameSaver) { mutableStateOf(null) }
    val picture by produceState<ImageBitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { loadPicture(uri) }
        if (value == null) {
            AppServices.current.showMessage(textOf(Res.string.series_icon_picture_failed))
            leave()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = fullWindowDialog()) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(Res.string.series_icon_position_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(Res.string.series_icon_position_hint),
                    modifier = Modifier.padding(top = 4.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                val bitmap = picture
                val framing = remember(bitmap) {
                    bitmap?.let { PictureFraming(it.width, it.height, LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO) }
                }
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (bitmap == null || framing == null) {
                        CircularProgressIndicator()
                    } else {
                        PictureInFrame(bitmap, framing, saved ?: framing.start, onMove = { change -> saved = change(saved ?: framing.start) })
                    }
                }
                val zoomLabel = stringResource(Res.string.series_icon_zoom)
                Slider(
                    value = saved?.zoom ?: 1f,
                    onValueChange = { zoom ->
                        framing?.let {
                            val frame = saved ?: it.start
                            saved = it.moved(frame, shownWidth = 1f, zoomBy = zoom / frame.zoom)
                        }
                    },
                    modifier = Modifier.widthIn(max = 420.dp).padding(top = 16.dp).semantics { contentDescription = zoomLabel },
                    enabled = framing != null,
                    valueRange = 1f..PictureFraming.MAX_ZOOM
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(onClick = onDismiss) { Text(stringResource(Res.string.cancel)) }
                    Button(
                        enabled = framing != null && !isCutting,
                        onClick = {
                            if (bitmap != null && framing != null) {
                                isCutting = true
                                val frame = saved ?: framing.start
                                scope.launch { onAccept(withContext(Dispatchers.Default) { bitmap.cut(framing, frame) }) }
                            }
                        }
                    ) { Text(stringResource(Res.string.save)) }
                }
            }
        }
    }
}

@Composable
private fun PictureInFrame(
    picture: ImageBitmap,
    framing: PictureFraming,
    frame: PictureFrame,
    onMove: ((PictureFrame) -> PictureFrame) -> Unit
) {
    val move by rememberUpdatedState(onMove)
    Canvas(
        modifier = Modifier
            .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
            .clip(MaterialTheme.shapes.extraSmall)
            .pointerInput(framing) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val width = size.width.toFloat()
                    move {
                        framing.moved(
                            it, width, pan.x, pan.y, zoom,
                            // Where the fingers were before this movement
                            centroid.x - width / 2, centroid.y - size.height / 2f
                        )
                    }
                }
            }
    ) {
        val enlarged = size.width / framing.widthOf(frame)
        translate(size.width / 2 - frame.centerX * enlarged, size.height / 2 - frame.centerY * enlarged) {
            scale(enlarged, pivot = Offset.Zero) { drawImage(picture, filterQuality = FilterQuality.Medium) }
        }
    }
}
