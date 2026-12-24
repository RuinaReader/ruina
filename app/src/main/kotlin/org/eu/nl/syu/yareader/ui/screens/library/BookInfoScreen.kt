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
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.collect
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.image.ImageExporter
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.screens.library.AddGenreChip
import org.eu.nl.syu.yareader.ui.screens.library.GenreChip
import org.eu.nl.syu.yareader.ui.screens.library.GenrePickerDialog
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.components.WavyVerticalDivider
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import androidx.core.net.toUri

private val bookInfoLog = SRLog.create("BookInfoScreen")

private enum class PendingExitAction {
    Close,
    OpenBook,
    ShowHistory,
    Delete
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookInfoScreen(
    initialBookInfo: BookInfo,
    bookCoverManager: BookCoverManager?,
    availableAuthors: Set<String> = emptySet(),
    showIncognitoStrip: Boolean = false,
    ignoreReadingTimeWhenFinished: Boolean = true,
    isCurrentScreen: Boolean = true,
    onClose: () -> Unit,
    onOpenBook: (BookInfo) -> Unit,
    onDeleteBook: (BookInfo) -> Unit,
    onInfoChanged: (BookInfo) -> Unit,
    onShowReadingHistory: (BookInfo) -> Unit,
    onShowBookmarks: (BookInfo) -> Unit
) {
    var title by remember { mutableStateOf(initialBookInfo.title ?: "") }
    var authorSet by remember { mutableStateOf(initialBookInfo.authors ?: emptySet()) }
    var series by remember { mutableStateOf(initialBookInfo.series ?: "") }
    var seriesNumber by remember { mutableStateOf(initialBookInfo.seriesNumber?.toString() ?: "") }
    var keywords by remember { mutableStateOf(initialBookInfo.keywords?.joinToString(", ") ?: "") }
    var language by remember { mutableStateOf(initialBookInfo.language ?: "") }
    var description by remember { mutableStateOf(initialBookInfo.description ?: "") }
    var rating by remember { mutableFloatStateOf(initialBookInfo.rating.toFloat().coerceIn(0f, 5f)) }
    var statusOrdinal by remember { mutableIntStateOf(initialBookInfo.readingStatus.ordinal) }
    var statusMenuExpanded by remember { mutableStateOf(false) }
    var showUnsavedChangesDialog by remember { mutableStateOf(false) }
    var showDeleteConfirmDialog by remember { mutableStateOf(false) }
    var showCoverPreview by remember { mutableStateOf(false) }
    var pendingExitAction by remember { mutableStateOf<PendingExitAction?>(null) }
    var showGenrePicker by remember { mutableStateOf(false) }
    var showInlineEditControls by remember { mutableStateOf(true) }
    var selectedGenreIds by remember(initialBookInfo.id) {
        mutableStateOf(initialBookInfo.genresIds.orEmpty().map(Int::toLong).toMutableSet())
    }
    var customGenres by remember(initialBookInfo.id) {
        mutableStateOf(initialBookInfo.unsupportedGenres.orEmpty().toMutableSet())
    }
    var lastAppliedBookInfo by remember {
        mutableStateOf(BookInfo(initialBookInfo).also {
            // Round to whole seconds to avoid fractional-millis mismatch
            // between baseline and UI decomposition→recomposition.
            val millis = it.lastPosition?.readingTime ?: 0L
            it.lastPosition?.readingTime = ((millis + 500L) / 1000L) * 1000L
        })
    }
    val initialReadingTimeRounded = remember(initialBookInfo.id) {
        lastAppliedBookInfo.lastPosition?.readingTime ?: 0L
    }
    var readingHours by remember {
        mutableStateOf(readingTimeParts(initialReadingTimeRounded).first.toString())
    }
    var readingMinutes by remember {
        mutableStateOf(readingTimeParts(initialReadingTimeRounded).second.toString())
    }
    var readingSeconds by remember {
        mutableStateOf(readingTimeParts(initialReadingTimeRounded).third.toString())
    }
    var positionPercentText by remember {
        mutableStateOf(readingPositionPercent(initialBookInfo.lastPosition?.percent ?: 0))
    }
    val initialPageCounter = remember(initialBookInfo.id, initialBookInfo.lastPosition?.posText) {
        parsePageCounter(initialBookInfo.lastPosition?.posText)
    }
    val maxPageCount = initialPageCounter?.second
    var currentPageText by remember(initialBookInfo.id, maxPageCount) {
        mutableStateOf(initialPageCounter?.first?.toString() ?: "")
    }
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val genreSections by rememberGenreBrowserSectionsAsync(context)
    val genreLabelById = remember(genreSections) {
        genreSections.orEmpty()
            .asSequence()
            .flatMap { section -> section.chips.asSequence() }
            .associate { chip -> chip.id to chip.label }
    }

    LaunchedEffect(initialBookInfo.id) {
        val lp = initialBookInfo.lastPosition
        val posText = lp?.posText
        val looksLikePageCounter = posText?.contains("/") == true && posText.matches(Regex("^\\d+/\\d+$"))
        bookInfoLog.debug(
            "bookmark loaded: id=${initialBookInfo.id}, " +
            "lastPosition=${if (lp != null) "present" else "null"}, " +
            "posText='${posText?.take(80)}', " +
            "posTextLooksLikePageCounter=$looksLikePageCounter, " +
            "percent=${lp?.percent}, " +
            "readingTime=${lp?.readingTime}, " +
            "startPos=${lp?.startPos?.take(40)}, " +
            "initialPageCounter=$initialPageCounter, " +
            "maxPageCount=$maxPageCount"
        )
        if (!looksLikePageCounter && posText != null) {
            bookInfoLog.debug(
                "note: posText contains book excerpt (from before page counter fix). " +
                "Re-opening the book will update posText to page counter format."
            )
        }
    }

    fun currentReadingTimeMillis(): Long {
        val hours = readingHours.filter { it.isDigit() }.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val minutes = (readingMinutes.filter { it.isDigit() }.toIntOrNull() ?: 0).coerceIn(0, 59)
        val seconds = (readingSeconds.filter { it.isDigit() }.toIntOrNull() ?: 0).coerceIn(0, 59)
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
    }

    fun currentReadingPercentHundredths(): Int {
        val value = try {
            BigDecimal(positionPercentText.trim())
        } catch (_: NumberFormatException) {
            BigDecimal.ZERO
        }
        return value.multiply(BigDecimal(100))
            .setScale(0, java.math.RoundingMode.HALF_UP)
            .toInt()
            .coerceIn(0, 10000)
    }

    fun pageCounterTextOrNull(): String? {
        val maxPages = maxPageCount ?: return null
        val currentPage = currentPageText.toIntOrNull()?.coerceIn(1, maxPages) ?: return null
        return "$currentPage/$maxPages"
    }

    fun updatePercentFromPageCounter(input: String) {
        val maxPages = maxPageCount ?: return
        val currentPage = input.toIntOrNull()?.coerceIn(1, maxPages) ?: return
        val rawPercent = (currentPage.toFloat() / maxPages.toFloat()) * 100f
        val normalized = (rawPercent * 100f).roundToInt().coerceIn(0, 10000)
        positionPercentText = readingPositionPercent(normalized)
    }

    fun buildBookInfo(): BookInfo {
        return BookInfo(lastAppliedBookInfo).also { updated ->
            updated.title = title.trim().ifEmpty { null }
            updated.authors = if (authorSet.isEmpty()) null else authorSet
            updated.series = series.trim().ifEmpty { null }
            updated.seriesNumber = seriesNumber.trim().toIntOrNull()
            updated.keywords = parseSet(keywords)
            updated.genresIds = if (selectedGenreIds.isEmpty()) null else selectedGenreIds.map { it.toInt() }.toSet()
            updated.unsupportedGenres = if (customGenres.isEmpty()) null else customGenres.toSet()
            updated.language = language.trim().ifEmpty { null }
            updated.description = description.trim().ifEmpty { null }
            // Storage currently persists integer ratings, so we round quarter-step UI input here.
            updated.rating = rating.roundToInt().coerceIn(0, 5)
            updated.readingStatus = BookInfo.ReadingStatus.byOrdinal(statusOrdinal)
            val totalMillis = currentReadingTimeMillis()
            val progressHundredths = currentReadingPercentHundredths()
            val pageCounterText = pageCounterTextOrNull()
            if (updated.lastPosition != null) {
                updated.lastPosition?.readingTime = totalMillis
                updated.lastPosition?.percent = progressHundredths
                if (maxPageCount != null && maxPageCount > 0) {
                    updated.lastPosition?.posText = pageCounterText
                }
                if (updated.lastPosition?.startPos.isNullOrEmpty()) {
                    updated.lastPosition?.startPos = ""
                }
            } else if (totalMillis > 0L || progressHundredths > 0) {
                val bookmark = Bookmark().apply {
                    type = Bookmark.TYPE_LAST_POSITION
                    percent = progressHundredths
                    startPos = ""
                    endPos = null
                    titleText = null
                    posText = if (maxPageCount != null && maxPageCount > 0) pageCounterText else null
                    timeStamp = System.currentTimeMillis()
                    readingTime = totalMillis
                }
                updated.setLastPosition(bookmark)
            }
        }
    }

    fun hasUnsavedChanges(): Boolean {
        val baseline = lastAppliedBookInfo
        return baseline.title.orEmpty() != title.trim() ||
                baseline.authors != (if (authorSet.isEmpty()) null else authorSet) ||
                baseline.series.orEmpty() != series.trim() ||
                (baseline.seriesNumber?.toString().orEmpty()) != seriesNumber.trim() ||
                baseline.keywords != parseSet(keywords) ||
                baseline.genresIds != (if (selectedGenreIds.isEmpty()) null else selectedGenreIds.map { it.toInt() }.toSet()) ||
                baseline.unsupportedGenres != (if (customGenres.isEmpty()) null else customGenres.toSet()) ||
                baseline.language.orEmpty() != language.trim() ||
                baseline.description.orEmpty() != description.trim() ||
                baseline.rating != rating.roundToInt().coerceIn(0, 5) ||
                baseline.readingStatus.ordinal != statusOrdinal ||
                (baseline.lastPosition?.readingTime ?: 0L) != currentReadingTimeMillis() ||
                (baseline.lastPosition?.percent ?: 0) != currentReadingPercentHundredths() ||
                ((maxPageCount != null && maxPageCount > 0) &&
                    (baseline.lastPosition?.posText) != pageCounterTextOrNull())
    }

    fun titleResetAvailable(): Boolean = lastAppliedBookInfo.title != title.trim()
    fun resetTitle() {
        title = lastAppliedBookInfo.title.orEmpty()
    }
    fun seriesResetAvailable(): Boolean = lastAppliedBookInfo.series.orEmpty() != series.trim()
    fun seriesNumberResetAvailable(): Boolean = (lastAppliedBookInfo.seriesNumber?.toString().orEmpty()) != seriesNumber.trim()
    fun languageResetAvailable(): Boolean = lastAppliedBookInfo.language.orEmpty() != language.trim()
    fun keywordsResetAvailable(): Boolean = lastAppliedBookInfo.keywords != parseSet(keywords)
    fun descriptionResetAvailable(): Boolean = lastAppliedBookInfo.description.orEmpty() != description.trim()

    fun requestExit(action: PendingExitAction) {
        if (hasUnsavedChanges()) {
            pendingExitAction = action
            showUnsavedChangesDialog = true
        } else {
            when (action) {
                PendingExitAction.Close -> onClose()
                PendingExitAction.OpenBook -> onOpenBook(BookInfo(lastAppliedBookInfo))
                PendingExitAction.ShowHistory -> onShowReadingHistory(BookInfo(lastAppliedBookInfo))
                PendingExitAction.Delete -> showDeleteConfirmDialog = true
            }
        }
    }

    val savedFeedbackMessage = stringResource(R.string.saved)

    fun saveInfo(showFeedback: Boolean = true): BookInfo {
        val updated = buildBookInfo()
        onInfoChanged(updated)
        lastAppliedBookInfo = BookInfo(updated)
        if (showFeedback) {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(message = savedFeedbackMessage)
            }
        }
        return updated
    }

    fun toggleGenre(genreId: Long) {
        selectedGenreIds = if (selectedGenreIds.contains(genreId)) {
            selectedGenreIds.filterNot { it == genreId }.toMutableSet()
        } else {
            selectedGenreIds.toMutableSet().apply { add(genreId) }
        }
    }

    fun addCustomGenre(name: String) {
        customGenres = customGenres.toMutableSet().apply { add(name) }
    }

    PredictiveBackHandler(enabled = isCurrentScreen) { progress ->
        progress.collect { }
        requestExit(PendingExitAction.Close)
    }

    BackHandler(enabled = showCoverPreview) {
        showCoverPreview = false
    }

    if (showUnsavedChangesDialog) {
        AlertDialog(
            onDismissRequest = {
                showUnsavedChangesDialog = false
                pendingExitAction = null
            },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.book_info_unsaved_changes_message)) },
            confirmButton = {
                TextButton(onClick = {
                    val action = pendingExitAction
                    showUnsavedChangesDialog = false
                    pendingExitAction = null
                    saveInfo(showFeedback = true)
                    when (action) {
                        PendingExitAction.Close -> onClose()
                        PendingExitAction.OpenBook -> onOpenBook(BookInfo(lastAppliedBookInfo))
                        PendingExitAction.ShowHistory -> onShowReadingHistory(BookInfo(lastAppliedBookInfo))
                        PendingExitAction.Delete -> showDeleteConfirmDialog = true
                        null -> {}
                    }
                }) {
                    Text(stringResource(R.string.apply))
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        val action = pendingExitAction
                        showUnsavedChangesDialog = false
                        pendingExitAction = null
                        when (action) {
                            PendingExitAction.Close -> onClose()
                            PendingExitAction.OpenBook -> onOpenBook(BookInfo(lastAppliedBookInfo))
                            PendingExitAction.ShowHistory -> onShowReadingHistory(BookInfo(lastAppliedBookInfo))
                            PendingExitAction.Delete -> showDeleteConfirmDialog = true
                            null -> {}
                        }
                    }) {
                        Text(stringResource(R.string.discard_changes))
                    }
                    TextButton(onClick = {
                        showUnsavedChangesDialog = false
                        pendingExitAction = null
                    }) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        )
    }

    if (showGenrePicker) {
        val loadedGenreSections = genreSections
        if (loadedGenreSections == null) {
            Dialog(
                onDismissRequest = { showGenrePicker = false },
                properties = DialogProperties(
                    usePlatformDefaultWidth = false,
                    dismissOnBackPress = true,
                    dismissOnClickOutside = true,
                    decorFitsSystemWindows = false
                )
            ) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }
        } else {
            GenrePickerDialog(
                sections = loadedGenreSections,
                selectedGenreIds = selectedGenreIds,
                onGenrePicked = { chip -> toggleGenre(chip.id) },
                onCustomGenreAdded = { genreName -> addCustomGenre(genreName) },
                onDismiss = { showGenrePicker = false },
                title = stringResource(R.string.genres),
                edgeToEdge = true
            )
        }
    }

    if (showDeleteConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirmDialog = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.are_you_sure_you_want_to_delete_this_book_)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirmDialog = false
                    onDeleteBook(BookInfo(lastAppliedBookInfo))
                }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirmDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        floatingActionButton = {
            if (hasUnsavedChanges()) {
                FloatingActionButton(onClick = { saveInfo(showFeedback = true) }) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = stringResource(R.string.apply)
                    )
                }
            }
        },
        topBar = {
            TopAppBar(
                windowInsets = statusBarTopAppBarWindowInsets(showIncognitoStrip),
                title = { Text(stringResource(R.string.title_dialog_bookinfo)) },
                navigationIcon = {
                    IconButton(onClick = { requestExit(PendingExitAction.Close) }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_back),
                            contentDescription = stringResource(R.string.close)
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onShowBookmarks(BookInfo(lastAppliedBookInfo)) }) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.action_bookmarks)
                        )
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BookInfoCover(
                        book = initialBookInfo,
                        bookCoverManager = bookCoverManager,
                        coverHeight = LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT,
                        onClick = { showCoverPreview = true },
                        modifier = Modifier
                            .height(LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT)
                            .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        val progressHundredths = currentReadingPercentHundredths()
                        val progressLabel = "${readingPositionPercent(progressHundredths)}%"

                        Text(
                            text = initialBookInfo.fileInfo.fileName ?: stringResource(R.string.untitled),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.reading_progress_label),
                            style = MaterialTheme.typography.labelMedium
                        )
                        LinearProgressIndicator(
                            progress = { progressHundredths / 10000f },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (maxPageCount != null && maxPageCount > 0) {
                                OutlinedTextField(
                                    value = currentPageText,
                                    onValueChange = { next ->
                                        val filtered = next.filter(Char::isDigit)
                                            .take(maxPageCount.toString().length)
                                        currentPageText = filtered
                                        updatePercentFromPageCounter(filtered)
                                    },
                                    modifier = Modifier.width(88.dp),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                                )
                                Spacer(modifier = Modifier.size(6.dp))
                                Text(
                                    text = "/ $maxPageCount",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            Text(
                                text = progressLabel,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { requestExit(PendingExitAction.OpenBook) },
                    modifier = Modifier.weight(1f)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.action_read),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                WavyVerticalDivider(modifier = Modifier.height(40.dp))

                TextButton(
                    onClick = { requestExit(PendingExitAction.ShowHistory) },
                    modifier = Modifier.weight(1f)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.action_history),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                WavyVerticalDivider(modifier = Modifier.height(40.dp))

                TextButton(
                    onClick = { requestExit(PendingExitAction.Delete) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = null
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.delete),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
            Text(text = stringResource(R.string.reading_status), style = MaterialTheme.typography.titleSmall)
            ExposedDropdownMenuBox(
                expanded = statusMenuExpanded,
                onExpandedChange = { statusMenuExpanded = !statusMenuExpanded }
            ) {
                OutlinedTextField(
                    value = stringResource(readingStatusLabelRes(statusOrdinal)),
                    onValueChange = {},
                    readOnly = true,
                    trailingIcon = {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = statusMenuExpanded)
                    },
                    modifier = Modifier
                        .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable, true)
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = statusMenuExpanded,
                    onDismissRequest = { statusMenuExpanded = false }
                ) {
                    BookInfo.ReadingStatus.entries.forEach { status ->
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(readingStatusLabelRes(status.ordinal)))
                            },
                            onClick = {
                                val previousOrdinal = statusOrdinal
                                statusOrdinal = status.ordinal
                                statusMenuExpanded = false
                                if (status == BookInfo.ReadingStatus.DONE
                                    && previousOrdinal != BookInfo.ReadingStatus.DONE.ordinal
                                    && ignoreReadingTimeWhenFinished
                                ) {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = context.getString(R.string.reading_time_not_counted_book_finished)
                                        )
                                    }
                                }
                            }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = stringResource(R.string.rating), style = MaterialTheme.typography.titleSmall)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = String.format(Locale.getDefault(), "%.2f", rating),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
            QuarterStepStarRating(
                rating = rating,
                onRatingChange = { rating = it }
            )

            Text(text = stringResource(R.string.reading_time), style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = readingHours,
                    onValueChange = { readingHours = it.filter(Char::isDigit).take(3) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(R.string.reading_time_hours_short)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = readingMinutes,
                    onValueChange = {
                        readingMinutes = it.filter(Char::isDigit).take(2)
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(R.string.reading_time_minutes_short)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = readingSeconds,
                    onValueChange = {
                        readingSeconds = it.filter(Char::isDigit).take(2)
                    },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    label = { Text(stringResource(R.string.reading_time_seconds_short)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }

            if (maxPageCount == null || maxPageCount <= 0) {
                OutlinedTextField(
                    value = positionPercentText,
                    onValueChange = {
                        val filtered = it.filter { ch -> ch.isDigit() || ch == '.' }
                        val oneDot = filtered.indexOf('.')
                        positionPercentText = if (oneDot >= 0) {
                            val head = filtered.substring(0, oneDot + 1)
                            val tail = filtered.substring(oneDot + 1).replace(".", "").take(2)
                            (head + tail).take(6)
                        } else {
                            filtered.take(3)
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text(stringResource(R.string.status_position_percent)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )
            }

            HorizontalDivider()

            LabeledEditableField(
                label = stringResource(R.string.title),
                value = title,
                onValueChange = { title = it },
                showControls = showInlineEditControls,
                canReset = titleResetAvailable(),
                onReset = { resetTitle() }
            )
            Text(text = stringResource(R.string.authors), style = MaterialTheme.typography.titleSmall)
            AuthorEditorCard(
                authors = authorSet,
                availableAuthors = availableAuthors,
                onAuthorsChanged = { authorSet = it }
            )
            LabeledEditableField(
                label = stringResource(R.string.series),
                value = series,
                onValueChange = { series = it },
                showControls = showInlineEditControls,
                canReset = seriesResetAvailable(),
                onReset = { series = lastAppliedBookInfo.series.orEmpty() }
            )
            LabeledEditableField(
                label = stringResource(R.string.number_sign),
                value = seriesNumber,
                onValueChange = { seriesNumber = it },
                showControls = showInlineEditControls,
                canReset = seriesNumberResetAvailable(),
                onReset = { seriesNumber = lastAppliedBookInfo.seriesNumber?.toString().orEmpty() }
            )
            LabeledEditableField(
                label = stringResource(R.string.language),
                value = language,
                onValueChange = { language = it },
                showControls = showInlineEditControls,
                canReset = languageResetAvailable(),
                onReset = { language = lastAppliedBookInfo.language.orEmpty() }
            )
            LabeledEditableField(
                label = stringResource(R.string.keyword),
                value = keywords,
                onValueChange = { keywords = it },
                showControls = showInlineEditControls,
                canReset = keywordsResetAvailable(),
                onReset = { keywords = lastAppliedBookInfo.keywords?.joinToString(", ").orEmpty() }
            )

            Text(text = stringResource(R.string.genres), style = MaterialTheme.typography.titleSmall)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        selectedGenreIds
                            .mapNotNull { id -> genreLabelById[id]?.let { id to it } }
                            .sortedBy { it.second.lowercase(Locale.getDefault()) }
                            .forEach { (id, label) ->
                                GenreChip(
                                    label = label,
                                    selected = true,
                                    onClick = { toggleGenre(id) }
                                )
                            }

                        customGenres
                            .sortedBy { it.lowercase(Locale.getDefault()) }
                            .forEach { genre ->
                                GenreChip(
                                    label = genre,
                                    selected = true,
                                    onClick = {
                                        customGenres = customGenres.toMutableSet().apply { remove(genre) }
                                    }
                                )
                            }

                        AddGenreChip(onClick = { showGenrePicker = true })
                    }
                }
            }

            LabeledEditableField(
                label = stringResource(R.string.annotation),
                value = description,
                onValueChange = { description = it },
                showControls = showInlineEditControls,
                canReset = descriptionResetAvailable(),
                onReset = { description = lastAppliedBookInfo.description.orEmpty() },
                singleLine = false,
                minLines = 4,
                maxLines = 8,
                fieldHeight = 140.dp
            )

            Spacer(modifier = Modifier.height(80.dp))
        }
    }

    if (showCoverPreview) {
        BookCoverPreviewDialog(
            book = initialBookInfo,
            bookCoverManager = bookCoverManager,
            showIncognitoStrip = showIncognitoStrip,
            onDismiss = { showCoverPreview = false }
        )
    }
}

@Composable
private fun QuarterStepStarRating(
    rating: Float,
    onRatingChange: (Float) -> Unit
) {
    var rowWidthPx by remember { mutableStateOf(1f) }

    fun updateByX(x: Float) {
        val normalized = min(max(x / rowWidthPx, 0f), 1f)
        val raw = normalized * 5f
        val quarter = (raw * 4f).roundToInt() / 4f
        onRatingChange(quarter)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { offset -> updateByX(offset.x) },
                    onDrag = { change, _ -> updateByX(change.position.x) }
                )
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset -> updateByX(offset.x) }
                )
            }
            .onSizeChanged { rowWidthPx = it.width.toFloat() },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (index in 0 until 5) {
            val fill = min(max(rating - index, 0f), 1f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .alpha(0.28f)
                )
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(2.dp)
                        .graphicsLayer {
                            val scale = fill.coerceIn(0f, 1f)
                            scaleX = scale
                            scaleY = scale
                            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
                        }
                )
            }
        }
    }
}

private fun readingStatusLabelRes(statusOrdinal: Int): Int {
    return when (BookInfo.ReadingStatus.byOrdinal(statusOrdinal)) {
        BookInfo.ReadingStatus.NONE -> R.string.unspecified
        BookInfo.ReadingStatus.IN_READING -> R.string.in_reading
        BookInfo.ReadingStatus.DONE -> R.string.finished_reading
        BookInfo.ReadingStatus.PLANNED -> R.string.planned
    }
}

@Composable
private fun LabeledEditableField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    showControls: Boolean,
    canReset: Boolean,
    onReset: () -> Unit,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = 1,
    fieldHeight: androidx.compose.ui.unit.Dp? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, style = MaterialTheme.typography.titleSmall)
            if (showControls && canReset) {
                TextButton(onClick = onReset) {
                    Text(stringResource(R.string.reset))
                }
            }
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = if (fieldHeight != null) Modifier.fillMaxWidth().height(fieldHeight) else Modifier.fillMaxWidth(),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines
        )
    }
}

@Composable
private fun BookInfoCover(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    coverHeight: androidx.compose.ui.unit.Dp = LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT,
    onClick: () -> Unit,
    modifier: Modifier
) {
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    val density = LocalDensity.current
    val (coverWidthPx, coverHeightPx) = remember(density, coverHeight) {
        LibraryUiDefaults.coverRequestSizePx(density, coverHeight)
    }

    LaunchedEffect(book.id, bookCoverManager, coverWidthPx, coverHeightPx) {
        if (bookCoverManager == null) {
            isLoading = false
            return@LaunchedEffect
        }
        bookCoverManager.getBookCoverDrawable(
            book,
            coverWidthPx,
            coverHeightPx,
            object : BookCoverManager.BookCoverDrawableResultCallback {
                override fun onResult(drawable: android.graphics.drawable.Drawable?) {
                    if (drawable is BitmapDrawable) {
                        bitmap = drawable.bitmap
                    }
                    isLoading = false
                }
            }
        )
    }

    Card(
        modifier = modifier.clickable(
            onClickLabel = stringResource(R.string.expand_book_cover),
            onClick = onClick
        )
    ) {
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp))
            }
        } else if (bitmap != null) {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = stringResource(R.string.book_cover),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val glyph = bookCoverManager?.getFallbackGlyph(book)
            BookCoverFallback(bookInfo = book, fallbackGlyphOverride = glyph, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun BookCoverPreviewDialog(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    showIncognitoStrip: Boolean = false,
    onDismiss: () -> Unit
) {
    val isDarkTheme = LocalIsDarkTheme.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var coverBitmap by remember { mutableStateOf<Bitmap?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    if (isDarkTheme) {
                        Color.Black.copy(alpha = 0.78f)
                    } else {
                        Color.White.copy(alpha = 0.78f)
                    }
                )
                .consumeWindowInsets(androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0))
        ) {
            // Close button
            IconButton(
                onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                    .statusBarPaddingIfHidden(showIncognitoStrip)
                        .padding(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            // Save cover button
            IconButton(
                onClick = {
                    val bitmap = coverBitmap
                    if (bitmap != null) {
                        coroutineScope.launch {
                            try {
                                val pngData = withContext(Dispatchers.IO) {
                                    val stream = java.io.ByteArrayOutputStream()
                                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                                    stream.toByteArray()
                                }
                                val appPrefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
                                val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
                                if (syncDirUriString.isEmpty()) {
                                    snackbarHostState.showSnackbar(context.getString(R.string.sync_dir_not_set))
                                    return@launch
                                }
                                val syncDirUri = syncDirUriString.toUri()
                                val exporter = ImageExporter(context)
                                val bookTitle = book.title ?: book.fileInfo.fileName ?: "book"
                                val sanitizedTitle = ImageExporter.sanitizeFileName(bookTitle)
                                val fileName = "${sanitizedTitle}_cover.png"
                                val subfolder = ImageExporter.bookSubfolderName(bookTitle, book.id)
                                val result = withContext(Dispatchers.IO) {
                                    exporter.exportImageToSyncDir(syncDirUri, pngData, fileName, subfolder)
                                }
                                if (result != null) {
                                    snackbarHostState.showSnackbar(context.getString(R.string.image_saved))
                                } else {
                                    snackbarHostState.showSnackbar(context.getString(R.string.image_save_failed))
                                }
                            } catch (e: Exception) {
                                snackbarHostState.showSnackbar(context.getString(R.string.image_save_failed))
                            }
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarPaddingIfHidden(showIncognitoStrip)
                    .padding(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Save,
                    contentDescription = stringResource(R.string.save_image),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }

            LibraryBookCover(
                book = book,
                bookCoverManager = bookCoverManager,
                coverHeight = 420.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .navigationBarsPadding()
                    .aspectRatio(LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO),
                onBitmapLoaded = { bitmap -> coverBitmap = bitmap }
            )

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 32.dp)
            )
        }
    }
}

private fun parseSet(source: String): Set<String>? {
    val items = source
        .split(',', ';', '|', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .toSet()
    return if (items.isEmpty()) null else items
}

private fun readingTimeParts(readingTimeMillis: Long): Triple<Int, Int, Int> {
    val totalSeconds = (readingTimeMillis / 1000L).coerceAtLeast(0L)
    val hours = (totalSeconds / 3600L).toInt()
    val minutes = ((totalSeconds % 3600L) / 60L).toInt()
    val seconds = (totalSeconds % 60L).toInt()
    return Triple(hours, minutes, seconds)
}

private fun readingPositionPercent(percentHundredths: Int): String {
    val normalized = percentHundredths.coerceIn(0, 10000)
    val value = normalized / 100f
    return if (normalized % 100 == 0) {
        (normalized / 100).toString()
    } else {
        String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
    }
}

@Composable
private fun ActionBarButton(
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier,
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null)
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun parsePageCounter(posText: String?): Pair<Int, Int>? {
    val text = posText?.trim().orEmpty()
    if (text.isEmpty()) {
        return null
    }
    val match = Regex("(\\d+)\\s*/\\s*(\\d+)").find(text) ?: return null
    val current = match.groupValues[1].toIntOrNull() ?: return null
    val total = match.groupValues[2].toIntOrNull() ?: return null
    if (total <= 0) {
        return null
    }
    return Pair(current.coerceIn(1, total), total)
}
