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

import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.LinkOff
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.audio.naturalCompare
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.image.PictureFrame
import org.eu.nl.syu.yareader.image.PictureFraming
import org.eu.nl.syu.yareader.image.PictureLoader
import org.eu.nl.syu.yareader.library.SeriesDetector
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock
import org.eu.nl.syu.yareader.ui.components.book.ShelfBook
import org.eu.nl.syu.yareader.ui.components.book.rememberSeriesPicture
import org.eu.nl.syu.yareader.ui.components.book.rememberShelfCover
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

/** What can be done with a whole series. */
internal enum class SeriesAction(@param:StringRes val label: Int, val icon: ImageVector) {
    Rename(R.string.series_rename, Icons.Outlined.Edit),
    ChangeIcon(R.string.series_icon, Icons.Outlined.Image),
    Disband(R.string.series_disband, Icons.Outlined.LinkOff),
    Delete(R.string.delete, Icons.Outlined.Delete)
}

/** The actions next to each other, for a bar. */
@Composable
internal fun SeriesTools(onAction: (SeriesAction) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth()) {
        for (action in SeriesAction.entries) {
            BookTool(action.icon, stringResource(action.label), { onAction(action) }, Modifier.weight(1f))
        }
    }
}

/** The actions below each other, for a menu. */
@Composable
internal fun SeriesMenuItems(onAction: (SeriesAction) -> Unit) {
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
internal fun SeriesActionDialogs(
    action: SeriesAction?,
    seriesName: String,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onDeleteBooks: (Collection<BookInfo>, isEverywhere: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onDone: (String?) -> Unit
) {
    val context = LocalContext.current
    val allBooks by viewModel.allBooks.collectAsState()
    val icons by viewModel.seriesIcons.collectAsState()
    // This is always in the composition, and grouping a large library takes a while
    val library = remember(allBooks, action == null) { if (action == null) emptyMap() else groupBooksBySeries(allBooks) }
    val books = library[seriesName].orEmpty()
    var pictureUri by rememberSaveable { mutableStateOf<String?>(null) }
    val pickPicture = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) pictureUri = uri.toString()
    }

    fun finish(isDone: Boolean, name: String?) {
        if (isDone) onDone(name) else {
            Toast.makeText(context, R.string.series_change_failed, Toast.LENGTH_LONG).show()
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
            title = stringResource(R.string.series_rename_title),
            suggested = seriesName,
            current = seriesName,
            confirm = stringResource(R.string.save),
            takenTitle = stringResource(R.string.series_merge_title),
            takenMessage = { stringResource(R.string.series_merge_message, it, seriesName) },
            takenConfirm = stringResource(R.string.series_merge),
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
                        pickPicture.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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
            title = stringResource(R.string.series_disband_title, seriesName),
            text = stringResource(R.string.series_disband_message),
            confirm = stringResource(R.string.series_disband),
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
        title = { Text(stringResource(R.string.series_delete_title, seriesName)) },
        text = { Text(pluralStringResource(R.plurals.series_delete_message, bookCount, bookCount)) },
        confirmButton = {
            fun delete(label: String, isEverywhere: Boolean, color: Color, textColor: Color) = Choice(label, color, textColor, !isDecided && bookCount > 0) {
                isDecided = true
                onDelete(isEverywhere)
            }
            val reach = deletionReach()
            val disband = Choice(stringResource(R.string.series_delete_disband), colors.primary, colors.onPrimary, !isDecided) {
                isDecided = true
                onDisband()
            }
            val cancel = Choice(stringResource(R.string.cancel), colors.onSurface.copy(alpha = .12f), colors.onSurface, onClick = onDismiss)
            if (reach == DeletionReach.Choice) ChoiceBlock(
                disband,
                delete(stringResource(R.string.delete_books_everywhere), true, colors.errorContainer, colors.onErrorContainer),
                delete(stringResource(R.string.delete_books_here), false, colors.errorContainer, colors.onErrorContainer),
                cancel
            ) else ChoiceBlock(
                disband,
                delete(pluralStringResource(R.plurals.series_delete_books, bookCount, bookCount), reach == DeletionReach.Everywhere, colors.errorContainer, colors.onErrorContainer),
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
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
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
                label = { Text(stringResource(R.string.audiobooks_series_name)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { accept() })
            )
        },
        confirmButton = { TextButton(onClick = { accept() }, enabled = isReady) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

/** Makes a series of the [books], wherever they are now. */
@Composable
internal fun NewSeriesDialog(books: List<BookInfo>, viewModel: LibraryViewModel, onDismiss: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    val allBooks by viewModel.allBooks.collectAsState()
    val library = remember(allBooks) { groupBooksBySeries(allBooks) }
    val draft = remember(books) { SeriesDetector.draft(books) }

    fun finish(isDone: Boolean, message: String) {
        Toast.makeText(
            context, if (isDone) message else context.getString(R.string.series_change_failed), if (isDone) Toast.LENGTH_SHORT else Toast.LENGTH_LONG
        ).show()
        if (isDone) onDone() else onDismiss()
    }

    SeriesNameDialog(
        title = stringResource(R.string.series_new),
        // With a name that is there already it would not be a new one
        suggested = draft.name?.takeIf { it !in library }.orEmpty(),
        current = null,
        confirm = stringResource(R.string.series_new_create),
        takenTitle = stringResource(R.string.series_new_taken_title),
        takenMessage = { stringResource(R.string.series_new_taken_message, it) },
        takenConfirm = stringResource(R.string.series_found_add),
        isTaken = { it in library },
        onDismiss = onDismiss,
        onAccept = { name, isTaken ->
            if (isTaken) viewModel.addToSeries(books, name) { finish(it, context.getString(R.string.series_books_added, name)) }
            else viewModel.createSeries(name, draft.numbers) { finish(it, context.getString(R.string.series_new_created, name)) }
        }
    )
}

/** The covers of the series to choose from, and the way to the pictures on the phone. */
@Composable
private fun SeriesIconSheet(
    books: List<BookInfo>,
    icon: SeriesIcon?,
    bookCoverManager: BookCoverManager?,
    onDismiss: () -> Unit,
    onPickPicture: () -> Unit,
    onReset: () -> Unit,
    onChoose: (BookInfo) -> Unit
) {
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    // The size of the shelf, so that the covers are there already
    val widthPx = with(LocalDensity.current) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            text = stringResource(R.string.series_icon_title),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Row(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(onClick = onPickPicture) { Text(stringResource(R.string.series_icon_from_phone)) }
            if (icon != null) TextButton(onClick = onReset) { Text(stringResource(R.string.series_icon_reset)) }
        }
        LazyVerticalGrid(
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
                    title = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
                    subtitle = book.seriesNumber?.let { stringResource(R.string.series_book_number, it) }.orEmpty(),
                    readFraction = null,
                    selected = isChosen,
                    modifier = Modifier
                        .clickable { onChoose(book) }
                        .semantics(mergeDescendants = true) { selected = isChosen }
                )
            }
        }
    }
}

/** Series that can take in the [books]: all but the one that they all belong to already. */
internal fun seriesToAddTo(allBooks: List<BookInfo>, books: List<BookInfo>): Map<String, List<BookInfo>> {
    val own = books.mapTo(HashSet()) { normalizeSeriesName(it.series) }.singleOrNull()
    return groupBooksBySeries(allBooks).filterKeys { it != own }.toSortedMap { a, b -> naturalCompare(a, b).takeIf { it != 0 } ?: a.compareTo(b) }
}

/** The series of the library, to choose the one to which the [books] are added. */
@Composable
internal fun AddToSeriesSheet(
    books: List<BookInfo>,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onDismiss: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val allBooks by viewModel.allBooks.collectAsState()
    val icons by viewModel.seriesIcons.collectAsState()
    val series = remember(allBooks, books) { seriesToAddTo(allBooks, books).toList() }
    val isWide = LocalConfiguration.current.screenWidthDp >= 600
    val widthPx = with(LocalDensity.current) { LibraryUiDefaults.shelfCoverWidth(isWide).roundToPx() }
    var isAdding by remember { mutableStateOf(false) }

    fun add(name: String) {
        if (isAdding) return
        isAdding = true
        viewModel.addToSeries(books, name) { isDone ->
            isAdding = false
            val message = if (isDone) context.getString(R.string.series_books_added, name) else context.getString(R.string.series_change_failed)
            Toast.makeText(context, message, if (isDone) Toast.LENGTH_SHORT else Toast.LENGTH_LONG).show()
            if (isDone) onDone() else onDismiss()
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text(
            text = stringResource(R.string.series_add_books),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = pluralStringResource(R.plurals.series_add_books_hint, books.size, books.size),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyVerticalGrid(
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
                    subtitle = pluralStringResource(R.plurals.library_series_books, booksOfSeries.size, booksOfSeries.size),
                    readFraction = null,
                    selected = false,
                    modifier = Modifier
                        .clickable(enabled = !isAdding, role = Role.Button) { add(name) }
                        .semantics(mergeDescendants = true) { }
                )
            }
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val leave by rememberUpdatedState(onDismiss)
    var isCutting by remember { mutableStateOf(false) }
    var saved by rememberSaveable(uri, stateSaver = FrameSaver) { mutableStateOf(null) }
    val picture by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { PictureLoader.load(context, uri.toUri()) }
        if (value == null) {
            Toast.makeText(context, R.string.series_icon_picture_failed, Toast.LENGTH_LONG).show()
            leave()
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier.safeDrawingPadding().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(stringResource(R.string.series_icon_position_title), style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.series_icon_position_hint),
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
                val zoomLabel = stringResource(R.string.series_icon_zoom)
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
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    Button(
                        enabled = framing != null && !isCutting,
                        onClick = {
                            if (bitmap != null && framing != null) {
                                isCutting = true
                                val frame = saved ?: framing.start
                                scope.launch { onAccept(withContext(Dispatchers.Default) { PictureLoader.cut(bitmap, framing, frame) }) }
                            }
                        }
                    ) { Text(stringResource(R.string.save)) }
                }
            }
        }
    }
}

@Composable
private fun PictureInFrame(
    picture: Bitmap,
    framing: PictureFraming,
    frame: PictureFrame,
    onMove: ((PictureFrame) -> PictureFrame) -> Unit
) {
    val image = remember(picture) { picture.asImageBitmap() }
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
            scale(enlarged, pivot = Offset.Zero) { drawImage(image, filterQuality = FilterQuality.Medium) }
        }
    }
}
