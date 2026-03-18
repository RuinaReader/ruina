@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.eu.nl.syu.yareader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.Utils
import org.eu.nl.syu.yareader.ui.screens.AboutScreen
import org.eu.nl.syu.yareader.ui.screens.SearchScreen
import org.eu.nl.syu.yareader.ui.screens.debug.NavigationDebugScreen
import org.eu.nl.syu.yareader.ui.screens.history.ReadingHistoryScreen
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoScreen
import org.eu.nl.syu.yareader.ui.screens.library.LibraryBookTapAction
import org.eu.nl.syu.yareader.ui.screens.library.LibraryScreen
import org.eu.nl.syu.yareader.ui.screens.reader.BookmarkEditScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderBookmarksScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderGoSheet
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderMenuScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderSelectionPanelScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderStyleSheet
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderTocItemUi
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderTocSheet
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderTtsSheet
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderProgressOverlay
import org.eu.nl.syu.yareader.ui.screens.reader.ImageViewerControlsState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderImageViewerSheet
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.ui.theme.YAReaderTheme
import org.eu.nl.syu.yareader.viewmodel.LibraryNavigationViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import androidx.core.net.toUri
import kotlinx.coroutines.delay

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
    private var mRouteReaderHost: FrameLayout? = null
    private var mRouteReaderView: ReaderView? = null
    private var mRouteReaderLoadedPath: String? = null
    private var mRouteReaderRestoreStartPos: String? = null
    private var mFallbackReaderSessionId: String? = null
    private var mStartupMode: ReaderStartupMode = ReaderStartupMode.NONE
    private val mFullscreenState = mutableStateOf(false)
    private var mFullscreen: Boolean
        get() = mFullscreenState.value
        set(value) {
            mFullscreenState.value = value
        }
    private var mComposeReaderSelectionCallbacks: ReaderSelectionCallbacks? = null
    private val mReaderRouteState = mutableStateOf<ReaderRoute?>(null)
    private val mReaderMenuVisible = mutableStateOf(false)
    private val mReaderTocVisible = mutableStateOf(false)
    private val mReaderTocEntries = mutableStateOf<List<ReaderTocItemUi>>(emptyList())
    private val mReaderTocCurrentPage = mutableStateOf(-1)
    private val mReaderGoVisible = mutableStateOf(false)
    private val mReaderGoCurrentPage = mutableStateOf(-1)
    private val mReaderGoPageCount = mutableStateOf(-1)
    private val mReaderTtsVisible = mutableStateOf(false)
    private val mReaderTtsState = mutableStateOf(ReaderTtsUiState())
    private val mReaderStyleVisible = mutableStateOf(false)
    private val mReaderProgressVisible = mutableStateOf(false)
    private val mReaderProgressState = mutableStateOf(ProgressState())
    private val mImageViewerControlsVisible = mutableStateOf(false)
    private val mImageViewerControlsState = mutableStateOf<ImageViewerControlsState?>(null)
    private val mSelectionPanelVisible = mutableStateOf(false)
    private val mReaderRouteResolvingLastBook = mutableStateOf(false)
    private var mRouteOpenFileSelectorResultLauncher: ActivityResultLauncher<Intent>? = null
    private var mRouteExtDictionaryResultLauncher: ActivityResultLauncher<Intent>? = null
    private var mRoutePostNotificationResultLauncher: ActivityResultLauncher<String>? = null

    private val mActivityControl = object : ActivityControl {
        override fun onUserActivity() = Unit
        override fun isFullScreen(): Boolean = mFullscreen
        override fun setFullscreen(value: Boolean) {
            mFullscreen = value
            applyWindowInsets()
            applyReaderCutoutModeSetting()
            mRouteReaderHost?.requestApplyInsets()
            val settingsManager = mSettingsManager
            if (settingsManager != null) {
                settingsManager.setSetting(PropNames.App.FULLSCREEN, value, true)
            }
        }

        override fun setSetting(name: String, value: Any, notify: Boolean) {
            mSettingsManager?.setSetting(name, value.toString(), notify)
        }

        override fun setSettings(props: SRProperties, notify: Boolean) {
            mSettingsManager?.setSettings(props, notify)
        }

        override fun getScreenBacklightLevel(): Int = -1
        override fun setScreenBacklightLevel(backlight: Int) = Unit
        override fun showToast(message: String) {
            Toast.makeText(this@LibraryActivity, message, Toast.LENGTH_LONG).show()
        }

        override fun showToast(resId: Int) {
            Toast.makeText(this@LibraryActivity, getString(resId), Toast.LENGTH_LONG).show()
        }

        override fun showToast(resId: Int, vararg formatArgs: Any?) {
            Toast.makeText(
                this@LibraryActivity,
                getString(resId, *formatArgs),
                Toast.LENGTH_LONG
            ).show()
        }

        override fun showBookInfo(bookInfo: BookInfo) {
            // This will be overridden or called via lambda if needed
        }

        override fun copyBookQuote(bookInfo: BookInfo, quote: String) {
            val title =
                bookInfo.title ?: (bookInfo.fileInfo.fileName ?: getString(R.string.untitled))
            val clipboard =
                getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip =
                ClipData.newPlainText(getString(R.string.quote_from__, title), quote)
            clipboard.setPrimaryClip(clip)
            if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
                Toast.makeText(
                    this@LibraryActivity,
                    getString(R.string.quote_copied_from__, title),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        override fun shareBookQuote(bookInfo: BookInfo, quote: String) {
            val title =
                bookInfo.title ?: (bookInfo.fileInfo.fileName ?: getString(R.string.untitled))
            val authors = bookInfo.authors
            val subject = StringBuilder()
            if (!authors.isNullOrEmpty()) {
                val it = authors.iterator()
                while (it.hasNext()) {
                    subject.append(it.next())
                    if (it.hasNext()) {
                        subject.append(", ")
                    }
                }
                subject.append(" ")
            }
            subject.append(title)
            startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, subject.toString())
                        putExtra(Intent.EXTRA_TEXT, quote)
                    },
                    null
                )
            )
        }

        override fun showBookmarkEditFragment(
            bookmark: Bookmark,
            isNew: Boolean,
            actionsListener: BookmarkEditActionsListener
        ) {
            // This will be overridden or called via lambda if needed
        }

        override fun saveDataToFile(bookInfo: BookInfo, data: ByteArray): BookInfo? {
            val destDir = getDir("books", Context.MODE_PRIVATE)
            return Utils.saveBookDataToFile(destDir, bookInfo, data)
        }

        override fun lockOrientation() = Unit
        override fun unlockOrientation() = Unit
        override fun openSettings(fragmentClassName: String?) {
            // This will be overridden or called via lambda if needed
        }

        override fun openAboutDialog() {
            // This will be overridden or called via lambda if needed
        }

        override fun openLibrary(pageNo: Int) {
            // This will be overridden or called via lambda if needed
        }

        override fun openFileSelector() {
            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:openFileSelector")
            openRouteFileSelector()
        }

        override fun openExternalDictionary(text: String) {
            openRouteExternalDictionary(text)
        }

        override fun requestPostNotificationPermissions() {
            requestRoutePostNotificationPermissions()
        }

        override fun openURL(url: String, confirmation: Boolean) {
            val lambdaOpenUrl = {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                } catch (_: Exception) {
                    Toast.makeText(
                        this@LibraryActivity,
                        getString(R.string.error_while_opening, url),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            if (confirmation) {
                val dialog = MessageDialog(R.string.confirmation)
                dialog.setMessage(getString(R.string.confirm_following_link__s, url))
                dialog.setButton(MessageDialog.StandardButtons.Cancel)
                dialog.setButton(MessageDialog.StandardButtons.Continue) {
                    lambdaOpenUrl()
                }
                dialog.showDialog(this@LibraryActivity)
            } else {
                lambdaOpenUrl()
            }
        }

        override fun openSearchFragment(bookInfo: BookInfo) {
            // This will be overridden or called via lambda if needed
        }

        override fun exitReader() {
            NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.CloseCurrent)
        }

        override fun openBookmarks(bookInfo: BookInfo): Boolean {
            // This will be overridden or called via lambda if needed
            return true
        }

        override fun openReaderMenu(): Boolean {
            mReaderMenuVisible.value = true
            return true
        }

        override fun openStylePanel(): Boolean {
            mReaderStyleVisible.value = true
            return true
        }

        override fun openSelectionPanel(
            onCopyToClipboard: () -> Unit,
            onShare: () -> Unit,
            onNewBookmark: () -> Unit,
            onOpenDictionary: () -> Unit,
            onStickToWordBoundary: (Boolean) -> Unit
        ): Boolean {
            mComposeReaderSelectionCallbacks = ReaderSelectionCallbacks(
                onCopyToClipboard = onCopyToClipboard,
                onShare = onShare,
                onNewBookmark = onNewBookmark,
                onOpenDictionary = onOpenDictionary,
                onStickToWordBoundary = onStickToWordBoundary
            )
            mSelectionPanelVisible.value = true
            return true
        }

        override fun openTOCPanel(): Boolean {
            val tocRoot = mRouteReaderView?.getTocSnapshot() ?: return false
            mReaderTocEntries.value = flattenTocItems(tocRoot)
            mReaderTocCurrentPage.value = mRouteReaderView?.getCurrentPageNumberFromUi() ?: -1
            mReaderTocVisible.value = true
            return true
        }

        override fun openGoPanel(): Boolean {
            refreshReaderGoState()
            if (mReaderGoPageCount.value <= 0) return false
            mReaderGoVisible.value = true
            return true
        }

        override fun openTTSPanel(): Boolean {
            refreshReaderTtsState()
            mReaderTtsVisible.value = true
            return true
        }

        override fun showImageViewerControls(
            onZoomIn: () -> Unit,
            onZoom100: () -> Unit,
            onZoomFit: () -> Unit,
            onZoomOut: () -> Unit,
            onClose: () -> Unit
        ) {
            mImageViewerControlsState.value = ImageViewerControlsState(
                onZoomIn = onZoomIn,
                onZoom100 = onZoom100,
                onZoomFit = onZoomFit,
                onZoomOut = onZoomOut,
                onClose = onClose
            )
            mImageViewerControlsVisible.value = true
        }

        override fun hideImageViewerControls() {
            mImageViewerControlsVisible.value = false
            mImageViewerControlsState.value = null
        }

        override fun showProgress(taskName: String, progress: Int, isIndeterminate: Boolean) {
            mReaderProgressState.value = ProgressState(
                taskName = taskName,
                progress = progress,
                isIndeterminate = isIndeterminate
            )
            mReaderProgressVisible.value = true
        }

        override fun hideProgress() {
            mReaderProgressVisible.value = false
        }
    }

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
        val initialRouteRaw = intent?.getStringExtra(EXTRA_INITIAL_ROUTE)
            ?: savedInstanceState?.getString(EXTRA_INITIAL_ROUTE)
        val initialBookPathRaw = intent?.getStringExtra(EXTRA_INITIAL_BOOK_PATH)
            ?: savedInstanceState?.getString(EXTRA_INITIAL_BOOK_PATH)
        val restoredReaderPathRaw = savedInstanceState?.getString(STATE_ROUTE_READER_PATH)
        val restoredReaderStartPosRaw = savedInstanceState?.getString(STATE_ROUTE_READER_START_POS)
        val initialBookIdRaw =
            if (intent?.hasExtra(EXTRA_INITIAL_BOOK_ID) == true)
                intent.getLongExtra(EXTRA_INITIAL_BOOK_ID, -1L)
            else
                savedInstanceState?.getLong(EXTRA_INITIAL_BOOK_ID, -1L) ?: -1L
        val startupModeRaw = intent?.getStringExtra(EXTRA_STARTUP_MODE)
            ?: savedInstanceState?.getString(EXTRA_STARTUP_MODE)
        val startupModeParsed = try {
            ReaderStartupMode.valueOf(startupModeRaw ?: ReaderStartupMode.NONE.name)
        } catch (_: Exception) {
            ReaderStartupMode.NONE
        }
        mStartupMode = startupModeParsed
        mReaderRouteResolvingLastBook.value = (startupModeParsed == ReaderStartupMode.LAST_BOOK)
        if (!readerSessionId.isNullOrBlank()) {
            mFallbackReaderSessionId = readerSessionId
        }
        mSettingsManager = SettingsManager(this, object : SettingsManager.OnSettingsChangeListener {
            override fun onSettingsChanged(props: SRProperties, oldProps: SRProperties?) {
                // Firstly apply this activity options
                val changedProps = if (oldProps != null) props.diff(oldProps) else props
                for (prop in changedProps) {
                    onAppSettingChanged(prop.key.toString(), prop.value.toString())
                }
                // Keep route reader engine in sync with live settings edits.
                mRouteReaderView?.updateSettings(props)
            }
        })
        mFullscreen = mSettingsManager?.properties?.getBool(PropNames.App.FULLSCREEN, false) ?: false
        val themeCode = mSettingsManager?.properties?.getProperty(PropNames.App.THEME)
        themeCode?.let { setActivityTheme(it) }
        val ifaceLangTag = mSettingsManager?.properties?.getProperty(PropNames.App.LOCALE)
        ifaceLangTag?.let { setLanguage(it) }

        enableEdgeToEdge()
        applyReaderCutoutModeSetting()

        // Only after theme & language is set we can init UI
        super.onCreate(savedInstanceState)

        mRouteOpenFileSelectorResultLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                if (it.resultCode == RESULT_OK) {
                    val uri = it.data?.data
                    uri?.let { fileUri ->
                        loadDocumentFromUriIntoRouteReader(fileUri)
                    }
                }
            }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mRoutePostNotificationResultLauncher =
                registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    log.info("readerRoute POST_NOTIFICATIONS permission result: $granted")
                }
        }

        mRouteExtDictionaryResultLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                log.debug("readerRoute external dictionary returned; resultCode=${it.resultCode}")
            }

        navContextViewModel.initialize(
            launchSourceRaw = launchSourceRaw,
            returnTargetRaw = returnTargetRaw,
            readerSessionId = readerSessionId,
            pageNo = intentPageNo
        )
        val isExpectedExternalEntry = intent?.action == Intent.ACTION_MAIN ||
            intent?.action == Intent.ACTION_VIEW ||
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
            val composeFullscreen by mFullscreenState
            val settingsState by viewModel.settings.collectAsState()
            val settingsEditorState by settingsViewModel.properties.collectAsState()
            val effectiveSettings = if (settingsEditorState.entries.isNotEmpty()) settingsEditorState else settingsState
            val themeCode =
                settingsEditorState.getProperty(PropNames.App.THEME)
                    ?: settingsState.getProperty(PropNames.App.THEME)
                    ?: "DAYNIGHT"
            val tapAction = LibraryBookTapAction.fromCode(
                effectiveSettings.getProperty(PropNames.App.LIBRARY_ITEM_TAP_ACTION)
            )
            val theme = try {
                SettingsManager.Theme.valueOf(themeCode)
            } catch (e: Exception) {
                SettingsManager.Theme.DAYNIGHT
            }
            val useDynamicColor =
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    theme != SettingsManager.Theme.WHITE &&
                    theme != SettingsManager.Theme.BLACK
            val navController = rememberNavController()
            val startDestination =
                resolveStartDestination(initialRouteRaw, initialBookPathRaw, restoredReaderPathRaw)
            val readerRouteState by mReaderRouteState

            var composeBookInfo by remember { mutableStateOf<BookInfo?>(null) }
            var composeSearchBookInfo by remember { mutableStateOf<BookInfo?>(null) }
            var composeReaderBookmarks by remember { mutableStateOf<List<Bookmark>>(emptyList()) }
            var composeBookmarkEditRequest by remember { mutableStateOf<BookmarkEditRequest?>(null) }
            val resolvingLastBook by mReaderRouteResolvingLastBook
            val selectedBookId by viewModel.selectedBookId.collectAsState()
            val waitingForInitialBookInfo =
                startDestination == LibraryRoutes.BookInfo &&
                    !initialBookPathRaw.isNullOrEmpty() &&
                    composeBookInfo == null
            var initialSearchDispatched by remember { mutableStateOf(false) }

            LaunchedEffect(startDestination, initialBookPathRaw, initialBookIdRaw, mStartupMode) {
                if (startDestination == LibraryRoutes.Reader && mReaderRouteState.value == null) {
                    if (mStartupMode == ReaderStartupMode.LAST_BOOK) {
                        mReaderRouteResolvingLastBook.value = true
                        fun isReadableRoutePath(path: String): Boolean {
                            if (path.isEmpty()) return false
                            val uri = path.toUri()
                            return when (uri.scheme) {
                                "content" -> {
                                    try {
                                        contentResolver.openInputStream(uri)?.use { true } ?: false
                                    } catch (_: Exception) {
                                        false
                                    }
                                }

                                "file" -> {
                                    val p = uri.path
                                    !p.isNullOrEmpty() && File(p).canRead()
                                }

                                else -> File(path).canRead()
                            }
                        }

                        fun openReaderRoute(path: String) {
                            mReaderRouteState.value = ReaderRoute(
                                filePath = path,
                                pageNo = 0,
                                readerSessionId = currentReaderSessionId(),
                                returnTarget = navContextViewModel.returnTarget.name
                            )
                            applyWindowInsets()
                            setCurrentBook(path)
                        }

                        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                            override fun run(binder: DBServiceBinder) {
                                binder.getCurrentBook(object : DBService.StringResultCallback {
                                    override fun onResult(result: String) {
                                        if (isReadableRoutePath(result)) {
                                            openReaderRoute(result)
                                            mReaderRouteResolvingLastBook.value = false
                                        } else {
                                            binder.loadRecentBooks(1, object : DBService.BooksLoadingCallback {
                                                override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                                                    val recentPath = books?.firstOrNull()?.fileInfo?.pathName ?: ""
                                                    if (isReadableRoutePath(recentPath)) {
                                                        openReaderRoute(recentPath)
                                                    } else {
                                                        navController.navigate(LibraryRoutes.Library) {
                                                            popUpTo(LibraryRoutes.Library) { inclusive = true }
                                                        }
                                                    }
                                                    mReaderRouteResolvingLastBook.value = false
                                                }
                                            })
                                        }
                                    }
                                })
                            }
                        })
                    } else {
                        mReaderRouteResolvingLastBook.value = false
                        val routePath = when {
                            !restoredReaderPathRaw.isNullOrEmpty() -> restoredReaderPathRaw
                            !initialBookPathRaw.isNullOrEmpty() -> initialBookPathRaw
                            else -> null
                        }
                        if (!routePath.isNullOrEmpty()) {
                            mReaderRouteState.value = ReaderRoute(
                                filePath = routePath,
                                pageNo = 0,
                                readerSessionId = currentReaderSessionId(),
                                returnTarget = navContextViewModel.returnTarget.name
                            )
                            applyWindowInsets()
                            setCurrentBook(routePath)
                            if (!restoredReaderStartPosRaw.isNullOrEmpty() && routePath == restoredReaderPathRaw) {
                                mRouteReaderRestoreStartPos = restoredReaderStartPosRaw
                            }
                            if (initialRouteRaw == LibraryRoutes.Search) {
                                composeSearchBookInfo = BookInfo(routePath)
                            }
                        }
                    }
                }
                if (startDestination == LibraryRoutes.History) {
                    if (initialBookIdRaw > 0) {
                        viewModel.showReadingHistory(initialBookIdRaw)
                    } else {
                        viewModel.showReadingHistory()
                    }
                }
                if (startDestination == LibraryRoutes.BookInfo && !initialBookPathRaw.isNullOrEmpty()) {
                    val seedBookInfo = BookInfo(initialBookPathRaw)
                    openBookInfoFresh(seedBookInfo) { freshBookInfo ->
                        composeBookInfo = freshBookInfo
                    }
                }
            }

            LaunchedEffect(startDestination, initialRouteRaw, readerRouteState, initialSearchDispatched) {
                if (!initialSearchDispatched &&
                    startDestination == LibraryRoutes.Reader &&
                    initialRouteRaw == LibraryRoutes.Search &&
                    readerRouteState != null
                ) {
                    initialSearchDispatched = true
                    navController.navigate(LibraryRoutes.Search)
                }
            }

            YAReaderTheme(themeMode = theme, dynamicColor = useDynamicColor) {
                NavHost(
                    navController = navController,
                    startDestination = startDestination,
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
                                    openBookInReaderRoute(bookInfo, navController)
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
                            if (waitingForInitialBookInfo) {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Text(
                                            text = "Loading...",
                                            modifier = Modifier
                                        )
                                    }
                                }
                            } else {
                                LaunchedEffect(Unit) {
                                    navController.popBackStack()
                                }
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
                                        openBookInReaderRoute(it, navController)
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
                                    if (!navController.popBackStack()) {
                                        NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.CloseCurrent)
                                    }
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
                                    if (!navController.popBackStack()) {
                                        NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.CloseCurrent)
                                    }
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

                    composable(LibraryRoutes.Reader) {
                        val route = readerRouteState
                        if (route == null) {
                            if (resolvingLastBook) {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Text(text = "Loading...")
                                    }
                                }
                            } else {
                                LaunchedEffect(Unit) {
                                    navController.navigate(LibraryRoutes.Library) {
                                        popUpTo(LibraryRoutes.Library) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            }
                        } else {
                            val showReaderMenu by mReaderMenuVisible
                            val showReaderToc by mReaderTocVisible
                            val showReaderGo by mReaderGoVisible
                            val showReaderTts by mReaderTtsVisible
                            val showReaderStyle by mReaderStyleVisible
                            val showReaderProgress by mReaderProgressVisible
                            val showImageViewerControls by mImageViewerControlsVisible
                            val imageViewerControlsState by mImageViewerControlsState
                            val showSelectionPanel by mSelectionPanelVisible

                            LaunchedEffect(showReaderTts, mRouteReaderView) {
                                while (showReaderTts && mRouteReaderView != null) {
                                    refreshReaderTtsState()
                                    delay(200)
                                }
                            }

                            Surface(modifier = Modifier.fillMaxSize()) {
                                ReaderScreen(
                                    route = route,
                                    navController = navController,
                                    activityControl = mActivityControl,
                                    isFullscreen = composeFullscreen,
                                    onCreateNativeHost = { host ->
                                        attachReaderRouteNativeHost(
                                            host = host,
                                            route = route,
                                            onOpenSettings = {
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Settings}:fromReaderRoute")
                                                navController.navigate(LibraryRoutes.Settings)
                                            },
                                            onOpenAbout = {
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.About}:fromReaderRoute")
                                                navController.navigate(LibraryRoutes.About)
                                            },
                                            onOpenSearch = { info ->
                                                composeSearchBookInfo = info?.let { BookInfo(it) }
                                                    ?: BookInfo(route.filePath)
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Search}:fromReaderRoute")
                                                navController.navigate(LibraryRoutes.Search)
                                            },
                                            onOpenBookInfo = { info ->
                                                openBookInfoFresh(info) { freshBookInfo ->
                                                    composeBookInfo = freshBookInfo
                                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookInfo}:fromReaderRoute")
                                                    navController.navigate(LibraryRoutes.BookInfo)
                                                }
                                            },
                                            onOpenBookmarkEdit = { bookmark, isNew, actionsListener ->
                                                composeBookmarkEditRequest = BookmarkEditRequest(
                                                    bookmark = Bookmark(bookmark),
                                                    isNew = isNew,
                                                    actionsListener = actionsListener
                                                )
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookmarkEdit}:fromReaderRoute")
                                                navController.navigate(LibraryRoutes.BookmarkEdit)
                                            },
                                            onOpenLibrary = { _ ->
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Library}:fromReaderRoute")
                                                detachReaderRouteNativeHost()
                                                navController.navigate(LibraryRoutes.Library) {
                                                    popUpTo(LibraryRoutes.Library) { inclusive = false }
                                                    launchSingleTop = true
                                                }
                                            },
                                            onOpenBookmarks = {
                                                composeReaderBookmarks = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                                NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.ReaderBookmarks}:fromReaderRoute")
                                                navController.navigate(LibraryRoutes.ReaderBookmarks)
                                            }
                                        )
                                    },
                                    onDisposeNativeHost = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostComposeDisposed")
                                    },
                                    onOpenSettings = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Settings}:fromReaderRoute")
                                        navController.navigate(LibraryRoutes.Settings)
                                    },
                                    onOpenAbout = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.About}:fromReaderRoute")
                                        navController.navigate(LibraryRoutes.About)
                                    },
                                    onOpenSearch = {
                                        composeSearchBookInfo = BookInfo(route.filePath)
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Search}:fromReaderRoute")
                                        navController.navigate(LibraryRoutes.Search)
                                    },
                                    onClose = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.Reader}")
                                        detachReaderRouteNativeHost()
                                        navController.navigate(LibraryRoutes.Library) {
                                            popUpTo(LibraryRoutes.Library) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    }
                                )
                            }

                        if (showReaderMenu) {
                            ModalBottomSheet(
                                onDismissRequest = { mReaderMenuVisible.value = false }
                            ) {
                                ReaderMenuScreen(
                                    onBack = { mReaderMenuVisible.value = false },
                                    onGoBack = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.GO_BACK)
                                    },
                                    onNewBookmark = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.NEW_BOOKMARK_PAGE)
                                    },
                                    onBookInfo = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.BOOK_INFO)
                                    },
                                    onTtsPlay = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.TTS_PLAY)
                                    },
                                    onToc = {
                                        mReaderMenuVisible.value = false
                                        val tocRoot = mRouteReaderView?.getTocSnapshot()
                                        if (tocRoot != null) {
                                            mReaderTocEntries.value = flattenTocItems(tocRoot)
                                            mReaderTocCurrentPage.value = mRouteReaderView?.getCurrentPageNumberFromUi() ?: -1
                                            mReaderTocVisible.value = true
                                        }
                                    },
                                    onBookmarks = {
                                        mReaderMenuVisible.value = false
                                        composeReaderBookmarks = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                        navController.navigate(LibraryRoutes.ReaderBookmarks)
                                    },
                                    onShowGoPanel = {
                                        mReaderMenuVisible.value = false
                                        refreshReaderGoState()
                                        if (mReaderGoPageCount.value > 0) {
                                            mReaderGoVisible.value = true
                                        }
                                    },
                                    onStyle = {
                                        mReaderMenuVisible.value = false
                                        mReaderStyleVisible.value = true
                                    },
                                    onStartSelection = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.START_SELECTION)
                                    },
                                    onSearch = {
                                        mReaderMenuVisible.value = false
                                        composeSearchBookInfo = BookInfo(route.filePath)
                                        navController.navigate(LibraryRoutes.Search)
                                    },
                                    onOptions = {
                                        mReaderMenuVisible.value = false
                                        navController.navigate(LibraryRoutes.Settings)
                                    },
                                    onToggleFullscreen = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.TOGGLE_FULLSCREEN)
                                    },
                                    onOpenBook = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.OPEN_BOOK)
                                    },
                                    onRecentBooks = {
                                        mReaderMenuVisible.value = false
                                        navController.navigate(LibraryRoutes.History)
                                    },
                                    onOpenLibrary = {
                                        mReaderMenuVisible.value = false
                                        detachReaderRouteNativeHost()
                                        navController.navigate(LibraryRoutes.Library) {
                                            popUpTo(LibraryRoutes.Library) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    },
                                    onAbout = {
                                        mReaderMenuVisible.value = false
                                        navController.navigate(LibraryRoutes.About)
                                    },
                                    onExit = {
                                        mReaderMenuVisible.value = false
                                        mRouteReaderView?.processReaderAction(ReaderActionRegistry.EXIT)
                                    }
                                )
                            }
                        }

                        if (showSelectionPanel) {
                            val callbacks = mComposeReaderSelectionCallbacks
                            ModalBottomSheet(
                                onDismissRequest = {
                                    mSelectionPanelVisible.value = false
                                    mComposeReaderSelectionCallbacks = null
                                }
                            ) {
                                if (callbacks != null) {
                                    ReaderSelectionPanelScreen(
                                        onCopyToClipboard = {
                                            callbacks.onCopyToClipboard()
                                            mSelectionPanelVisible.value = false
                                        },
                                        onShare = {
                                            callbacks.onShare()
                                            mSelectionPanelVisible.value = false
                                        },
                                        onNewBookmark = {
                                            callbacks.onNewBookmark()
                                            mSelectionPanelVisible.value = false
                                        },
                                        onOpenDictionary = {
                                            callbacks.onOpenDictionary()
                                            mSelectionPanelVisible.value = false
                                        },
                                        onCancel = {
                                            mSelectionPanelVisible.value = false
                                            mComposeReaderSelectionCallbacks = null
                                        },
                                        onStickToWordBoundary = {
                                            callbacks.onStickToWordBoundary(it)
                                        }
                                    )
                                }
                            }
                        }

                        if (showReaderToc) {
                            ModalBottomSheet(
                                onDismissRequest = { mReaderTocVisible.value = false }
                            ) {
                                ReaderTocSheet(
                                    entries = mReaderTocEntries.value,
                                    currentPage = mReaderTocCurrentPage.value,
                                    onSelectPage = { page ->
                                        mReaderTocVisible.value = false
                                        mRouteReaderView?.goToPageFromUi(page)
                                    }
                                )
                            }
                        }

                        if (showReaderGo) {
                            ModalBottomSheet(
                                onDismissRequest = { mReaderGoVisible.value = false }
                            ) {
                                ReaderGoSheet(
                                    currentPage = mReaderGoCurrentPage.value,
                                    pageCount = mReaderGoPageCount.value,
                                    onPrevChapter = {
                                        mRouteReaderView?.goToPrevChapterFromUi()
                                        refreshReaderGoState()
                                    },
                                    onNextChapter = {
                                        mRouteReaderView?.goToNextChapterFromUi()
                                        refreshReaderGoState()
                                    },
                                    onPrevPage = {
                                        mRouteReaderView?.goToPrevPageFromUi()
                                        refreshReaderGoState()
                                    },
                                    onNextPage = {
                                        mRouteReaderView?.goToNextPageFromUi()
                                        refreshReaderGoState()
                                    },
                                    onJumpToPage = { page ->
                                        mRouteReaderView?.goToPageFromUi(page)
                                        refreshReaderGoState()
                                    }
                                )
                            }
                        }

                        if (showReaderTts) {
                            ModalBottomSheet(
                                onDismissRequest = {
                                    mReaderTtsVisible.value = false
                                    mRouteReaderView?.ttsStopAndCloseFromUi()
                                    refreshReaderTtsState()
                                }
                            ) {
                                val ttsState by mReaderTtsState
                                ReaderTtsSheet(
                                    state = ttsState,
                                    onPlayPause = {
                                        mRouteReaderView?.ttsPlayPauseFromUi()
                                        refreshReaderTtsState()
                                    },
                                    onPrev = {
                                        mRouteReaderView?.ttsPrevSentenceFromUi()
                                        refreshReaderTtsState()
                                    },
                                    onNext = {
                                        mRouteReaderView?.ttsNextSentenceFromUi()
                                        refreshReaderTtsState()
                                    },
                                    onSetVolume = { volume ->
                                        mRouteReaderView?.ttsSetVolumeFromUi(volume)
                                        refreshReaderTtsState()
                                    },
                                    onSetSpeechRate = { speechRate ->
                                        mRouteReaderView?.ttsSetSpeechRateFromUi(speechRate)
                                        refreshReaderTtsState()
                                    },
                                    onOpenOptions = {
                                        mRouteReaderView?.openTtsOptionsFromUi()
                                    },
                                    onStopAndClose = {
                                        mReaderTtsVisible.value = false
                                        mRouteReaderView?.ttsStopAndCloseFromUi()
                                        refreshReaderTtsState()
                                    }
                                )
                            }
                        }

                        if (showReaderStyle) {
                            val styleSnapshot = mRouteReaderView?.getStylePanelSnapshotFromUi()
                            ModalBottomSheet(
                                onDismissRequest = { mReaderStyleVisible.value = false }
                            ) {
                                styleSnapshot?.let { (styleProps, styleBookLang) ->
                                    ReaderStyleSheet(
                                        initialProps = styleProps,
                                        bookLanguage = styleBookLang,
                                        onApplyProps = { updated ->
                                            mRouteReaderView?.applyStylePanelPropertiesFromUi(updated)
                                        }
                                    )
                                }
                            }
                        }

                        if (showReaderProgress) {
                            val progressState by mReaderProgressState
                            Dialog(
                                onDismissRequest = { },
                                properties = DialogProperties(
                                    dismissOnBackPress = false,
                                    dismissOnClickOutside = false
                                )
                            ) {
                                ReaderProgressOverlay(state = progressState)
                            }
                        }

                        if (showImageViewerControls) {
                            imageViewerControlsState?.let { controlsState ->
                                ReaderImageViewerSheet(state = controlsState)
                            }
                        }
                    }
                    }

                    composable(LibraryRoutes.Search) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            val currentRoute = readerRouteState
                            val searchBookInfo = composeSearchBookInfo
                                ?: currentRoute?.filePath?.let { BookInfo(it) }
                            SearchScreen(
                                dbServiceAccessor = mDBServiceAccessor,
                                docView = mRouteReaderView?.lvDocViewWrapper,
                                bookInfo = searchBookInfo,
                                onNavigateBack = { navController.popBackStack() },
                                onSearchResultClick = { item ->
                                    mRouteReaderView?.selectSearchResult(item)
                                    navController.popBackStack()
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.ReaderBookmarks) {
                        Surface(modifier = Modifier.fillMaxSize()) {
                            ReaderBookmarksScreen(
                                bookmarks = composeReaderBookmarks,
                                onBack = { navController.popBackStack() },
                                onAddBookmark = {
                                    mRouteReaderView?.processReaderAction(ReaderActionRegistry.NEW_BOOKMARK_PAGE)
                                    composeReaderBookmarks = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                },
                                onOpenBookmark = { bookmark ->
                                    mRouteReaderView?.goToBookmarkFromUi(bookmark)
                                    navController.popBackStack()
                                },
                                onEditBookmark = { bookmark ->
                                    composeBookmarkEditRequest = BookmarkEditRequest(
                                        bookmark = Bookmark(bookmark),
                                        isNew = false,
                                        actionsListener = object : BookmarkEditActionsListener {
                                            override fun onAddBookmark(bookmark: Bookmark) {
                                                val mutable = composeReaderBookmarks.map { Bookmark(it) }.toMutableList()
                                                val idx = mutable.indexOfFirst { it.equalUniqueKey(bookmark) }
                                                if (idx >= 0) {
                                                    mutable[idx] = Bookmark(bookmark)
                                                } else {
                                                    mutable.add(Bookmark(bookmark))
                                                }
                                                composeReaderBookmarks = mutable
                                                mRouteReaderView?.replaceUserBookmarks(mutable)
                                            }

                                            override fun onRemoveBookmark(bookmark: Bookmark) {
                                                val mutable = composeReaderBookmarks
                                                    .filterNot { it.equalUniqueKey(bookmark) }
                                                    .map { Bookmark(it) }
                                                composeReaderBookmarks = mutable
                                                mRouteReaderView?.replaceUserBookmarks(mutable)
                                            }
                                        }
                                    )
                                    navController.navigate(LibraryRoutes.BookmarkEdit)
                                },
                                onDeleteBookmark = { bookmark ->
                                    val mutable = composeReaderBookmarks
                                        .filterNot { it.equalUniqueKey(bookmark) }
                                        .map { Bookmark(it) }
                                    composeReaderBookmarks = mutable
                                    mRouteReaderView?.replaceUserBookmarks(mutable)
                                }
                            )
                        }
                    }

                    composable(LibraryRoutes.BookmarkEdit) {
                        val request = composeBookmarkEditRequest
                        if (request == null) {
                            LaunchedEffect(Unit) {
                                navController.popBackStack()
                            }
                        } else {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                BookmarkEditScreen(
                                    initialBookmark = request.bookmark,
                                    isEditMode = !request.isNew,
                                    onClose = {
                                        composeBookmarkEditRequest = null
                                        navController.popBackStack()
                                    },
                                    onSave = { updatedBookmark ->
                                        request.actionsListener.onAddBookmark(updatedBookmark)
                                        composeBookmarkEditRequest = null
                                        navController.popBackStack()
                                    },
                                    onDelete = { updatedBookmark ->
                                        request.actionsListener.onRemoveBookmark(updatedBookmark)
                                        composeBookmarkEditRequest = null
                                        navController.popBackStack()
                                    }
                                )
                            }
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
        mRouteReaderView?.let { readerView ->
            mSettingsManager?.properties?.let { readerView.updateSettings(it) }
            readerView.onUiThemeOrLanguageChanged()
        }
        applyWindowInsets()
        libraryViewModel.loadRecentBooks()
        libraryViewModel.loadCatalogBooks()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyWindowInsets()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(EXTRA_STARTUP_MODE, mStartupMode.name)
        mRouteReaderLoadedPath?.let { path ->
            outState.putString(STATE_ROUTE_READER_PATH, path)
            outState.putString(EXTRA_INITIAL_ROUTE, LibraryRoutes.Reader)
            outState.putString(EXTRA_INITIAL_BOOK_PATH, path)
            val position = mRouteReaderView?.snapshotCurrentPositionStartPos(persist = true)
            outState.putString(STATE_ROUTE_READER_START_POS, position)
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        log.debug("onDestroy()")
        detachReaderRouteNativeHost()
        super.onDestroy()
        mDBServiceAccessor.unbind()
        ReaderEngineObjectsAccessor.releaseEngineObject(mEngineObjects)
    }

    private fun attachReaderRouteNativeHost(
        host: FrameLayout,
        route: ReaderRoute,
        onOpenSettings: () -> Unit,
        onOpenAbout: () -> Unit,
        onOpenSearch: (BookInfo?) -> Unit,
        onOpenBookInfo: (BookInfo) -> Unit,
        onOpenBookmarkEdit: (Bookmark, Boolean, BookmarkEditActionsListener) -> Unit,
        onOpenLibrary: (Int) -> Unit,
        onOpenBookmarks: (BookInfo) -> Unit
    ) {
        if (mRouteReaderView != null) {
            val existingReaderView = mRouteReaderView!!
            if (mRouteReaderHost !== host) {
                (existingReaderView.parent as? ViewGroup)?.removeView(existingReaderView)
                host.removeAllViews()
                host.addView(
                    existingReaderView,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                )
                mRouteReaderHost = host
                configureReaderRouteHostInsets(host, existingReaderView)
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostReattached")
            } else {
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostReuse")
            }
            if (mRouteReaderLoadedPath != route.filePath) {
                loadReaderRouteDocument(existingReaderView, route)
            } else if (!mRouteReaderRestoreStartPos.isNullOrEmpty()) {
                existingReaderView.restorePosition(mRouteReaderRestoreStartPos)
                mRouteReaderRestoreStartPos = null
            }
            return
        }

        val readerView = ReaderView(this).also {
            it.decorView = window.decorView
            it.dbServiceAcc = mDBServiceAccessor
            it.genresCollection = GenresCollection.getInstance(this)
            it.activityControl = object : ActivityControl by mActivityControl {
                override fun showBookInfo(bookInfo: BookInfo) {
                    onOpenBookInfo(bookInfo)
                }

                override fun showBookmarkEditFragment(
                    bookmark: Bookmark,
                    isNew: Boolean,
                    actionsListener: BookmarkEditActionsListener
                ) {
                    onOpenBookmarkEdit(bookmark, isNew, actionsListener)
                }

                override fun openSettings(fragmentClassName: String?) = onOpenSettings()
                override fun openAboutDialog() = onOpenAbout()
                override fun openLibrary(pageNo: Int) {
                    onOpenLibrary(pageNo)
                }

                override fun openSearchFragment(bookInfo: BookInfo) = onOpenSearch(bookInfo)

                override fun openBookmarks(bookInfo: BookInfo): Boolean {
                    onOpenBookmarks(bookInfo)
                    return true
                }
            }
            it.requestFocus()
        }

        mEngineObjects?.addRecyclable(readerView)
        host.removeAllViews()
        host.addView(
            readerView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        configureReaderRouteHostInsets(host, readerView)

        mRouteReaderHost = host
        mRouteReaderView = readerView

        mSettingsManager?.properties?.let { props ->
            readerView.updateSettings(props)
        }

        applyWindowInsets()

        loadReaderRouteDocument(readerView, route)
        NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostCreated")
    }

    private fun configureReaderRouteHostInsets(host: FrameLayout, readerView: ReaderView) {
        ViewCompat.setOnApplyWindowInsetsListener(host) { _, windowInsets ->
            val readerViewInsets: Insets
            val allowPageHeaderOverlap: Boolean
            val popupInsets: Insets
            if (mFullscreen) {
                val allowCutoutOverlap = mSettingsManager?.properties?.getBool(
                    PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP,
                    false
                ) ?: false
                if (allowCutoutOverlap) {
                    readerViewInsets = Insets.NONE
                    popupInsets = Insets.NONE
                } else {
                    val insets = windowInsets.getInsets(WindowInsetsCompat.Type.displayCutout())
                    readerViewInsets = insets
                    popupInsets = insets
                }
                allowPageHeaderOverlap = true
            } else {
                val insets = windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or
                        WindowInsetsCompat.Type.displayCutout()
                )
                readerViewInsets = insets
                popupInsets = insets
                allowPageHeaderOverlap = false
            }
            readerView.setPageInsets(readerViewInsets, allowPageHeaderOverlap)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                readerView.altPopupInsets = popupInsets
            }
            windowInsets
        }
        host.requestApplyInsets()
    }

    private fun loadReaderRouteDocument(readerView: ReaderView, route: ReaderRoute) {
        val restoreStartPos = mRouteReaderRestoreStartPos
        mRouteReaderRestoreStartPos = null
        val routeUri = route.filePath.toUri()
        if (routeUri.scheme == "content") {
            val streamName = routeUri.lastPathSegment?.substringAfterLast('/') ?: "route_document"
            try {
                val stream = contentResolver.openInputStream(routeUri)
                if (stream != null) {
                    readerView.loadDocument(
                        stream,
                        streamName,
                        doneRunnable = {
                            mRouteReaderLoadedPath = route.filePath
                            readerView.restorePosition(restoreStartPos)
                            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:content")
                        },
                        errorRunnable = {
                            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:content")
                        }
                    )
                }
            } catch (_: Exception) {
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadException:content")
            }
            return
        }

        val docPath = when (routeUri.scheme) {
            "file" -> routeUri.path
            else -> route.filePath
        }
        if (docPath.isNullOrEmpty()) return

        readerView.loadDocument(
            docPath,
            doneRunnable = {
                mRouteReaderLoadedPath = route.filePath
                readerView.restorePosition(restoreStartPos)
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:file")
            },
            errorRunnable = {
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:file")
            }
        )
    }

    private fun detachReaderRouteNativeHost() {
        mRouteReaderView?.close()
        mRouteReaderHost?.removeAllViews()
        mRouteReaderView = null
        mRouteReaderHost = null
        mRouteReaderLoadedPath = null
        mReaderRouteState.value = null
        mReaderMenuVisible.value = false
        mReaderTocVisible.value = false
        mReaderTocEntries.value = emptyList()
        mReaderTocCurrentPage.value = -1
        mReaderGoVisible.value = false
        mReaderGoCurrentPage.value = -1
        mReaderGoPageCount.value = -1
        mReaderTtsVisible.value = false
        mReaderTtsState.value = ReaderTtsUiState()
        mReaderStyleVisible.value = false
        mReaderProgressVisible.value = false
        mReaderProgressState.value = ProgressState()
        mImageViewerControlsVisible.value = false
        mImageViewerControlsState.value = null
        mSelectionPanelVisible.value = false
        mComposeReaderSelectionCallbacks = null
        applyWindowInsets()
        NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostDisposed")
    }

    private fun refreshReaderGoState() {
        val readerView = mRouteReaderView ?: return
        mReaderGoCurrentPage.value = readerView.getCurrentPageNumberFromUi()
        mReaderGoPageCount.value = readerView.getPageCountFromUi()
    }

    private fun refreshReaderTtsState() {
        val readerView = mRouteReaderView ?: return
        mReaderTtsState.value = readerView.getTtsPanelSnapshotFromUi()
    }

    private fun flattenTocItems(root: DocumentTOCItem): List<ReaderTocItemUi> {
        val result = ArrayList<ReaderTocItemUi>()
        fun visit(node: DocumentTOCItem) {
            val title = node.name ?: ""
            if (title.isNotBlank()) {
                result.add(
                    ReaderTocItemUi(
                        page = node.page + 1,
                        title = title,
                        level = node.level
                    )
                )
            }
            node.children?.forEach { child -> visit(child) }
        }
        visit(root)
        return result
    }

    private fun openRouteFileSelector() {
        mRouteOpenFileSelectorResultLauncher?.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            val list = ArrayList<String>()
            for (format in DocumentFormat.entries) {
                list.addAll(format.mimeFormats)
            }
            list.add("application/zip")
            list.add("application/octet-stream")
            list.add("chemical/x-chemdraw")
            list.add("chemical/x-pdb")
            putExtra(Intent.EXTRA_MIME_TYPES, list.toTypedArray())
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        })
    }

    private fun openRouteExternalDictionary(text: String) {
        val dict = ExtDictionaryRegistry.currentDict
        try {
            val intent = ExtDictionaryRegistry.buildIntent(text)
            mRouteExtDictionaryResultLauncher?.launch(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                this@LibraryActivity,
                getString(R.string.dictionary___not_installed, dict.name),
                Toast.LENGTH_LONG
            ).show()
        } catch (_: Exception) {
            Toast.makeText(
                this@LibraryActivity,
                getString(R.string.failed_to_start_dictionary__, dict.name),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun requestRoutePostNotificationPermissions() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            log.info("readerRoute POST_NOTIFICATIONS permission already granted")
            return
        }
        mRoutePostNotificationResultLauncher?.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun loadDocumentFromUriIntoRouteReader(uri: Uri) {
        val readerView = mRouteReaderView ?: return
        val displayName = queryDisplayNameFromUri(uri)
        val mimeType = contentResolver.getType(uri)?.lowercase()
        val isPdf =
            (displayName?.lowercase()?.endsWith(".pdf") == true) ||
                (mimeType == "application/pdf") ||
                (uri.path?.lowercase()?.endsWith(".pdf") == true)

        if (isPdf) {
            val tmpFile = copyUriToCache(uri, displayName ?: "opened_document.pdf") ?: return
            val absPath = tmpFile.absolutePath
            mRouteReaderLoadedPath = absPath
            readerView.loadDocument(
                absPath,
                doneRunnable = {
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:filePickerPdf")
                },
                errorRunnable = {
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:filePickerPdf")
                }
            )
            return
        }

        try {
            val inputStream: InputStream = contentResolver.openInputStream(uri)
                ?: throw RuntimeException("failed to get stream from URI $uri")
            val streamName =
                displayName
                    ?: (uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotEmpty() })
                    ?: "opened_document"
            mRouteReaderLoadedPath = uri.toString()
            readerView.loadDocument(
                inputStream,
                streamName,
                doneRunnable = {
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:filePickerContent")
                },
                errorRunnable = {
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:filePickerContent")
                }
            )
        } catch (_: Exception) {
            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadException:filePicker")
        }
    }

    private fun queryDisplayNameFromUri(uri: Uri): String? {
        return try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
                }
        } catch (_: Exception) {
            null
        }
    }

    private fun copyUriToCache(uri: Uri, fileNameHint: String): File? {
        val safeName = fileNameHint.replace("/", "_").replace("\\", "_")
        val outFile = File(cacheDir, "open_${Utils.timeStamp()}_${safeName}")
        return try {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            outFile
        } catch (_: Exception) {
            outFile.delete()
            null
        }
    }

    private fun onAppSettingChanged(key: String, value: String) {
        when (key) {
            PropNames.App.THEME -> {
                setActivityTheme(value)
                mRouteReaderView?.onUiThemeOrLanguageChanged()
            }

            PropNames.App.LOCALE -> {
                setLanguage(value)
                mRouteReaderView?.onUiThemeOrLanguageChanged()
            }

            PropNames.App.FULLSCREEN -> {
                mFullscreen = Utils.parseBool(value, false)
                applyWindowInsets()
                mRouteReaderHost?.requestApplyInsets()
            }

            PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP -> {
                applyReaderCutoutModeSetting()
                mRouteReaderHost?.requestApplyInsets()
            }
        }
    }

    private fun applyReaderCutoutModeSetting() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val allowCutoutOverlap = mSettingsManager?.properties?.getBool(
            PropNames.App.READER_FULLSCREEN_CUTOUT_OVERLAP,
            false
        ) ?: false
        window.attributes = window.attributes.apply {
            layoutInDisplayCutoutMode = if (allowCutoutOverlap)
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            else
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER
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

    private fun openBookInReaderRoute(bookInfo: BookInfo, navController: NavController) {
        val openUri = bookInfo.fileInfo.getReadableUri(this)
        if (!bookInfo.fileInfo.isFileExists(this)) {
            val dialog =
                MessageDialog(R.string.error, R.string.file_is_missing_it_may_have_been_deleted)
            dialog.setButton(MessageDialog.StandardButtons.Ok)
            dialog.showDialog(this)
        } else if (openUri == null) {
            val dialog = MessageDialog(
                R.string.error,
                R.string.file_is_unavailable_may_not_have_read_permissions
            )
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
            log.debug(
                "openBookInReaderRoute(): returnTarget=${navContextViewModel.returnTarget}, " +
                    "readerSessionId=${navContextViewModel.readerSessionId}"
            )
            mReaderRouteState.value = ReaderRoute(
                filePath = openUri.toString(),
                pageNo = 0,
                readerSessionId = currentReaderSessionId(),
                returnTarget = navContextViewModel.returnTarget.name
            )
            applyWindowInsets()
            setCurrentBook(openUri.toString())
            NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Reader}")
            navController.navigate(LibraryRoutes.Reader)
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

    private fun currentReaderSessionId(): String {
        navContextViewModel.readerSessionId?.takeIf { it.isNotBlank() }?.let { return it }
        mFallbackReaderSessionId?.takeIf { it.isNotBlank() }?.let { return it }
        val generated = UUID.randomUUID().toString()
        mFallbackReaderSessionId = generated
        return generated
    }

    companion object {
        const val EXTRA_LAUNCH_SOURCE = "launchSource"
        const val EXTRA_RETURN_TARGET = "returnTarget"
        const val EXTRA_READER_SESSION_ID = "readerSessionId"
        const val EXTRA_PAGE_NO = "pageNo"
        const val EXTRA_INITIAL_ROUTE = "initialRoute"
        const val EXTRA_INITIAL_BOOK_PATH = "initialBookPath"
        const val EXTRA_INITIAL_BOOK_ID = "initialBookId"
        const val EXTRA_STARTUP_MODE = "readerStartupMode"
        const val ROUTE_LIBRARY = "library"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_ABOUT = "about"
        const val ROUTE_BOOK_INFO = "bookInfo"
        const val ROUTE_HISTORY = "history"
        const val ROUTE_SEARCH = "search"
        const val ROUTE_BOOKMARK_EDIT = "bookmarkEdit"
        const val ROUTE_READER = "reader"
        private const val STATE_ROUTE_READER_PATH = "routeReaderPath"
        private const val STATE_ROUTE_READER_START_POS = "routeReaderStartPos"
        val TABS_COUNT = if (BuildConfig.ENABLE_INT_FM) 4 else 3
        private val log = SRLog.create("library")
    }

    private fun resolveStartDestination(
        initialRouteRaw: String?,
        initialBookPathRaw: String?,
        restoredReaderPathRaw: String?
    ): String {
        if (mStartupMode == ReaderStartupMode.LAST_BOOK) {
            return LibraryRoutes.Reader
        }
        return when (initialRouteRaw) {
            LibraryRoutes.Settings -> LibraryRoutes.Settings
            LibraryRoutes.About -> LibraryRoutes.About
            LibraryRoutes.BookInfo -> LibraryRoutes.BookInfo
            LibraryRoutes.History -> LibraryRoutes.History
            LibraryRoutes.Search -> if (!initialBookPathRaw.isNullOrEmpty()) LibraryRoutes.Reader else LibraryRoutes.Search
            LibraryRoutes.Reader -> if (!initialBookPathRaw.isNullOrEmpty() || !restoredReaderPathRaw.isNullOrEmpty()) LibraryRoutes.Reader else LibraryRoutes.Library
            LibraryRoutes.Library -> LibraryRoutes.Library
            null -> if (!restoredReaderPathRaw.isNullOrEmpty()) LibraryRoutes.Reader else LibraryRoutes.Library
            else -> LibraryRoutes.Library
        }
    }

    private fun applyWindowInsets() {
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        val types = WindowInsetsCompat.Type.systemBars()
        val shouldHideSystemBars = mFullscreen && (mRouteReaderView != null || mReaderRouteState.value != null)
        if (shouldHideSystemBars) {
            ctrl.hide(types)
            ctrl.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            ctrl.show(types)
        }
    }

    private fun setCurrentBook(path: String) {
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.setCurrentBook(path, Utils.timeStamp())
            }
        })
    }
}

private object LibraryRoutes {
    const val Library = "library"
    const val BookInfo = "bookInfo"
    const val History = "history"
    const val Settings = "settings"
    const val About = "about"
    const val NavigationDebug = "navigationDebug"
    const val Reader = "reader"
    const val Search = "search"
    const val BookmarkEdit = "bookmarkEdit"
    const val ReaderBookmarks = "readerBookmarks"
}

private data class BookmarkEditRequest(
    val bookmark: Bookmark,
    val isNew: Boolean,
    val actionsListener: BookmarkEditActionsListener
)

private data class ReaderSelectionCallbacks(
    val onCopyToClipboard: () -> Unit,
    val onShare: () -> Unit,
    val onNewBookmark: () -> Unit,
    val onOpenDictionary: () -> Unit,
    val onStickToWordBoundary: (Boolean) -> Unit
)