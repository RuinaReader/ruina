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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import java.io.File
import java.io.IOException
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.dictionary.WordLookup
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.playback.AudioSkips
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.ReadingDefaults
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.SettingsPrefs
import org.eu.nl.syu.yareader.ui.AppRoot
import org.eu.nl.syu.yareader.ui.AppScreens
import org.eu.nl.syu.yareader.ui.AppWindow
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator
import org.eu.nl.syu.yareader.ui.components.LocalSidebar
import org.eu.nl.syu.yareader.ui.components.Sidebar
import org.eu.nl.syu.yareader.ui.components.SidebarState
import org.eu.nl.syu.yareader.ui.components.overSidebar
import org.eu.nl.syu.yareader.ui.platform.isWideWindow
import org.eu.nl.syu.yareader.ui.screens.aboutGraph
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudioPlayerRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.audiobookGraph
import org.eu.nl.syu.yareader.ui.screens.library.libraryGraph
import org.eu.nl.syu.yareader.ui.screens.settings.HomeSettings
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsSubScreen
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionMessageHost
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ConnectDeviceScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeviceSyncSettings
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

/** The library in the window, and what its screens ask of the program. */
class LibraryWindow(private val program: DesktopProgram, private val engine: ReaderEngine) : AppWindow, AutoCloseable {
    private val models = ViewModelStore()

    // They listen from their first moment only if they are made on the thread of the window
    private val main by lazy { MainViewModel().also { models.put("main", it) } }
    private val library by lazy { LibraryViewModel().also { models.put("library", it) } }
    val settings: StateFlow<SRProperties> get() = main.settings

    val opening = WindowOpening(program)
    val reader by lazy {
        DesktopReader(program, engine, ReaderViewModel().also { models.put("reader", it) }, main, library, opening, { covers }) {
            openSettings(SettingsSubScreen.TTS)
        }
    }
    private var navController: NavController? = null
    private var nextSettings: SettingsSubScreen = SettingsSubScreen.Main

    private fun openSettings(screen: SettingsSubScreen) {
        nextSettings = screen
        navController?.navigate(LibraryRoutes.Settings)
    }
    val sidebar = SidebarState().apply {
        if (program.settings.getString(SettingsPrefs.PREF_KEY_LIBRARY_REMEMBER_LAST_TAB) == "1")
            tab = program.settings.getString(SettingsPrefs.PREF_KEY_LIBRARY_LAST_TAB)?.toIntOrNull()?.coerceIn(0, 2) ?: 0
    }
    private val settingsModel by lazy { DesktopSettings(program, engine, main, ::chooseLibraryFolder) }
    private val parts = DesktopSettings.Parts { settingsModel }

    /** Nobody has started the program before. */
    private val isFirstStart = PropNames.App.OPENING_ANIMATION !in program.settings

    init {
        // Before anybody reads the settings. Those for speech and the keys of a phone mean nothing here
        val defaults = with(SettingsManager.Defaults) { MAIN + TAP_ACTIONS_ST + TAP_ACTIONS_LT + TAP_ACTIONS_DT } + (PropNames.App.DICTIONARY to WordLookup.GOOGLE.id)
        program.settings.change(defaults.filterKeys { it !in program.settings })
        ReadingDefaults.updateForComputers(program.settings)
        program.hasWindow = true
        program.closeReader = {
            runBlocking {
                withContext(TaskQueues.main.asDispatcher()) { reader.close() }
                // It is saved from the thread of the engine
                BackgroundThread.await { }
            }
        }
    }

    /** On the thread of the window. */
    override fun close() {
        reader.close()
        models.clear()
    }

    override val covers = BookCovers(program.library, program.storage, engine, program.services.printedText)

    override val isReaderJustClosed get() = reader.isJustClosed

    // Those come later
    override val isCovered get() = opening.isPlaying
    override fun replayFirstStart() = opening.playFirstStart(isReplay = true)

    override fun openBook(book: BookInfo, bookmark: Bookmark?, chapter: Int) {
        navController?.let { reader.open(book, it, bookmark, chapter) }
    }

    /** @param files that the program was started with */
    fun begin(files: List<File>) {
        open(files)
        when {
            files.size == 1 -> reader.beginWith(files.single())
            files.isNotEmpty() -> Unit
            isFirstStart -> opening.playFirstStart()
            else -> opening.playStory()
        }
    }

    /** Files that the program was started with, or got from another start. */
    fun open(files: List<File>) {
        val controller = navController
        when {
            files.isEmpty() -> Unit
            controller == null -> waiting = files
            files.size == 1 -> reader.open(files.single(), controller)
            // Nobody reads several books at once
            else -> {
                program.imports.copyFiles(files)
                controller.navigate(LibraryRoutes.Import) { launchSingleTop = true }
            }
        }
    }

    /** To be opened as soon as there is a window. */
    @Volatile
    private var waiting: List<File> = emptyList()

    /** The reader isn't open behind another page, so it only has to know which page was typed in. */
    override fun onBookEdited(before: BookInfo, after: BookInfo) = reader.edited.remember(before, after)

    override fun applySettings() {
        main.getSettingsManager().reloadSettings(true)
        program.imports.watch()
    }

    override val libraryFolderName: String? get() = program.libraryFolder?.name

    override suspend fun chooseLibraryFolder(address: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val folder = File(address).canonicalFile
            if (!File(folder, SyncFolder.BOOKS).run { isDirectory || mkdirs() }) throw IOException("no folder for books can be made")
            program.rememberLibraryFolder()
            if (!program.settings.change(PropNames.App.SYNC_DIR to folder.path)) throw IOException("the settings can't be written")
            main.getSettingsManager().reloadSettings(true)
            program.audio.library.rescan(isThorough = false)
            // It is watched after the search that comes next
            true
        } catch (e: IOException) {
            log.error("'$address' can't be the library", e)
            false
        }
    }

    override suspend fun searchLibraryFolder(): Boolean = program.imports.searchLibrary().await()

    override fun syncNow() {
        program.imports.searchLibrary()
        program.audio.library.rescan(isThorough = false)
        program.sync.request()
    }

    @Composable
    fun Content(overPages: @Composable () -> Unit = {}) {
        val navController = rememberNavController()
        val settings = main.settings.collectAsState()
        val statusItems = AppStatusBarCoordinator.items.collectAsState()
        val screens = remember(navController) { AppScreens(this, navController, main, library, program.library, settings, statusItems) }
        val graph: NavGraphBuilder.() -> Unit = remember(screens) {
            {
                libraryGraph(screens, initialPage = { 0 })
                importGraph(screens, program.imports, ComputerFolders(program.folders.home, { program.libraryFolder }, onOpen = { open(listOf(it)) }))
                audiobookGraph(screens)
                composable<ReaderRoute> { entry ->
                    // What it has of its own is what the sidebar has elsewhere
                    Box(Modifier.fillMaxSize().overSidebar(sidebar).graphicsLayer { alpha = if (opening.isShelfInSight) 0f else 1f }) {
                        CompositionLocalProvider(LocalSidebar provides null) { reader.Content(entry.toRoute<ReaderRoute>(), screens) }
                    }
                }
                aboutGraph(screens, parts.version, onReplayIntro = ::replayFirstStart)
                composable(LibraryRoutes.Settings) {
                    val start = remember { nextSettings.also { nextSettings = SettingsSubScreen.Main } }
                    SettingsScreen(settingsModel, parts, screens.hasStatusStrip, initialScreen = start, onBack = screens::leaveSettings)
                }
                composable(LibraryRoutes.HomeSettings) { HomeSettings(settingsModel, screens.hasStatusStrip, onBack = screens::leaveSettings) }
                composable(LibraryRoutes.Devices) {
                    DeviceSyncSettings(
                        settingsModel, screens.hasStatusStrip,
                        onShowQuestions = { navController.navigate(LibraryRoutes.SyncQuestions) },
                        onConnect = { navController.navigate(LibraryRoutes.ConnectDevice) },
                        onBack = screens::leaveSettings
                    )
                }
                composable(LibraryRoutes.ConnectDevice) { ConnectDeviceScreen(screens.hasStatusStrip, onBack = screens::back) }
                composable(LibraryRoutes.Debug) { LogPage(program.logBook, parts.version, screens.hasStatusStrip, onBack = screens::back) }
            }
        }
        LaunchedEffect(library) { library.requestLibraryRefresh() }
        val page = navController.currentBackStackEntryAsState().value?.destination
        val isReading = page?.hasRoute<ReaderRoute>() == true
        sidebar.isShown = isWideWindow
        if (!isReading) sidebar.isCovered = false
        LaunchedEffect(isReading) {
            if (!isReading) return@LaunchedEffect
            // The pages below are seen until the book is there
            delay(FADE_MILLIS)
            sidebar.isCovered = true
        }
        CompositionLocalProvider(LocalSidebar provides sidebar, LocalAppIcon provides AppIcon.of(settings.value.getProperty(PropNames.App.APP_ICON))) {
            AppRoot(
                navController = navController,
                startDestination = LibraryRoutes.Library,
                settings = settings.value,
                bookTint = program.lastPage.tint.collectAsState().value,
                onSetIncognito = main::setIncognitoMode,
                beside = { Sidebar(sidebar, screens) },
                overlays = {
                    overPages()
                    Messages()
                    ExtensionMessageHost()
                },
                screens = graph
            )
            opening.Content()
        }
        LaunchedEffect(settings.value.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY)) {
            while (true) {
                program.autoBackup.makeIfDue()
                delay(15.minutes)
            }
        }
        // Not before the pages are there
        LaunchedEffect(navController) {
            this@LibraryWindow.navController = navController
            // Other devices are met for as long as the window is open
            program.sync.direct.onShown()
            program.sync.check()
            open(waiting)
            waiting = emptyList()
        }
    }

    /** The keys that work on every page, but not while a book is open: there they belong to the book. */
    fun onKey(event: KeyEvent): Boolean {
        val controller = navController ?: return false
        if (controller.currentDestination?.hasRoute<ReaderRoute>() != false) return false
        fun showTab(tab: Int) {
            sidebar.tab = tab
            controller.popBackStack(LibraryRoutes.Library, inclusive = false)
        }
        val isPlayer = controller.currentDestination?.hasRoute<AudioPlayerRoute>() == true
        fun skips() = AudioSkips.of(AppServices.current.settings)
        val action: () -> Unit = when {
            event.key == Key.F5 -> ::syncNow
            isPlayer && event.key == Key.Spacebar -> program.audio.player::toggle
            isPlayer && !event.isAltPressed && event.key == Key.DirectionLeft -> ({ program.audio.player.skip(-skips().back * 1000L) })
            isPlayer && !event.isAltPressed && event.key == Key.DirectionRight -> ({ program.audio.player.skip(skips().forward * 1000L) })
            !event.isCtrlPressed -> return false
            event.key == Key.F -> ({
                showTab(1)
                sidebar.searches++
            })
            event.key == Key.One -> ({ showTab(0) })
            event.key == Key.Two -> ({ showTab(1) })
            event.key == Key.Three && settings.value.getProperty(PropNames.App.AUDIOBOOKS_ENABLED) != "0" -> ({ showTab(2) })
            else -> return false
        }
        if (event.type == KeyEventType.KeyDown) action()
        return true
    }

    @Composable
    private fun Messages() {
        val host = remember { SnackbarHostState() }
        LaunchedEffect(Unit) { for (message in program.services.messages) host.showSnackbar(message) }
        Box(Modifier.fillMaxSize()) { SnackbarHost(host, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp)) }
    }

    private companion object {
        val log = SRLog.create("window")

        /** Longer than [AppRoot] takes from one page to the next. */
        const val FADE_MILLIS = 1000L
    }
}
