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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.currentBackStackEntryAsState
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.platform.isWindowRoomy
import org.eu.nl.syu.yareader.ui.platform.sidewaysPointer
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.history.RewindRoute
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

    /** Not in narrow windows. */
    var isShown by mutableStateOf(false)

    /** An open book lies on it, see [overSidebar]. It keeps its place, so that the pages below the book don't move. */
    var isCovered by mutableStateOf(false)

    /** As it was drawn to with the mouse. Below [NARROWEST] only the icons are left. */
    var width by mutableStateOf(USUAL)

    companion object {
        val USUAL = 264.dp
        internal val NARROWEST = 190.dp
        internal val WIDEST = 440.dp
        internal val ICONS_ONLY = 64.dp
    }
}

/** Null where there is never one. */
val LocalSidebar = staticCompositionLocalOf<SidebarState?> { null }

private val SidebarState.hasNames: Boolean
    @Composable get() = isWindowRoomy && width >= SidebarState.NARROWEST

/** The books have to stay the larger part. */
private val widest: Dp
    @Composable get() = min(SidebarState.WIDEST, with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() } * .4f)

private val SidebarState.currentWidth: Dp
    @Composable get() = if (!isShown) 0.dp else if (hasNames) min(width, widest) else SidebarState.ICONS_ONLY

/** For a page that has the whole window, although it is one of those beside the sidebar. */
@Composable
fun Modifier.overSidebar(state: SidebarState): Modifier {
    val width = state.currentWidth
    return layout { measurable, constraints ->
        val more = width.roundToPx()
        val page = measurable.measure(constraints.copy(minWidth = constraints.minWidth + more, maxWidth = constraints.maxWidth + more))
        layout(page.width - more, page.height) { page.place(-more, 0) }
    }
}

@Composable
fun Sidebar(state: SidebarState, app: AppScreens) {
    if (!state.isShown) return
    val width = state.currentWidth
    if (state.isCovered) return Spacer(Modifier.width(width))
    val entry by app.navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route.orEmpty()
    val isRoomy = isWindowRoomy
    val hasNames = state.hasNames
    val current = when {
        route.startsWith(LibraryRoutes.Bookmarks) -> LibraryRoutes.Bookmarks
        route == LibraryRoutes.History || entry?.destination?.hasRoute<RewindRoute>() == true -> LibraryRoutes.History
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

    Surface(modifier = Modifier.fillMaxHeight().width(width), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(modifier = Modifier.fillMaxHeight().padding(bottom = 12.dp)) {
            if (hasNames) {
                RuinaBanner(Modifier.padding(start = 20.dp, end = 22.dp, top = 20.dp, bottom = 18.dp).fillMaxWidth(), isStill = true)
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                val tab = state.tab.takeIf { current == null }
                Place(stringResource(Res.string.tab_home), Icons.Outlined.Home, tab == 0, hasNames) { showTab(0) }
                Place(stringResource(Res.string.tab_ebooks), Icons.AutoMirrored.Outlined.MenuBook, tab == 1, hasNames) { showTab(1) }
                if (app.hasAudiobooks) {
                    Place(stringResource(Res.string.tab_audiobooks), Icons.Outlined.Headphones, tab == 2, hasNames) { showTab(2) }
                }
                Spacer(Modifier.height(16.dp))
                Place(stringResource(Res.string.action_bookmarks), Icons.Outlined.BookmarkBorder, current == LibraryRoutes.Bookmarks, hasNames) {
                    if (app.library.allBooks.value.isEmpty()) app.library.requestLibraryRefresh() else app.library.loadBookmarkEntries()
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
        if (isRoomy) Edge(state, width, widest)
    }
}

/** Is drawn to the sides to make the sidebar wider or narrower. A double click gives it its usual width again. */
@Composable
private fun Edge(state: SidebarState, width: Dp, widest: Dp) {
    val density = LocalDensity.current
    val shown by rememberUpdatedState(width)
    val most by rememberUpdatedState(widest)
    val mouse = remember { MutableInteractionSource() }
    val isHovered by mouse.collectIsHoveredAsState()
    var isDrawn by remember { mutableStateOf(false) }
    val line by animateColorAsState(MaterialTheme.colorScheme.primary.copy(alpha = if (isHovered || isDrawn) 1f else 0f), label = "edge")
    Box(
        Modifier.fillMaxHeight().wrapContentWidth(Alignment.End).width(8.dp)
            .hoverable(mouse)
            .pointerHoverIcon(sidewaysPointer)
            .pointerInput(state) {
                // Where the mouse has it, also where it can't be
                var wanted = 0.dp
                detectHorizontalDragGestures(
                    onDragStart = {
                        wanted = shown
                        isDrawn = true
                    },
                    onDragEnd = { isDrawn = false },
                    onDragCancel = { isDrawn = false }
                ) { change, by ->
                    change.consume()
                    wanted += with(density) { by.toDp() }
                    state.width = when {
                        wanted < (SidebarState.ICONS_ONLY + SidebarState.NARROWEST) / 2 -> SidebarState.ICONS_ONLY
                        else -> wanted.coerceIn(SidebarState.NARROWEST, most)
                    }
                }
            }
            .pointerInput(state) { detectTapGestures(onDoubleTap = { state.width = SidebarState.USUAL }) }
            .drawBehind { drawRect(line, Offset(size.width - 2.dp.toPx(), 0f)) }
    )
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
        .height(PLACE_HEIGHT)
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
    Icon(icon, contentDescription = null, tint = color, modifier = Modifier.padding(start = if (hasName) 28.dp else 21.dp).size(22.dp))
    if (hasName) {
        Text(
            text = label,
            modifier = Modifier.padding(start = 14.dp, end = 8.dp),
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.5.sp),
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
                .height(PLACE_HEIGHT)
                .toggleable(value = incognito.isOn, role = Role.Switch, onValueChange = { incognito.toggle() })
                .semantics { if (!hasName) contentDescription = label },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) { PlaceContent(label, incognito.icon, incognito.isOn, hasName) }
            if (hasName) Switch(checked = incognito.isOn, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp).scale(.7f))
        }
    }
}

private val PLACE_HEIGHT = 46.dp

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
