package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.statusBarScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.WavyHorizontalDivider
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen

private data class BottomDestination(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowHistory: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowDebug: () -> Unit,
    incognitoMode: Boolean,
    showIncognitoStrip: Boolean = false,
    onToggleIncognito: () -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit,
    onOpenAudiobookOverview: (Long) -> Unit,
    initialPage: Int,
    activity: FragmentActivity,
    libraryViewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    bookTapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(initialPage.coerceIn(0, 3)) }
    var isLibrarySelectionMode by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val catalogBooks by libraryViewModel.catalogBooks.collectAsState()
    val destinations = listOf(
        BottomDestination(stringResource(R.string.tab_home), Icons.Outlined.Home),
        BottomDestination(stringResource(R.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook),
        BottomDestination(stringResource(R.string.tab_audiobooks), Icons.Outlined.Headphones),
        BottomDestination(stringResource(R.string.tab_more), Icons.Outlined.MoreHoriz)
    )

    LaunchedEffect(selectedTab) {
        if (selectedTab == 0) {
            libraryViewModel.loadHomeDashboard()
        }
    }

    LaunchedEffect(selectedTab, density, bookCoverManager, catalogBooks) {
        if (selectedTab != 1) return@LaunchedEffect
        val manager = bookCoverManager ?: return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.CATALOG_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            catalogBooks,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    Scaffold(
        contentWindowInsets = statusBarScaffoldContentWindowInsets(showIncognitoStrip),
        bottomBar = {
            NavigationBar {
                destinations.forEachIndexed { index, destination ->
                    NavigationBarItem(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        icon = { Icon(destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (selectedTab) {
                0 -> HomeDashboardScreen(
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onShowHistory = onShowHistory
                )
                1 -> LibraryTabScreen(
                    activity = activity,
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    tapAction = bookTapAction,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onRemoveBookFromRecent = onRemoveBookFromRecent,
                    onDeleteBooks = onDeleteBooks,
                    isSelectionMode = isLibrarySelectionMode,
                    onSelectionModeChanged = { isLibrarySelectionMode = it },
                    onOpenImport = onOpenImport,
                    onOpenBrowse = onOpenBrowse
                )
                2 -> AudiobooksScreen(onOpenAudiobook = onOpenAudiobookOverview)
                3 -> MoreScreen(
                    incognitoMode = incognitoMode,
                    onToggleIncognito = onToggleIncognito,
                    onShowBookmarks = onShowBookmarks,
                    onShowHistory = onShowHistory,
                    onShowSettings = onShowSettings,
                    onShowAbout = onShowAbout,
                    onShowDebug = onShowDebug
                )
            }
        }
    }
}

@Composable
private fun HomeDashboardScreen(
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onShowHistory: () -> Unit
) {
    val currentBook by viewModel.currentBook.collectAsState()
    val historyEntries by viewModel.homeHistoryEntries.collectAsState()
    val isLoading by viewModel.homeLoading.collectAsState()
    val density = LocalDensity.current

    LaunchedEffect(currentBook, historyEntries, bookCoverManager, density) {
        val manager = bookCoverManager ?: return@LaunchedEffect
        val books = buildList {
            currentBook?.let(::add)
            historyEntries.take(LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS).forEach { add(it.bookInfo) }
        }
        if (books.isEmpty()) return@LaunchedEffect
        val (coverWidthPx, coverHeightPx) = LibraryUiDefaults.coverRequestSizePx(
            density,
            LibraryUiDefaults.RECENT_COVER_HEIGHT
        )
        manager.warmUpBookCoverDrawables(
            books,
            coverWidthPx,
            coverHeightPx,
            maxCount = LibraryUiDefaults.COVER_WARMUP_MAX_ITEMS
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.last_opened_book),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
        item {
                if (currentBook != null) {
                    currentBook?.let { book ->
                        LibraryBookItem(
                            book = book,
                            bookCoverManager = bookCoverManager,
                        coverHeight = 132.dp,
                        isSelectionMode = false,
                        selected = false,
                        onClick = { onOpenBook(book) },
                        onLongClick = { onOpenBookInfo(book) }
                    )
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.home_no_active_book_title), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.home_no_active_book_message), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.reading_history),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = stringResource(R.string.show),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onShowHistory)
                )
            }
        }

        if (isLoading && historyEntries.isEmpty()) {
            item {
                Text(text = stringResource(R.string.progress_task_loading), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            items(historyEntries) { entry ->
                HistoryFeedCard(entry = entry, onClick = { onOpenBook(entry.bookInfo) })
            }
        }
    }
}

@Composable
private fun HistoryFeedCard(
    entry: LibraryViewModel.HomeHistoryEntry,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = entry.bookInfo.title ?: stringResource(R.string.untitled),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = formatDuration(entry.duration),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = java.text.DateFormat.getDateTimeInstance().format(java.util.Date(entry.lastStartTime)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun LibraryTabScreen(
    activity: FragmentActivity,
    viewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    tapAction: LibraryBookTapAction,
    onOpenBook: (BookInfo) -> Unit,
    onOpenBookInfo: (BookInfo) -> Unit,
    onRemoveBookFromRecent: (BookInfo) -> Unit,
    onDeleteBooks: (Collection<BookInfo>) -> Unit,
    isSelectionMode: Boolean,
    onSelectionModeChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit
) {
    var isFabExpanded by remember { mutableStateOf(false) }
    LaunchedEffect(isSelectionMode) {
        if (isSelectionMode) {
            isFabExpanded = false
        }
    }
    Box(modifier = Modifier.fillMaxSize()) {
        LibraryCatalogScreen(
            activity = activity,
            viewModel = viewModel,
            bookCoverManager = bookCoverManager,
            tapAction = tapAction,
            onOpenBook = onOpenBook,
            onOpenBookInfo = onOpenBookInfo,
            onDeleteBooks = onDeleteBooks,
            onSelectionModeChanged = onSelectionModeChanged
        )

        if (isFabExpanded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.40f))
                    .clickable(onClick = { isFabExpanded = false })
            )
        }

        ExpandableLibraryFabMenu(
            modifier = Modifier.align(Alignment.BottomEnd),
            visible = !isSelectionMode,
            expanded = isFabExpanded,
            onExpandedChanged = { isFabExpanded = it },
            onOpenImport = onOpenImport,
            onOpenBrowse = onOpenBrowse
        )
    }
}

@Composable
private fun ExpandableLibraryFabMenu(
    modifier: Modifier = Modifier,
    visible: Boolean,
    expanded: Boolean,
    onExpandedChanged: (Boolean) -> Unit,
    onOpenImport: () -> Unit,
    onOpenBrowse: () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (visible && expanded) 45f else 0f,
        label = "library_fab_rotation"
    )

    Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier.padding(16.dp)
    ) {
        AnimatedVisibility(
            visible = visible && expanded,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                TextButton(
                    onClick = {
                        onExpandedChanged(false)
                        onOpenBrowse()
                    },
                    modifier = Modifier.background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(32.dp)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = stringResource(R.string.tab_browse)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = stringResource(R.string.tab_browse))
                    }
                }

                TextButton(
                    onClick = {
                        onExpandedChanged(false)
                        onOpenImport()
                    },
                    modifier = Modifier.background(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(32.dp)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FileUpload,
                            contentDescription = stringResource(R.string.action_import)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = stringResource(R.string.action_import))
                    }
                }
            }
        }

        if (visible) {
            FloatingActionButton(
                onClick = { onExpandedChanged(!expanded) },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = stringResource(R.string.import_or_browse),
                    modifier = Modifier.rotate(rotation)
                )
            }
        }
    }
}

@Composable
private fun MoreScreen(
    incognitoMode: Boolean,
    onToggleIncognito: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowHistory: () -> Unit,
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowDebug: () -> Unit
) {
    val items = listOfNotNull(
        MoreItem(stringResource(R.string.incognito_mode), Icons.Outlined.VisibilityOff, onToggleIncognito, trailingSwitch = true, switchChecked = incognitoMode),
        MoreItem(stringResource(R.string.action_bookmarks), Icons.Outlined.Bookmark, onShowBookmarks),
        MoreItem(stringResource(R.string.reading_history), Icons.Outlined.History, onShowHistory),
        MoreItem(stringResource(R.string.action_settings), Icons.Outlined.Settings, onShowSettings),
        MoreItem(stringResource(R.string.title_activity_about), Icons.Outlined.Info, onShowAbout),
        if (BuildConfig.DEBUG) MoreItem(stringResource(R.string.title_debug), Icons.Outlined.BugReport, onShowDebug) else null
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(0.dp, 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Surface(
                modifier = Modifier.size(108.dp),
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_logo),
                        contentDescription = stringResource(R.string.app_name),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        WavyHorizontalDivider(
            modifier = Modifier.fillMaxWidth().height(10.dp)
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
        ) {
            items(items) { item ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = item.onClick),
                   colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background)
                ) {
                    ListItem(
                        modifier = Modifier.padding(8.dp, 0.dp),
                        headlineContent = { Text(item.label) },
                        leadingContent = {
                            Icon(imageVector = item.icon, contentDescription = item.label, tint = MaterialTheme.colorScheme.primary)
                        },
                        trailingContent = {
                            if (item.trailingSwitch) {
                                Switch(
                                    checked = item.switchChecked,
                                    onCheckedChange = { item.onClick() }
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

private data class MoreItem(
    val label: String,
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val onClick: () -> Unit,
    val trailingSwitch: Boolean = false,
    val switchChecked: Boolean = false
)

private fun formatDuration(millis: Long): String {
    val seconds = millis / 1000
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
