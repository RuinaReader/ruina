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

@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import java.math.BigDecimal
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.image.ImageExporter
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.components.book.FlatBook
import org.eu.nl.syu.yareader.ui.components.book.rememberBookLook
import org.eu.nl.syu.yareader.ui.components.book.rememberMissingMark
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.theme.BookTheme
import org.eu.nl.syu.yareader.ui.theme.BookTint
import org.eu.nl.syu.yareader.ui.theme.LocalIsDarkTheme

private val bookInfoLog = SRLog.create("BookInfoScreen")

/** What is known about a book, for changing it. Nothing is stored before it is saved. */
@Composable
fun BookInfoScreen(
    initialBookInfo: BookInfo,
    bookCoverManager: BookCoverManager?,
    availableAuthors: Set<String> = emptySet(),
    showIncognitoStrip: Boolean = false,
    ignoreReadingTimeWhenFinished: Boolean = true,
    isCurrentScreen: Boolean = true,
    onClose: () -> Unit,
    onInfoChanged: (BookInfo) -> Unit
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
    var showUnsavedChangesDialog by remember { mutableStateOf(false) }
    var showCoverPreview by remember { mutableStateOf(false) }
    var showGenrePicker by remember { mutableStateOf(false) }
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

    fun requestExit() {
        if (hasUnsavedChanges()) showUnsavedChangesDialog = true else onClose()
    }

    fun saveInfo() {
        val updated = buildBookInfo()
        onInfoChanged(updated)
        lastAppliedBookInfo = BookInfo(updated)
        onClose()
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
        requestExit()
    }

    BackHandler(enabled = showCoverPreview) {
        showCoverPreview = false
    }

    if (showUnsavedChangesDialog) {
        AlertDialog(
            onDismissRequest = { showUnsavedChangesDialog = false },
            title = { Text(stringResource(R.string.book_edit_unsaved_title)) },
            text = { Text(stringResource(R.string.book_edit_unsaved_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showUnsavedChangesDialog = false
                    saveInfo()
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showUnsavedChangesDialog = false
                    onClose()
                }) { Text(stringResource(R.string.discard_changes)) }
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

    val coverWidth = 112.dp
    val look by rememberBookLook(initialBookInfo, bookCoverManager, with(LocalDensity.current) { coverWidth.roundToPx() })
    BookTheme(look?.colors?.let { BookTint(it.ground, it.accent) }) {
        ChapterScreen(
            title = stringResource(R.string.book_edit_title),
            onBack = ::requestExit,
            showIncognitoStrip = showIncognitoStrip,
            marble = look?.colors?.marble,
            seed = look?.colors?.seed ?: 0f,
            bar = if (!hasUnsavedChanges()) null else {
                { ChapterActions(stringResource(R.string.save), onAction = ::saveInfo, onCancel = ::requestExit) }
            }
        ) {
            item {
                Row(
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FlatBook(
                        look = look,
                        readFraction = currentReadingPercentHundredths() / 10000f,
                        missing = rememberMissingMark(initialBookInfo.isGhostBook),
                        modifier = Modifier
                            .width(coverWidth)
                            .clickable(onClickLabel = stringResource(R.string.expand_book_cover)) { showCoverPreview = true }
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = title.ifBlank { stringResource(R.string.untitled) },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = initialBookInfo.fileInfo.fileName.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            item {
                EditSection(stringResource(R.string.book_edit_section_book)) {
                    EditField(stringResource(R.string.title), title, { title = it })
                    AuthorEditor(authors = authorSet, availableAuthors = availableAuthors, onAuthorsChanged = { authorSet = it })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        EditField(stringResource(R.string.series), series, { series = it }, Modifier.weight(1f))
                        EditField(
                            stringResource(R.string.number_sign), seriesNumber, { seriesNumber = it.filter(Char::isDigit).take(4) },
                            Modifier.width(88.dp), KeyboardType.Number
                        )
                    }
                    EditField(stringResource(R.string.annotation), description, { description = it }, lines = 4..10)
                }
            }
            item {
                EditSection(stringResource(R.string.book_edit_section_reading)) {
                    StatusChoice(statusOrdinal, onChange = { statusOrdinal = it })
                    if (ignoreReadingTimeWhenFinished && statusOrdinal == BookInfo.ReadingStatus.DONE.ordinal) {
                        Text(
                            text = stringResource(R.string.reading_time_not_counted_book_finished),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StarRating(rating = rating.roundToInt(), onRatingChange = { rating = it.toFloat() })
                    if (maxPageCount != null && maxPageCount > 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            EditField(
                                stringResource(R.string.book_edit_page), currentPageText,
                                { next ->
                                    currentPageText = next.filter(Char::isDigit).take(maxPageCount.toString().length)
                                    updatePercentFromPageCounter(currentPageText)
                                },
                                Modifier.width(120.dp), KeyboardType.Number
                            )
                            Text(
                                text = stringResource(R.string.book_edit_of_pages, maxPageCount, positionPercentText),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        EditField(
                            stringResource(R.string.status_position_percent), positionPercentText,
                            {
                                val number = it.filter { ch -> ch.isDigit() || ch == '.' }
                                positionPercentText = if ('.' in number) {
                                    (number.substringBefore('.') + "." + number.substringAfter('.').replace(".", "").take(2)).take(6)
                                } else {
                                    number.take(3)
                                }
                            },
                            Modifier.width(160.dp), KeyboardType.Decimal
                        )
                    }
                    Text(stringResource(R.string.reading_time), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        EditField(
                            stringResource(R.string.reading_time_hours_short), readingHours,
                            { readingHours = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), KeyboardType.Number
                        )
                        EditField(
                            stringResource(R.string.reading_time_minutes_short), readingMinutes,
                            { readingMinutes = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), KeyboardType.Number
                        )
                        EditField(
                            stringResource(R.string.reading_time_seconds_short), readingSeconds,
                            { readingSeconds = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), KeyboardType.Number
                        )
                    }
                }
            }
            item {
                EditSection(stringResource(R.string.book_edit_section_order)) {
                    Text(stringResource(R.string.genres), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        selectedGenreIds
                            .mapNotNull { id -> genreLabelById[id]?.let { id to it } }
                            .sortedBy { it.second.lowercase() }
                            .forEach { (id, label) -> GenreChip(label = label, selected = true, onClick = { toggleGenre(id) }) }
                        customGenres.sortedBy { it.lowercase() }.forEach { genre ->
                            GenreChip(label = genre, selected = true, onClick = { customGenres = (customGenres - genre).toMutableSet() })
                        }
                        AddGenreChip(onClick = { showGenrePicker = true })
                    }
                    EditField(stringResource(R.string.book_edit_keywords), keywords, { keywords = it })
                    EditField(stringResource(R.string.language), language, { language = it })
                }
            }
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
private fun EditSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    ChapterSection(title)
    Column(
        modifier = Modifier.padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN, top = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content
    )
}

@Composable
internal fun EditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboard: KeyboardType = KeyboardType.Text,
    lines: IntRange = 1..1,
    trailing: (@Composable () -> Unit)? = null
) {
    TextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        label = { Text(label) },
        trailingIcon = trailing,
        singleLine = lines.last == 1,
        minLines = lines.first,
        maxLines = lines.last,
        shape = MaterialTheme.shapes.small,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard)
    )
}

@Composable
private fun StatusChoice(ordinal: Int, onChange: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BookInfo.ReadingStatus.entries.forEach { status ->
            GenreChip(
                label = stringResource(readingStatusLabelRes(status.ordinal)),
                selected = status.ordinal == ordinal,
                onClick = { onChange(status.ordinal) }
            )
        }
    }
}

/** Whole stars, because that is what is stored. The same star again takes the rating away. */
@Composable
private fun StarRating(rating: Int, onRatingChange: (Int) -> Unit) {
    Row {
        for (star in 1..5) {
            IconButton(onClick = { onRatingChange(if (star == rating) 0 else star) }) {
                Icon(
                    imageVector = if (star <= rating) Icons.Filled.Star else Icons.Outlined.StarOutline,
                    contentDescription = stringResource(R.string.library_book_rating, star),
                    tint = if (star <= rating) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier.size(34.dp)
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
