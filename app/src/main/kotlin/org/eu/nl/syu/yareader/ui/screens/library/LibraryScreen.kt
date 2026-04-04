package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen
import org.eu.nl.syu.yareader.ui.screens.importexport.ImportScreen
import androidx.compose.ui.text.style.TextOverflow

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowHistory: () -> Unit,
    onShowBookmarks: () -> Unit,
    onShowDebug: () -> Unit,
    onOpenAudiobookPlayer: (Long) -> Unit,
    initialPage: Int,
    activity: FragmentActivity,
    libraryViewModel: LibraryViewModel,
    bookCoverManager: BookCoverManager?,
    bookTapAction: LibraryBookTapAction,
    onOpenBook: (org.eu.nl.syu.yareader.BookInfo) -> Unit,
    onOpenBookInfo: (org.eu.nl.syu.yareader.BookInfo) -> Unit,
    onRemoveBookFromRecent: (org.eu.nl.syu.yareader.BookInfo) -> Unit,
    onDeleteBooks: (Collection<org.eu.nl.syu.yareader.BookInfo>) -> Unit
) {
    val tabsCount = 5
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, tabsCount - 1),
        pageCount = { tabsCount }
    )
    val scope = rememberCoroutineScope()
    var actionsMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        bottomBar = {
            BoxWithConstraints {
                val showTabLabels = maxWidth >= 380.dp

                Surface(
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    tonalElevation = 8.dp,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .height(72.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SecondaryTabRow(
                            selectedTabIndex = pagerState.currentPage,
                            modifier = Modifier.weight(1f),
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            indicator = {
                                SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(pagerState.currentPage),
                                    color = MaterialTheme.colorScheme.primary,
                                    height = 3.dp
                                )
                            },
                            divider = {}
                        ) {
                            for (i in 0 until tabsCount) {
                                val tabIcon = when (i) {
                                    0 -> Icons.Filled.History
                                    1 -> Icons.AutoMirrored.Filled.LibraryBooks
                                    2 -> Icons.Outlined.LibraryMusic
                                    3 -> Icons.Filled.FileDownload
                                    4 -> Icons.Filled.Folder
                                    else -> Icons.AutoMirrored.Filled.LibraryBooks
                                }
                                Tab(
                                    selected = pagerState.currentPage == i,
                                    onClick = { scope.launch { pagerState.animateScrollToPage(i) } },
                                    icon = {
                                        Icon(
                                            imageVector = tabIcon,
                                            contentDescription = null,
                                            tint = if (pagerState.currentPage == i)
                                                MaterialTheme.colorScheme.primary
                                            else
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    },
                                    text = if (showTabLabels) {
                                        {
                                            Text(
                                                text = when (i) {
                                                    0 -> stringResource(R.string.tab_recent)
                                                    1 -> stringResource(R.string.tab_library)
                                                    2 -> stringResource(R.string.tab_audiobooks)
                                                    3 -> stringResource(R.string.tab_import)
                                                    4 -> stringResource(R.string.tab_filesystem)
                                                    else -> ""
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = if (pagerState.currentPage == i)
                                                    MaterialTheme.colorScheme.primary
                                                else
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    } else null
                                )
                            }
                        }

                        VerticalDivider(
                            modifier = Modifier.height(32.dp).padding(horizontal = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )

                        Box {
                            IconButton(onClick = { actionsMenuExpanded = true }) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = stringResource(R.string.action_show_menu),
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            DropdownMenu(
                                expanded = actionsMenuExpanded,
                                onDismissRequest = { actionsMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.reading_history)) },
                                    onClick = {
                                        actionsMenuExpanded = false
                                        onShowHistory()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_bookmarks)) },
                                    onClick = {
                                        actionsMenuExpanded = false
                                        onShowBookmarks()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_settings)) },
                                    onClick = {
                                        actionsMenuExpanded = false
                                        onShowSettings()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.title_activity_about)) },
                                    onClick = {
                                        actionsMenuExpanded = false
                                        onShowAbout()
                                    }
                                )
                                if (BuildConfig.DEBUG) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.title_debug)) },
                                        onClick = {
                                            actionsMenuExpanded = false
                                            onShowDebug()
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                }
            }
        }
    )
 { paddingValues ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { page ->
            when (page) {
                0 -> RecentBooksScreen(
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    tapAction = bookTapAction,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onRemoveBookFromRecent = onRemoveBookFromRecent,
                    onDeleteBook = { book -> onDeleteBooks(listOf(book)) }
                )
                1 -> LibraryCatalogScreen(
                    activity = activity,
                    viewModel = libraryViewModel,
                    bookCoverManager = bookCoverManager,
                    tapAction = bookTapAction,
                    onOpenBook = onOpenBook,
                    onOpenBookInfo = onOpenBookInfo,
                    onDeleteBooks = onDeleteBooks
                )
                2 -> AudiobooksScreen(onOpenPlayer = onOpenAudiobookPlayer)
                3 -> ImportScreen(activity = activity, onLibraryRefresh = { libraryViewModel.requestLibraryRefresh() })
                4 -> FolderViewScreen(
                    activity = activity,
                    bookCoverManager = bookCoverManager
                )
                else -> Unit
            }
        }
    }
}
