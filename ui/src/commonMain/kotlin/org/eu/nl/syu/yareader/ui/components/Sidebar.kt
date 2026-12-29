/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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
package org.eu.nl.syu.yareader.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.currentBackStackEntryAsState
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.ui.platform.isWindowRoomy
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.stringResource

/**
 * The places of the app beside its pages, instead of the bar below them. For computers: their windows are wide and low.
 *
 * @property tab the part of the library that is shown
 * @property searches how often the user has asked for the search of the library with the keyboard
 */
@Stable
class SidebarState {
    var tab by mutableIntStateOf(0)
    var searches by mutableIntStateOf(0)

    /** Not in narrow windows, and not beside an open book. */
    var isShown by mutableStateOf(false)
}

/** Null where there is never one. */
val LocalSidebar = staticCompositionLocalOf<SidebarState?> { null }

@Composable
fun Sidebar(state: SidebarState, app: AppScreens) {
    if (!state.isShown || !isWideWindow) return
    val entry by app.navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val hasNames = isWindowRoomy
    val current = when {
        route.startsWith(LibraryRoutes.Bookmarks) -> LibraryRoutes.Bookmarks
        route == LibraryRoutes.History -> route
        route in listOf(LibraryRoutes.Devices, LibraryRoutes.ConnectDevice, LibraryRoutes.SyncQuestions) -> LibraryRoutes.Devices
        route in listOf(LibraryRoutes.Settings, LibraryRoutes.HomeSettings) -> LibraryRoutes.Settings
        route in listOf(LibraryRoutes.About, LibraryRoutes.OpenSourceLicenses) -> LibraryRoutes.About
        else -> null
    }

    fun showTab(tab: Int) {
        state.tab = tab
        app.navController.popBackStack(LibraryRoutes.Library, inclusive = false)
    }

    fun show(page: String) {
        if (route == page) return
        app.navController.navigate(page) {
            popUpTo(LibraryRoutes.Library)
            launchSingleTop = true
        }
    }

    Surface(modifier = Modifier.fillMaxHeight().width(if (hasNames) 220.dp else 64.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(modifier = Modifier.fillMaxHeight().padding(bottom = 12.dp)) {
            if (hasNames) {
                RuinaBanner(Modifier.padding(start = 24.dp, end = 32.dp, top = 22.dp, bottom = 18.dp).fillMaxWidth(), isStill = true)
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val tab = state.tab.takeIf { current == null }
                Place(stringResource(Res.string.tab_home), Icons.Outlined.Home, tab == 0, hasNames) { showTab(0) }
                Place(stringResource(Res.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook, tab == 1, hasNames) { showTab(1) }
                if (app.window.audiobooks != null && app.hasAudiobooks) {
                    Place(stringResource(Res.string.tab_audiobooks), Icons.Outlined.Headphones, tab == 2, hasNames) { showTab(2) }
                }
                Spacer(Modifier.height(16.dp))
                Place(stringResource(Res.string.action_bookmarks), Icons.Outlined.BookmarkBorder, current == LibraryRoutes.Bookmarks, hasNames) {
                    app.library.requestLibraryRefresh()
                    show(LibraryRoutes.Bookmarks)
                }
                Place(stringResource(Res.string.reading_history), Icons.Outlined.History, current == LibraryRoutes.History, hasNames) {
                    app.main.showReadingHistory()
                    show(LibraryRoutes.History)
                }
                Place(stringResource(Res.string.device_sync_title), Icons.Outlined.Devices, current == LibraryRoutes.Devices, hasNames) { show(LibraryRoutes.Devices) }
            }
            IncognitoPlace(hasNames)
            Place(stringResource(Res.string.action_settings), Icons.Outlined.Settings, current == LibraryRoutes.Settings, hasNames) { show(LibraryRoutes.Settings) }
            Place(stringResource(Res.string.title_activity_about), Icons.Outlined.Info, current == LibraryRoutes.About, hasNames) { show(LibraryRoutes.About) }
        }
    }
}

/** A bookmark ribbon sticks out where you are. */
@Composable
private fun Place(label: String, icon: ImageVector, isSelected: Boolean, hasName: Boolean, onClick: () -> Unit) {
    val out = animateFloatAsState(
        targetValue = if (isSelected) 1f else 0f,
        animationSpec = spring(if (isSelected) .55f else 1f, Spring.StiffnessMediumLow),
        label = "ribbon"
    )
    val ribbon = MaterialTheme.colorScheme.primary
    val modifier = Modifier
        .fillMaxWidth()
        .height(42.dp)
        .selectable(selected = isSelected, role = Role.Tab, onClick = onClick)
        .drawWithCache {
            val path = Path()
            val width = 20.dp.toPx()
            val full = 15.dp.toPx()
            onDrawBehind {
                if (out.value <= .01f) return@onDrawBehind
                val top = (size.height - width) / 2
                val length = full * out.value
                path.rewind()
                path.moveTo(0f, top)
                path.lineTo(length, top)
                path.lineTo((length - width * .3f).coerceAtLeast(0f), top + width / 2)
                path.lineTo(length, top + width)
                path.lineTo(0f, top + width)
                path.close()
                drawPath(path, ribbon)
            }
        }
    Labelled(label, hasName) {
        Row(
            modifier = modifier.semantics { if (!hasName) contentDescription = label },
            verticalAlignment = Alignment.CenterVertically
        ) { PlaceContent(label, icon, isSelected, hasName) }
    }
}

@Composable
private fun PlaceContent(label: String, icon: ImageVector, isSelected: Boolean, hasName: Boolean) {
    val color by animateColorAsState(
        if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant, label = "place"
    )
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.padding(start = if (hasName) 28.dp else 22.dp).size(20.dp))
    if (hasName) {
        Text(
            text = label,
            modifier = Modifier.padding(start = 14.dp, end = 8.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun IncognitoPlace(hasName: Boolean) {
    val incognito = LocalIncognito.current
    val label = stringResource(Res.string.incognito_short)
    Labelled(label, hasName) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .toggleable(value = incognito.isOn, role = Role.Switch, onValueChange = { incognito.toggle() })
                .semantics { if (!hasName) contentDescription = label },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { PlaceContent(label, incognito.icon, incognito.isOn, hasName) }
            if (hasName) Switch(checked = incognito.isOn, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp).scale(.7f))
        }
    }
}

/** Without a name beside it, the mouse tells what an icon is. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Labelled(label: String, hasName: Boolean, content: @Composable () -> Unit) {
    if (hasName) return content()
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.End),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content
    )
}
