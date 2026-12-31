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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.awt.awtEventOrNull
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import java.awt.Component
import java.awt.Dimension
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.util.Locale
import java.awt.event.KeyEvent.CHAR_UNDEFINED
import java.awt.event.KeyEvent.KEY_PRESSED
import java.awt.event.KeyEvent.KEY_RELEASED
import java.awt.event.KeyEvent.VK_ESCAPE
import javax.swing.JOptionPane
import kotlin.concurrent.thread
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.LocalWindowButtons
import org.eu.nl.syu.yareader.ui.components.WindowButtons
import org.eu.nl.syu.yareader.ui.platform.DesktopPickers
import org.eu.nl.syu.yareader.ui.platform.LocalSystemIsDark
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.resources.app_name
import org.eu.nl.syu.yareader.ui.resources.window_failed
import org.eu.nl.syu.yareader.ui.textOf
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.skia.Graphics

/** The window of the program, with everything that has to do with the desktop around it. */
class MainWindow(private val program: DesktopProgram, private val library: LibraryWindow, private val memory: WindowMemory) {
    private val screenScale = program.screen.scale

    /** Returns when the window is closed. */
    @OptIn(ExperimentalComposeUiApi::class)
    fun show() {
        // Skia keeps up to 32 MB of scaled bitmaps by default, on top of the app's own cover caches
        Graphics.resourceCacheTotalLimit = SKIA_RESOURCE_CACHE_BYTES
        // Java would end the program in its own way, see ProgramEnd
        application(exitProcessOnExit = false) {
            CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides failures) {
                val state = rememberState()
                val settings by library.settings.collectAsState()
                val systemLocale = remember { Locale.getDefault() }
                val lang = settings.getProperty(PropNames.App.LOCALE)
                val locale = when (lang) {
                    SettingsManager.Lang.EN.name -> Locale.ENGLISH
                    SettingsManager.Lang.RU.name -> Locale.forLanguageTag("ru")
                    else -> systemLocale
                }
                if (Locale.getDefault() != locale) Locale.setDefault(locale)
                val icon = AppIcon.of(settings.getProperty(PropNames.App.APP_ICON))
                val image = painterResource(icon.mark)
                // A window can't get or lose it once it is there
                val hasSystemBar = remember { !WindowMover.isPossible || library.settings.value.getBool(PropNames.App.SYSTEM_TITLE_BAR, false) }
                Window(
                    onCloseRequest = ::exitApplication,
                    state = state,
                    decoration = if (hasSystemBar) WindowDecoration.SystemDefault else WindowDecoration.Undecorated(resizerThickness = 0.dp),
                    title = textOf(Res.string.app_name),
                    icon = remember(image) { IconPainter(icon, image) },
                    onPreviewKeyEvent = { event -> onKey(event, ::exitApplication) }
                ) {
                    RememberSidebar()
                    Frame(state) {
                        CompositionLocalProvider(LocalAppIcon provides icon) {
                            key(locale.toLanguageTag()) {
                                if (hasSystemBar) library.Content() else WithoutSystemBar(state, ::exitApplication)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun FrameWindowScope.WithoutSystemBar(state: WindowState, close: () -> Unit) {
        val buttons = remember { WindowButtons() }
        val actions = remember(window, state) {
            object : WindowActions {
                override val isMaximized get() = state.placement == WindowPlacement.Maximized
                override fun minimize() {
                    state.isMinimized = true
                }
                override fun toggleMaximized() {
                    state.placement = if (isMaximized) WindowPlacement.Floating else WindowPlacement.Maximized
                }
                override fun close() = close()
                override fun follow(grip: WindowGrip) = WindowMover.start(window, window.windowHandle, grip)
            }
        }
        CompositionLocalProvider(LocalWindowButtons provides buttons) {
            PageAsTitleBar(actions) {
                library.Content {
                    if (state.placement != WindowPlacement.Fullscreen) {
                        WindowButtonsRow(buttons, actions)
                        WindowEdge(actions)
                    }
                }
            }
        }
    }

    @Composable
    private fun RememberSidebar() = LaunchedEffect(Unit) {
        val sidebar = library.sidebar
        memory.sidebar?.let { sidebar.width = it.dp }
        snapshotFlow { sidebar.width }.drop(1).collect { memory.sidebar = it.value.roundToInt() }
    }

    @Composable
    private fun rememberState(): WindowState {
        val place = remember {
            val screens = GraphicsEnvironment.getLocalGraphicsEnvironment()
            val all = screens.screenDevices.map { it.defaultConfiguration.bounds }
            memory.place?.let { WindowMemory.reachable(it, all) } ?: WindowMemory.first(screens.maximumWindowBounds, screenScale)
        }
        val state = rememberWindowState(memory.placement, position = WindowPosition(place.x.dp, place.y.dp), size = DpSize(place.width.dp, place.height.dp))
        LaunchedEffect(state) {
            delay(SETTLE_MILLIS)
            val lost = if (state.placement == WindowPlacement.Floating) WindowMemory.lostToFrame(place.size, state.size.toDimension()) else Dimension()
            snapshotFlow { Triple(state.placement, state.position, state.size) }.collect { (placement, at, size) ->
                if (placement == WindowPlacement.Fullscreen || state.isMinimized) return@collect
                memory.isMaximized = placement == WindowPlacement.Maximized
                if (placement == WindowPlacement.Floating && at.isSpecified) {
                    val (width, height) = size.toDimension().run { width + lost.width to height + lost.height }
                    memory.place = Rectangle(at.x.value.roundToInt(), at.y.value.roundToInt(), width, height)
                }
            }
        }
        return state
    }

    @Composable
    private fun FrameWindowScope.Frame(state: WindowState, content: @Composable () -> Unit) {
        val settings by library.settings.collectAsState()
        val chosen = settings.getInt(PropNames.App.INTERFACE_SCALE, 100).coerceIn(50, 300) / 100f
        val base = LocalDensity.current
        // If Java knows the scale of the screen after all, it is in there already
        val scale = chosen * (if (base.density == 1f) screenScale else 1f)
        LaunchedEffect(window, scale) { window.minimumSize = Dimension((340 * scale).toInt(), (420 * scale).toInt()) }
        LaunchedEffect(state) {
            snapshotFlow { state.placement == WindowPlacement.Fullscreen }.collect { library.reader.isFullScreen.value = it }
        }
        LaunchedEffect(state) {
            library.reader.isFullScreen.drop(1).collect { isWanted ->
                if (isWanted == (state.placement == WindowPlacement.Fullscreen)) return@collect
                if (isWanted) beforeFullScreen = state.placement
                state.placement = if (isWanted) WindowPlacement.Fullscreen else beforeFullScreen
            }
        }
        LaunchedEffect(state) {
            snapshotFlow { state.isMinimized }.collect { isMinimized ->
                if (isMinimized) Graphics.purgeResourceCache()
            }
        }
        LaunchedEffect(window) {
            DesktopPickers.current = PortalPickers { window.windowHandle }
            program.showWindow = {
                state.isMinimized = false
                window.toFront()
                window.requestFocus()
            }
            program.instance.onOpen { files ->
                TaskQueues.main.post {
                    program.showWindow()
                    library.open(files)
                }
            }
        }
        val isDark by program.preferences.isDark.collectAsState()
        CompositionLocalProvider(LocalDensity provides Density(base.density * scale, base.fontScale), LocalSystemIsDark provides isDark, content = content)
    }

    private var beforeFullScreen = WindowPlacement.Floating

    private fun onKey(event: KeyEvent, close: () -> Unit): Boolean {
        val isPressed = event.type == KeyEventType.KeyDown
        if (isPressed) library.opening.hurry()
        when {
            event.key == Key.F11 -> if (isPressed) library.reader.toggleFullScreen()
            event.key == Key.Q && event.isCtrlPressed -> if (isPressed) close()
            event.key == Key.DirectionLeft && event.isAltPressed -> if (isPressed) goBack(event)
            else -> return library.onKey(event)
        }
        return true
    }

    /** Escape goes back everywhere, also in what covers a page. */
    private fun goBack(event: KeyEvent) {
        val source = event.awtEventOrNull?.source as? Component ?: return
        for (kind in listOf(KEY_PRESSED, KEY_RELEASED)) {
            TaskQueues.main.post { source.dispatchEvent(java.awt.event.KeyEvent(source, kind, System.currentTimeMillis(), 0, VK_ESCAPE, CHAR_UNDEFINED)) }
        }
    }

    /** Nothing is known about what a screen has done when it fails, so the program ends as well as it still can. */
    @OptIn(ExperimentalComposeUiApi::class)
    private val failures = WindowExceptionHandlerFactory { window ->
        WindowExceptionHandler { error ->
            log.error("the window has failed", error)
            window.isVisible = false
            JOptionPane.showMessageDialog(null, textOf(Res.string.window_failed, error.toString().take(300)), textOf(Res.string.app_name), JOptionPane.ERROR_MESSAGE)
            // It may need the thread of the window
            thread { program.end(1) }
        }
    }

    private fun DpSize.toDimension() = Dimension(width.value.roundToInt(), height.value.roundToInt())

    private companion object {
        val log = SRLog.create("window")

        // Until then the desktop has put its frame around the window
        const val SETTLE_MILLIS = 700L
        const val SKIA_RESOURCE_CACHE_BYTES = 8 * 1024 * 1024
    }
}

/** The app icon as it is on the home screen of a phone. */
private class IconPainter(private val icon: AppIcon, private val mark: Painter) : Painter() {
    override val intrinsicSize = Size(128f, 128f)

    override fun DrawScope.onDraw() {
        drawRoundRect(icon.background, cornerRadius = CornerRadius(size.width * .22f))
        // The home screen also cuts off the outer part of an icon
        scale(1.5f) { with(mark) { draw(size) } }
    }
}
