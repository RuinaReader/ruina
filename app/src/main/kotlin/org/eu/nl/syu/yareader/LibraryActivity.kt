package org.eu.nl.syu.yareader

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.viewModels
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.ui.screens.library.LibraryScreen
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.db.DBServiceAccessor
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
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.ui.screens.library.LibraryBookTapAction
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoScreen
import org.eu.nl.syu.yareader.ui.screens.AboutScreen
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

class LibraryActivity : AppCompatActivity() {

    internal val viewModel: MainViewModel by viewModels()
    private val libraryViewModel: LibraryViewModel by viewModels()
    private var mSettingsManager: SettingsManager? = null
    private val settings: SRProperties
        get() = viewModel.settings.value

    private val mDBServiceAccessor = DBServiceAccessor(this)
    private var mEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
    private var mReturnToReaderOnOpenBook = false
    private var mInitialPageNo = 0
    private var mBookCoverManager: BookCoverManager? = null
    private var mCurrentThemeResId: Int = -1

    private val mAppSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            log.debug("received action: $action")
            when (action) {
                "${ReaderActivity::class.qualifiedName}.action" -> {
                    val appAction = intent.getStringExtra("action")
                    log.debug("received app action: $appAction")
                    if (appAction == "finish") {
                        log.debug("finish this activity")
                        this@LibraryActivity.finish()
                    }
                }
            }
        }
    }

    override fun setTheme(resId: Int) {
        super.setTheme(resId)
        mCurrentThemeResId = resId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        log.debug("onCreate()")
        savedInstanceState?.let {
            mReturnToReaderOnOpenBook =
                it.getBoolean(EXTRA_RETURN_TO_READER_ON_OPEN_BOOK, false)
            mInitialPageNo = it.getInt(EXTRA_PAGE_NO, 0)
        }
        intent?.let {
            mReturnToReaderOnOpenBook =
                it.getBooleanExtra(EXTRA_RETURN_TO_READER_ON_OPEN_BOOK, false)
            mInitialPageNo = it.getIntExtra(EXTRA_PAGE_NO, mInitialPageNo)
        }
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

            var composeBookInfo by remember { mutableStateOf<BookInfo?>(null) }
            var showSettingsScreen by remember { mutableStateOf(false) }
            var showAboutScreen by remember { mutableStateOf(false) }
            var readingHistoryReturnBookInfo by remember { mutableStateOf<BookInfo?>(null) }

            val showReadingHistory by viewModel.showReadingHistory.collectAsState()
            val selectedBookId by viewModel.selectedBookId.collectAsState()

            BackHandler(
                enabled = showSettingsScreen || showAboutScreen || showReadingHistory || composeBookInfo != null
            ) {
                when {
                    showSettingsScreen -> {
                        showSettingsScreen = false
                        mSettingsManager?.reloadSettings(true)
                    }
                    showAboutScreen -> showAboutScreen = false
                    showReadingHistory -> {
                        viewModel.hideReadingHistory()
                        composeBookInfo = readingHistoryReturnBookInfo
                        readingHistoryReturnBookInfo = null
                    }
                    composeBookInfo != null -> composeBookInfo = null
                }
            }

            YAReaderTheme(themeMode = theme, dynamicColor = true) {
                Box(modifier = Modifier.fillMaxSize()) {
                    LibraryScreen(
                        onShowSettings = { showSettingsScreen = true },
                        onShowAbout = { showAboutScreen = true },
                        onShowHistory = {
                            readingHistoryReturnBookInfo = null
                            viewModel.showReadingHistory()
                        },
                    initialPage = mInitialPageNo,
                    activity = this@LibraryActivity,
                    libraryViewModel = libraryViewModel,
                    bookCoverManager = mBookCoverManager,
                    bookTapAction = tapAction,
                    onOpenBook = { bookInfo -> openBookInReaderViewImpl(bookInfo) },
                    onOpenBookInfo = { bookInfo ->
                        openBookInfoFresh(bookInfo) { freshBookInfo ->
                            composeBookInfo = freshBookInfo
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

                if (showReadingHistory) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            org.eu.nl.syu.yareader.ui.screens.history.ReadingHistoryScreen(
                                dbServiceAccessor = mDBServiceAccessor,
                                bookId = selectedBookId,
                                onNavigateBack = {
                                    viewModel.hideReadingHistory()
                                    composeBookInfo = readingHistoryReturnBookInfo
                                    readingHistoryReturnBookInfo = null
                                }
                            )
                        }
                    }

                composeBookInfo?.let { bookInfo ->
                    Surface(modifier = Modifier.fillMaxSize()) {
                        BookInfoScreen(
                            initialBookInfo = bookInfo,
                            bookCoverManager = mBookCoverManager,
                            onClose = { composeBookInfo = null },
                            onOpenBook = {
                                composeBookInfo = null
                                openBookInReaderViewImpl(it)
                            },
                            onInfoChanged = { updated ->
                                mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                                    override fun run(binder: org.eu.nl.syu.yareader.db.DBServiceBinder) {
                                        binder.saveBookInfo(
                                            updated,
                                            object : org.eu.nl.syu.yareader.db.DBService.BooleanResultCallback {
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
                                readingHistoryReturnBookInfo = BookInfo(it)
                                composeBookInfo = null
                                viewModel.showReadingHistory(bookId)
                            }
                        )
                    }
                }

                if (showSettingsScreen) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        SettingsScreen(
                            viewModel = settingsViewModel,
                            onBack = {
                                showSettingsScreen = false
                                mSettingsManager?.reloadSettings(true)
                            }
                        )
                    }
                }

                if (showAboutScreen) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        AboutScreen(
                            version = BuildConfig.VERSION_NAME,
                            onNavigateBack = { showAboutScreen = false }
                        )
                    }
                }
                }
            }
        }

        // Register OnBackPressedCallback
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    this@LibraryActivity.finish()
                }
            }
        )

        // Register broadcast receiver for ReaderActivity
        val filter = IntentFilter()
        filter.addAction("${ReaderActivity::class.qualifiedName}.action")
        ContextCompat.registerReceiver(
            this,
            mAppSettingsReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(EXTRA_RETURN_TO_READER_ON_OPEN_BOOK, mReturnToReaderOnOpenBook)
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
        unregisterReceiver(mAppSettingsReceiver)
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

    private fun openBookInReaderViewImpl(bookInfo: org.eu.nl.syu.yareader.BookInfo) {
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
            startActivity(Intent(
                Intent.ACTION_VIEW,
                openUri,
                this,
                ReaderActivity::class.java
            ).apply {
                setPackage(packageName)
            })
            if (mReturnToReaderOnOpenBook)
                finish()
        }
    }

    private fun openBookInfoFresh(bookInfo: BookInfo, onLoaded: (BookInfo) -> Unit) {
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: org.eu.nl.syu.yareader.db.DBServiceBinder) {
                binder.loadBookInfo(bookInfo.fileInfo, object : org.eu.nl.syu.yareader.db.DBService.BookInfoLoadingCallback {
                    override fun onBooksInfoLoaded(loadedBookInfo: BookInfo?) {
                        onLoaded(BookInfo(loadedBookInfo ?: bookInfo))
                    }
                })
            }
        })
    }

    private fun showGlobalReadingHistory() {
        // Obsolete: Handled dynamically inside Compose hierarchy now.
    }

    companion object {
        const val EXTRA_RETURN_TO_READER_ON_OPEN_BOOK = "returnToReaderOnOpenBook"
        const val EXTRA_PAGE_NO = "pageNo"
        val TABS_COUNT = if (BuildConfig.ENABLE_INT_FM) 4 else 3
        private val log = SRLog.create("library")
    }
}