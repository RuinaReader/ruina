/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.screens.onboarding

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import org.eu.nl.syu.yareader.ui.icons.Icons
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.backup.BatteryOptimizationHelper
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.helpers.StorageEnumerator
import org.eu.nl.syu.yareader.models.DocumentFormat
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.components.RuinaBanner
import org.eu.nl.syu.yareader.ui.components.book.Endpaper
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.TapActionsEditor
import org.eu.nl.syu.yareader.ui.screens.settings.TapPresets
import org.eu.nl.syu.yareader.ui.screens.settings.ThemeSamples
import org.eu.nl.syu.yareader.ui.theme.LocalMarble
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.stringResource

private data class LegacyBackupItem(
    val file: File,
    val label: String,
    val modifiedAt: Long,
    val isAuto: Boolean,
)

private data class LegacyBookItem(
    val file: File,
    val displayName: String,
)

private sealed interface LegacyPromptState {
    data object Hidden : LegacyPromptState
    data object AskRestoreBackup : LegacyPromptState
    data class ChooseBackup(val backups: List<LegacyBackupItem>) : LegacyPromptState
    data object AskImportBooks : LegacyPromptState
    data class ChooseBooks(val books: List<LegacyBookItem>) : LegacyPromptState
}

private enum class OnboardingPage(val index: Int) {
    Theme(0),
    Books(1),
    TouchActions(2),
    Backups(3);
}

@Suppress("AssignedValueIsNeverRead")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    viewModel: SettingsViewModel,
    isCovered: () -> Boolean,
    onComplete: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()
    val pagerState = rememberPagerState(pageCount = { OnboardingPage.entries.size })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == OnboardingPage.Backups.index
    val isFirstPage = pagerState.currentPage == 0
    val isBooksPage = pagerState.currentPage == OnboardingPage.Books.index
    val context = LocalContext.current
    var allFilesGranted by remember { mutableStateOf(AndroidUtils.checkStoragePermissions(context)) }
    var selectedSyncDir by remember { mutableStateOf(properties.getProperty(PropNames.App.SYNC_DIR, "")) }
    var legacyPromptState by remember { mutableStateOf<LegacyPromptState>(LegacyPromptState.Hidden) }
    var selectedLegacyBookPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingLegacyBooks by remember { mutableStateOf<List<LegacyBookItem>>(emptyList()) }
    LaunchedEffect(properties) {
        // It is saved at the end: until then an empty setting says nothing about the choice made here
        properties.getProperty(PropNames.App.SYNC_DIR)?.takeIf { it.isNotBlank() }?.let { selectedSyncDir = it }
    }
    fun finishOnboarding() {
        legacyPromptState = LegacyPromptState.Hidden
        viewModel.setSetting(PropNames.App.ONBOARDING_COMPLETE, "1")
        onComplete()
    }
    fun askAboutBooks() {
        scope.launch {
            // The books in the sync folder are found by the sync. Only those of another folder have to be copied.
            val hasBooks = withContext(Dispatchers.IO) {
                val root = resolveLegacyRoot(context)
                root != null && !isSameFolder(selectedSyncDir, root) && collectLegacyBooks(root).isNotEmpty()
            }
            if (hasBooks) legacyPromptState = LegacyPromptState.AskImportBooks else finishOnboarding()
        }
    }
    fun finalizeOnboardingSyncStep(
        context: android.content.Context,
        viewModel: SettingsViewModel,
        legacyPromptStateSetter: (LegacyPromptState) -> Unit,
    ) {
        scope.launch {
            val syncUri = runCatching { selectedSyncDir.toUri() }.getOrNull() ?: return@launch
            viewModel.setupSyncFolder(syncUri)
            // Only ask about what is there
            val hasBackups = withContext(Dispatchers.IO) { collectLegacyBackups(resolveLegacyRoot(context)).isNotEmpty() }
            if (hasBackups) legacyPromptStateSetter(LegacyPromptState.AskRestoreBackup) else askAboutBooks()
        }
    }
    val canSwipe = !isBooksPage || allFilesGranted
    val entrance = rememberEntrance(isCovered)
    var batteryIntent by remember { mutableStateOf(BatteryOptimizationHelper.createRequestIntent(context)) }
    val asksForBattery = remember { batteryIntent != null }
    val batteryOptimizationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { }
    val allFilesAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        allFilesGranted = AndroidUtils.checkStoragePermissions(context)
    }
    // Before Android 11. Who says no can go on all the same: a folder can be chosen without it there
    var wasAsked by remember { mutableStateOf(false) }
    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        wasAsked = true
        allFilesGranted = true
    }
    // It can also be given in the settings of the system
    LifecycleResumeEffect(Unit) {
        allFilesGranted = wasAsked || AndroidUtils.checkStoragePermissions(context)
        batteryIntent = BatteryOptimizationHelper.createRequestIntent(context)
        onPauseOrDispose {}
    }

    val syncDirLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        uri?.let {
            selectedSyncDir = it.toString()
        }
    }

    fun requestAllFilesAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                allFilesAccessLauncher.launch(
                    Intent(
                        android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        "package:${context.packageName}".toUri()
                    )
                )
            } catch (_: ActivityNotFoundException) {
                allFilesAccessLauncher.launch(Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        } else {
            storageLauncher.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE))
        }
    }

    fun finish() {
        if (selectedSyncDir.isBlank()) {
            viewModel.setSetting(PropNames.App.ONBOARDING_COMPLETE, "1")
            onComplete()
        } else {
            finalizeOnboardingSyncStep(context, viewModel) { state -> legacyPromptState = state }
        }
    }

    Scaffold(
        bottomBar = {
            Row(
                modifier = Modifier
                    .entering(entrance, Entrance.LAST)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 28.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                PageEdges(pagerState.currentPage, OnboardingPage.entries.size)

                // Navigation buttons
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isFirstPage) {
                        OutlinedButton(onClick = {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                        }) {
                            Text(stringResource(Res.string.onboarding_back))
                        }
                    }
                    Button(onClick = {
                        if (isLastPage) {
                            finish()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    }, enabled = !isBooksPage || allFilesGranted) {
                        Text(
                            when {
                                isLastPage -> stringResource(Res.string.onboarding_finish)
                                isBooksPage && allFilesGranted && selectedSyncDir.isBlank() ->
                                    stringResource(Res.string.onboarding_skip)
                                else -> stringResource(Res.string.onboarding_next)
                            }
                        )
                        if (!isLastPage) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = canSwipe,
            modifier = Modifier
                .fillMaxSize()
                // The paper goes on behind the status bar
                .padding(bottom = padding.calculateBottomPadding())
        ) { page ->
            when (OnboardingPage.entries[page]) {
                OnboardingPage.Theme -> ThemePage(viewModel, properties, entrance)
                OnboardingPage.Books -> BooksPage(
                    folder = selectedSyncDir,
                    viewModel = viewModel,
                    properties = properties,
                    hasAccess = allFilesGranted,
                    onAllowAccess = { requestAllFilesAccess() },
                    onChooseFolder = { syncDirLauncher.launch(null) }
                )
                OnboardingPage.TouchActions -> TouchActionsPage(viewModel)
                OnboardingPage.Backups -> BackupPage(viewModel, properties, asksForBattery, batteryIntent, batteryOptimizationLauncher)
            }
        }
    }

    // Who taps to skip the animation must not choose something that can't be seen yet
    if (entrance.isRunning) Box(Modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
    })

    when (val prompt = legacyPromptState) {
        LegacyPromptState.Hidden -> Unit
        LegacyPromptState.AskRestoreBackup -> AlertDialog(
            onDismissRequest = { legacyPromptState = LegacyPromptState.Hidden },
            title = { Text(stringResource(Res.string.onboarding_restore_legacy_title)) },
            text = { Text(stringResource(Res.string.onboarding_restore_legacy_message)) },
            confirmButton = {
                TextButton(onClick = {
                    val root = resolveLegacyRoot(context)
                    val backups = collectLegacyBackups(root)
                    if (backups.isEmpty()) askAboutBooks() else legacyPromptState = LegacyPromptState.ChooseBackup(backups)
                }) { Text(stringResource(Res.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = { askAboutBooks() }) { Text(stringResource(Res.string.no)) }
            }
        )
        is LegacyPromptState.ChooseBackup -> LegacyBackupPickerDialog(
            prompt = prompt,
            onDismiss = { legacyPromptState = LegacyPromptState.Hidden },
            onConfirm = { item ->
                viewModel.restoreReadingInfoBackup(item.file.toUri()) { askAboutBooks() }
            }
        )
        LegacyPromptState.AskImportBooks -> AlertDialog(
            onDismissRequest = { legacyPromptState = LegacyPromptState.Hidden },
            title = { Text(stringResource(Res.string.onboarding_import_books_title)) },
            text = { Text(stringResource(Res.string.onboarding_import_books_message)) },
            confirmButton = {
                TextButton(onClick = {
                    val root = resolveLegacyRoot(context)
                    if (root == null) {
                        legacyPromptState = LegacyPromptState.Hidden
                        viewModel.setSetting(PropNames.App.ONBOARDING_COMPLETE, "1")
                        onComplete()
            } else {
                scope.launch {
                            val books = collectLegacyBooks(root)
                            pendingLegacyBooks = books
                            selectedLegacyBookPaths = books.map { it.file.absolutePath }.toSet()
                            legacyPromptState = LegacyPromptState.ChooseBooks(books)
                        }
                    }
                }) { Text(stringResource(Res.string.yes)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    legacyPromptState = LegacyPromptState.Hidden
                    viewModel.setSetting(PropNames.App.ONBOARDING_COMPLETE, "1")
                    onComplete()
                }) { Text(stringResource(Res.string.no)) }
            }
        )
        is LegacyPromptState.ChooseBooks -> LegacyBooksPickerDialog(
            prompt = prompt,
            selectedPaths = selectedLegacyBookPaths,
            onToggle = { path ->
                selectedLegacyBookPaths = if (path in selectedLegacyBookPaths) selectedLegacyBookPaths - path else selectedLegacyBookPaths + path
            },
            onDismiss = { legacyPromptState = LegacyPromptState.Hidden },
            onConfirm = {
                val root = resolveLegacyRoot(context)
                if (root != null) {
                    scope.launch {
                        val files = pendingLegacyBooks.map { it.file }.filter { it.absolutePath in selectedLegacyBookPaths }
                        withContext(Dispatchers.IO) { viewModel.importLegacyBooksIntoSyncFolder(root, files) }
                        legacyPromptState = LegacyPromptState.Hidden
                        viewModel.setSetting(PropNames.App.ONBOARDING_COMPLETE, "1")
                        onComplete()
                    }
                }
            }
        )
    }
}

@Composable
private fun ThemePage(
    viewModel: SettingsViewModel,
    properties: org.eu.nl.syu.yareader.settings.SRProperties,
    entrance: Entrance
) {
    val currentTheme = properties.getProperty(PropNames.App.THEME, SettingsManager.Theme.DAYNIGHT.name)

    Step(
        title = stringResource(Res.string.onboarding_theme_title),
        subtitle = stringResource(Res.string.onboarding_theme_subtitle),
        entrance = entrance,
        banner = {
            RuinaBanner(
                modifier = Modifier.entering(entrance, 0).padding(horizontal = 28.dp).widthIn(max = 360.dp),
                isCovered = { entrance.time < BANNER_START }
            )
        }
    ) {
        Box(Modifier.entering(entrance, 4)) {
            ThemeSamples(current = currentTheme, onSelect = { viewModel.setSetting(PropNames.App.THEME, it.name) })
        }
    }
}

/**
 * After the opening animation of the very first start the page is empty for a moment. Then what is on it comes one
 * after the other.
 *
 * @property time in seconds since the animation is gone.
 */
private class Entrance(isOver: Boolean) {
    var time by mutableFloatStateOf(if (isOver) END else 0f)
    val isRunning by derivedStateOf { time < END }

    /** How much of the part with this [place] in the row is there. */
    fun share(place: Int): Float {
        val left = 1 - ((time - PAUSE - place * STEP) / LENGTH).coerceIn(0f, 1f)
        return 1 - left * left * left
    }

    companion object {
        const val PAUSE = .12f
        const val STEP = .09f
        const val LENGTH = .5f
        const val LAST = 6
        const val END = PAUSE + LAST * STEP + LENGTH
        val OVER = Entrance(isOver = true)
    }
}

/** When the ribbon begins to come out of the book, which is on the page by then. */
private const val BANNER_START = Entrance.PAUSE + .35f

@Composable
private fun rememberEntrance(isCovered: () -> Boolean): Entrance {
    val entrance = remember { Entrance(isOver = !isCovered()) }
    LaunchedEffect(entrance) {
        if (entrance.time >= Entrance.END) return@LaunchedEffect
        snapshotFlow { isCovered() }.first { !it }
        var last = withFrameNanos { it }
        while (entrance.time < Entrance.END) withFrameNanos { now ->
            entrance.time += ((now - last) / 1e9f).coerceAtMost(.05f)
            last = now
        }
    }
    return entrance
}

private fun Modifier.entering(entrance: Entrance, place: Int) = graphicsLayer {
    val share = entrance.share(place)
    alpha = share
    translationY = (1 - share) * 18.dp.toPx()
}

/** One step. The first one has the [banner] on top, the others only an edge of marbled paper: the room is for the step. */
@Composable
private fun Step(
    title: String,
    subtitle: String,
    entrance: Entrance = Entrance.OVER,
    banner: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        Box(
            modifier = Modifier.fillMaxWidth().height(statusBar + if (banner != null) 200.dp else 12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (banner != null) Box(Modifier.padding(top = statusBar)) { banner() }
            else Endpaper(LocalMarble.current, 2f, modifier = Modifier.matchParentSize())
        }
        Column(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(start = 28.dp, top = if (banner != null) 12.dp else 24.dp, end = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                modifier = Modifier.entering(entrance, 2),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.entering(entrance, 3).padding(bottom = 20.dp)
            )
            content()
        }
    }
}

/** The edges of the pages, with the ribbon at the one that is open. */
@Composable
private fun PageEdges(current: Int, count: Int) {
    val ribbon = MaterialTheme.colorScheme.primary
    val edge = MaterialTheme.colorScheme.outline
    val description = stringResource(Res.string.onboarding_page_indicator, current + 1, count)
    Canvas(Modifier.size(width = (count * 14).dp, height = 28.dp).semantics { contentDescription = description }) {
        val step = size.width / count
        for (i in 0 until count) {
            val x = step * (i + .5f)
            if (i == current) {
                val half = 5.dp.toPx()
                drawPath(
                    Path().apply {
                        moveTo(x - half, 0f)
                        lineTo(x + half, 0f)
                        lineTo(x + half, size.height)
                        lineTo(x, size.height - half)
                        lineTo(x - half, size.height)
                        close()
                    },
                    ribbon
                )
            } else {
                drawLine(edge, Offset(x, size.height * .3f), Offset(x, size.height), 2.dp.toPx())
            }
        }
    }
}

@Composable
private fun TouchActionsPage(
    viewModel: SettingsViewModel
) {
    Step(
        title = stringResource(Res.string.onboarding_touch_actions_title),
        subtitle = stringResource(Res.string.onboarding_touch_actions_subtitle)
    ) {
        // A double tap does nothing until it is turned on in the settings
        TapPresets(viewModel, Modifier.widthIn(max = 400.dp))
        Spacer(Modifier.height(8.dp))
        TapActionsEditor(viewModel = viewModel, type = SettingsManager.PressOrTapType.NORMAL)
        Spacer(Modifier.height(20.dp))
    }
}

/** Where the books are. The folder can only be read with the access to all files, so that comes first. */
@Composable
private fun BooksPage(
    folder: String,
    viewModel: SettingsViewModel,
    properties: SRProperties,
    hasAccess: Boolean,
    onAllowAccess: () -> Unit,
    onChooseFolder: () -> Unit,
) {
    Step(
        title = stringResource(Res.string.onboarding_books_title),
        subtitle = stringResource(Res.string.onboarding_books_subtitle)
    ) {
        Task(
            title = stringResource(Res.string.onboarding_access_title),
            text = stringResource(Res.string.onboarding_access_text),
            action = stringResource(Res.string.onboarding_access_allow),
            isDone = hasAccess,
            onAction = onAllowAccess
        )
        Task(
            title = stringResource(Res.string.onboarding_folder_title),
            text = if (folder.isEmpty()) stringResource(Res.string.onboarding_folder_text) else viewModel.nameOfFolder(folder),
            action = stringResource(if (folder.isEmpty()) Res.string.onboarding_folder_choose else Res.string.onboarding_folder_change),
            isDone = folder.isNotEmpty(),
            isPossible = hasAccess,
            canRepeat = true,
            onAction = onChooseFolder
        )
        Spacer(Modifier.height(12.dp))

        SwitchPreferenceSimple(
            title = stringResource(Res.string.auto_import_on_start),
            summary = stringResource(Res.string.auto_import_on_start_summary),
            checked = properties.getBool(PropNames.App.SYNC_AUTO_IMPORT, true),
            onCheckedChange = { viewModel.setSetting(PropNames.App.SYNC_AUTO_IMPORT, if (it) "1" else "0") }
        )

        // As in the settings: decrypting is only offered when an extension can do it
        val importContext = LocalContext.current
        val extensionsForImport by ExtensionManager.get(importContext).extensions.collectAsState()
        val canDecryptOnImport = remember(extensionsForImport) {
            ExtensionManager.get(importContext).decryptableSchemes().isNotEmpty()
        }
        if (canDecryptOnImport) {
            SwitchPreferenceSimple(
                title = stringResource(Res.string.import_auto_decrypt_books),
                summary = stringResource(Res.string.import_auto_decrypt_books_summary),
                checked = properties.getBool(PropNames.App.AUTO_DECRYPT_BOOKS, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.AUTO_DECRYPT_BOOKS, if (it) "1" else "0") }
            )
        } else {
            SwitchPreferenceSimple(
                title = stringResource(Res.string.import_skip_encrypted),
                summary = stringResource(Res.string.import_skip_encrypted_summary),
                checked = properties.getBool(PropNames.App.IMPORT_SKIP_ENCRYPTED, false),
                onCheckedChange = { viewModel.setSetting(PropNames.App.IMPORT_SKIP_ENCRYPTED, if (it) "1" else "0") }
            )
        }

        SwitchPreferenceSimple(
            title = stringResource(Res.string.audiobooks_enabled_title),
            summary = stringResource(Res.string.audiobooks_enabled_summary),
            checked = properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true),
            onCheckedChange = { viewModel.setSetting(PropNames.App.AUDIOBOOKS_ENABLED, if (it) "1" else "0") }
        )
    }
}

/** One thing to do on a page, with a tick once it is done. */
@Composable
private fun Task(
    title: String,
    text: String,
    action: String,
    isDone: Boolean,
    isPossible: Boolean = true,
    canRepeat: Boolean = false,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isDone) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (isDone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            !isDone -> Button(onClick = onAction, enabled = isPossible) { Text(action) }
            canRepeat -> OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun BackupPage(
    viewModel: SettingsViewModel,
    properties: org.eu.nl.syu.yareader.settings.SRProperties,
    asksForBattery: Boolean,
    batteryIntent: Intent?,
    batteryOptimizationLauncher: androidx.activity.result.ActivityResultLauncher<Intent>
) {
    Step(
        title = stringResource(Res.string.onboarding_backup_title),
        subtitle = stringResource(Res.string.onboarding_backup_subtitle)
    ) {
        ListPreference(
            margin = 0.dp,
            title = stringResource(Res.string.backup_frequency),
            currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_FREQUENCY),
            entries = mapOf(
                "0" to stringResource(Res.string.backup_manual),
                "1" to stringResource(Res.string.backup_6h),
                "2" to stringResource(Res.string.backup_12h),
                "3" to stringResource(Res.string.backup_daily),
                "4" to stringResource(Res.string.backup_2d),
                "5" to stringResource(Res.string.backup_weekly)
            ),
            onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_FREQUENCY, it) }
        )

        ListPreference(
            margin = 0.dp,
            title = stringResource(Res.string.backup_count),
            currentValue = properties.getProperty(PropNames.App.SYNC_BACKUP_COUNT),
            entries = (1..20).associate { it.toString() to it.toString() },
            onValueChange = { viewModel.setSetting(PropNames.App.SYNC_BACKUP_COUNT, it) }
        )

        if (asksForBattery) Task(
            title = stringResource(Res.string.onboarding_battery_title),
            text = stringResource(Res.string.onboarding_battery_subtitle),
            action = stringResource(Res.string.onboarding_access_allow),
            isDone = batteryIntent == null,
            onAction = { batteryIntent?.let(batteryOptimizationLauncher::launch) }
        )
    }
}

@Composable
private fun SwitchPreferenceSimple(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (summary != null) Text(summary, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

private fun resolveLegacyRoot(context: android.content.Context): File? {
    StorageEnumerator.scan(context)
    for (entry in StorageEnumerator.storageEntries) {
        // The second one is what the app was called before
        listOf("Ruina", "YAReader").map { File(entry.path, it) }.firstOrNull { it.isDirectory }?.let { return it }
    }
    return null
}

/** Whether the folder that was chosen for the sync, a tree of the system's file picker, is [folder]. */
private fun isSameFolder(syncDir: String, folder: File): Boolean {
    val uri = syncDir.toUri()
    if (uri.authority != "com.android.externalstorage.documents") return false
    // For example "primary:YAReader", or the name of a memory card in front
    val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return false
    val volume = id.substringBefore(':')
    val storage = if (volume == "primary") Environment.getExternalStorageDirectory() else File("/storage/$volume")
    return runCatching {
        File(storage, id.substringAfter(':', "")).canonicalPath.equals(folder.canonicalPath, ignoreCase = true)
    }.getOrDefault(false)
}

private fun collectLegacyBackups(root: File?): List<LegacyBackupItem> {
    if (root == null || !root.exists()) return emptyList()
    val directories = listOf(File(root, BackupFileNames.BACKUP_DIR_NAME), File(root, BackupFileNames.AUTO_BACKUP_DIR_NAME))
    return directories.flatMap { dir ->
        dir.listFiles().orEmpty()
            .filter { it.isFile && (it.name.endsWith(".json") || it.name.endsWith(".json.gz")) }
            .map { file ->
                LegacyBackupItem(
                    file = file,
                    label = file.name,
                    modifiedAt = file.lastModified(),
                    isAuto = file.parentFile?.name == BackupFileNames.AUTO_BACKUP_DIR_NAME || BackupFileNames.isAutoBackupFileName(file.name)
                )
            }
    }.sortedByDescending { it.modifiedAt }
}

private fun collectLegacyBooks(root: File?): List<LegacyBookItem> {
    if (root == null || !root.exists()) return emptyList()
    val filesDir = File(root, "files")
    if (!filesDir.exists()) return emptyList()
    return filesDir.walkTopDown()
        .filter { it.isFile }
        .mapNotNull { file ->
            val name = file.name
            if (DocumentFormat.byExtension(name) != null) LegacyBookItem(file = file, displayName = name) else null
        }
        .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
        .toList()
}

@Composable
private fun LegacyBackupPickerDialog(
    prompt: LegacyPromptState.ChooseBackup,
    onDismiss: () -> Unit,
    onConfirm: (LegacyBackupItem) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.onboarding_restore_legacy_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prompt.backups.forEach { backup ->
                    ListItem(
                        headlineContent = { Text(backup.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingContent = { Text(DateFormat.getDateTimeInstance().format(Date(backup.modifiedAt))) },
                        modifier = Modifier.clickable { onConfirm(backup) }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } }
    )
}

@Composable
private fun LegacyBooksPickerDialog(
    prompt: LegacyPromptState.ChooseBooks,
    selectedPaths: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.onboarding_import_books_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                prompt.books.forEach { book ->
                    ListItem(
                        headlineContent = { Text(book.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        leadingContent = {
                            Checkbox(
                                checked = book.file.absolutePath in selectedPaths,
                                onCheckedChange = { onToggle(book.file.absolutePath) }
                            )
                        },
                        modifier = Modifier.clickable { onToggle(book.file.absolutePath) }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(Res.string.apply)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } }
    )
}
