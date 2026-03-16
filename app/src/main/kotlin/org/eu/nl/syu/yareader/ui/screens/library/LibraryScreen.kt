package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.compose.material3.TabRowDefaults.SecondaryIndicator
import org.eu.nl.syu.yareader.R
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.BookCoverManager
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowAbout: () -> Unit,
    onShowHistory: () -> Unit,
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
    val tabsCount = 4
    val pagerState = rememberPagerState(
        initialPage = initialPage.coerceIn(0, tabsCount - 1),
        pageCount = { tabsCount }
    )
    val scope = rememberCoroutineScope()
    var actionsMenuExpanded by remember { mutableStateOf(false) }

    Scaffold(
        bottomBar = {
            Surface(
                tonalElevation = 8.dp,
                shadowElevation = 8.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(64.dp),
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
                            Tab(
                                selected = pagerState.currentPage == i,
                                onClick = { scope.launch { pagerState.animateScrollToPage(i) } },
                                text = {
                                    Text(
                                        text = when (i) {
                                            0 -> stringResource(R.string.tab_recent)
                                            1 -> stringResource(R.string.tab_library)
                                            2 -> stringResource(R.string.tab_import)
                                            3 -> stringResource(R.string.tab_filesystem)
                                            else -> ""
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (pagerState.currentPage == i) 
                                            MaterialTheme.colorScheme.primary 
                                        else 
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                                    )
                                }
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
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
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
                2 -> ImportScreen(activity = activity)
                3 -> FolderViewScreen(
                    activity = activity,
                    bookCoverManager = bookCoverManager
                )
                else -> Unit
            }
        }
    }
}
