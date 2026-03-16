package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpCenter
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

data class ReaderMenuAction(
    val id: String,
    val nameResId: Int,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
fun ReaderMenuScreen(
    onBack: () -> Unit,
    onGoBack: () -> Unit,
    onNewBookmark: () -> Unit,
    onBookInfo: () -> Unit,
    onTtsPlay: () -> Unit,
    onToc: () -> Unit,
    onBookmarks: () -> Unit,
    onShowGoPanel: () -> Unit,
    onStyle: () -> Unit,
    onStartSelection: () -> Unit,
    onSearch: () -> Unit,
    onOptions: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onOpenBook: () -> Unit,
    onRecentBooks: () -> Unit,
    onOpenLibrary: () -> Unit,
    onAbout: () -> Unit,
    onExit: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
        color = MaterialTheme.colorScheme.surface
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
        ) {
            // Dimmed background click handler
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Header
                    Text(
                        text = stringResource(R.string.action_reader_menu),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(bottom = 8.dp),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Menu buttons grid - scrollable
                    val scrollState = rememberScrollState()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        content = {
                            // Dynamically add menu items
                            val menuItems = listOf(
                                ReaderMenuAction(
                                    "go_back",
                                    R.string.action_go_back,
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    onGoBack
                                ),
                                ReaderMenuAction(
                                    "new_bookmark",
                                    R.string.add_bookmark_to_page,
                                    Icons.Default.BookmarkAdd,
                                    onNewBookmark
                                ),
                                ReaderMenuAction(
                                    "book_info",
                                    R.string.dlg_book_info,
                                    Icons.Default.Info,
                                    onBookInfo
                                ),
                                ReaderMenuAction(
                                    "tts_play",
                                    R.string.action_read_aloud,
                                    Icons.Default.Mic,
                                    onTtsPlay
                                ),
                                ReaderMenuAction(
                                    "toc",
                                    R.string.action_toc,
                                    Icons.AutoMirrored.Filled.List,
                                    onToc
                                ),
                                ReaderMenuAction(
                                    "bookmarks",
                                    R.string.action_bookmarks,
                                    Icons.Default.Bookmark,
                                    onBookmarks
                                ),
                                ReaderMenuAction(
                                    "go_panel",
                                    R.string.action_goto,
                                    Icons.Default.CropRotate,
                                    onShowGoPanel
                                ),
                                ReaderMenuAction(
                                    "style",
                                    R.string.action_style,
                                    Icons.Default.Tune,
                                    onStyle
                                ),
                                ReaderMenuAction(
                                    "select_text",
                                    R.string.action_select_text,
                                    Icons.Default.SelectAll,
                                    onStartSelection
                                ),
                                ReaderMenuAction(
                                    "search",
                                    R.string.action_search,
                                    Icons.Default.Search,
                                    onSearch
                                ),
                                ReaderMenuAction(
                                    "options",
                                    R.string.action_options,
                                    Icons.Default.Settings,
                                    onOptions
                                ),
                                ReaderMenuAction(
                                    "fullscreen",
                                    R.string.action_toggle_fullscreen,
                                    Icons.Default.Fullscreen,
                                    onToggleFullscreen
                                ),
                                ReaderMenuAction(
                                    "open_book",
                                    R.string.action_open_book,
                                    Icons.Default.FolderOpen,
                                    onOpenBook
                                ),
                                ReaderMenuAction(
                                    "recent_books",
                                    R.string.action_recent_books_list,
                                    Icons.Default.History,
                                    onRecentBooks
                                ),
                                ReaderMenuAction(
                                    "library",
                                    R.string.action_open_library,
                                    Icons.Default.Home,
                                    onOpenLibrary
                                ),
                                ReaderMenuAction(
                                    "about",
                                    R.string.dlg_about,
                                    Icons.AutoMirrored.Filled.HelpCenter,
                                    onAbout
                                ),
                                ReaderMenuAction(
                                    "exit",
                                    R.string.action_exit,
                                    Icons.AutoMirrored.Filled.ExitToApp,
                                    onExit
                                )
                            )

                            items(menuItems.size) { index ->
                                val item = menuItems[index]
                                ReaderMenuButton(
                                    icon = item.icon,
                                    label = stringResource(item.nameResId),
                                    onClick = {
                                        item.onClick()
                                        onBack()
                                    }
                                )
                            }
                        }
                    )

                    // Close button
                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        onClick = onBack,
                        colors = ButtonDefaults.elevatedButtonColors()
                    ) {
                        Text(stringResource(R.string.close))
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderMenuButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.elevatedButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ),
            shape = RoundedCornerShape(8.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(top = 4.dp),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
    }
}
