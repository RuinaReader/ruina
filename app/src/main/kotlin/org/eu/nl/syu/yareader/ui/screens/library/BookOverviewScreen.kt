@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package org.eu.nl.syu.yareader.ui.screens.library

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.genrescollection.GenresCollection
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.statusBarTopAppBarWindowInsets
import androidx.core.graphics.get

private val overviewLog = SRLog.create("BookOverview")

internal data class BookOverviewChapterUi(
    val page: Int,
    val title: String,
    val level: Int
)

private data class OverviewSnapshot(
    val coverColorArgb: Int,
    val coverBitmap: Bitmap?,
    val chapters: List<BookOverviewChapterUi>
)

private data class OverviewUiState(
    val coverColor: Color,
    val coverBitmap: Bitmap?,
    val chapters: List<BookOverviewChapterUi>,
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
    onDeleteBook: (BookInfo) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val genresCollection by rememberGenresCollectionAsync(context)
    var uiState by remember(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName) {
        mutableStateOf(
            OverviewUiState(
                coverColor = Color(bookCoverFallbackBackgroundArgb(initialBookInfo)),
                coverBitmap = null,
                chapters = emptyList(),
                loaded = false
            )
        )
    }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    var descriptionExpanded by rememberSaveable { mutableStateOf(false) }
    var genresExpanded by rememberSaveable { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    LaunchedEffect(initialBookInfo.id, initialBookInfo.fileInfo.pathNameWA, initialBookInfo.fileInfo.pathName, bookCoverManager) {
        val cached = BookOverviewCache.get(initialBookInfo)
        if (cached != null) {
            uiState = OverviewUiState(
                coverColor = Color(cached.coverColorArgb),
                coverBitmap = cached.coverBitmap,
                chapters = cached.chapters,
                loaded = true
            )
            return@LaunchedEffect
        }

        val snapshot = withContext(Dispatchers.IO) {
            loadOverviewSnapshot(context, initialBookInfo, bookCoverManager, density)
        }
        BookOverviewCache.put(
            initialBookInfo,
            BookOverviewSnapshot(snapshot.coverColorArgb, snapshot.coverBitmap, snapshot.chapters)
        )
        uiState = OverviewUiState(
            coverColor = Color(snapshot.coverColorArgb),
            coverBitmap = snapshot.coverBitmap,
            chapters = snapshot.chapters,
            loaded = true
        )
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(uiState.coverColor, MaterialTheme.colorScheme.surface),
                    startY = 0f,
                    endY = with(density) { 760.dp.toPx() }
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .navigationBarsPadding()
                .padding(top = 72.dp, start = 16.dp, end = 16.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CoverBlock(book = initialBookInfo, coverBitmap = uiState.coverBitmap, coverColor = uiState.coverColor)
            MetadataBlock(
                book = initialBookInfo,
                genresCollection = genresCollection,
                genresExpanded = genresExpanded,
                onToggleGenres = { genresExpanded = !genresExpanded }
            )
            DescriptionBlock(
                description = initialBookInfo.description.orEmpty(),
                expanded = descriptionExpanded,
                onToggle = { descriptionExpanded = !descriptionExpanded }
            )
            ActionRow(
                onRead = { onOpenBook(initialBookInfo) },
                onHistory = { onShowReadingHistory(initialBookInfo) },
                onDelete = { showDeleteConfirm = true },
                onEdit = { onEditBookInfo(initialBookInfo) },
                onBookmarks = { onShowBookmarks(initialBookInfo) }
            )
            ChaptersBlock(chapters = uiState.chapters, loaded = uiState.loaded)
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarPaddingIfHidden(showIncognitoStrip)
                .padding(8.dp)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
    }
}

@Composable
private fun CoverBlock(book: BookInfo, coverBitmap: Bitmap?, coverColor: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            val coverRatio = coverBitmap?.let {
                val width = it.width.coerceAtLeast(1).toFloat()
                val height = it.height.coerceAtLeast(1).toFloat()
                width / height
            } ?: LibraryUiDefaults.BOOK_COVER_ASPECT_RATIO
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = 2.dp,
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .aspectRatio(coverRatio)
            ) {
                if (coverBitmap != null) {
                    Image(
                        bitmap = coverBitmap.asImageBitmap(),
                        contentDescription = stringResource(R.string.book_cover),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(coverColor),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = bookCoverFallbackGlyph(book),
                            style = MaterialTheme.typography.displayLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(bookCoverFallbackForegroundArgb(coverColor.toArgb()))
                        )
                    }
                }
            }
        }

        Text(
            text = book.title ?: book.fileInfo.fileName ?: stringResource(R.string.untitled),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun MetadataBlock(
    book: BookInfo,
    genresCollection: GenresCollection?,
    genresExpanded: Boolean,
    onToggleGenres: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val seriesText = buildSeriesText(book)
        if (seriesText.isNotBlank()) {
            Text(
                text = seriesText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val authors = book.authorsToString(", ").trim()
        if (authors.isNotBlank()) {
            Text(
                text = authors,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    onToggle: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.annotation), style = MaterialTheme.typography.titleMedium)
        OutlinedCard(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (description.isBlank()) stringResource(R.string.unknown) else description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (expanded) stringResource(R.string.less) else stringResource(R.string.more),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ActionRow(
    onRead: () -> Unit,
    onHistory: () -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onBookmarks: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OverviewActionButton(label = stringResource(R.string.action_read), icon = Icons.AutoMirrored.Filled.MenuBook, onClick = onRead, modifier = Modifier.weight(1f))
            OverviewActionButton(label = stringResource(R.string.action_history), icon = Icons.Filled.History, onClick = onHistory, modifier = Modifier.weight(1f))
            OverviewActionButton(label = stringResource(R.string.delete), icon = Icons.Filled.Delete, onClick = onDelete, modifier = Modifier.weight(1f), error = true)
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OverviewActionButton(label = stringResource(R.string.book_info), icon = Icons.Filled.Edit, onClick = onEdit, modifier = Modifier.weight(1f))
            OverviewActionButton(label = stringResource(R.string.action_bookmarks), icon = Icons.Filled.Bookmark, onClick = onBookmarks, modifier = Modifier.weight(1f))
        }
    }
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
private fun ChaptersBlock(chapters: List<BookOverviewChapterUi>, loaded: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = stringResource(R.string.action_toc), style = MaterialTheme.typography.titleMedium)
        if (!loaded) {
            CircularProgressIndicator()
        } else if (chapters.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = Icons.Filled.QuestionMark, contentDescription = null)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = stringResource(R.string.book_overview_chapters_empty_title), fontWeight = FontWeight.SemiBold)
                    Text(text = stringResource(R.string.book_overview_chapters_empty_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                chapters.forEach { chapter ->
                    Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 1.dp) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(text = chapter.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                text = stringResource(R.string.audiobooks_chapter_position, chapter.page, chapters.size),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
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

private suspend fun loadOverviewSnapshot(
    context: android.content.Context,
    book: BookInfo,
    bookCoverManager: BookCoverManager?,
    density: androidx.compose.ui.unit.Density
): OverviewSnapshot {
    val coverBitmap = loadCoverBitmap(book, bookCoverManager, density)
    val chapters = loadChapters(context, book)
    val coverColorArgb = coverBitmap?.let { deriveAverageColor(it) } ?: bookCoverFallbackBackgroundArgb(book)
    return OverviewSnapshot(coverColorArgb, coverBitmap, chapters)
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

private fun deriveAverageColor(bitmap: Bitmap): Int {
    val width = bitmap.width.coerceAtLeast(1)
    val height = bitmap.height.coerceAtLeast(1)
    val sampleW = minOf(width, 24)
    val sampleH = minOf(height, 24)
    var red = 0L
    var green = 0L
    var blue = 0L
    var count = 0L
    for (y in 0 until sampleH) {
        for (x in 0 until sampleW) {
            val pixel = bitmap[(x * width) / sampleW, (y * height) / sampleH]
            red += android.graphics.Color.red(pixel)
            green += android.graphics.Color.green(pixel)
            blue += android.graphics.Color.blue(pixel)
            count++
        }
    }
    if (count == 0L) return 0
    return android.graphics.Color.rgb((red / count).toInt(), (green / count).toInt(), (blue / count).toInt())
}
