package org.eu.nl.syu.yareader

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.library.LibraryScreen
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.os.LocaleListCompat
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.ui.screens.history.ReadingHistoryScreen
import org.eu.nl.syu.yareader.ui.theme.YAReaderTheme
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import java.io.File
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.eu.nl.syu.yareader.ui.screens.library.LibraryBookTapAction
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoScreen
import org.eu.nl.syu.yareader.ui.screens.AboutScreen
import org.eu.nl.syu.yareader.ui.screens.debug.NavigationDebugScreen
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.viewmodel.LibraryNavigationViewModel
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

open class LibraryActivity : AppCompatActivity() {

    internal val viewModel: MainViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private val navContextViewModel: LibraryNavigationViewModel by viewModels()
    private val libraryViewModel: LibraryViewModel by viewModels()
    private var mSettingsManager: SettingsManager? = null
    private val settings: SRProperties
        get() = viewModel.settings.value

    private val mDBServiceAccessor = DBServiceAccessor(this)
    private var mEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
    private var mBookCoverManager: BookCoverManager? = null
    private var mCurrentThemeResId: Int = -1

    override fun setTheme(resId: Int) {
        super.setTheme(resId)
        mCurrentThemeResId = resId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        log.debug("onCreate()")
        val savedPageNo = savedInstanceState?.getInt(EXTRA_PAGE_NO, 0) ?: 0
        val intentPageNo = intent?.getIntExtra(EXTRA_PAGE_NO, savedPageNo) ?: savedPageNo
        val launchSourceRaw = intent?.getStringExtra(EXTRA_LAUNCH_SOURCE)
            ?: savedInstanceState?.getString(EXTRA_LAUNCH_SOURCE)
        val returnTargetRaw = intent?.getStringExtra(EXTRA_RETURN_TARGET)
            ?: savedInstanceState?.getString(EXTRA_RETURN_TARGET)
        val readerSessionId = intent?.getStringExtra(EXTRA_READER_SESSION_ID)
            ?: savedInstanceState?.getString(EXTRA_READER_SESSION_ID)
        mSettingsManager = SettingsManager(this, object : SettingsManager.OnSettingsChangeListener {
            override fun onSettingsChanged(props: SRProperties, oldProps: SRProperties?) {
                // Firstly apply this activity options
                val changedProps = if (oldProps != null) props.diff(oldProps) else props
                for (prop in changedProps) {
                    onAppSettingChanged(prop.key.toString(), prop.value.toString())
                }
            }
        })
        val themeCode = mSettingsManager?.properties?.getProperty(PropNames.App.THEME)
        themeCode?.let { setActivityTheme(it) }
        val ifaceLangTag = mSettingsManager?.properties?.getProperty(PropNames.App.LOCALE)
        ifaceLangTag?.let { setLanguage(it) }

        enableEdgeToEdge()

        // Only after theme & language is set we can init UI
        super.onCreate(savedInstanceState)

        navContextViewModel.initialize(
            launchSourceRaw = launchSourceRaw,
            returnTargetRaw = returnTargetRaw,
            readerSessionId = readerSessionId,
            pageNo = intentPageNo
        )
        val isExpectedExternalEntry = intent?.action == Intent.ACTION_MAIN ||
            intent?.action == "org.eu.nl.syu.yareader.LibraryActivity"
        NavigationCoordinator.debugWarnIfBypassed(
            entryPoint = this::class.java.simpleName,
            intent = intent,
            expectedExternalEntry = isExpectedExternalEntry
        )
        log.debug(
            "navContext: launchSource=${navContextViewModel.launchSource}, " +
                "returnTarget=${navContextViewModel.returnTarget}, " +
                "readerSessionId=${navContextViewModel.readerSessionId}, " +
                "initialPage=${navContextViewModel.initialPage}"
        )

        Utils.retrieveAndUseDPI(this)

        // bind to DBService
        mDBServiceAccessor.bind()

        StorageEnumerator.scan(this)
        for (entry in StorageEnumerator.storageEntries)
            log.verbose("storage entry: $entry")
        // get engine objects
        val engineObjects = ReaderEngineObjectsAccessor.leaseEngineObjects()
        // init objects this activity
        engineObjects.crEngineNGBinding?.setupEngineData(this)
        // Register non-system fonts in external storage
        for (entry in StorageEnumerator.storageEntries) {
            engineObjects.crEngineNGBinding?.initFontsFromDir(File(entry.path, "fonts"))
        }
        mEngineObjects = engineObjects
        mBookCoverManager = mEngineObjects?.crEngineNGBinding?.let {
            BookCoverManager(this, mDBServiceAccessor, it)
        }

        setContent {
            val settingsState by viewModel.settings.collectAsState()
            val settingsEditorState by settingsViewModel.properties.collectAsState()
            val effectiveSettings = if (settingsEditorState.entries.isNotEmpty()) settingsEditorState else settingsState
            val themeCode = settingsState.getProperty(PropNames.App.THEME) ?: "DAYNIGHT"
            val tapAction = LibraryBookTapAction.fromCode(
                effectiveSettings.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION)
            )
            val theme = try {
                SettingsManager.Theme.valueOf(effectiveSettings.getProperty(PropNames.App.THEME) ?: themeCode)
            } catch (e: Exception) {
                SettingsManager.Theme.DAYNIGHT
            }
            val useDynamicColor = theme == SettingsManager.Theme.DAYNIGHT
            val navController = rememberNavController()

            var composeBookInfo by remember { mutableStateOf<BookInfo?>(null) }
            val selectedBookId by viewModel.selectedBookId.collectAsState()

            YAReaderTheme(themeMode = theme, dynamicColor = useDynamicColor) {
                NavHost(
                    navController = navController,
                    startDestination = LibraryRoutes.Library,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(LibraryRoutes.Library) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LibraryScreen(
                                onShowSettings = {
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Settings}")
                                    navController.navigate(LibraryRoutes.Settings)
                                },
                                onShowAbout = {
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.About}")
                                    navController.navigate(LibraryRoutes.About)
                                },
                                onShowHistory = {
                                    viewModel.showReadingHistory()
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.History}")
                                    navController.navigate(LibraryRoutes.History)
                                },
                                onShowNavDebug = {
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.NavigationDebug}")
                                    navController.navigate(LibraryRoutes.NavigationDebug)
                                },
                                initialPage = navContextViewModel.initialPage,
                                activity = this@LibraryActivity,
                                libraryViewModel = libraryViewModel,
                                bookCoverManager = mBookCoverManager,
                                bookTapAction = tapAction,
                                onOpenBook = { bookInfo ->
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "event=openBook")
                                    openBookInReaderViewImpl(bookInfo)
                                },
                                onOpenBookInfo = { bookInfo ->
                                    openBookInfoFresh(bookInfo) { freshBookInfo ->
                                        composeBookInfo = freshBookInfo
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookInfo}")
                                        navController.navigate(LibraryRoutes.BookInfo)
                                    }
                                },
                                onRemoveBookFromRecent = { bookInfo ->
                                    libraryViewModel.removeBooksFromRecent(listOf(bookInfo))
                                },
                                onDeleteBooks = { books ->
                                    libraryViewModel.deleteBooks(books, saveBookInfo = false) { result ->
                                        if (result.deleteFailed.isNotEmpty()) {
                                            val dialog = MessageDialog(
                                                R.string.error,
                                                R.string.following_files_could_not_be_deleted_
                                            )
                                            dialog.setButton(MessageDialog.StandardButtons.Ok)
                                            dialog.showDialog(this@LibraryActivity)
                                        }
                                    }
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.BookInfo) {
                        val bookInfo = composeBookInfo
                        if (bookInfo == null) {
                            LaunchedEffect(Unit) {
                                navController.popBackStack()
                            }
                        } else {
                            DisposableEffect(Unit) {
                                onDispose {
                                    composeBookInfo = null
                                }
                            }
                            Surface(modifier = Modifier.fillMaxSize()) {
                                BookInfoScreen(
                                    initialBookInfo = bookInfo,
                                    bookCoverManager = mBookCoverManager,
                                    onClose = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.BookInfo}")
                                        navController.popBackStack()
                                    },
                                    onOpenBook = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "event=openBookFromBookInfo")
                                        navController.popBackStack()
                                        openBookInReaderViewImpl(it)
                                    },
                                    onInfoChanged = { updated ->
                                        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                                            override fun run(binder: DBServiceBinder) {
                                                binder.saveBookInfo(
                                                    updated,
                                                    object : DBService.BooleanResultCallback {
                                                        override fun onResult(result: Boolean) {
                                                            if (result) {
                                                                libraryViewModel.loadRecentBooks()
                                                                libraryViewModel.loadCatalogBooks()
                                                                composeBookInfo = BookInfo(updated)
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        })
                                    },
                                    onShowReadingHistory = {
                                        val bookId = it.id ?: return@BookInfoScreen
                                        viewModel.showReadingHistory(bookId)
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.History}:fromBookInfo")
                                        navController.navigate(LibraryRoutes.History)
                                    }
                                )
                            }
                        }
                    }

                    composable(LibraryRoutes.History) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            ReadingHistoryScreen(
                                dbServiceAccessor = mDBServiceAccessor,
                                bookId = selectedBookId,
                                onNavigateBack = {
                                    viewModel.hideReadingHistory()
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.History}")
                                    navController.popBackStack()
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.Settings) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            SettingsScreen(
                                viewModel = settingsViewModel,
                                onBack = {
                                    log.debug("settings.onBack(): reloading settings and popping route")
                                    mSettingsManager?.reloadSettings(true)
                                    viewModel.getSettingsManager().reloadSettings(true)
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.Settings}")
                                    navController.popBackStack()
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.About) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            AboutScreen(
                                version = BuildConfig.VERSION_NAME,
                                onNavigateBack = {
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.About}")
                                    navController.popBackStack()
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.NavigationDebug) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NavigationDebugScreen(
                                launchSource = navContextViewModel.launchSource.name,
                                returnTarget = navContextViewModel.returnTarget.name,
                                readerSessionId = navContextViewModel.readerSessionId,
                                onNavigateBack = {
                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.NavigationDebug}")
                                    navController.popBackStack()
                                }
                            )
                        }
                    }
                }
            }
        }

    }

    override fun onResume() {
        super.onResume()
        settingsViewModel.refreshSettings()
        mSettingsManager?.reloadSettings(true)
        viewModel.getSettingsManager().reloadSettings(true)
        libraryViewModel.loadRecentBooks()
        libraryViewModel.loadCatalogBooks()
    }

    override fun onDestroy() {
        log.debug("onDestroy()")
        super.onDestroy()
        mDBServiceAccessor.unbind()
        ReaderEngineObjectsAccessor.releaseEngineObject(mEngineObjects)
    }

    private fun onAppSettingChanged(key: String, value: String) {
        when (key) {
            PropNames.App.THEME -> setActivityTheme(value)
            PropNames.App.LOCALE -> setLanguage(value)
        }
    }

    private fun setLanguage(langName: String) {
        val lang = try {
            SettingsManager.Lang.valueOf(langName)
        } catch (e: Exception) {
            SettingsManager.Lang.SYSTEM
        }
        setLanguage(lang)
    }

    private fun setLanguage(lang: SettingsManager.Lang) {
        if (lang != SettingsManager.activeLang) {
            log.debug("setLanguage(): lang=${lang}")
            val locales =
                if (lang == SettingsManager.Lang.SYSTEM)
                    LocaleListCompat.getEmptyLocaleList()
                else
                    LocaleListCompat.create(lang.locale)
            AppCompatDelegate.setApplicationLocales(locales)
            SettingsManager.activeLang = lang
            GenresCollection.reloadGenresFromResource(this)
        }
    }

    private fun setActivityTheme(themeCode: String) {
        var theme = try {
            SettingsManager.Theme.valueOf(themeCode)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                SettingsManager.Theme.DAYNIGHT
            else
                SettingsManager.Theme.LIGHT
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (theme == SettingsManager.Theme.DAYNIGHT)
                theme = SettingsManager.Theme.LIGHT
        }
        if (mCurrentThemeResId != theme.themeId) {
            setTheme(theme.themeId)
        }
    }

    private fun openBookInReaderViewImpl(bookInfo: BookInfo) {
        val openUri = bookInfo.fileInfo.getReadableUri(this)
        if (!bookInfo.fileInfo.isFileExists(this) || openUri == null) {
            val dialog =
                MessageDialog(R.string.error, R.string.file_is_missing_it_may_have_been_deleted)
            dialog.setButton(MessageDialog.StandardButtons.Ok)
            dialog.showDialog(this)
        } else if (!bookInfo.fileInfo.isFileReadable(this)) {
            val dialog = MessageDialog(
                R.string.error,
                R.string.file_is_unavailable_may_not_have_read_permissions
            )
            dialog.setButton(MessageDialog.StandardButtons.Ok)
            dialog.showDialog(this)
        } else {
            // open book for reading
            log.debug(
                "openBookInReaderViewImpl(): returnTarget=${navContextViewModel.returnTarget}, " +
                    "readerSessionId=${navContextViewModel.readerSessionId}"
            )
            NavigationCoordinator.navigate(this, AppNavigationEvent.OpenReader(openUri = openUri))
            if (navContextViewModel.returnTarget == LibraryReturnTarget.READER)
                NavigationCoordinator.navigate(this, AppNavigationEvent.CloseCurrent)
        }
    }

    private fun openBookInfoFresh(sourceBookInfo: BookInfo, onLoaded: (BookInfo) -> Unit) {
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadBookInfo(sourceBookInfo.fileInfo, object : DBService.BookInfoLoadingCallback {
                    override fun onBooksInfoLoaded(bookInfo: BookInfo?) {
                        onLoaded(BookInfo(bookInfo ?: sourceBookInfo))
                    }
                })
            }
        })
    }

    companion object {
        const val EXTRA_LAUNCH_SOURCE = "launchSource"
        const val EXTRA_RETURN_TARGET = "returnTarget"
        const val EXTRA_READER_SESSION_ID = "readerSessionId"
        const val EXTRA_PAGE_NO = "pageNo"
        val TABS_COUNT = if (BuildConfig.ENABLE_INT_FM) 4 else 3
        private val log = SRLog.create("library")
    }
}

private object LibraryRoutes {
    const val Library = "library"
    const val BookInfo = "bookInfo"
    const val History = "history"
    const val Settings = "settings"
    const val About = "about"
    const val NavigationDebug = "navigationDebug"
}