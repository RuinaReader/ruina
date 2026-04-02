package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.HelpCenter
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CropRotate
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

data class ReaderMenuAction(
    val id: String,
    val nameResId: Int,
    val icon: ImageVector,
    val onClick: () -> Unit
)

private data class ReaderMenuSection(
    val titleResId: Int,
    val actions: List<ReaderMenuAction>
)

@Composable
fun ReaderMenuScreen(
    buttonsPerLine: Int = 4,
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
    onShowTapZones: () -> Unit,
    onSaveAllImages: () -> Unit = {},
    onAbout: () -> Unit,
    onExit: () -> Unit
) {
    val gridColumns = buttonsPerLine.coerceIn(2, 6)
    val sections = listOf(
        ReaderMenuSection(
            titleResId = R.string.reader_menu_section_reading,
            actions = listOf(
                ReaderMenuAction("go_back", R.string.action_go_back, Icons.AutoMirrored.Filled.ArrowBack, onGoBack),
                ReaderMenuAction("new_bookmark", R.string.add_bookmark_to_page, Icons.Default.BookmarkAdd, onNewBookmark),
                ReaderMenuAction("book_info", R.string.dlg_book_info, Icons.Default.Info, onBookInfo),
                ReaderMenuAction("tts_play", R.string.action_read_aloud, Icons.Default.Mic, onTtsPlay),
                ReaderMenuAction("toc", R.string.action_toc, Icons.AutoMirrored.Filled.List, onToc),
                ReaderMenuAction("bookmarks", R.string.action_bookmarks, Icons.Default.Bookmark, onBookmarks)
            )
        ),
        ReaderMenuSection(
            titleResId = R.string.reader_menu_section_navigation,
            actions = listOf(
                ReaderMenuAction("go_panel", R.string.action_goto, Icons.Default.CropRotate, onShowGoPanel),
                ReaderMenuAction("search", R.string.action_search, Icons.Default.Search, onSearch),
                ReaderMenuAction("select_text", R.string.action_select_text, Icons.Default.SelectAll, onStartSelection),
                ReaderMenuAction("show_tap_zones", R.string.action_show_tap_zones, Icons.Default.TouchApp, onShowTapZones),
                ReaderMenuAction("fullscreen", R.string.action_toggle_fullscreen, Icons.Default.Fullscreen, onToggleFullscreen),
                ReaderMenuAction("style", R.string.action_style, Icons.Default.Tune, onStyle)
            )
        ),
        ReaderMenuSection(
            titleResId = R.string.reader_menu_section_library,
            actions = listOf(
                ReaderMenuAction("open_book", R.string.action_open_book, Icons.Default.FolderOpen, onOpenBook),
                ReaderMenuAction("recent_books", R.string.action_recent_books_list, Icons.Default.History, onRecentBooks),
                ReaderMenuAction("library", R.string.action_open_library, Icons.Default.Home, onOpenLibrary),
                ReaderMenuAction("save_all_images", R.string.save_all_images, Icons.Default.PhotoLibrary, onSaveAllImages)
            )
        ),
        ReaderMenuSection(
            titleResId = R.string.reader_menu_section_app,
            actions = listOf(
                ReaderMenuAction("options", R.string.action_options, Icons.Default.Settings, onOptions),
                ReaderMenuAction("about", R.string.dlg_about, Icons.AutoMirrored.Filled.HelpCenter, onAbout),
                ReaderMenuAction("exit", R.string.action_exit, Icons.AutoMirrored.Filled.ExitToApp, onExit)
            )
        )
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.action_reader_menu),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 8.dp)
            )
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.close)
                )
            }
        }

        LazyVerticalGrid(
            columns = GridCells.Fixed(gridColumns),
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            sections.forEach { section ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        text = stringResource(section.titleResId),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                    )
                }

                items(
                    items = section.actions,
                    key = { it.id }
                ) { item ->
                    ReaderMenuButton(
                        icon = item.icon,
                        label = stringResource(item.nameResId),
                        onClick = item.onClick
                    )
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
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
