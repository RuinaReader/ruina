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

@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.genrescollection.GenresCollection
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.engine.LVDocViewWrapper
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.ui.components.overview.OverviewActionSpec
import org.eu.nl.syu.yareader.ui.components.overview.CoverPreviewDialog
import org.eu.nl.syu.yareader.ui.components.overview.OverviewCoverFrame
import org.eu.nl.syu.yareader.ui.components.overview.OverviewDescriptionCard
import org.eu.nl.syu.yareader.ui.components.overview.OverviewEmptyState
import org.eu.nl.syu.yareader.ui.components.overview.OverviewScreen
import org.eu.nl.syu.yareader.ui.components.overview.OverviewSectionTitle
import org.eu.nl.syu.yareader.ui.components.overview.OverviewActionRows
import org.eu.nl.syu.yareader.ui.components.overview.deriveThemeColors
import org.eu.nl.syu.yareader.ui.components.overview.OverviewThemeColors
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import androidx.core.graphics.get

private val overviewLog = SRLog.create("BookOverview")

internal data class BookOverviewChapterUi(
    val page: Int,
    val title: String,
    val level: Int
)

private data class OverviewSnapshot(
    val coverColorArgb: Int,
    val textColorArgb: Int,
    val coverBitmap: Bitmap?,
    val chapters: List<BookOverviewChapterUi>
)

private data class OverviewCoverSnapshot(
    val coverColor: Color,
    val textColor: Int,
    val coverBitmap: Bitmap?,
    val loaded: Boolean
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
    onDeleteBook: (BookInfo) -> Unit,
    dbServiceAccessor: DBServiceAccessor? = null
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isDarkTheme = isSystemInDarkTheme()
    val appPrefs = context.getSharedPreferences("settings", android.content.Context.MODE_PRIVATE)
    val swatchCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_SWATCH, SettingsManager.OverviewPaletteSwatch.MUTED.code)
        ?: SettingsManager.OverviewPaletteSwatch.MUTED.code
    val brightnessCode = appPrefs.getString(SettingsPrefs.PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS, SettingsManager.OverviewPaletteBrightness.AUTO.code)
        ?: SettingsManager.OverviewPaletteBrightness.AUTO.code
    val genresCollection by rememberGenresCollectionAsync(context)
    var coverState by remember(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName) {
        mutableStateOf(
            OverviewCoverSnapshot(
                coverColor = Color(bookCoverFallbackBackgroundArgb(initialBookInfo)),
                textColor = android.graphics.Color.WHITE,
                coverBitmap = null,
                loaded = false
            )
        )
    }
    var chapters by remember(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName) {
        mutableStateOf(emptyList<BookOverviewChapterUi>())
    }
    var chaptersLoaded by remember(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName) {
        mutableStateOf(false)
    }
    var showCoverPreview by rememberSaveable(initialBookInfo.id) { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }
    var genresExpanded by rememberSaveable { mutableStateOf(false) }
    var showEditControls by rememberSaveable { mutableStateOf(false) }
    val isLoading = !coverState.loaded

    LaunchedEffect(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName, bookCoverManager, swatchCode, brightnessCode, isDarkTheme) {
        val cached = BookOverviewCache.getOrLoad(
            dbServiceAccessor,
            initialBookInfo,
            isDarkTheme,
            swatchCode,
            brightnessCode
        )
        if (cached != null) {
            coverState = OverviewCoverSnapshot(
                coverColor = Color(cached.coverColorArgb),
                textColor = cached.textColorArgb,
                coverBitmap = cached.coverBitmap,
                loaded = true
            )
            chapters = cached.chapters
            chaptersLoaded = true
            return@LaunchedEffect
        }

        coverState = coverState.copy(loaded = false)
        chaptersLoaded = false

        val coverDeferred = async(Dispatchers.Default) {
            loadOverviewCoverSnapshot(context, initialBookInfo, bookCoverManager, density, swatchCode, brightnessCode, isDarkTheme)
        }
        val chaptersDeferred = async(Dispatchers.Default) {
            loadChapters(context, initialBookInfo)
        }

        val snapshot = coverDeferred.await()
        val loadedChapters = chaptersDeferred.await()

        withContext(Dispatchers.Main) {
            coverState = OverviewCoverSnapshot(
                coverColor = Color(snapshot.coverColorArgb),
                textColor = snapshot.textColorArgb,
                coverBitmap = snapshot.coverBitmap,
                loaded = true
            )
            chapters = loadedChapters
            chaptersLoaded = true
        }

        if (dbServiceAccessor != null) {
            launch(Dispatchers.IO) {
                BookOverviewCache.put(
                    dbServiceAccessor,
                    initialBookInfo,
                    isDarkTheme,
                    swatchCode,
                    brightnessCode,
                    BookOverviewSnapshot(
                        coverColorArgb = snapshot.coverColorArgb,
                        textColorArgb = snapshot.textColorArgb,
                        coverBitmap = snapshot.coverBitmap,
                        chapters = loadedChapters
                    )
                )
            }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.confirmation)) },
            text = { Text(stringResource(R.string.are_you_sure_you_want_to_delete_this_book_)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDeleteBook(initialBookInfo)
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
            bitmap = coverState.coverBitmap,
            contentDescription = stringResource(R.string.book_cover),
            onDismiss = { showCoverPreview = false },
            showIncognitoStrip = showIncognitoStrip,
            aspectRatio = coverState.coverBitmap?.let {
                val width = it.width.coerceAtLeast(1).toFloat()
                val height = it.height.coerceAtLeast(1).toFloat()
                width / height
            } ?: LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO
        ) {
            Text(
                text = bookCoverFallbackGlyph(initialBookInfo),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(bookCoverFallbackForegroundArgb(coverState.coverColor.toArgb()))
            )
        }
    }

    OverviewScreen(
        coverColor = coverState.coverColor,
        contentColor = Color(coverState.textColor),
        showIncognitoStrip = showIncognitoStrip,
        isCurrentScreen = isCurrentScreen,
        onBack = onClose,
        loading = isLoading,
        topContent = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                CoverBlock(
                    book = initialBookInfo,
                    coverBitmap = coverState.coverBitmap,
                    coverColor = coverState.coverColor,
                    onCoverClick = { showCoverPreview = true }
                )
                MetadataBlock(
                    book = initialBookInfo,
                    genresCollection = genresCollection,
                    genresExpanded = genresExpanded,
                    onToggleGenres = { genresExpanded = !genresExpanded },
                    showEditControls = showEditControls,
                    onToggleEditControls = { showEditControls = !showEditControls },
                    contentColor = Color(coverState.textColor)
                )
                OverviewDescriptionCard(
                    title = stringResource(R.string.annotation),
                    description = initialBookInfo.description.orEmpty(),
                    expanded = descriptionExpanded,
                    onToggle = { descriptionExpanded = !descriptionExpanded },
                    trailingContent = {
                        TextButton(onClick = { showEditControls = !showEditControls }) {
                            Icon(imageVector = Icons.Filled.Edit, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(if (showEditControls) stringResource(R.string.done) else "Edit")
                        }
                    },
                    contentColor = Color(coverState.textColor),
                    coverColor = coverState.coverColor
                )
            }
        },
        actionRows = listOf(
            listOf(
                OverviewActionSpec(stringResource(R.string.action_read), Icons.AutoMirrored.Filled.MenuBook, onClick = { onOpenBook(initialBookInfo) }),
                OverviewActionSpec(stringResource(R.string.action_history), Icons.Filled.History, onClick = { onShowReadingHistory(initialBookInfo) }),
                OverviewActionSpec(stringResource(R.string.delete), Icons.Filled.Delete, onClick = { showDeleteConfirm = true }, error = true)
            ),
            listOf(
                OverviewActionSpec(stringResource(R.string.book_info), Icons.Filled.Edit, onClick = { onEditBookInfo(initialBookInfo) }),
                OverviewActionSpec(stringResource(R.string.action_bookmarks), Icons.Filled.Bookmark, onClick = { onShowBookmarks(initialBookInfo) })
            )
        ),
        body = {
            item { ChaptersBlock(chapters = chapters, loaded = chaptersLoaded, contentColor = Color(coverState.textColor)) }
        }
    )
}

@Composable
private fun CoverBlock(book: BookInfo, coverBitmap: Bitmap?, coverColor: Color, onCoverClick: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val coverRatio = coverBitmap?.let {
            val width = it.width.coerceAtLeast(1).toFloat()
            val height = it.height.coerceAtLeast(1).toFloat()
            width / height
        } ?: LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO
        OverviewCoverFrame(
            bitmap = coverBitmap,
            coverColor = coverColor,
            aspectRatio = coverRatio,
            contentDescription = stringResource(R.string.book_cover),
            onClick = onCoverClick,
            onClickLabel = stringResource(R.string.expand_book_cover)
        ) {
            Text(
                text = bookCoverFallbackGlyph(book),
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(bookCoverFallbackForegroundArgb(coverColor.toArgb()))
            )
        }
        Text(
            text = book.title ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun MetadataBlock(
    book: BookInfo,
    genresCollection: GenresCollection?,
    genresExpanded: Boolean,
    onToggleGenres: () -> Unit,
    showEditControls: Boolean,
    onToggleEditControls: () -> Unit,
    contentColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val seriesText = buildSeriesText(book)
        if (seriesText.isNotBlank()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = seriesText,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                if (showEditControls) {
                    TextButton(onClick = onToggleEditControls) {
                        Icon(imageVector = Icons.Filled.Edit, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Edit")
                    }
                }
            }
        }

        val authors = book.authorsToString(", ").trim()
        if (authors.isNotBlank()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = authors,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
                if (showEditControls) {
                    TextButton(onClick = onToggleEditControls) {
                        Icon(imageVector = Icons.Filled.Edit, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Edit")
                    }
                }
            }
        }

        val genres = genresCollection?.let { buildGenreLabels(book, it) }.orEmpty()
        if (genres.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val visibleGenres = if (genresExpanded || genres.size <= 5) genres else genres.take(5)
                visibleGenres.forEach { label -> GenreChip(label = label, selected = false, onClick = {}) }
                if (genres.size > 5) {
                    FilterChip(
                        selected = genresExpanded,
                        onClick = onToggleGenres,
                        label = { Text(if (genresExpanded) stringResource(R.string.less) else stringResource(R.string.more)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DescriptionBlock(
    description: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    coverColor: Color
) {
    OverviewDescriptionCard(
        title = stringResource(R.string.annotation),
        description = description,
        expanded = expanded,
        emptyText = stringResource(R.string.unknown),
        onToggle = onToggle,
        coverColor = coverColor
    )
}

@Composable
private fun ActionRow(
    onRead: () -> Unit,
    onHistory: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onBookmarks: () -> Unit
) {
    OverviewActionRows(
        rows = listOf(
            listOf(
                OverviewActionSpec(stringResource(R.string.action_read), Icons.AutoMirrored.Filled.MenuBook, onRead),
                OverviewActionSpec(stringResource(R.string.action_history), Icons.Filled.History, onHistory),
                OverviewActionSpec(stringResource(R.string.delete), Icons.Filled.Delete, onDelete, error = true)
            ),
            listOf(
                OverviewActionSpec(stringResource(R.string.book_info), Icons.Filled.Edit, onEdit),
                OverviewActionSpec(stringResource(R.string.action_bookmarks), Icons.Filled.Bookmark, onBookmarks)
            )
        )
    )
}

@Composable
private fun OverviewActionButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    error: Boolean = false
) {
    TextButton(
        onClick = onClick,
        modifier = modifier,
        colors = if (error) {
            ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        } else {
            ButtonDefaults.textButtonColors()
        }
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(imageVector = icon, contentDescription = null)
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = label, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun ChaptersBlock(chapters: List<BookOverviewChapterUi>, loaded: Boolean, contentColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OverviewSectionTitle(title = stringResource(R.string.action_toc), contentColor = contentColor)
        if (!loaded) {
            CircularProgressIndicator()
        } else if (chapters.isEmpty()) {
            OverviewEmptyState(
                icon = Icons.Filled.QuestionMark,
                title = stringResource(R.string.book_overview_chapters_empty_title),
                message = stringResource(R.string.book_overview_chapters_empty_message),
                contentColor = contentColor
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chapters.forEach { chapter ->
                    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(text = chapter.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = contentColor)
                            Text(
                                text = stringResource(R.string.audiobooks_chapter_position, chapter.page, chapters.size),
                                color = contentColor
                            )
                        }
                    }
                }
            }
        }
    }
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

private suspend fun loadOverviewCoverSnapshot(
    context: android.content.Context,
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    density: androidx.compose.ui.unit.Density,
    swatchCode: String?,
    brightnessCode: String?,
    isDarkTheme: Boolean
): OverviewSnapshot {
    val coverBitmap = loadCoverBitmap(book, bookCoverManager, density)
    val themeColors: OverviewThemeColors = coverBitmap?.let { deriveThemeColors(it, swatchCode, brightnessCode, isDarkTheme) }
        ?: OverviewThemeColors(bookCoverFallbackBackgroundArgb(book), android.graphics.Color.WHITE)
    return OverviewSnapshot(themeColors.backgroundColor, themeColors.textColor, coverBitmap, emptyList())
}

private suspend fun loadCoverBitmap(
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    density: androidx.compose.ui.unit.Density
): Bitmap? = withContext(Dispatchers.IO) {
    val manager = bookCoverManager ?: return@withContext null
    val (widthPx, heightPx) = LibraryUiDefaults.coverRequestSizePx(density, LibraryUiDefaults.BOOK_INFO_COVER_HEIGHT)
    val deferred = CompletableDeferred<ByteArray?>()
    try {
        manager.getBookCoverImageData(
            book,
            widthPx,
            heightPx,
            object : DBService.BookCoverDataResultCallback {
                override fun onResult(data: ByteArray?) {
                    deferred.complete(data)
                }
            }
        )
    } catch (e: Exception) {
        overviewLog.debug("cover request failed: $e")
        return@withContext null
    }
    val bytes = deferred.await() ?: return@withContext null
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    bitmap?.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
}

private suspend fun loadChapters(context: android.content.Context, book: BookInfo): List<BookOverviewChapterUi> {
    val deferred = CompletableDeferred<List<BookOverviewChapterUi>>()
    BackgroundThread.postBackground(Runnable {
        try {
            val wrapper = LVDocViewWrapper()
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
    wrapper: LVDocViewWrapper,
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
