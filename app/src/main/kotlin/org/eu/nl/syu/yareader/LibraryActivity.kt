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
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

open class LibraryActivity : AppCompatActivity() {

    internal val viewModel: MainViewModel by viewModels()
    private val libraryViewModel: LibraryViewModel by viewModels()
    private var mSettingsManager: SettingsManager? = null
    private val settings: SRProperties
        get() = viewModel.settings.value

    private val mDBServiceAccessor = DBServiceAccessor(this)
    private var mEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
    private var mLaunchSource = LibraryLaunchSource.EXTERNAL
    private var mReturnTarget = LibraryReturnTarget.NONE
    private var mReaderSessionId: String? = null
    private var mInitialPageNo = 0
    private var mBookCoverManager: BookCoverManager? = null
    private var mCurrentThemeResId: Int = -1

    override fun setTheme(resId: Int) {
        super.setTheme(resId)
        mCurrentThemeResId = resId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        log.debug("onCreate()")
        savedInstanceState?.let {
            mLaunchSource = parseLaunchSource(it.getString(EXTRA_LAUNCH_SOURCE))
            mReturnTarget = parseReturnTarget(it.getString(EXTRA_RETURN_TARGET))
            mReaderSessionId = it.getString(EXTRA_READER_SESSION_ID)
            mInitialPageNo = it.getInt(EXTRA_PAGE_NO, 0)
        }
        intent?.let {
            mLaunchSource = parseLaunchSource(it.getStringExtra(EXTRA_LAUNCH_SOURCE))
            mReturnTarget = parseReturnTarget(it.getStringExtra(EXTRA_RETURN_TARGET))
            mReaderSessionId = it.getStringExtra(EXTRA_READER_SESSION_ID)
            mInitialPageNo = it.getIntExtra(EXTRA_PAGE_NO, mInitialPageNo)
        }
        log.debug(
            "navContext: launchSource=$mLaunchSource, returnTarget=$mReturnTarget, " +
                "readerSessionId=$mReaderSessionId, initialPage=$mInitialPageNo"
        )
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
            val themeCode = settingsState.getProperty(PropNames.App.THEME) ?: "DAYNIGHT"
            val tapAction = LibraryBookTapAction.fromCode(
                settingsState.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION)
            )
            val theme = try {
                SettingsManager.Theme.valueOf(themeCode)
            } catch (e: Exception) {
                SettingsManager.Theme.DAYNIGHT
            }
            val settingsViewModel: SettingsViewModel = viewModel()
            val navController = rememberNavController()

            var composeBookInfo by remember { mutableStateOf<BookInfo?>(null) }
            val selectedBookId by viewModel.selectedBookId.collectAsState()

            YAReaderTheme(themeMode = theme, dynamicColor = true) {
                NavHost(
                    navController = navController,
                    startDestination = LibraryRoutes.Library,
                    modifier = Modifier.fillMaxSize()
                ) {
                    composable(LibraryRoutes.Library) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            LibraryScreen(
                                onShowSettings = { navController.navigate(LibraryRoutes.Settings) },
                                onShowAbout = { navController.navigate(LibraryRoutes.About) },
                                onShowHistory = {
                                    viewModel.showReadingHistory()
                                    navController.navigate(LibraryRoutes.History)
                                },
                                onShowNavDebug = { navController.navigate(LibraryRoutes.NavigationDebug) },
                                initialPage = mInitialPageNo,
                                activity = this@LibraryActivity,
                                libraryViewModel = libraryViewModel,
                                bookCoverManager = mBookCoverManager,
                                bookTapAction = tapAction,
                                onOpenBook = { bookInfo -> openBookInReaderViewImpl(bookInfo) },
                                onOpenBookInfo = { bookInfo ->
                                    openBookInfoFresh(bookInfo) { freshBookInfo ->
                                        composeBookInfo = freshBookInfo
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
                                        navController.popBackStack()
                                    },
                                    onOpenBook = {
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
                                    navController.popBackStack()
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.About) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            AboutScreen(
                                version = BuildConfig.VERSION_NAME,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }

                    composable(LibraryRoutes.NavigationDebug) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            NavigationDebugScreen(
                                launchSource = mLaunchSource.name,
                                returnTarget = mReturnTarget.name,
                                readerSessionId = mReaderSessionId,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }

    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(EXTRA_LAUNCH_SOURCE, mLaunchSource.name)
        outState.putString(EXTRA_RETURN_TARGET, mReturnTarget.name)
        outState.putString(EXTRA_READER_SESSION_ID, mReaderSessionId)
        outState.putInt(EXTRA_PAGE_NO, mInitialPageNo)
    }

    override fun onResume() {
        super.onResume()
        mSettingsManager?.reloadSettings(true)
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
            log.debug("openBookInReaderViewImpl(): returnTarget=$mReturnTarget, readerSessionId=$mReaderSessionId")
            NavigationCoordinator.navigate(this, AppNavigationEvent.OpenReader(openUri = openUri))
            if (mReturnTarget == LibraryReturnTarget.READER)
                NavigationCoordinator.navigate(this, AppNavigationEvent.CloseCurrent)
        }
    }

    private fun openBookInfoFresh(bookInfo: BookInfo, onLoaded: (BookInfo) -> Unit) {
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.loadBookInfo(bookInfo.fileInfo, object : DBService.BookInfoLoadingCallback {
                    override fun onBooksInfoLoaded(loadedBookInfo: BookInfo?) {
                        onLoaded(BookInfo(loadedBookInfo ?: bookInfo))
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

        private fun parseLaunchSource(raw: String?): LibraryLaunchSource {
            return try {
                LibraryLaunchSource.valueOf(raw ?: LibraryLaunchSource.EXTERNAL.name)
            } catch (_: Exception) {
                LibraryLaunchSource.EXTERNAL
            }
        }

        private fun parseReturnTarget(raw: String?): LibraryReturnTarget {
            return try {
                LibraryReturnTarget.valueOf(raw ?: LibraryReturnTarget.NONE.name)
            } catch (_: Exception) {
                LibraryReturnTarget.NONE
            }
        }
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