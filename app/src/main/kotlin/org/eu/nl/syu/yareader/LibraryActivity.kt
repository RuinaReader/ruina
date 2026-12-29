/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

@file:OptIn(
    androidx.compose.animation.ExperimentalAnimationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package org.eu.nl.syu.yareader

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.app.ActivityManager
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.Bundle
import android.os.PowerManager
import android.provider.OpenableColumns
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.unit.dp
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.os.LocaleListCompat
import androidx.core.view.doOnLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.NavController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.genrescollection.GenresCollection
import org.eu.nl.syu.yareader.helpers.ActivityControl
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.dictionary.ExtDictionaryRegistry
import org.eu.nl.syu.yareader.dictionary.buildDefinitionFallbackUri
import org.eu.nl.syu.yareader.dictionary.buildDefinitionSearchIntent
import org.eu.nl.syu.yareader.dictionary.normalizeDefinitionQuery
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.db.DatabaseStartupResult
import org.eu.nl.syu.yareader.db.NewerDatabaseException
import org.eu.nl.syu.yareader.db.awaitDatabaseReady
import org.eu.nl.syu.yareader.db.awaitFindBooks
import org.eu.nl.syu.yareader.db.awaitFindBooksByPathName
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitSetBookEncryption
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.image.BookCoverManager
import org.eu.nl.syu.yareader.image.ImageExporter
import org.eu.nl.syu.yareader.library.detectEncryption
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.DocumentTOCItem
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.models.isEncrypted
import org.eu.nl.syu.yareader.navigation.AppNavigationEvent
import org.eu.nl.syu.yareader.navigation.LibraryLaunchSource
import org.eu.nl.syu.yareader.navigation.LibraryReturnTarget
import org.eu.nl.syu.yareader.navigation.NavigationCoordinator
import org.eu.nl.syu.yareader.navigation.ReaderStartupMode
import org.eu.nl.syu.yareader.navigation.StartupDecision
import org.eu.nl.syu.yareader.navigation.StartupRouteResolver
import org.eu.nl.syu.yareader.ui.components.AppStatusBar
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator
import org.eu.nl.syu.yareader.ui.components.Incognito
import org.eu.nl.syu.yareader.ui.components.book.ribbonScale
import org.eu.nl.syu.yareader.ui.components.LocalIncognito
import org.eu.nl.syu.yareader.ui.components.MessageDialog
import org.eu.nl.syu.yareader.ui.components.MessageDialogHost
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.BookmarkEditActionsListener
import org.eu.nl.syu.yareader.reader.ReaderActionRegistry
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.reader.ReaderView
import org.eu.nl.syu.yareader.reader.StatusBarLayout
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.screens.settings.HomeSettings
import org.eu.nl.syu.yareader.ui.screens.settings.sync.ConnectDeviceScreen
import org.eu.nl.syu.yareader.ui.screens.settings.sync.DeviceSyncSettings
import org.eu.nl.syu.yareader.ui.screens.settings.sync.SyncQuestionsScreen
import org.eu.nl.syu.yareader.ui.screens.AboutScreen
import org.eu.nl.syu.yareader.ui.screens.OpenSourceLicensesScreen
import org.eu.nl.syu.yareader.ui.screens.licenses.LicenseDetailScreen
import org.eu.nl.syu.yareader.ui.screens.debug.DebugHomeScreen
import org.eu.nl.syu.yareader.ui.screens.debug.DebugBookInfoScreen
import org.eu.nl.syu.yareader.ui.screens.debug.NavigationDebugScreen
import org.eu.nl.syu.yareader.ui.screens.debug.ProgressDebugScreen
import org.eu.nl.syu.yareader.ui.screens.debug.StartupDebugScreen
import org.eu.nl.syu.yareader.ui.screens.history.ReadingHistoryScreen
import org.eu.nl.syu.yareader.ui.screens.importexport.ImportScreen
import org.eu.nl.syu.yareader.ui.screens.library.FolderViewScreen
import org.eu.nl.syu.yareader.ui.screens.library.BookmarksScreen
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewRoute
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewScreen
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoScreen
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoRoute
import org.eu.nl.syu.yareader.ui.screens.library.LibraryBookTapAction
import org.eu.nl.syu.yareader.ui.screens.library.LibraryScreen
import org.eu.nl.syu.yareader.ui.screens.library.MissingBookRoute
import org.eu.nl.syu.yareader.ui.screens.library.MissingBookScreen
import org.eu.nl.syu.yareader.ui.screens.library.groupBooksBySeries
import org.eu.nl.syu.yareader.ui.screens.library.normalizeSeriesName
import org.eu.nl.syu.yareader.ui.screens.library.SeriesAction
import org.eu.nl.syu.yareader.ui.screens.library.SeriesActionDialogs
import org.eu.nl.syu.yareader.ui.screens.library.SeriesOverviewRoute
import org.eu.nl.syu.yareader.ui.screens.library.SeriesOverviewScreen
import org.eu.nl.syu.yareader.ui.screens.library.clearBookOverviewMemoryCache
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudioPlayerRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudioPlayerScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookInfoRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookEditScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookChapterOrderRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.ChapterOrderScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobooksScreen
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookOverviewRoute
import org.eu.nl.syu.yareader.ui.screens.audiobooks.AudiobookScreen
import org.eu.nl.syu.yareader.ui.screens.onboarding.OnboardingScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderFonts
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderLoadingScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderScreen
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderTocItemUi
import org.eu.nl.syu.yareader.ui.components.book.BookLook
import org.eu.nl.syu.yareader.ui.components.book.BookLooks
import org.eu.nl.syu.yareader.ui.components.book.BookPlaces
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewChapterUi
import org.eu.nl.syu.yareader.ui.screens.library.EditedPositions
import org.eu.nl.syu.yareader.ui.screens.settings.backup.folderName
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import org.eu.nl.syu.yareader.ui.screens.startup.StartupLoadingScreen
import org.eu.nl.syu.yareader.ui.screens.startup.StartupOpening
import org.eu.nl.syu.yareader.ui.screens.startup.TappedBook
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.ui.screens.settings.extensions.ExtensionMessageHost
import org.eu.nl.syu.yareader.ui.theme.RuinaTheme
import org.eu.nl.syu.yareader.viewmodel.LibraryNavigationViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.eu.nl.syu.yareader.viewmodel.MainViewModel
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.eu.nl.syu.yareader.viewmodel.StartupViewModel
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import androidx.core.net.toUri
import com.google.android.material.color.DynamicColors
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import org.eu.nl.syu.yareader.viewmodel.StartupPhase

open class LibraryActivity : AppCompatActivity() {

    internal val viewModel: MainViewModel by viewModels()
    private val startupViewModel: StartupViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()
    private var mReaderHold: DeviceSync.Hold? = null
    private val navContextViewModel: LibraryNavigationViewModel by viewModels()
    private val libraryViewModel: LibraryViewModel by viewModels()
    private val readerViewModel: ReaderViewModel by viewModels()
    private var mSettingsManager: SettingsManager? = null

    /** The app is already open below this one, which closes again at once and leaves everything as it is. */
    protected var isSecondStart = false

    // The chosen icon, as soon as the settings are there
    private var mAppIcon: AppIcon? = null
    private val settings: SRProperties
        get() = viewModel.settings.value

    private val mDBServiceAccessor = DBServiceAccessor(this)
    private var mEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
    private var mBookCoverManager by mutableStateOf<BookCoverManager?>(null)
    // The place in the table of contents to go to in the book that is being opened; -1 for none
    private var mPendingChapter = -1

    /** The book that is known not to be encrypted. */
    private var mReadableRoutePath: String? = null

    // When the reader was left; the library may still show how far the book was read before
    private var mReaderLeftAt = 0L
    // Covers the app while it starts; null when it doesn't (any more)
    private var mStartupOpening by mutableStateOf<StartupOpening?>(null)

    /** Whether there is something to see: the library, or the page of the last book. */
    private val mStartupSettled = mutableStateOf(true)
    // The reader calls into native code as soon as it is created, so it must wait for this.
    private var mEngineReady by mutableStateOf(false)
    private var mCurrentThemeResId: Int = -1
    // All reader views created by this activity: their documents are freed together with it
    private val mReaderViews = ArrayList<ReaderView>()
    private var mRouteReaderHost: FrameLayout? = null
    private var mRouteReaderView: ReaderView? = null
    private var mRouteReaderLoadedPath by mutableStateOf<String?>(null)
    private var mRouteReaderRestoreStartPos: String? = null
    private var mFallbackReaderSessionId: String? = null
    private var mStartupMode: ReaderStartupMode = ReaderStartupMode.NONE
    private var mFullscreen: Boolean
        get() = readerViewModel.fullscreen
        set(value) { readerViewModel.fullscreen = value }
    private val mReaderRouteState = mutableStateOf<ReaderRoute?>(null)
    private var mReaderNavController: NavController? = null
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
            settingsManager?.setSetting(PropNames.App.FULLSCREEN, value, true)
        }

        override fun setSetting(name: String, value: Any, notify: Boolean) {
            mSettingsManager?.setSetting(name, value.toString(), notify)
        }

        override fun setSettings(props: SRProperties, notify: Boolean) {
            // setSettings() would remove everything that is not in props
            mSettingsManager?.putSettings(props, notify)
        }

        override fun isIncognitoMode(): Boolean {
            return this@LibraryActivity.isIncognitoMode()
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
        }

        override fun saveDataToFile(bookInfo: BookInfo, data: ByteArray): BookInfo? {
            val destDir = getDir("books", Context.MODE_PRIVATE)
            return Utils.saveBookDataToFile(destDir, bookInfo, data)
        }

        override fun lockOrientation() = Unit
        override fun unlockOrientation() = Unit
        override fun openSettings(fragmentClassName: String?) {
        }

        override fun openAboutDialog() {
        }

        override fun openLibrary(pageNo: Int) {
            closeReaderRoute(openLibraryFallback = true)
        }

        override fun openFileSelector() {
            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:openFileSelector")
            openRouteFileSelector()
        }

        override fun openExternalDictionary(text: String) {
            openRouteExternalDictionary(text)
        }

        override fun openDefinitionLookup(text: String) {
            openRouteDefinitionLookup(text)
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
        }

        override fun exitReader() {
            closeReaderRoute(openLibraryFallback = false)
        }

        override fun openBookmarks(bookInfo: BookInfo): Boolean {
            return true
        }

        override fun openReaderMenu(): Boolean {
            readerViewModel.requestMenuOpen()
            return true
        }

        override fun openStylePanel(): Boolean {
            readerViewModel.requestStyleOpen()
            return true
        }



        override fun openTOCPanel(): Boolean {
            val tocRoot = mRouteReaderView?.getTocSnapshot() ?: return false
            if (flattenTocItems(tocRoot).isEmpty()) return false
            readerViewModel.requestTocOpen()
            return true
        }

        override fun openGoPanel(): Boolean {
            val readerView = mRouteReaderView ?: return false
            if (readerView.pageCount() <= 0) return false
            readerViewModel.requestGoOpen()
            return true
        }

        override fun openTTSPanel(): Boolean {
            readerViewModel.requestTtsOpen()
            return true
        }

        override fun showImageViewerControls(
            onZoomIn: () -> Unit,
            onZoom100: () -> Unit,
            onZoomFit: () -> Unit,
            onZoomOut: () -> Unit,
            onSave: () -> Unit,
            onClose: () -> Unit
        ) {
            readerViewModel.showImageViewerControls(
                onZoomIn = onZoomIn,
                onZoom100 = onZoom100,
                onZoomFit = onZoomFit,
                onZoomOut = onZoomOut,
                onSave = onSave,
                onClose = onClose
            )
        }

        override fun hideImageViewerControls() {
            readerViewModel.hideImageViewerControls()
        }

        override fun showProgress(taskName: String, progress: Int, isIndeterminate: Boolean, filePath: String, title: String?, authors: String?, format: String?) {
            readerViewModel.showProgress(taskName, progress, isIndeterminate, filePath, title, authors, format)
        }

        override fun hideProgress() {
            readerViewModel.hideProgress()
        }
    }

    override fun setTheme(resId: Int) {
        super.setTheme(resId)
        mCurrentThemeResId = resId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        log.debug("onCreate()")
        if (isSecondStart) {
            super.onCreate(savedInstanceState)
            finish()
            return
        }

        DynamicColors.applyToActivityIfAvailable(this)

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
        // Forgotten as soon as the reader has it
        var restoredReaderStartPos = savedInstanceState?.getString(STATE_ROUTE_READER_START_POS)
        // Back after a rotation or a restore: the navigation knows which screen was open, nothing starts again
        val isNavigationRestored = savedInstanceState?.getBoolean(STATE_STARTUP_DONE) == true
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
        log.info(
            "startup onCreate: mode=$startupModeParsed, initialRoute=$initialRouteRaw, " +
                "hasInitialBookPath=${!initialBookPathRaw.isNullOrEmpty()}, hasSavedState=${savedInstanceState != null}"
        )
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
                // The bars around the page take their colours from here
                settingsViewModel.refreshSettings()
            }
        })
        val initialFullscreen = mSettingsManager?.properties?.getBool(PropNames.App.FULLSCREEN, false) ?: false
        val themeCode = mSettingsManager?.properties?.getProperty(PropNames.App.THEME)
        // Always: the theme in the manifest is only for the moments before this
        setActivityTheme(themeCode ?: SettingsManager.Theme.DAYNIGHT.name)
        val ifaceLangTag = mSettingsManager?.properties?.getProperty(PropNames.App.LOCALE)
        // Before Android 13 the texts of this activity follow at once only if this comes before super.onCreate()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) ifaceLangTag?.let { setLanguage(it) }

        startupViewModel.update(StartupPhase.LoadingSettings, getString(R.string.startup_loading_settings), 20)

        enableEdgeToEdge()
        // The screens make room for the keyboard. Without this the system may also push the whole window up
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        keepInsetAnimationsFromCompose()
        applyReaderCutoutModeSetting()

        // The theme takes its colours from here
        val lastBook = LastBookSnapshot.read(this)
        ribbonScale = SettingsManager.BookmarkWidth.fromCode(mSettingsManager?.properties?.getProperty(PropNames.App.BOOKMARK_WIDTH)).scale
        // Not after a rotation or when the system brings the app back: that is no new start
        if (savedInstanceState == null) {
            mStartupOpening = when {
                initialRouteRaw == LibraryRoutes.Reader && !initialBookPathRaw.isNullOrEmpty() ->
                    StartupOpening.createForFile(this, readerPaperColor(), readerInkColor(), initialBookPathRaw)
                resolveStartDestination(initialRouteRaw) == LibraryRoutes.Onboarding -> StartupOpening.createForFirstStart(this)
                else -> StartupOpening.create(this, lastBook.takeIf { startupModeParsed == ReaderStartupMode.LAST_BOOK })
            }
            mStartupSettled.value = mStartupOpening != null
        }

        val content: @Composable () -> Unit = {
            val startupState by startupViewModel.uiState.collectAsState()
            var showStartupOverlay by remember(startupState.phase, startupState.errorMessage) {
                mutableStateOf(!startupState.isReady)
            }
            LaunchedEffect(startupViewModel) {
                startupViewModel.completed.collect {
                    log.info("compose observed startup completion event; hiding startup overlay")
                    showStartupOverlay = false
                }
            }
            LaunchedEffect(startupState.phase) {
                if (startupState.isReady) {
                    log.info("compose observed startup ready state; hiding startup overlay")
                } else {
                    log.debug(
                        "compose observed startup phase=${startupState.phase}; " +
                            "startup overlay visible=$showStartupOverlay"
                    )
                }
            }
            val composeFullscreen by readerViewModel.fullscreenState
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
            val themeColorCode =
                settingsEditorState.getProperty(PropNames.App.THEME_COLOR)
                    ?: settingsState.getProperty(PropNames.App.THEME_COLOR)
                    ?: SettingsManager.ThemeColor.BOOK.code
            val audiobooksEnabled =
                settingsEditorState.getProperty(PropNames.App.AUDIOBOOKS_ENABLED)
                    ?: settingsState.getProperty(PropNames.App.AUDIOBOOKS_ENABLED)
                    ?: "1"

            val useDynamicColor = themeColorCode == SettingsManager.ThemeColor.DYNAMIC.code
            val customSeedHex =
                settingsEditorState.getProperty(PropNames.App.CUSTOM_SEED_COLOR)
                    ?: settingsState.getProperty(PropNames.App.CUSTOM_SEED_COLOR)
                    ?: "FF000000"
            val appIconCode = settingsEditorState.getProperty(PropNames.App.APP_ICON) ?: settingsState.getProperty(PropNames.App.APP_ICON)
            val appIcon = AppIcon.of(appIconCode)
            LaunchedEffect(appIconCode) {
                if (appIconCode == null) return@LaunchedEffect
                mAppIcon = appIcon
                showIconInRecents(appIcon)
            }
            log.debug("setContent: theme=$theme, themeColorCode=$themeColorCode, composeFullscreen=$composeFullscreen")
            val navController = rememberNavController()
            val screenEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 220)
                )
            }
            val screenExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -fullWidth },
                    animationSpec = tween(durationMillis = 220)
                )
            }
            val screenPopEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> -fullWidth },
                    animationSpec = tween(durationMillis = 220)
                )
            }
            val screenPopExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> fullWidth },
                    animationSpec = tween(durationMillis = 220)
                )
            }
            DisposableEffect(navController) {
                mReaderNavController = navController
                var readerShown = false
                val rememberPage = NavController.OnDestinationChangedListener { _, destination, _ ->
                    if (readerShown) {
                        rememberLastPage()
                        mReaderLeftAt = SystemClock.uptimeMillis()
                        lifecycleScope.launch {
                            // The reader saves its position after it is closed
                            repeat(2) {
                                delay(700)
                                libraryViewModel.refreshAfterReading()
                            }
                        }
                    }
                    readerShown = destination.hasRoute<ReaderRoute>()
                }
                navController.addOnDestinationChangedListener(rememberPage)
                onDispose {
                    navController.removeOnDestinationChangedListener(rememberPage)
                    if (mReaderNavController === navController) {
                        mReaderNavController = null
                    }
                }
            }
            val startDestination =
                resolveStartDestination(initialRouteRaw)
            val readerRouteState by mReaderRouteState

            val resolvingLastBook by readerViewModel.resolvingLastBook
            val selectedBookId by viewModel.selectedBookId.collectAsState()
            val incognitoMode by viewModel.incognitoMode.collectAsState()
            val libraryRefreshRequestToken by readerViewModel.libraryRefreshRequestToken
            var initialSearchDispatched by remember { mutableStateOf(false) }
            val currentBackStackEntry by navController.currentBackStackEntryAsState()
            val showIncognitoStrip = AppStatusBarCoordinator.items.collectAsState().value.isNotEmpty()

            LaunchedEffect(libraryRefreshRequestToken) {
                if (libraryRefreshRequestToken > 0) {
                    libraryViewModel.requestLibraryRefresh()
                }
            }

            LaunchedEffect(startupState.isReady, mStartupMode) {
                if (!startupState.isReady || mStartupMode != ReaderStartupMode.LAST_BOOK) return@LaunchedEffect
                if (mReaderRouteState.value != null || isNavigationRestored) return@LaunchedEffect

                log.info("startup-last-book: resolving current book; fullscreen=$mFullscreen")
                readerViewModel.resolvingLastBook.value = true

                fun isReadableRoutePath(path: String): Boolean {
                    if (path.isEmpty()) return false
                    if (path.startsWith("stream:/")) return true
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
                    // The database answers asynchronously: navigating a closed screen crashes.
                    if (isFinishing || isDestroyed) {
                        log.info("startup-last-book: activity is closing; not opening the reader")
                        return
                    }
                    val readerRoute = ReaderRoute(
                        filePath = path,
                        pageNo = 0,
                        readerSessionId = currentReaderSessionId(),
                        returnTarget = navContextViewModel.returnTarget.name
                    )
                    log.info("startup-last-book: opening readerRoute for path='${path.take(120)}'")
                    if (path.startsWith("stream:/")) {
                        log.info("startup-last-book: converting stream path via FileInfo.getReadableUri() before navigation")
                    }
                    mReaderRouteState.value = readerRoute
                    applyWindowInsets()
                    setCurrentBook(path)
                    navController.navigate(readerRoute)
                    describeLoadingBook(path)
                }

                mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        binder.getCurrentBook(object : DBService.StringResultCallback {
                            override fun onResult(result: String) {
                                log.info("startup-last-book: currentBook result='${result.take(120)}'")
                                if (isReadableRoutePath(result)) {
                                    if (result.startsWith("stream:/")) {
                                        log.info("startup-last-book: treating stream path as readable last book")
                                    }
                                    openReaderRoute(result)
                                    readerViewModel.resolvingLastBook.value = false
                                } else {
                                    log.info("startup-last-book: current book unreadable; loading recent books")
                                    binder.loadRecentBooks(1, object : DBService.BooksLoadingCallback {
                                        override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                                            val recentPath = books?.firstOrNull()?.fileInfo?.pathName ?: ""
                                            log.info("startup-last-book: recentPath='${recentPath.take(120)}' books=${books?.size ?: 0}")
                                            if (isReadableRoutePath(recentPath)) {
                                                if (recentPath.startsWith("stream:/")) {
                                                    log.info("startup-last-book: treating stream path as readable fallback")
                                                }
                                                openReaderRoute(recentPath)
                                            } else {
                                                log.warn("startup-last-book: no readable path found for last-book startup")
                                            }
                                            readerViewModel.resolvingLastBook.value = false
                                        }
                                    })
                                }
                            }
                        })
                    }
                })
            }

            LaunchedEffect(
                startupState.isReady,
                startDestination,
                initialRouteRaw,
                initialBookPathRaw,
                initialBookIdRaw,
                restoredReaderPathRaw
            ) {
                if (!startupState.isReady || mStartupMode == ReaderStartupMode.LAST_BOOK) return@LaunchedEffect

                val shouldOpenReader = !isNavigationRestored && !initialBookPathRaw.isNullOrEmpty() &&
                    (initialRouteRaw == LibraryRoutes.Reader || initialRouteRaw == LibraryRoutes.Search)

                if (shouldOpenReader && mReaderRouteState.value == null) {
                    readerViewModel.resolvingLastBook.value = false
                    val routePath = initialBookPathRaw
                    if (!routePath.isNullOrEmpty()) {
                        val readerRoute = ReaderRoute(
                            filePath = routePath,
                            pageNo = 0,
                            readerSessionId = currentReaderSessionId(),
                            returnTarget = navContextViewModel.returnTarget.name
                        )
                        mReaderRouteState.value = readerRoute
                        applyWindowInsets()
                        setCurrentBook(routePath)
                        if (initialRouteRaw == LibraryRoutes.Search) {
                            readerViewModel.searchBookInfo.value = BookInfo(routePath)
                        }
                        navController.navigate(readerRoute)
                    }
                }

                if (!isNavigationRestored && !initialBookPathRaw.isNullOrEmpty() && initialRouteRaw == LibraryRoutes.BookInfo) {
                    navController.navigate(
                        BookInfoRoute(
                            filePath = initialBookPathRaw,
                            bookId = initialBookIdRaw.takeIf { it > 0 }
                        )
                    ) {
                        launchSingleTop = true
                    }
                }

                if (startDestination == LibraryRoutes.History) {
                    if (initialBookIdRaw > 0) {
                        viewModel.showReadingHistory(initialBookIdRaw)
                    } else {
                        viewModel.showReadingHistory()
                    }
                }
            }

            LaunchedEffect(initialRouteRaw, readerRouteState, initialSearchDispatched) {
                if (!initialSearchDispatched &&
                    initialRouteRaw == LibraryRoutes.Search &&
                    readerRouteState != null
                ) {
                    initialSearchDispatched = true
                    readerViewModel.searchOpenRequestToken.value += 1
                }
            }

            fun setIncognito(isOn: Boolean) {
                viewModel.setIncognitoMode(isOn)
                // This activity keeps a copy of the settings and writes all of them when one changes
                mSettingsManager?.reloadSettings(true)
            }
            val bookmarkWidth = SettingsManager.BookmarkWidth.fromCode(effectiveSettings.getProperty(PropNames.App.BOOKMARK_WIDTH))
            SideEffect { ribbonScale = bookmarkWidth.scale }
            val isEyeEverywhere = effectiveSettings.getBool(PropNames.App.INCOGNITO_EYE_EVERYWHERE, true)
            val isIncognitoGray = effectiveSettings.getBool(PropNames.App.INCOGNITO_GRAY, true)
            val isEyeAlwaysThere = effectiveSettings.getBool(PropNames.App.INCOGNITO_EYE_ALWAYS, false)
            val incognito = remember(incognitoMode, isEyeEverywhere, isEyeAlwaysThere, isIncognitoGray) {
                Incognito(incognitoMode, isEyeEverywhere, isEyeAlwaysThere, isIncognitoGray, ::setIncognito)
            }
            val bookTint by LastBookSnapshot.tint.collectAsState()
            RuinaTheme(
                themeMode = theme,
                themeColorCode = themeColorCode,
                customSeedHex = customSeedHex,
                bookTint = bookTint,
                appIcon = appIcon,
                marbleCode = effectiveSettings.getProperty(PropNames.App.MARBLE) ?: SettingsManager.MARBLE_APP
            ) { CompositionLocalProvider(LocalIncognito provides incognito) {
                val missingBook by libraryViewModel.missingBook.collectAsState()
                val libraryBooks by libraryViewModel.allBooks.collectAsState()
                val allAuthors by libraryViewModel.allAuthors.collectAsState()
                val statusBarItems by AppStatusBarCoordinator.items.collectAsState()
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        if (statusBarItems.isNotEmpty()) {
                            AppStatusBar(statusBarItems, modifier = Modifier.fillMaxWidth())
                        }
                    }
                ) { paddingValues ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(paddingValues)
                    ) {
                        // It can be asked for from anywhere, also from outside of the screens
                        LaunchedEffect(missingBook) {
                            val book = missingBook ?: return@LaunchedEffect
                            libraryViewModel.dismissMissingBook()
                            navController.navigate(MissingBookRoute(book.fileInfo.pathNameWA.orEmpty(), book.id)) { launchSingleTop = true }
                        }

                        NavHost(
                            navController = navController,
                            startDestination = startDestination,
                            modifier = Modifier.fillMaxSize(),
                            enterTransition = screenEnterTransition,
                            exitTransition = screenExitTransition,
                            popEnterTransition = screenPopEnterTransition,
                            popExitTransition = screenPopExitTransition,
                            sizeTransform = { null }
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
                                    onOpenImport = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=$ROUTE_IMPORT")
                                        navController.navigate(ROUTE_IMPORT)
                                    },
                                    onShowSyncQuestions = { navController.navigate(ROUTE_SYNC_QUESTIONS) },
                                    homeLayout = effectiveSettings.getProperty(PropNames.App.HOME_LAYOUT),
                                    onCustomizeHome = { navController.navigate(ROUTE_HOME_SETTINGS) },
                                    onShowDevices = { navController.navigate(ROUTE_DEVICES) },
                                    onOpenBrowse = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=$ROUTE_BROWSE")
                                        navController.navigate(ROUTE_BROWSE)
                                    },
                                    onRefreshLibrary = {
                                        libraryViewModel.requestLibraryRefresh()
                                        // Look for new books too; the library is refreshed again if there are any
                                        settingsViewModel.syncNow()
                                    },
                                    onOpenAudioPlayer = { bookId -> navController.navigate(AudioPlayerRoute(bookId)) { launchSingleTop = true } },
                                    onOpenAudiobookOverview = { bookId ->
                                        if (audiobooksEnabled != "0") {
                                            navController.navigate(AudiobookOverviewRoute(bookId))
                                        }
                                    },
                                    onShowHistory = {
                                        viewModel.showReadingHistory()
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.History}")
                                        navController.navigate(LibraryRoutes.History)
                                    },
                                    onShowBookmarks = {
                                        libraryViewModel.requestLibraryRefresh()
                                        navController.navigate("bookmarks")
                                    },
                                    onShowDebug = {
                                        if (BuildConfig.DEBUG) {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Debug}")
                                            navController.navigate(LibraryRoutes.Debug)
                                        }
                                    },
                                    incognitoMode = incognitoMode,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onToggleIncognito = { setIncognito(!incognitoMode) },
                                    initialPage = navContextViewModel.initialPage,
                                    activity = this@LibraryActivity,
                                    libraryViewModel = libraryViewModel,
                                    bookCoverManager = mBookCoverManager,
                                    bookTapAction = tapAction,
                                    onOpenBook = { bookInfo ->
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "event=openBook")
                                        if (bookInfo.isGhostBook(this@LibraryActivity)) {
                                            libraryViewModel.showMissingBook(bookInfo)
                                        } else {
                                            openBookInReaderRoute(bookInfo, navController)
                                        }
                                    },
                                    onOpenBookInfo = { bookInfo ->
                                        val filePath = resolveBookInfoLookupPath(
                                            bookInfo.fileInfo.pathNameWA
                                                ?: bookInfo.fileInfo.pathName
                                                ?: ""
                                        )
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookOverview}")
                                        navController.navigate(
                                            BookOverviewRoute(
                                                filePath = filePath,
                                                bookId = bookInfo.id
                                            )
                                        )
                                    },
                                    onOpenSeries = { firstBook ->
                                        val seriesName = firstBook.series?.trim().orEmpty()
                                        if (seriesName.isNotEmpty()) {
                                            navController.navigate(
                                                SeriesOverviewRoute(
                                                    seriesName = seriesName,
                                                    firstBookId = firstBook.id
                                                )
                                            )
                                        }
                                    },
                                    onRemoveBookFromRecent = { bookInfo ->
                                        libraryViewModel.removeBooksFromRecent(listOf(bookInfo))
                                    },
                                    onDeleteBooks = { books, isEverywhere -> deleteBooks(libraryViewModel, books, isEverywhere) }
                                )

                            }
                        }

                        composable<BookOverviewRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<BookOverviewRoute>()
                            var changesByOthers by remember { mutableIntStateOf(0) }
                            LaunchedEffect(Unit) { DeviceSync.libraryChanges.collect { changesByOthers++ } }
                            val loadedBookInfo by produceState<BookInfo?>(initialValue = null, route.filePath, route.bookId, changesByOthers) {
                                suspend fun load(): BookInfo = withContext(Dispatchers.IO) {
                                    val lookupPath = resolveBookInfoLookupPath(route.filePath)
                                    log.info("BookOverview lookup: bookId=${route.bookId}, lookupPath=$lookupPath")
                                    val exact = route.bookId?.takeIf { it > 0L }?.let { bookId ->
                                        mDBServiceAccessor.awaitFindBooks(BookInfo().apply { id = bookId }).firstOrNull()
                                    }
                                    exact ?: mDBServiceAccessor.awaitFindBooksByPathName(lookupPath).firstOrNull() ?: BookInfo(lookupPath)
                                }
                                value = load()
                                // Coming back from the reader, which saves its position after it is closed
                                if (SystemClock.uptimeMillis() - mReaderLeftAt < 2000) repeat(2) {
                                    delay(700)
                                    val current = load()
                                    if (current.lastPosition?.posText != value?.lastPosition?.posText) value = current
                                }
                            }

                            if (loadedBookInfo == null) {
                                Surface(modifier = Modifier.fillMaxSize()) {}
                            } else {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    BookOverviewScreen(
                                        initialBookInfo = loadedBookInfo!!,
                                        bookCoverManager = mBookCoverManager,
                                        dbServiceAccessor = mDBServiceAccessor,
                                        showIncognitoStrip = showIncognitoStrip,
                                        isCurrentScreen = currentBackStackEntry?.destination?.id == backStackEntry.destination.id,
                                        onClose = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.BookOverview}")
                                            navController.popBackStack()
                                        },
                                        onOpenBook = { bookToOpen ->
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "event=openBookFromBookOverview")
                                            openBookInReaderRoute(bookToOpen, navController)
                                        },
                                        onEditBookInfo = { updated ->
                                            val filePath = resolveBookInfoLookupPath(updated.fileInfo.pathNameWA ?: updated.fileInfo.pathName ?: "")
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookInfo}:fromOverview")
                                            navController.navigate(
                                                BookInfoRoute(
                                                    filePath = filePath,
                                                    fromReader = false,
                                                    bookId = updated.id
                                                )
                                            )
                                        },
                                        onShowReadingHistory = { book ->
                                            val bookId = book.id ?: return@BookOverviewScreen
                                            viewModel.showReadingHistory(bookId)
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.History}:fromBookOverview")
                                            navController.navigate(LibraryRoutes.History)
                                        },
                                        onShowBookmarks = { book ->
                                            val bookId = book.id ?: return@BookOverviewScreen
                                            libraryViewModel.requestLibraryRefresh()
                                            navController.navigate("bookmarks/$bookId")
                                        },
                                        onOpenChapter = { bookToOpen, chapter ->
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "event=openChapterFromBookOverview")
                                            openBookInReaderRoute(bookToOpen, navController, chapter = chapter)
                                        },
                                        onBookDecrypted = {
                                            libraryViewModel.requestLibraryRefresh()
                                        },
                                        onDeleteBook = { bookToDelete, isEverywhere ->
                                            libraryViewModel.deleteBooks(listOf(bookToDelete), saveBookInfo = false, isEverywhere = isEverywhere) { result ->
                                                if (result.infoDeleteFailed.isNotEmpty()) {
                                                    val dialog = MessageDialog(
                                                        R.string.error,
                                                        R.string.failed_to_delete_info_about_following_files_
                                                    )
                                                    dialog.setButton(MessageDialog.StandardButtons.Ok)
                                                    dialog.showDialog(this@LibraryActivity)
                                                }
                                                if (result.deletedCount > 0) {
                                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.BookOverview}:afterDelete")
                                                    navController.popBackStack()
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        composable<MissingBookRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<MissingBookRoute>()
                            // The library is loaded again when books were added, and this one may be among them
                            var searches by remember { mutableIntStateOf(0) }
                            val found by produceState<Pair<BookInfo, Boolean>?>(initialValue = null, route, libraryBooks, searches) {
                                value = withContext(Dispatchers.IO) {
                                    val book = route.bookId?.let { id ->
                                        mDBServiceAccessor.awaitFindBooks(BookInfo().apply { this.id = id }).firstOrNull()
                                    } ?: mDBServiceAccessor.awaitFindBooksByPathName(route.filePath).firstOrNull() ?: BookInfo(route.filePath)
                                    book to book.isBookFileExists(this@LibraryActivity)
                                }
                            }
                            // Behind this page there may be the one about the book that has just been given up
                            fun leaveBook() {
                                navController.popBackStack()
                                if (navController.currentDestination?.hasRoute<BookOverviewRoute>() == true) navController.popBackStack()
                            }
                            Surface(modifier = Modifier.fillMaxSize()) {
                                val (book, isFound) = found ?: return@Surface
                                MissingBookScreen(
                                    book = book,
                                    isFound = isFound,
                                    folderName = effectiveSettings.getProperty(PropNames.App.SYNC_DIR, "").ifEmpty { null }?.let(::folderName),
                                    libraryBooks = libraryBooks,
                                    bookCoverManager = mBookCoverManager,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onBack = { navController.popBackStack() },
                                    onOpenBook = {
                                        navController.popBackStack()
                                        openBookInReaderRoute(book, navController)
                                    },
                                    onSearchFolder = {
                                        val isDone = settingsViewModel.searchSyncFolder()
                                        libraryViewModel.requestLibraryRefresh()
                                        searches++
                                        isDone
                                    },
                                    onAddFile = { navController.navigate(ROUTE_IMPORT) },
                                    onForgetBook = {
                                        libraryViewModel.deleteBooks(listOf(book), saveBookInfo = false) { result ->
                                            if (result.deletedCount > 0) leaveBook()
                                            else mActivityControl.showToast(R.string.missing_book_not_moved)
                                        }
                                    },
                                    onUseBook = { target ->
                                        libraryViewModel.portMissingBookData(book, target) { isMoved ->
                                            if (isMoved) {
                                                leaveBook()
                                                navController.navigate(BookOverviewRoute(filePath = target.fileInfo.pathNameWA.orEmpty(), bookId = target.id))
                                            } else {
                                                mActivityControl.showToast(R.string.missing_book_not_moved)
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        composable<SeriesOverviewRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<SeriesOverviewRoute>()
                            // It can be renamed on its page
                            var currentName by rememberSaveable { mutableStateOf(route.seriesName) }
                            var action by rememberSaveable { mutableStateOf<SeriesAction?>(null) }
                            val seriesIcons by libraryViewModel.seriesIcons.collectAsState()
                            val loadedSeriesBooks by produceState<List<BookInfo>?>(initialValue = null, currentName, route.firstBookId) {
                                value = withContext(Dispatchers.IO) {
                                    val firstBook = route.firstBookId?.takeIf { it > 0L }?.let { bookId ->
                                        mDBServiceAccessor.awaitFindBooks(BookInfo().apply { id = bookId }).firstOrNull()
                                    }
                                    val seriesName = normalizeSeriesName(currentName.ifEmpty { firstBook?.series.orEmpty() })
                                    if (seriesName.isEmpty()) {
                                        emptyList()
                                    } else {
                                        val allBooks = mDBServiceAccessor.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
                                        groupBooksBySeries(allBooks)[seriesName].orEmpty()
                                    }
                                }
                            }
                            SeriesActionDialogs(
                                action = action,
                                seriesName = currentName,
                                viewModel = libraryViewModel,
                                bookCoverManager = mBookCoverManager,
                                onDeleteBooks = { books, isEverywhere -> deleteBooks(libraryViewModel, books, isEverywhere) },
                                onDismiss = { action = null },
                                onDone = { newName ->
                                    action = null
                                    when {
                                        newName != null -> currentName = newName
                                        // It takes a moment, and the user may have left the page already
                                        navController.currentBackStackEntry?.id == backStackEntry.id -> navController.popBackStack()
                                    }
                                }
                            )
                            SeriesOverviewScreen(
                                seriesName = currentName,
                                seriesBooks = loadedSeriesBooks,
                                icon = seriesIcons[currentName],
                                bookCoverManager = mBookCoverManager,
                                showIncognitoStrip = showIncognitoStrip,
                                onBack = { navController.popBackStack() },
                                onAction = { action = it },
                                onOpenBook = { book ->
                                    if (book.isGhostBook(this@LibraryActivity)) {
                                        libraryViewModel.showMissingBook(book)
                                    } else {
                                        openBookInReaderRoute(book, navController)
                                    }
                                },
                                onOpenBookInfo = { book ->
                                    val filePath = resolveBookInfoLookupPath(book.fileInfo.pathNameWA ?: book.fileInfo.pathName ?: "")
                                    navController.navigate(BookOverviewRoute(filePath = filePath, bookId = book.id))
                                }
                            )
                        }

                        composable<BookInfoRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<BookInfoRoute>()
                            // It saves the whole book as it was when the screen was opened
                            DisposableEffect(route.filePath) {
                                val hold = DeviceSync.hold(normalizeReaderRoutePath(route.filePath))
                                onDispose { DeviceSync.releaseWhenSaved(this@LibraryActivity, hold) }
                            }
                            val loadedBookInfo by produceState<BookInfo?>(initialValue = null, route.filePath, route.bookId) {
                                value = withContext(Dispatchers.IO) {
                                    val lookupPath = resolveBookInfoLookupPath(route.filePath)
                                    log.info("BookInfo lookup: bookId=${route.bookId}, lookupPath=$lookupPath")
                                    val exact = route.bookId?.takeIf { it > 0L }?.let { bookId ->
                                        mDBServiceAccessor.awaitFindBooks(BookInfo().apply { id = bookId }).firstOrNull()
                                    }
                                    exact ?: mDBServiceAccessor.awaitFindBooksByPathName(lookupPath).firstOrNull() ?: BookInfo(lookupPath)
                                }
                            }

                            if (loadedBookInfo == null) {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        Text(text = "Loading...")
                                    }
                                }
                            } else {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    BookInfoScreen(
                                        initialBookInfo = loadedBookInfo!!,
                                        bookCoverManager = mBookCoverManager,
                                        availableAuthors = allAuthors,
                                        showIncognitoStrip = showIncognitoStrip,
                                        isCurrentScreen = currentBackStackEntry?.destination?.id == backStackEntry.destination.id,
                                        onClose = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.BookInfo}")
                                            navController.popBackStack()
                                        },
                                        onInfoChanged = { updated ->
                                            EditedPositions.remember(this@LibraryActivity, loadedBookInfo, updated)
                                            mRouteReaderView?.applyEditedBookInfo(updated, loadedBookInfo)
                                            mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                                                override fun run(binder: DBServiceBinder) {
                                                    binder.saveBookInfo(updated, object : DBService.BooleanResultCallback {
                                                        override fun onResult(result: Boolean) {
                                                            if (result) {
                                                                libraryViewModel.requestLibraryRefresh()
                                                                libraryViewModel.loadHomeDashboard()
                                                                libraryViewModel.loadCurrentBook()
                                                            }
                                                        }
                                                    })
                                                }
                                            })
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
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.History}")
                                        navController.popBackStack()
                                        viewModel.hideReadingHistory()
                                    }
                                )
                            }
                        }

                        composable<AudiobooksRoute> {
                            if (audiobooksEnabled == "0") {
                                navController.popBackStack()
                            } else {
                                AudiobooksScreen(
                                    onOpenAudiobook = { bookId -> navController.navigate(AudiobookOverviewRoute(bookId)) },
                                    onOpenPlayer = { bookId -> navController.navigate(AudioPlayerRoute(bookId)) }
                                )
                            }
                        }

                        composable<AudiobookOverviewRoute> { backStackEntry ->
                            if (audiobooksEnabled == "0") {
                                navController.popBackStack()
                                return@composable
                            }
                            val route = backStackEntry.toRoute<AudiobookOverviewRoute>()
                            Surface(modifier = Modifier.fillMaxSize()) {
                                AudiobookScreen(
                                    bookId = route.bookId,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onBack = { navController.popBackStack() },
                                    onOpenPlayer = { navController.navigate(AudioPlayerRoute(route.bookId)) { launchSingleTop = true } },
                                    onEdit = { navController.navigate(AudiobookInfoRoute(route.bookId)) },
                                    onOrderChapters = { navController.navigate(AudiobookChapterOrderRoute(route.bookId)) }
                                )
                            }
                        }

                        composable<AudiobookInfoRoute> { backStackEntry ->
                            if (audiobooksEnabled == "0") {
                                navController.popBackStack()
                                return@composable
                            }
                            val route = backStackEntry.toRoute<AudiobookInfoRoute>()
                            Surface(modifier = Modifier.fillMaxSize()) {
                                AudiobookEditScreen(route.bookId, showIncognitoStrip, onBack = { navController.popBackStack() })
                            }
                        }

                        composable<AudiobookChapterOrderRoute> { backStackEntry ->
                            if (audiobooksEnabled == "0") {
                                navController.popBackStack()
                                return@composable
                            }
                            val route = backStackEntry.toRoute<AudiobookChapterOrderRoute>()
                            Surface(modifier = Modifier.fillMaxSize()) {
                                ChapterOrderScreen(route.bookId, showIncognitoStrip, onBack = { navController.popBackStack() })
                            }
                        }

                        composable<AudioPlayerRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<AudioPlayerRoute>()
                            Surface(modifier = Modifier.fillMaxSize()) {
                                AudioPlayerScreen(route.bookId, showIncognitoStrip, onBack = { navController.popBackStack() })
                            }
                        }

                        // Pages of the settings, for a way there without the others
                        fun leaveSettingsPage() {
                            mSettingsManager?.reloadSettings(true)
                            viewModel.getSettingsManager().reloadSettings(true)
                            navController.popBackStack()
                        }
                        composable(ROUTE_HOME_SETTINGS) {
                            BackHandler(onBack = ::leaveSettingsPage)
                            Surface(modifier = Modifier.fillMaxSize()) {
                                HomeSettings(settingsViewModel, showIncognitoStrip, onBack = ::leaveSettingsPage)
                            }
                        }
                        composable(ROUTE_DEVICES) {
                            BackHandler(onBack = ::leaveSettingsPage)
                            Surface(modifier = Modifier.fillMaxSize()) {
                                DeviceSyncSettings(
                                    settingsViewModel, showIncognitoStrip,
                                    onShowQuestions = { navController.navigate(ROUTE_SYNC_QUESTIONS) },
                                    onConnect = { navController.navigate(ROUTE_CONNECT_DEVICE) },
                                    onBack = ::leaveSettingsPage
                                )
                            }
                        }
                        composable(ROUTE_CONNECT_DEVICE) {
                            ConnectDeviceScreen(showIncognitoStrip = showIncognitoStrip, onBack = { navController.popBackStack() })
                        }
                        composable(ROUTE_SYNC_QUESTIONS) {
                            SyncQuestionsScreen(showIncognitoStrip = showIncognitoStrip, onBack = { navController.popBackStack() })
                        }

                        composable("bookmarks") {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                BookmarksScreen(
                                    viewModel = libraryViewModel,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onBack = { navController.popBackStack() },
                                    onOpenBookmark = { entry ->
                                        openBookInReaderRoute(entry.bookInfo, navController, entry.bookmark)
                                    }
                                )
                            }
                        }

                        composable("bookmarks/{bookId}") { backStackEntry ->
                            val bookId = backStackEntry.arguments?.getString("bookId")?.toLongOrNull()
                            Surface(modifier = Modifier.fillMaxSize()) {
                                BookmarksScreen(
                                    viewModel = libraryViewModel,
                                    bookId = bookId,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onBack = { navController.popBackStack() },
                                    onOpenBookmark = { entry ->
                                        openBookInReaderRoute(entry.bookInfo, navController, entry.bookmark)
                                    }
                                )
                            }
                        }

                        composable(LibraryRoutes.Settings) {
                            fun leaveSettings() {
                                log.debug("settings: reloading settings and popping route")
                                mSettingsManager?.reloadSettings(true)
                                viewModel.getSettingsManager().reloadSettings(true)
                                NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.Settings}")
                                if (!navController.popBackStack()) {
                                    navController.navigate(LibraryRoutes.Library) {
                                        popUpTo(LibraryRoutes.Library) { inclusive = false }
                                        launchSingleTop = true
                                    }
                                }
                            }
                            // The way back of the system has to apply the settings too. The screen goes back between its
                            // own pages by itself
                            BackHandler(onBack = ::leaveSettings)
                            Surface(modifier = Modifier.fillMaxSize()) {
                                SettingsScreen(
                                    viewModel = settingsViewModel,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onBack = ::leaveSettings
                                )
                            }
                        }

                        composable(LibraryRoutes.About) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                AboutScreen(
                                    version = BuildConfig.VERSION_NAME,
                                    showIncognitoStrip = showIncognitoStrip,
                                    onNavigateBack = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.About}")
                                        if (!navController.popBackStack()) {
                                            navController.navigate(LibraryRoutes.Library) {
                                                popUpTo(LibraryRoutes.Library) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                    onReplayIntro = ::replayFirstStart,
                                    onOpenOpenSourceLicenses = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.OpenSourceLicenses}")
                                        navController.navigate(LibraryRoutes.OpenSourceLicenses)
                                    }
                                )
                            }
                        }

                        composable(LibraryRoutes.OpenSourceLicenses) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                OpenSourceLicensesScreen(
                                    showIncognitoStrip = showIncognitoStrip,
                                    onNavigateBack = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.OpenSourceLicenses}")
                                        if (!navController.popBackStack()) {
                                            navController.navigate(LibraryRoutes.About) {
                                                popUpTo(LibraryRoutes.About) { inclusive = false }
                                                launchSingleTop = true
                                            }
                                        }
                                    },
                                    onComponentSelected = { componentId ->
                                        // Navigate to license detail screen under the same nav graph
                                        navController.navigate("${LibraryRoutes.OpenSourceLicenses}/$componentId")
                                    }
                                )
                            }
                        }

                        // Detail route for each component license
                        composable("${LibraryRoutes.OpenSourceLicenses}/{componentId}") { backStackEntry ->
                            val cid = backStackEntry.arguments?.getString("componentId") ?: ""
                            val entry = org.eu.nl.syu.yareader.ui.screens.licenses.LICENSES.firstOrNull { it.id == cid }
                            if (entry != null) {
                                LicenseDetailScreen(license = entry, onNavigateBack = { navController.popBackStack() })
                            } else {
                                // fallback: pop back
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable(ROUTE_IMPORT) {
                            ImportScreen(
                                activity = this@LibraryActivity,
                                settingsViewModel = settingsViewModel,
                                showIncognitoStrip = showIncognitoStrip,
                                onBack = { navController.popBackStack() },
                                onLibraryRefresh = { libraryViewModel.requestLibraryRefresh() }
                            )
                        }

                        composable(ROUTE_BROWSE) {
                            Surface(
                                modifier = Modifier.fillMaxSize().padding(
                                    top = if (showIncognitoStrip) 0.dp else 0.dp
                                )
                            ) {
                                FolderViewScreen(showIncognitoStrip = showIncognitoStrip, onBack = { navController.popBackStack() })
                            }
                        }

                        composable(LibraryRoutes.Onboarding) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                OnboardingScreen(
                                    viewModel = settingsViewModel,
                                    isCovered = { mStartupOpening != null },
                                    onComplete = {
                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "onboardingComplete")
                                        mSettingsManager?.reloadSettings(true)
                                        viewModel.getSettingsManager().reloadSettings(true)
                                        navController.popBackStack()
                                    },
//                                    onBack = {
//                                        NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.Onboarding}")
//                                        mSettingsManager?.reloadSettings(true)
//                                        viewModel.getSettingsManager().reloadSettings(true)
//                                        navController.popBackStack()
//                                    },
                                    onRequestAllFilesAccess = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            try {
                                                startActivity(
                                                    Intent(
                                                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                        Uri.parse("package:$packageName")
                                                    )
                                                )
                                            } catch (_: ActivityNotFoundException) {
                                                startActivity(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        composable(LibraryRoutes.Debug) {
                            Surface(modifier = Modifier.fillMaxSize()) {
                                DebugHomeScreen(
                                    showIncognitoStrip = showIncognitoStrip,
                                    onNavigateToNavigation = {
                                        navController.navigate(LibraryRoutes.DebugNavigation)
                                    },
                                    onNavigateToProgress = {
                                        navController.navigate(LibraryRoutes.DebugProgress)
                                    },
                                    onNavigateToStartup = {
                                        navController.navigate(ROUTE_DEBUG_STARTUP)
                                    },
                                    onNavigateToOnboarding = {
                                        navController.navigate(LibraryRoutes.Onboarding)
                                    },
                                    onNavigateToBook = {
                                        navController.navigate(LibraryRoutes.DebugBook)
                                    }
                                )
                            }
                        }

                        composable(LibraryRoutes.DebugNavigation) {
                            NavigationDebugScreen(
                                launchSource = navContextViewModel.launchSource.name,
                                returnTarget = navContextViewModel.returnTarget.name,
                                readerSessionId = navContextViewModel.readerSessionId,
                                showIncognitoStrip = showIncognitoStrip,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable(LibraryRoutes.DebugProgress) {
                            ProgressDebugScreen(
                                showIncognitoStrip = showIncognitoStrip,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable(ROUTE_DEBUG_STARTUP) {
                            StartupDebugScreen(
                                startupViewModel = startupViewModel,
                                showIncognitoStrip = showIncognitoStrip,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable(LibraryRoutes.DebugBook) {
                            DebugBookInfoScreen(
                                showIncognitoStrip = showIncognitoStrip,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }

                        composable<ReaderRoute> { backStackEntry ->
                            val route = backStackEntry.toRoute<ReaderRoute>()
                            // After a rotation or a restore this screen is back before anything else knows which
                            // book it shows. Only once: when the reader is closed it has no book any more.
                            remember(route) {
                                if (mReaderRouteState.value == null) {
                                    mReaderRouteState.value = route
                                    mRouteReaderRestoreStartPos = restoredReaderStartPos
                                }
                                restoredReaderStartPos = null
                                route
                            }
                            // Sync Activity-level state with navigation arguments
                            LaunchedEffect(route.filePath, route.pageNo) {
                                if (mReaderRouteState.value?.filePath != route.filePath ||
                                    mReaderRouteState.value?.pageNo != route.pageNo
                                ) {
                                    mReaderRouteState.value = route
                                }
                            }
                            val currentRoute = readerRouteState
                            if (currentRoute == null) {
                                if (resolvingLastBook) {
                                    ReaderLoadingScreen(
                                        state = readerViewModel.bookLoadingState.value.takeIf { it.visible }
                                            ?: ReaderViewModel.ReaderLoadingUiState(
                                                visible = true,
                                                phase = ReaderViewModel.ReaderLoadingPhase.ResolvingSource,
                                                progress = 0,
                                                indeterminate = true,
                                                filePath = restoredReaderPathRaw.orEmpty()
                                            ),
                                        look = readerViewModel.loadingBookLook.value
                                    )
                                } else {
                                    LaunchedEffect(Unit) {
                                        // It is on its way out, and something else may be open already
                                        if (navController.currentDestination?.hasRoute<ReaderRoute>() != true) return@LaunchedEffect
                                        navController.navigate(LibraryRoutes.Library) {
                                            popUpTo(LibraryRoutes.Library) { inclusive = false }
                                            launchSingleTop = true
                                        }
                                    }
                                }
                            } else if (!mEngineReady) {
                                // After a rotation or a restore this route is back before the engine is.
                                ReaderLoadingScreen(
                                    state = ReaderViewModel.ReaderLoadingUiState(
                                        visible = true,
                                        phase = ReaderViewModel.ReaderLoadingPhase.ResolvingSource,
                                        progress = 0,
                                        indeterminate = true,
                                        filePath = currentRoute.filePath
                                    ),
                                    look = readerViewModel.loadingBookLook.value
                                )
                            } else {
                                Surface(modifier = Modifier.fillMaxSize()) {
                                    ReaderScreen(
                                        route = currentRoute,
                                        navController = navController,
                                        readerViewModel = readerViewModel,
                                        isFullscreen = composeFullscreen,
                                        isBackHandlerEnabled = currentBackStackEntry?.destination?.hasRoute<ReaderRoute>() == true,
                                        searchDbServiceAccessor = mDBServiceAccessor,
                                        searchDocView = mRouteReaderView?.engineDocument,
                                        searchBookInfo = readerViewModel.searchBookInfo.value,
                                        incognitoMode = incognitoMode,
                                        onArrivalAnswer = ::answerArrival,
                                        onSearchResultClick = { item ->
                                            mRouteReaderView?.selectSearchResult(item)
                                        },
                                        onBookmarkOpen = { bookmark ->
                                            mRouteReaderView?.openBookmark(bookmark)
                                        },
                                        onBookmarkEdit = { bookmark ->
                                            readerViewModel.bookmarkEditRequest.value = ReaderViewModel.BookmarkEditRequest(
                                                bookmark = Bookmark(bookmark),
                                                isNew = false,
                                                actionsListener = object : BookmarkEditActionsListener {
                                                    override fun onAddBookmark(bookmark: Bookmark) {
                                                        val mutable = readerViewModel.readerBookmarks.value.map { Bookmark(it) }.toMutableList()
                                                        val idx = mutable.indexOfFirst { it.equalUniqueKey(bookmark) }
                                                        if (idx >= 0) {
                                                            mutable[idx] = Bookmark(bookmark)
                                                        } else {
                                                            mutable.add(Bookmark(bookmark))
                                                        }
                                                        readerViewModel.readerBookmarks.value = mutable
                                                        mRouteReaderView?.replaceUserBookmarks(mutable)
                                                    }

                                                    override fun onRemoveBookmark(bookmark: Bookmark) {
                                                        val mutable = readerViewModel.readerBookmarks.value
                                                            .filterNot { it.equalUniqueKey(bookmark) }
                                                            .map { Bookmark(it) }
                                                        readerViewModel.readerBookmarks.value = mutable
                                                        mRouteReaderView?.replaceUserBookmarks(mutable)
                                                    }
                                                }
                                            )
                                            readerViewModel.bookmarkEditOpenRequestToken.value += 1
                                        },
                                        onBookmarkDelete = { bookmark ->
                                            val mutable = readerViewModel.readerBookmarks.value
                                                .filterNot { it.equalUniqueKey(bookmark) }
                                                .map { Bookmark(it) }
                                            readerViewModel.readerBookmarks.value = mutable
                                            mRouteReaderView?.replaceUserBookmarks(mutable)
                                        },
                                        onBookmarkEditClose = {
                                            readerViewModel.bookmarkEditRequest.value = null
                                        },
                                        onBookmarkEditSave = { updatedBookmark ->
                                            readerViewModel.bookmarkEditRequest.value?.actionsListener?.onAddBookmark(updatedBookmark)
                                            readerViewModel.bookmarkEditRequest.value = null
                                        },
                                        onBookmarkEditDelete = { updatedBookmark ->
                                            readerViewModel.bookmarkEditRequest.value?.actionsListener?.onRemoveBookmark(updatedBookmark)
                                            readerViewModel.bookmarkEditRequest.value = null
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
                                            readerViewModel.searchBookInfo.value = BookInfo(currentRoute.filePath)
                                            readerViewModel.searchOpenRequestToken.value += 1
                                        },
                                        onOpenBookInfo = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.BOOK_INFO)
                                        },
                                        onOpenBookmarks = {
                                            readerViewModel.readerBookmarks.value = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                            readerViewModel.bookmarksOpenRequestToken.value += 1
                                        },
                                        onOpenRecentBooks = {
                                            navController.navigate(LibraryRoutes.History)
                                        },
                                        onOpenLibrary = {
                                            closeReaderRoute(navController, openLibraryFallback = true)
                                        },
                                        onOpenExit = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "route=ExitApp:fromReaderRoute")
                                            NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.ExitApp)
                                        },
                                        onNewBookmark = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.NEW_BOOKMARK_PAGE)
                                            readerViewModel.readerBookmarks.value = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                        },
                                        onTtsPlay = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.TTS_PLAY)
                                        },
                                        onTtsPlayPause = {
                                            mRouteReaderView?.ttsPlayPauseFromUi()
                                        },
                                        onShowGoPanel = {
                                            readerViewModel.goOpenRequestToken.value += 1
                                        },
                                        onStyle = {
                                            readerViewModel.styleOpenRequestToken.value += 1
                                        },
                                        onStartSelection = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.START_SELECTION)
                                        },
                                        onToggleFullscreen = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.TOGGLE_FULLSCREEN)
                                        },
                                        onOpenBook = {
                                            mRouteReaderView?.dispatchReaderAction(ReaderActionRegistry.OPEN_BOOK)
                                        },
                                        onBookmarkGoBack = {
                                            mRouteReaderView?.goBackFromBookmark()
                                        },
                                        pageColor = Color(
                                            effectiveSettings.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF) or 0xFF000000.toInt()
                                        ),
                                        inkColor = Color(
                                            effectiveSettings.getColor(PropNames.Engine.PROP_FONT_COLOR, 0) or 0xFF000000.toInt()
                                        ),
                                        // The engine shows it unless it is told not to
                                        statusBar = StatusBarLayout.from(effectiveSettings::getProperty).takeIf {
                                            effectiveSettings.getInt(PropNames.Engine.PROP_STATUS_LINE, 1) != 0
                                        },
                                        onRequestTocSnapshot = {
                                            val tocRoot = mRouteReaderView?.getTocSnapshot() ?: return@ReaderScreen null
                                            Pair(flattenTocItems(tocRoot), mRouteReaderView?.currentPageNumber() ?: -1)
                                        },
                                        onLoadChapters = {
                                            val readerView = mRouteReaderView
                                            BackgroundThread.await { readerView?.engineDocument?.getTOC() }?.let(::flattenTocItems).orEmpty()
                                        },
                                        onLoadPosition = {
                                            val engine = mRouteReaderView?.engineDocument
                                            BackgroundThread.await { engine?.getPositionProps(null) }?.let { Pair(it.pageNo + 1, it.pageCount) }
                                        },
                                        onRequestGoState = {
                                            val readerView = mRouteReaderView ?: return@ReaderScreen null
                                            Pair(readerView.currentPageNumber(), readerView.pageCount())
                                        },
                                        onRequestTtsState = {
                                            mRouteReaderView?.ttsState()
                                        },
                                        onRequestStyleSnapshot = {
                                            mRouteReaderView?.stylePanelSnapshot()
                                        },
                                        onRequestTapZoneActionNames = {
                                            mRouteReaderView?.getTapZoneActionNames() ?: emptyList()
                                        },
                                        onPauseReadingTimer = {
                                            mRouteReaderView?.pauseReadingTimer()
                                        },
                                        onResumeReadingTimer = {
                                            if (!incognitoMode) {
                                                mRouteReaderView?.resumeReadingTimer()
                                            }
                                        },
                                        onSelectTocPage = { page ->
                                            mRouteReaderView?.jumpToPage(page)
                                        },
                                        onGoPrevChapter = {
                                            mRouteReaderView?.goToPreviousChapter()
                                        },
                                        onGoNextChapter = {
                                            mRouteReaderView?.goToNextChapter()
                                        },
                                        onGoPrevPage = {
                                            mRouteReaderView?.goToPreviousPage()
                                        },
                                        onGoNextPage = {
                                            mRouteReaderView?.goToNextPage()
                                        },
                                        onGoToPage = { page ->
                                            mRouteReaderView?.jumpToPage(page)
                                        },
                                        onTtsPrev = {
                                            mRouteReaderView?.ttsPreviousSentence()
                                        },
                                        onTtsNext = {
                                            mRouteReaderView?.ttsNextSentence()
                                        },
                                        onTtsSetVolume = { volume ->
                                            mRouteReaderView?.ttsSetVolume(volume)
                                        },
                                        onTtsSetSpeechRate = { speechRate ->
                                            mRouteReaderView?.ttsSetSpeechRate(speechRate)
                                        },
                                        onTtsOpenOptions = {
                                            mRouteReaderView?.openTtsOptions()
                                        },
                                        onTtsStopAndClose = {
                                            mRouteReaderView?.ttsStopAndClose()
                                        },
                                        onSelectionCopyToClipboard = {
                                            readerViewModel.selectionCallbacks.value?.onCopyToClipboard?.invoke()
                                        },
                                        onSelectionShare = {
                                            readerViewModel.selectionCallbacks.value?.onShare?.invoke()
                                        },
                                        onSelectionNewBookmark = {
                                            readerViewModel.selectionCallbacks.value?.onNewBookmark?.invoke()
                                        },
                                        onSelectionDefine = {
                                            readerViewModel.selectionCallbacks.value?.onDefine?.invoke()
                                        },
                                        onSelectionOpenDefinitionHistory = {
                                            readerViewModel.selectionCallbacks.value?.onOpenDefinitionHistory?.invoke()
                                        },
                                        onSelectionOpenDictionary = {
                                            readerViewModel.selectionCallbacks.value?.onOpenDictionary?.invoke()
                                        },
                                        onOpenDefinitionQuery = { query ->
                                            mActivityControl.openDefinitionLookup(query)
                                        },
                                        onSelectionStickToWordBoundary = { value ->
                                            readerViewModel.selectionCallbacks.value?.onStickToWordBoundary?.invoke(value)
                                        },
                                        onSelectionClose = {
                                            readerViewModel.selectionCallbacks.value?.onClose?.invoke()
                                        },
                                        onSelectionExtensionAction = { button ->
                                            readerViewModel.selectionCallbacks.value?.getText?.invoke()?.takeIf { it.isNotEmpty() }?.let { text ->
                                                button.run(this@LibraryActivity, text = text, book = mRouteReaderView?.getBookInfoAtCurrentPage())
                                            }
                                        },
                                        onExtensionAction = { button ->
                                            button.run(this@LibraryActivity, book = mRouteReaderView?.getBookInfoAtCurrentPage())
                                        },
                                        onSaveAllImages = {
                                            val readerView = mRouteReaderView ?: return@ReaderScreen
                                            val bookInfo = readerView.getBookInfo()
                                            val bookTitle = bookInfo?.title
                                            val bookId = bookInfo?.id
                                            val subfolder = ImageExporter.bookSubfolderName(bookTitle, bookId)
                                            val appPrefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
                                            val syncDirUriString = appPrefs.getString(PropNames.App.SYNC_DIR, "") ?: ""
                                            if (syncDirUriString.isEmpty()) {
                                                Toast.makeText(this@LibraryActivity, R.string.sync_dir_not_set, Toast.LENGTH_SHORT).show()
                                                return@ReaderScreen
                                            }

                                            readerViewModel.showProgress(
                                                getString(R.string.saving_images),
                                                0,
                                                isIndeterminate = true
                                            )

                                            BackgroundThread.postBackground {
                                                try {
                                                    val images = readerView.engineDocument.getDocumentImages()
                                                    if (images.isNullOrEmpty()) {
                                                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                            readerViewModel.hideProgress()
                                                            Toast.makeText(this@LibraryActivity, R.string.no_images_found, Toast.LENGTH_SHORT).show()
                                                        }
                                                        return@postBackground
                                                    }

                                                    val syncDirUri = Uri.parse(syncDirUriString)
                                                    val exporter = ImageExporter(this@LibraryActivity)
                                                    val exported = exporter.exportAllImagesToSyncDir(syncDirUri, images.toList(), subfolder)

                                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                        readerViewModel.hideProgress()
                                                        if (exported.isNotEmpty()) {
                                                            Toast.makeText(this@LibraryActivity, getString(R.string.images_saved_successfully, exported.size), Toast.LENGTH_SHORT).show()
                                                        } else {
                                                            Toast.makeText(this@LibraryActivity, R.string.failed_to_save_images, Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                } catch (e: Throwable) {
                                                    // All images are in memory at once, a big comic may not fit
                                                    if (e !is Exception && e !is OutOfMemoryError) throw e
                                                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                        readerViewModel.hideProgress()
                                                        Toast.makeText(this@LibraryActivity, R.string.failed_to_save_images, Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        },
                                        onApplyStyleProps = ::applyTextSettings,
                                        onCreateEngineView = { context ->
                                            createOrReuseReaderView(
                                                context = context,
                                                route = currentRoute,
                                                onOpenSettings = {
                                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Settings}:fromReaderRoute")
                                                    navController.navigate(LibraryRoutes.Settings)
                                                },
                                                onOpenAbout = {
                                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.About}:fromReaderRoute")
                                                    navController.navigate(LibraryRoutes.About)
                                                },
                                                onOpenSearch = { bookInfo ->
                                                    readerViewModel.searchBookInfo.value = bookInfo ?: BookInfo(currentRoute.filePath)
                                                    readerViewModel.searchOpenRequestToken.value += 1
                                                },
                                                onOpenBookInfo = { bookInfo ->
                                                    val currentPage = mRouteReaderView?.currentPageNumber() ?: 0
                                                    mReaderRouteState.value = mReaderRouteState.value?.copy(pageNo = currentPage)
                                                    val filePath = resolveBookInfoLookupPath(
                                                        bookInfo.fileInfo.pathNameWA ?: bookInfo.fileInfo.pathName ?: ""
                                                    )
                                                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.BookInfo}:fromReaderRoute")
                                                    navController.navigate(
                                                        BookInfoRoute(
                                                            filePath = filePath,
                                                            fromReader = true,
                                                            bookId = bookInfo.id
                                                        )
                                                    )
                                                },
                                                onOpenBookmarkEdit = { bookmark, isNew, actionsListener ->
                                                    readerViewModel.bookmarkEditRequest.value = ReaderViewModel.BookmarkEditRequest(
                                                        bookmark = Bookmark(bookmark),
                                                        isNew = isNew,
                                                        actionsListener = actionsListener
                                                    )
                                                    readerViewModel.bookmarkEditOpenRequestToken.value += 1
                                                },
                                                onOpenLibrary = { pageNo ->
                                                    closeReaderRoute(navController, openLibraryFallback = true)
                                                    navContextViewModel.initialize(
                                                        launchSourceRaw = navContextViewModel.launchSource.name,
                                                        returnTargetRaw = navContextViewModel.returnTarget.name,
                                                        readerSessionId = navContextViewModel.readerSessionId,
                                                        pageNo = pageNo
                                                    )
                                                },
                                                onOpenBookmarks = {
                                                    readerViewModel.readerBookmarks.value = mRouteReaderView?.getUserBookmarksSnapshot() ?: emptyList()
                                                    readerViewModel.bookmarksOpenRequestToken.value += 1
                                                }
                                            )
                                        },
                                        onDetachNativeHost = {
                                            detachReaderRouteNativeHost()
                                        },
                                        onClose = {
                                            NavigationCoordinator.traceUiEvent("LibraryActivity", "backFrom=${LibraryRoutes.Reader}")
                                            when (navContextViewModel.returnTarget) {
                                                LibraryReturnTarget.READER -> {
                                                    if (!navController.popBackStack()) {
                                                        NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.CloseCurrent)
                                                    }
                                                }

                                                LibraryReturnTarget.NONE -> {
                                                    navController.navigate(LibraryRoutes.Library) {
                                                        popUpTo(LibraryRoutes.Library) { inclusive = false }
                                                        launchSingleTop = true
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        }
                        MessageDialogHost()
                        ExtensionMessageHost()

                        // Without the animation the closed book stays until there is something to see
                        if (showStartupOverlay || !mStartupSettled.value) {
                            StartupLoadingScreen(
                                state = startupState,
                                showBook = savedInstanceState == null,
                                onRetry = {
                                    startupViewModel.reset()
                                    recreate()
                                },
                                onExitRequested = {
                                    NavigationCoordinator.navigate(
                                        this@LibraryActivity,
                                        AppNavigationEvent.ExitApp
                                    )
                                }
                            )
                        }
                    }

                }
            } }
        }
        val opening = mStartupOpening
        if (opening != null) {
            opening.play(showContent = { setContent(content = content) }, finished = ::forgetOpening)
        } else {
            setContent(content = content)
        }

        // Only after theme & language is set we can init UI
        super.onCreate(savedInstanceState)
        // Since Android 13 the system keeps the language, and it can only be reached from here on.
        // It starts this activity again if that is another one than the user has chosen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) ifaceLangTag?.let { setLanguage(it) }
        followStartupOpening(opensFile = initialRouteRaw == LibraryRoutes.Reader && !initialBookPathRaw.isNullOrEmpty())

        mFullscreen = initialFullscreen
        readerViewModel.resolvingLastBook.value = startupModeParsed == ReaderStartupMode.LAST_BOOK && !isNavigationRestored

        mRouteOpenFileSelectorResultLauncher =
            registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
                if (it.resultCode == RESULT_OK) {
                    val uri = it.data?.data
                    uri?.let { fileUri ->
                        lifecycleScope.launch {
                            val encryption = withContext(Dispatchers.IO) { detectEncryption(this@LibraryActivity, fileUri) }
                            if (encryption != null && encryption.isEncrypted) {
                                // The book that is open stays open
                                val dialog = MessageDialog(getString(R.string.encrypted_book_title), encryption.message(this@LibraryActivity))
                                dialog.setButton(MessageDialog.StandardButtons.Close)
                                dialog.showDialog(this@LibraryActivity)
                            } else {
                                loadDocumentFromUriIntoRouteReader(fileUri)
                            }
                        }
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

        // Another window can show the library while a book is open in this one
        lifecycleScope.launch {
            LibraryViewModel.seriesChanges.collect {
                val readerView = mRouteReaderView ?: return@collect
                val bookId = readerView.getBookInfo()?.id ?: return@collect
                mDBServiceAccessor.awaitFindBooks(BookInfo().apply { id = bookId }).firstOrNull()?.let(readerView::applyChangedSeries)
            }
        }

        lifecycleScope.launch {
            log.info("startup sequence begin")
            var cachePreloadJob: Job? = null
            var leasedEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
            // onDestroy() only releases mEngineObjects, so give the lease back here
            // if startup stops before it has been handed over.
            fun releaseLeaseIfNotHandedOver() {
                if (mEngineObjects == null) {
                    leasedEngineObjects?.let { ReaderEngineObjectsAccessor.releaseEngineObject(it) }
                }
                leasedEngineObjects = null
            }
            try {
                startupViewModel.update(StartupPhase.BindingDatabase, "Waiting for database service", 40)
                log.debug("startup: waiting for database service")
                val dbStartupResult = withContext(Dispatchers.IO) {
                    mDBServiceAccessor.awaitDatabaseReady(DB_STARTUP_TIMEOUT_MS)
                }

                when (dbStartupResult) {
                    DatabaseStartupResult.Ready -> Unit
                    DatabaseStartupResult.BindFailed -> {
                        startupViewModel.markFailed(
                            getString(R.string.startup_database_bind_failed),
                            getString(R.string.startup_database_bind_failed_details)
                        )
                        return@launch
                    }
                    is DatabaseStartupResult.OpenFailed -> {
                        startupViewModel.markFailed(
                            "Database can't be opened: ${dbStartupResult.error}",
                            if (dbStartupResult.error is NewerDatabaseException) {
                                getString(R.string.startup_database_newer)
                            } else {
                                getString(R.string.startup_database_unreadable, dbStartupResult.error.message.orEmpty())
                            }
                        )
                        return@launch
                    }
                    is DatabaseStartupResult.TimedOut -> {
                        startupViewModel.markFailed(
                            getString(R.string.startup_database_timeout),
                            getString(
                                R.string.startup_database_timeout_details,
                                dbStartupResult.timeoutMs / 1000
                            )
                        )
                        return@launch
                    }
                }

                cachePreloadJob = launch(Dispatchers.IO) {
                    // Only a preparation for later: do not compete with the startup and the last book
                    delay(OVERVIEW_PRELOAD_DELAY_MS)
                    runCatching { BookOverviewCache.dropOldRecords(mDBServiceAccessor) }
                }

                if (BuildConfig.ENABLE_INT_FM) {
                    startupViewModel.update(StartupPhase.ScanningStorage, "Scanning storage", 60)
                    log.debug("startup: scanning storage")
                    withContext(Dispatchers.IO) {
                        StorageEnumerator.scan(this@LibraryActivity)
                    }
                    for (entry in StorageEnumerator.storageEntries) {
                        log.verbose("storage entry: $entry")
                    }
                } else {
                    log.debug("startup: skipping storage scan (internal file manager disabled)")
                    StorageEnumerator.clear()
                }

                startupViewModel.update(StartupPhase.InitializingEngine, "Initializing rendering engine", 80)
                log.debug("startup: leasing reader engine objects")
                // Loading the native library and registering fonts is slow: keep it off the UI thread.
                withContext(Dispatchers.IO) {
                    leasedEngineObjects = ReaderEngineObjectsAccessor.leaseEngineObjects()
                }
                val bundledFonts = withContext(Dispatchers.IO) { ReaderFonts.install(applicationContext) }
                val fontDirs = StorageEnumerator.storageEntries.map { File(it.path, "fonts") } + bundledFonts
                BackgroundThread.await {
                    leasedEngineObjects?.engine?.setupEngineData(applicationContext, fontDirs)
                }
                ensureActive()
                mEngineObjects = leasedEngineObjects
                mBookCoverManager = mEngineObjects?.engine?.let {
                    BookCoverManager(this@LibraryActivity, mDBServiceAccessor, it)
                }
                mEngineReady = true
                settingsViewModel.loadFontFamilies()

                startupViewModel.update(StartupPhase.PreparingUi, "Preparing UI", 95)
                startupViewModel.markReady()
                log.info("startup sequence completed")
            } catch (e: CancellationException) {
                log.warn("startup sequence cancelled")
                cachePreloadJob?.cancel()
                releaseLeaseIfNotHandedOver()
                throw e
            } catch (e: Exception) {
                log.error("startup sequence failed", e)
                cachePreloadJob?.cancel()
                releaseLeaseIfNotHandedOver()
                startupViewModel.markFailed(e.message ?: getString(R.string.startup_unknown_error))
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
        libraryViewModel.requestLibraryRefresh()
        settingsViewModel.onAppShown()
        DeviceSync.check(this)
        DirectSync.onShown(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            applyWindowInsets()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(EXTRA_STARTUP_MODE, mStartupMode.name)
        outState.putBoolean(
            STATE_STARTUP_DONE,
            startupViewModel.uiState.value.isReady && !readerViewModel.resolvingLastBook.value
        )
        mRouteReaderLoadedPath?.let { path ->
            outState.putString(STATE_ROUTE_READER_PATH, path)
            outState.putString(EXTRA_INITIAL_ROUTE, LibraryRoutes.Reader)
            outState.putString(EXTRA_INITIAL_BOOK_PATH, path)
            val position = mRouteReaderView?.snapshotCurrentPositionStartPos(persist = true)
            outState.putString(STATE_ROUTE_READER_START_POS, position)
        }
        super.onSaveInstanceState(outState)
        DeviceSync.request(this)
    }

    override fun onDestroy() {
        log.debug("onDestroy()")
        if (isSecondStart) {
            super.onDestroy()
            return
        }
        mStartupOpening?.remove()
        mStartupOpening = null
        detachReaderRouteNativeHost()
        super.onDestroy()
        mDBServiceAccessor.unbind()
        mReaderViews.forEach { it.recycle() }
        mReaderViews.clear()
        mEngineObjects?.let { ReaderEngineObjectsAccessor.releaseEngineObject(it) }
        mEngineObjects = null
    }

    private fun createOrReuseReaderView(
        context: Context,
        route: ReaderRoute,
        onOpenSettings: () -> Unit,
        onOpenAbout: () -> Unit,
        onOpenSearch: (BookInfo?) -> Unit,
        onOpenBookInfo: (BookInfo) -> Unit,
        onOpenBookmarkEdit: (Bookmark, Boolean, BookmarkEditActionsListener) -> Unit,
        onOpenLibrary: (Int) -> Unit,
        onOpenBookmarks: (BookInfo) -> Unit
    ): ReaderView {
        val existing = mRouteReaderView
        if (existing != null) {
            (existing.parent as? ViewGroup)?.removeView(existing)
            val normalizedRoutePath = normalizeReaderRoutePath(route.filePath)
            if (mRouteReaderLoadedPath != route.filePath && mRouteReaderLoadedPath != normalizedRoutePath) {
                loadReaderRouteDocumentWhenMeasured(existing, route)
            } else if (!mRouteReaderRestoreStartPos.isNullOrEmpty()) {
                existing.restorePosition(mRouteReaderRestoreStartPos)
                mRouteReaderRestoreStartPos = null
            }
            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:engineViewReused")
            return existing
        }

        val readerView = ReaderView(context).also {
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

        mReaderViews.add(readerView)
        mRouteReaderView = readerView
        readerViewModel.readerView = readerView
        readerView.readerViewModel = readerViewModel

        mSettingsManager?.properties?.let { props ->
            readerView.updateSettings(props)
        }

        applyWindowInsets()
        loadReaderRouteDocumentWhenMeasured(readerView, route)
        NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:engineViewCreated")
        return readerView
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
            val normalizedRoutePath = normalizeReaderRoutePath(route.filePath)
            if (mRouteReaderLoadedPath != route.filePath && mRouteReaderLoadedPath != normalizedRoutePath) {
                loadReaderRouteDocumentWhenMeasured(existingReaderView, route)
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

        mReaderViews.add(readerView)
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

        loadReaderRouteDocumentWhenMeasured(readerView, route)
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

    /** [changes] made in the text settings of the reader, to all books or only to this one. */
    private fun applyTextSettings(changes: SRProperties) {
        val (forThisBook, forAll) = changes.entries.partition { it.key.toString().startsWith("app.per-doc.") }
        fun List<Map.Entry<Any, Any>>.toProperties() = SRProperties().also { props ->
            forEach { props.setProperty(it.key.toString(), it.value.toString()) }
        }
        if (forAll.isNotEmpty()) {
            // Other parts of the app may have saved something in the meantime
            mSettingsManager?.reloadSettings(false)
            mSettingsManager?.putSettings(forAll.toProperties(), true)
        }
        if (forThisBook.isNotEmpty()) mRouteReaderView?.applyStylePanelProperties(forThisBook.toProperties())
    }

    /**
     * Loads the book as soon as the reader has its size. Before that the book would be laid out for a
     * tiny page, and every page number taken from that layout is wrong.
     */
    private fun loadReaderRouteDocumentWhenMeasured(readerView: ReaderView, route: ReaderRoute) {
        readerView.doOnLayout {
            // The reader may have been closed, or asked for another book, in the meantime
            if (mRouteReaderView === readerView && mReaderRouteState.value?.filePath == route.filePath) {
                checkAndLoadReaderRouteDocument(readerView, route)
            }
        }
    }

    /** A book that doesn't come from the library, or that was open last time, has not been looked at yet. */
    private fun checkAndLoadReaderRouteDocument(readerView: ReaderView, route: ReaderRoute) {
        if (route.filePath == mReadableRoutePath) {
            loadReaderRouteDocument(readerView, route)
            return
        }
        lifecycleScope.launch {
            val path = normalizeReaderRoutePath(route.filePath)
            val encryption = withContext(Dispatchers.IO) { detectEncryption(this@LibraryActivity, path) }
            // The reader may have been closed, or asked for another book, in the meantime
            if (mRouteReaderView !== readerView || mReaderRouteState.value?.filePath != route.filePath) return@launch
            if (encryption != null && encryption.isEncrypted) {
                readerViewModel.failBookLoading(getString(R.string.encrypted_book_title), encryption = encryption)
            } else {
                loadReaderRouteDocument(readerView, route)
            }
        }
    }

    private fun loadReaderRouteDocument(readerView: ReaderView, route: ReaderRoute) {
        val restoreStartPos = mRouteReaderRestoreStartPos
        mRouteReaderRestoreStartPos = null
        val normalizedRoutePath = normalizeReaderRoutePath(route.filePath)
        holdReaderBook(normalizedRoutePath)
        val routeUri = normalizedRoutePath.toUri()
        // As the library knows it, until the book has been read
        readerViewModel.bookTitle.value = readerViewModel.bookLoadingState.value.title
        readerViewModel.updateBookLoading(
            phase = ReaderViewModel.ReaderLoadingPhase.LoadingMetadata,
            message = getString(R.string.loading),
            progress = 50,
            indeterminate = true,
            filePath = normalizedRoutePath
        )
        val streamRouteUri = if (normalizedRoutePath.startsWith("stream:/")) {
            org.eu.nl.syu.yareader.models.FileInfo(normalizedRoutePath).getReadableUri(this)
        } else {
            null
        }
        if (normalizedRoutePath.startsWith("stream:/") && streamRouteUri == null) {
            explainMissingFile(normalizedRoutePath)
            return
        }
        log.info(
            "loadReaderRouteDocument(): routePath='$normalizedRoutePath', routeUri=$routeUri, streamRouteUri=$streamRouteUri"
        )
        if (routeUri.scheme == "content" || streamRouteUri != null) {
            val contentUri = if (routeUri.scheme == "content") routeUri else streamRouteUri!!
            val streamName = contentUri.lastPathSegment?.substringAfterLast('/')
                ?: routeUri.lastPathSegment?.substringAfterLast('/')
                ?: "route_document"
            try {
                val stream = contentResolver.openInputStream(contentUri)
                if (stream != null) {
                    readerView.loadDocument(
                        stream,
                        streamName,
                        doneRunnable = {
                            mRouteReaderLoadedPath = route.filePath
                            readerView.restorePosition(restoreStartPos)
                            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:content")
                            maybeShowTapZoneOverlay(readerView)
                            readerViewModel.bookTitle.value = readerView.getBookInfo()?.title
                            finishBookLoading(readerView)
                        },
                        errorRunnable = { exception ->
                            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:content")
                            readerViewModel.failBookLoading(
                                getString(R.string.error_while_opening, normalizedRoutePath),
                                buildReaderLoadErrorDetails(exception)
                            )
                        }
                    )
                } else {
                    readerViewModel.failBookLoading(
                        getString(R.string.error_while_opening, normalizedRoutePath),
                        "No readable stream was available for the selected content URI."
                    )
                }
            } catch (_: Exception) {
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadException:content")
                log.error("loadReaderRouteDocument(): failed to open content URI for path='${normalizedRoutePath.take(120)}' uri=$streamRouteUri")
                readerViewModel.failBookLoading(
                    getString(R.string.error_while_opening, normalizedRoutePath),
                    "Failed to open the selected content URI."
                )
            }
            return
        }

        val docPath = when (routeUri.scheme) {
            "file" -> routeUri.path
            else -> normalizedRoutePath
        }
        if (docPath.isNullOrEmpty()) {
            readerViewModel.failBookLoading(
                getString(R.string.error_while_opening, normalizedRoutePath),
                "Resolved document path was empty."
            )
            return
        }

        readerView.loadDocument(
            docPath,
            doneRunnable = {
                mRouteReaderLoadedPath = normalizedRoutePath
                readerView.restorePosition(restoreStartPos)
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:file")
                maybeShowTapZoneOverlay(readerView)
                readerViewModel.updateBookLoading(
                    phase = ReaderViewModel.ReaderLoadingPhase.RenderingFirstPage,
                    message = getString(R.string.loading),
                    progress = 100,
                    indeterminate = false,
                    filePath = normalizedRoutePath
                )
                readerViewModel.bookTitle.value = readerView.getBookInfo()?.title
                finishBookLoading(readerView)
            },
            errorRunnable = { exception ->
                NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:file")
                readerViewModel.failBookLoading(
                    getString(R.string.error_while_opening, normalizedRoutePath),
                    buildReaderLoadErrorDetails(exception)
                )
            }
        )
    }

    /** The book was read here last time, but its file is gone. The library still knows it and can help. */
    private fun explainMissingFile(path: String) {
        lifecycleScope.launch {
            val book = mDBServiceAccessor.awaitFindBooksByPathName(path).firstOrNull()
            // The reader was left in the meantime
            if (mReaderRouteState.value == null) return@launch
            if (book == null) {
                readerViewModel.failBookLoading(getString(R.string.error_while_opening, path), getString(R.string.file_not_found, path.substringAfterLast('/')))
            } else {
                closeReaderRoute(openLibraryFallback = true)
                libraryViewModel.showMissingBook(book)
            }
        }
    }

    private fun buildReaderLoadErrorDetails(exception: Exception): String {
        val reason = exception.message?.takeIf { it.isNotBlank() } ?: getString(R.string.error_no_details)
        return "${exception::class.java.simpleName}: $reason"
    }

    private fun normalizeReaderRoutePath(path: String): String {
        return if (path.startsWith("/stream:/")) path.removePrefix("/") else path
    }

    private fun deleteBooks(libraryViewModel: LibraryViewModel, books: Collection<BookInfo>, isEverywhere: Boolean) {
        libraryViewModel.deleteBooks(books, saveBookInfo = false, isEverywhere = isEverywhere) { result ->
            if (result.infoDeleteFailed.isNotEmpty()) {
                val dialog = MessageDialog(R.string.error, R.string.failed_to_delete_info_about_following_files_)
                dialog.setButton(MessageDialog.StandardButtons.Ok)
                dialog.showDialog(this)
            }
        }
    }

    private fun maybeShowTapZoneOverlay(readerView: ReaderView) {
        val showOverlay = mSettingsManager?.properties?.getBool(PropNames.App.SHOW_TAP_ZONES_ON_OPEN, false) ?: false
        if (showOverlay) {
            val keepUntilTapped = mSettingsManager?.properties?.getBool(PropNames.App.TAP_ZONES_KEEP_UNTIL_TAPPED, false) ?: false
            val actionNames = readerView.getTapZoneActionNames()
            readerViewModel.showTapZoneOverlay(actionNames, keepUntilTapped)
        }
    }

    private fun detachReaderRouteNativeHost() {
        mRouteReaderView?.let {
            it.close()
            it.recycle()
            mReaderViews.remove(it)
        }
        holdReaderBook(null)
        mRouteReaderHost?.removeAllViews()
        mRouteReaderView = null
        mRouteReaderHost = null
        mRouteReaderLoadedPath = null
        mReaderRouteState.value = null
        readerViewModel.resetPanelTokens()
        applyWindowInsets()
        NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:nativeHostDisposed")
    }

    private fun closeReaderRoute(openLibraryFallback: Boolean) {
        val navController = mReaderNavController ?: run {
            NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.ExitApp)
            return
        }
        closeReaderRoute(navController, openLibraryFallback)
    }

    private fun closeReaderRoute(navController: NavController, openLibraryFallback: Boolean) {
        val shouldReturnToLibrary = openLibraryFallback ||
            mReaderRouteState.value?.returnTarget == "LIBRARY"
        val popped = navController.popBackStack()
        detachReaderRouteNativeHost()
        if (popped) return
        if (shouldReturnToLibrary) {
            navController.navigate(LibraryRoutes.Library) {
                popUpTo<ReaderRoute> { inclusive = true }
                launchSingleTop = true
            }
        } else {
            NavigationCoordinator.navigate(this@LibraryActivity, AppNavigationEvent.ExitApp)
        }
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

    private fun openRouteDefinitionLookup(text: String) {
        val query = normalizeDefinitionQuery(text)
        if (query.isNullOrEmpty()) {
            Toast.makeText(this@LibraryActivity, R.string.the_text_is_not_yet_selected, Toast.LENGTH_SHORT).show()
            return
        }

        val intent = try {
            buildDefinitionSearchIntent(query)
        } catch (_: Exception) {
            Intent(Intent.ACTION_VIEW, buildDefinitionFallbackUri(query))
        }

        try {
            startActivity(intent)
            saveDefinitionHistory(query)
        } catch (_: Exception) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, buildDefinitionFallbackUri(query)))
                saveDefinitionHistory(query)
            } catch (e: Exception) {
                Toast.makeText(
                    this@LibraryActivity,
                    getString(R.string.error_while_opening, query),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun saveDefinitionHistory(query: String) {
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.saveDefinitionHistoryItem(
                    DBService.SearchHistoryItem(Utils.timeStamp(), query)
                )
            }
        })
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
        holdReaderBook(if (uri.scheme == "content") uri.toString() else "content:$uri")
        val displayName = queryDisplayNameFromUri(uri)
        val mimeType = contentResolver.getType(uri)?.lowercase()
        val isPdf =
            (displayName?.lowercase()?.endsWith(".pdf") == true) ||
                (mimeType == "application/pdf") ||
                (uri.path?.lowercase()?.endsWith(".pdf") == true)

        if (isPdf) {
            val pdfEnabled = mEngineObjects?.engine?.isPdfSupportEnabled() ?: false
            if (!pdfEnabled) {
                Toast.makeText(
                    this,
                    R.string.unfortunately_this_file_type_is_not_supported,
                    Toast.LENGTH_LONG
                ).show()
                return
            }
            val tmpFile = copyUriToCache(uri, displayName ?: "opened_document.pdf") ?: return
            val absPath = tmpFile.absolutePath
            mRouteReaderLoadedPath = absPath
            readerView.loadDocument(
                absPath,
                doneRunnable = {
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoaded:filePickerPdf")
                    mReaderHold?.fingerprint = readerView.getBookInfo()?.fileInfo?.fingerprint
                },
                errorRunnable = { exception ->
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:filePickerPdf")
                    readerViewModel.failBookLoading(
                        getString(R.string.error_while_opening, absPath),
                        buildReaderLoadErrorDetails(exception)
                    )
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
                    mReaderHold?.fingerprint = readerView.getBookInfo()?.fileInfo?.fingerprint
                },
                errorRunnable = { exception ->
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadFailed:filePickerContent")
                    readerViewModel.failBookLoading(
                        getString(R.string.error_while_opening, uri.toString()),
                        buildReaderLoadErrorDetails(exception)
                    )
                }
            )
        } catch (_: Exception) {
            NavigationCoordinator.traceUiEvent("LibraryActivity", "readerRoute:documentLoadException:filePicker")
            readerViewModel.failBookLoading(
                getString(R.string.error_while_opening, uri.toString()),
                "Failed to open the selected file URI."
            )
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
        val locales =
            if (lang == SettingsManager.Lang.SYSTEM)
                LocaleListCompat.getEmptyLocaleList()
            else
                LocaleListCompat.create(lang.locale)
        // Compared with what is really in use, not with what was asked for last: that may have had no effect
        if (locales != AppCompatDelegate.getApplicationLocales()) {
            log.debug("setLanguage(): lang=${lang}")
            AppCompatDelegate.setApplicationLocales(locales)
        }
        if (lang != SettingsManager.activeLang) {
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

    private fun openBookInReaderRoute(
        bookInfo: BookInfo,
        navController: NavController,
        bookmark: Bookmark? = null,
        chapter: Int = -1
    ) {
        val requestPath = bookInfo.fileInfo.pathNameWA ?: bookInfo.fileInfo.pathName ?: ""
        val pdfSupportEnabled = mEngineObjects?.engine?.isPdfSupportEnabled() ?: false
        readerViewModel.beginBookLoading(
            phase = ReaderViewModel.ReaderLoadingPhase.ResolvingSource,
            message = getString(R.string.loading),
            progress = 0,
            indeterminate = true,
            filePath = requestPath,
            title = bookInfo.title,
            authors = bookInfo.authors?.joinToString(", "),
            format = bookInfo.format.name
        )

        lifecycleScope.launch {
            val preflight = withContext(Dispatchers.IO) {
                val openUri = bookInfo.fileInfo.getReadableUri(this@LibraryActivity)
                if (!bookInfo.isBookFileExists(this@LibraryActivity) || openUri == null) {
                    return@withContext BookOpenPreflightResult.Missing
                }
                if (!bookInfo.isBookFileAvailable(this@LibraryActivity)) {
                    return@withContext BookOpenPreflightResult.NoPermission
                }
                if (
                    bookInfo.fileInfo.fileName?.lowercase()?.endsWith(".pdf") == true &&
                    !pdfSupportEnabled
                ) {
                    return@withContext BookOpenPreflightResult.Unsupported
                }
                // The file may have been replaced since it was added, so it is looked at again
                if (bookInfo.encryption != BookEncryption.None) {
                    val encryption = bookInfo.detectEncryption(this@LibraryActivity)
                    val id = bookInfo.id
                    if (encryption != null && encryption != bookInfo.encryption && id != null) {
                        mDBServiceAccessor.awaitSetBookEncryption(id, encryption)
                        if (encryption.isEncrypted || bookInfo.isEncrypted) libraryViewModel.requestLibraryRefresh()
                    }
                    val current = encryption ?: bookInfo.encryption
                    if (current != null && current.isEncrypted)
                        return@withContext BookOpenPreflightResult.Encrypted(current)
                }
                BookOpenPreflightResult.Ready(openUri)
            }

            when (preflight) {
                BookOpenPreflightResult.Missing -> {
                    readerViewModel.clearBookLoading()
                    libraryViewModel.showMissingBook(bookInfo)
                }

                BookOpenPreflightResult.NoPermission -> {
                    readerViewModel.clearBookLoading()
                    val dialog = MessageDialog(R.string.error, R.string.no_read_permissions)
                    dialog.setButton(MessageDialog.StandardButtons.Ok)
                    dialog.showDialog(this@LibraryActivity)
                }

                BookOpenPreflightResult.Unsupported -> {
                    readerViewModel.clearBookLoading()
                    val dialog = MessageDialog(
                        R.string.error,
                        R.string.unfortunately_this_file_type_is_not_supported
                    )
                    dialog.setButton(MessageDialog.StandardButtons.Ok)
                    dialog.showDialog(this@LibraryActivity)
                }

                is BookOpenPreflightResult.Encrypted -> {
                    readerViewModel.clearBookLoading()
                    val dialog = MessageDialog(getString(R.string.encrypted_book_title), preflight.encryption.message(this@LibraryActivity))
                    dialog.setButton(MessageDialog.StandardButtons.Close)
                    dialog.showDialog(this@LibraryActivity)
                }

                is BookOpenPreflightResult.Ready -> {
                    playBookOpening(bookInfo)
                    val openUri = preflight.openUri
                    log.debug(
                        "openBookInReaderRoute(): returnTarget=${navContextViewModel.returnTarget}, " +
                            "readerSessionId=${navContextViewModel.readerSessionId}"
                    )
                    readerViewModel.updateBookLoading(
                        phase = ReaderViewModel.ReaderLoadingPhase.CheckingAccess,
                        message = getString(R.string.loading),
                        progress = 10,
                        indeterminate = true,
                        filePath = openUri.toString(),
                        title = bookInfo.title,
                        authors = bookInfo.authors?.joinToString(", "),
                        format = bookInfo.format.name
                    )

                    // A bookmark or a chapter says where to go; otherwise the book opens where it was left
                    readerViewModel.pendingJumpToPage.value = 0
                    mPendingChapter = if (bookmark == null) chapter else -1
                    bookmark?.let { readerViewModel.focusBookmark(it) }

                    val readerRoute = ReaderRoute(
                        filePath = openUri.toString(),
                        pageNo = 0,
                        readerSessionId = currentReaderSessionId(),
                        returnTarget = navContextViewModel.returnTarget.name,
                        startPos = bookmark?.startPos
                    )

                    readerViewModel.updateBookLoading(
                        phase = ReaderViewModel.ReaderLoadingPhase.PreparingEngine,
                        message = getString(R.string.loading),
                        progress = 35,
                        indeterminate = true,
                        filePath = openUri.toString(),
                        title = bookInfo.title,
                        authors = bookInfo.authors?.joinToString(", "),
                        format = bookInfo.format.name
                    )

                    mReadableRoutePath = readerRoute.filePath
                    mReaderRouteState.value = readerRoute
                    mRouteReaderRestoreStartPos = bookmark?.startPos
                    applyWindowInsets()
                    // As the library knows it: the address of the file can't be found again by the home screen
                    setCurrentBook(bookInfo.fileInfo.pathNameWA ?: openUri.toString())
                    NavigationCoordinator.traceUiEvent("LibraryActivity", "route=${LibraryRoutes.Reader}")
                    navController.navigate(readerRoute)
                }
            }
        }
    }

    private fun currentReaderSessionId(): String {
        navContextViewModel.readerSessionId?.takeIf { it.isNotBlank() }?.let { return it }
        mFallbackReaderSessionId?.takeIf { it.isNotBlank() }?.let { return it }
        val generated = UUID.randomUUID().toString()
        mFallbackReaderSessionId = generated
        return generated
    }

    private fun resolveBookInfoLookupPath(rawPath: String): String {
        if (rawPath.startsWith("stream:/")) {
            return org.eu.nl.syu.yareader.models.FileInfo(rawPath).getReadableUri(this)?.toString() ?: rawPath
        }
        val uri = rawPath.toUri()
        return when (uri.scheme) {
            "file" -> uri.path ?: rawPath
            else -> rawPath
        }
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
        const val ROUTE_IMPORT = "import"
        const val ROUTE_SYNC_QUESTIONS = "syncQuestions"
        const val ROUTE_CONNECT_DEVICE = "connectDevice"
        const val ROUTE_HOME_SETTINGS = "homeSettings"
        const val ROUTE_DEVICES = "devices"
        const val ROUTE_BROWSE = "browse"
        const val ROUTE_BOOK_INFO = "bookInfo"
        const val ROUTE_HISTORY = "history"
        const val ROUTE_SEARCH = "search"
        const val ROUTE_READER = "reader"
        const val ROUTE_DEBUG_STARTUP = "debug/startup"
        private const val OVERVIEW_PRELOAD_DELAY_MS = 5000L
        private const val DB_STARTUP_TIMEOUT_MS = 15_000L
        private const val PAGE_DRAWN_TIMEOUT_MS = 1_500L

        /** Longer than the opening animation, so most books are open by then. */
        private const val SLOW_BOOK_MS = 2_500L
        private const val COVER_TIMEOUT_MS = 250L
        private const val LOADING_BEGINS_MS = 5_000L
        private const val REPLAY_COVERS_MS = 600L
        private const val STATE_STARTUP_DONE = "startupDone"
        private const val STATE_ROUTE_READER_PATH = "routeReaderPath"
        private const val STATE_ROUTE_READER_START_POS = "routeReaderStartPos"
        const val TABS_COUNT = 4
        private val log = SRLog.create("library")
    }

    private fun resolveStartDestination(initialRouteRaw: String?): String {
        // Reader and BookInfo use type-safe routes, so they can't be start destinations.
        // Library is always the start destination; Reader/BookInfo are navigated to in LaunchedEffect.
        val resolved = when (initialRouteRaw) {
            LibraryRoutes.Settings -> LibraryRoutes.Settings
            LibraryRoutes.About -> LibraryRoutes.About
            LibraryRoutes.History -> LibraryRoutes.History
            else -> LibraryRoutes.Library
        }
        // Show onboarding on fresh install when opening the library normally
        if (resolved == LibraryRoutes.Library) {
            val onboardingComplete = mSettingsManager?.properties?.getBool(PropNames.App.ONBOARDING_COMPLETE, false) ?: false
            if (!onboardingComplete) {
                return LibraryRoutes.Onboarding
            }
        }
        return resolved
    }

    /**
     * While the system bars slide in or out, Compose takes no new insets until it hears that the animation has
     * ended. Android 11 doesn't always say so, for example when the bars are wanted back while they still hide:
     * the bars then cover the top and the bottom of the library. Without the animation it takes every new value.
     */
    private fun keepInsetAnimationsFromCompose() {
        if (Build.VERSION.SDK_INT != Build.VERSION_CODES.R) return
        val callback = object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
            override fun onProgress(insets: WindowInsetsCompat, runningAnimations: List<WindowInsetsAnimationCompat>) = insets
        }
        ViewCompat.setWindowInsetsAnimationCallback(findViewById(android.R.id.content), callback)
    }

    private fun applyWindowInsets() {
        val ctrl = WindowCompat.getInsetsController(window, window.decorView)
        val types = WindowInsetsCompat.Type.systemBars()
        val shouldHideSystemBars = mFullscreen && (mRouteReaderView != null || mReaderRouteState.value != null)
        log.verbose(
            "applyWindowInsets(): fullscreen=$mFullscreen routeReaderView=${mRouteReaderView != null} " +
                "readerRouteState=${mReaderRouteState.value != null} hide=$shouldHideSystemBars"
        )
        if (shouldHideSystemBars) {
            ctrl.hide(types)
            ctrl.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            ctrl.show(types)
            ctrl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
    }

    private fun forgetOpening() {
        mStartupOpening = null
    }

    private fun readerPaperColor(): Int =
        (mSettingsManager?.properties?.getColor(PropNames.Engine.PROP_BACKGROUND_COLOR, 0xFFFFFF) ?: 0xFFFFFF) or 0xFF000000.toInt()

    private fun readerInkColor(): Int =
        (mSettingsManager?.properties?.getColor(PropNames.Engine.PROP_FONT_COLOR, 0) ?: 0) or 0xFF000000.toInt()

    /**
     * Turns the pages of the opening book as the app gets ready, and lets it go once the library
     * or the last book is on display behind it.
     *
     * @param opensFile the app was started with a book from another app.
     */
    private fun followStartupOpening(opensFile: Boolean) {
        lifecycleScope.launch {
            startupViewModel.uiState.first { state ->
                if (state.isFailed) {
                    mStartupOpening?.remove()
                    mStartupOpening = null
                } else {
                    mStartupOpening?.follow(state.phase)
                }
                state.isFailed || state.isReady
            }
            if (startupViewModel.uiState.value.isFailed) {
                mStartupSettled.value = true
                return@launch
            }
            val showProgress = launch {
                // An open book shows by itself how far it is
                if (mStartupOpening?.showsBook == true) return@launch
                snapshotFlow { mReaderRouteState.value }.first { it != null }
                delay(SLOW_BOOK_MS)
                mStartupOpening?.reveal()
                mStartupSettled.value = true
            }
            val followLoading = launch { mStartupOpening?.let { followBookLoading(it) } }
            val readerRoute = snapshotFlow {
                val route = mReaderRouteState.value
                val loading = readerViewModel.bookLoadingState.value
                val bookShown = mRouteReaderLoadedPath != null && (!loading.visible || loading.isComplete)
                val settled = when {
                    loading.isFailed -> true
                    route != null -> bookShown
                    else -> !opensFile && !readerViewModel.resolvingLastBook.value
                }
                settled to route
            }.first { it.first }.second
            showProgress.cancel()
            followLoading.cancel()
            val lastBook = mStartupOpening?.lastBook
            if (lastBook != null && lastBook.path != readerRoute?.filePath) {
                LastBookSnapshot.clear(this@LibraryActivity)
            }
            val isBookShown = readerRoute != null && !readerViewModel.bookLoadingState.value.isFailed
            if (isBookShown) awaitPageDrawn() else awaitFrame()
            mStartupOpening?.reveal(isSamePage = isBookShown && lastBook != null && lastBook.path == readerRoute?.filePath)
            mStartupSettled.value = true
        }
        // A picture of a book that was just opened, in case the app never gets to say goodbye
        lifecycleScope.launch {
            snapshotFlow { readerViewModel.bookLoadingState.value.visible }.collectLatest { loading ->
                if (!loading) {
                    delay(2000)
                    rememberLastPage()
                    rememberChapters()
                }
            }
        }
    }

    /**
     * The book has been loaded, at the place where it was left. If it is to be opened somewhere else,
     * it goes there before anybody gets to see it.
     */
    /** Nothing may be changed about the book in the reader until it is closed. [path] is null when it is. */
    private fun holdReaderBook(path: String?) {
        val before = mReaderHold
        mReaderHold = path?.let { DeviceSync.hold(it, isReader = true) }
        before?.let { DeviceSync.releaseWhenSaved(this, it) }
    }

    /** The user wants to go on where another device has stopped, or not. */
    private fun answerArrival(arrival: DeviceSync.Arrival, isWanted: Boolean) {
        val readerView = mRouteReaderView
        if (isWanted && readerView != null) {
            readerView.restorePosition(arrival.place.startPos)
            // The new place has to be in the database before the answer, or the old one would look like a change
            readerView.snapshotCurrentPositionStartPos(persist = true)
        }
        DeviceSync.answer(this, arrival.fingerprint, if (isWanted) arrival.deviceId else "")
    }

    private fun finishBookLoading(readerView: ReaderView) {
        mReaderHold?.fingerprint = readerView.getBookInfo()?.fileInfo?.fingerprint
        DeviceSync.request(this)
        val chapter = mPendingChapter
        mPendingChapter = -1
        val edited = readerView.getBookInfo()?.id?.let { EditedPositions.take(this, it) }
        if (chapter < 0 && edited == null) {
            readerViewModel.completeBookLoading()
            reportFullyDrawn()
            return
        }
        lifecycleScope.launch {
            withTimeoutOrNull(PAGE_DRAWN_TIMEOUT_MS) {
                // Page numbers only mean something now: they depend on the size of the screen and the text
                val engine = readerView.engineDocument
                val current = BackgroundThread.await { engine.getPositionProps(null) }
                val page = if (chapter >= 0) {
                    BackgroundThread.await { engine.getTOC() }?.let(::flattenTocItems)?.getOrNull(chapter)?.page
                } else {
                    edited?.takeIf { it.pages == current?.pageCount }?.page
                }
                if (page != null && page > 0 && page - 1 != current?.pageNo && mRouteReaderView === readerView) {
                    suspendCancellableCoroutine { waiting ->
                        readerView.jumpToPage(page) { if (waiting.isActive) waiting.resume(Unit) }
                    }
                }
            }
            readerViewModel.completeBookLoading()
            reportFullyDrawn()
        }
    }

    /**
     * A book that has just been loaded is first drawn for the size the reader had before it was on
     * screen. This waits for the page in its real size, but not for ever.
     */
    private suspend fun awaitPageDrawn() {
        withTimeoutOrNull(PAGE_DRAWN_TIMEOUT_MS) {
            while (true) {
                // Nothing to wait for if the reader has been left
                val readerView = mRouteReaderView ?: break
                if (readerView.width > 0 && readerView.mRenderWidth == readerView.width) break
                awaitFrame()
            }
            // The page is drawn by a task that is queued now
            awaitFrame()
            BackgroundThread.await { }
        }
        awaitFrame()
    }

    private suspend fun followBookLoading(opening: StartupOpening) {
        // Before the engine reports there are only guesses, and those are higher than its first numbers
        snapshotFlow { readerViewModel.bookLoadingState.value }.collect { if (!it.indeterminate) opening.load(it.progress) }
    }

    /** The cover of a book that isn't on display, if that doesn't take long, or else a plain binding. */
    private suspend fun findBookLook(bookInfo: BookInfo): BookLook {
        val width = resources.getDimensionPixelSize(R.dimen.startup_book_width)
        val covers = mBookCoverManager
        return withTimeoutOrNull(COVER_TIMEOUT_MS) { covers?.let { BookLooks.load(applicationContext, bookInfo, it, width) } }
            ?: BookLooks.bound(applicationContext, bookInfo, width)
    }

    /** For a book that is opened by its path alone: whoever waits for it wants to see which one it is. */
    private fun describeLoadingBook(path: String) {
        lifecycleScope.launch {
            val book = mDBServiceAccessor.awaitFindBooksByPathName(path).firstOrNull() ?: return@launch
            // Loading may begin a little later than this
            withTimeoutOrNull(LOADING_BEGINS_MS) { snapshotFlow { readerViewModel.bookLoadingState.value.visible }.first { it } } ?: return@launch
            readerViewModel.nameBookLoading(book.title, book.authors?.joinToString(", "))
            if (readerViewModel.loadingBookLook.value == null) readerViewModel.loadingBookLook.value = findBookLook(book)
        }
    }

    /** Shows how the book is taken from its shelf and opened, while the reader gets ready behind it. */
    private fun playBookOpening(bookInfo: BookInfo) {
        val shown = BookPlaces.find(bookInfo)
        readerViewModel.loadingBookLook.value = shown?.first
        mStartupOpening?.remove()
        mStartupOpening = null
        lifecycleScope.launch {
            val look = shown?.first ?: findBookLook(bookInfo).also { readerViewModel.loadingBookLook.value = it }
            // It was quicker than its cover
            if (readerViewModel.bookLoadingState.value.let { !it.visible || it.isComplete || it.isFailed }) return@launch
            val tapped = TappedBook(
                look = look,
                origin = shown?.second?.let { RectF(it.left, it.top, it.right, it.bottom) },
                paperColor = readerPaperColor(),
                inkColor = readerInkColor(),
                title = bookInfo.title?.ifBlank { null } ?: bookInfo.fileInfo.fileName.orEmpty(),
                note = if (bookInfo.lastPosition == null) getString(R.string.book_opening_first_time) else ""
            )
            val opening = StartupOpening.create(this@LibraryActivity, tapped)
            mStartupOpening = opening
            opening ?: return@launch
            opening.play(showContent = {}, finished = { if (mStartupOpening === opening) forgetOpening() })
            val followLoading = launch { followBookLoading(opening) }
            val state = snapshotFlow { readerViewModel.bookLoadingState.value }
                .first { !it.visible || it.isComplete || it.isFailed }
            followLoading.cancel()
            if (state.isComplete) {
                awaitPageDrawn()
                opening.reveal()
            } else {
                // It can't be opened, or the reader was left again: there is nothing to open to
                opening.remove()
                if (mStartupOpening === opening) forgetOpening()
            }
        }
    }

    /** The animation of the very first start, in front of the screen that is open. */
    private fun replayFirstStart() {
        if (mStartupOpening != null) return
        val opening = StartupOpening.createReplay(this)
        mStartupOpening = opening
        opening.play(showContent = {}, finished = { if (mStartupOpening === opening) forgetOpening() })
        lifecycleScope.launch {
            // It needs a moment to cover the screen
            delay(REPLAY_COVERS_MS)
            opening.reveal()
        }
    }

    private fun rememberChapters() {
        val readerView = mRouteReaderView?.takeIf { mRouteReaderLoadedPath != null } ?: return
        if (isIncognitoMode()) return
        lifecycleScope.launch {
            val contents = BackgroundThread.await { readerView.engineDocument.getTOC() } ?: return@launch
            val chapters = flattenTocItems(contents).map { BookOverviewChapterUi(it.page, it.title, it.level) }
            val path = mDBServiceAccessor.awaitCurrentBook()
            val book = mDBServiceAccessor.awaitFindBooksByPathName(path).firstOrNull() ?: return@launch
            BookOverviewCache.save(mDBServiceAccessor, book, chapters)
        }
    }

    /** Without this, the list of recent apps shows the default icon. */
    private fun showIconInRecents(icon: AppIcon) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        @Suppress("DEPRECATION") // What came after it needs Android 13
        setTaskDescription(ActivityManager.TaskDescription(getString(R.string.app_name), icon.icon))
    }

    /** Keeps a picture of the open page: the next start begins with it. */
    private fun rememberLastPage() {
        val readerView = mRouteReaderView ?: return
        if (mRouteReaderLoadedPath == null || isIncognitoMode() || readerViewModel.bookLoadingState.value.visible) return
        // The same page, set in the same way
        val state = "$mRouteReaderLoadedPath ${readerView.currentPageNumber()}/${readerView.pageCount()} " +
            "${readerView.width}x${readerView.height} ${mSettingsManager?.properties?.hashCode()}"
        LastBookSnapshot.capture(this, readerView, state, object : LastBookSnapshot.Source {
            override fun findPath(found: (String) -> Unit) {
                mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        binder.getCurrentBook(object : DBService.StringResultCallback {
                            override fun onResult(result: String) = found(result)
                        })
                    }
                })
            }

            override fun findQuote(found: (String?) -> Unit) {
                BackgroundThread.postBackground { found(readerView.engineDocument.getPageText(1200)) }
            }

            override fun loadLook(path: String, widthPx: Int, loaded: (BookLook?) -> Unit) {
                val manager = mBookCoverManager ?: return loaded(null)
                mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
                    override fun run(binder: DBServiceBinder) {
                        binder.findBooksByPathName(path, object : DBService.BookSearchCallback {
                            override fun onBooksFound(books: Collection<BookInfo>?) {
                                val book = books?.firstOrNull() ?: return loaded(null)
                                // Not tied to this activity: it may be closing, and this is what it leaves behind
                                CoroutineScope(Dispatchers.Default).launch {
                                    loaded(BookLooks.load(applicationContext, book, manager, widthPx))
                                }
                            }
                        })
                    }
                })
            }
        })
    }

    override fun onPause() {
        if (mReaderNavController?.currentDestination?.hasRoute<ReaderRoute>() == true) rememberLastPage()
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        DirectSync.onHidden()
        if (!isChangingConfigurations && isLeft()) mAppIcon?.apply(this)
    }

    /**
     * If the user went somewhere else. Not if the screen went off, or if a page of another app is open on top of this one.
     * Only then can the icon be changed: Android closes an app that was opened with an icon that is gone.
     */
    private fun isLeft(): Boolean {
        if (getSystemService(PowerManager::class.java)?.isInteractive == false) return false
        val task = getSystemService(ActivityManager::class.java)?.appTasks?.mapNotNull { it.taskInfo }
            ?.firstOrNull { @Suppress("DEPRECATION") it.id == taskId || it.persistentId == taskId }
        return task == null || task.topActivity?.packageName == packageName
    }

    private fun setCurrentBook(path: String) {
        if (isIncognitoMode()) return
        mDBServiceAccessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.setCurrentBook(path, Utils.timeStamp())
            }
        })
    }

    private fun isIncognitoMode(): Boolean {
        return viewModel.incognitoMode.value
    }

    private sealed class BookOpenPreflightResult {
        data object Missing : BookOpenPreflightResult()
        data object NoPermission : BookOpenPreflightResult()
        data object Unsupported : BookOpenPreflightResult()
        data class Encrypted(val encryption: BookEncryption) : BookOpenPreflightResult()
        data class Ready(val openUri: Uri) : BookOpenPreflightResult()
    }
}

private object LibraryRoutes {
    const val Library = "library"
    const val BookOverview = "bookOverview"
    const val BookInfo = "bookInfo"
    const val History = "history"
    const val Settings = "settings"
    const val About = "about"
    const val OpenSourceLicenses = "openSourceLicenses"
    const val Onboarding = "onboarding"
    const val Reader = "reader"
    const val Search = "search"
    const val Debug = "debug"
    const val DebugNavigation = "debug/navigation"
    const val DebugProgress = "debug/progress"
    const val DebugBook = "debug/book"
}
