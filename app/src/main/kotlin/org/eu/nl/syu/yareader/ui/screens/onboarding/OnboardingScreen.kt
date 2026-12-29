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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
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
import org.eu.nl.syu.yareader.ui.components.book.BookColors
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.library.Endpaper
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.screens.settings.TapActionsEditor
import org.eu.nl.syu.yareader.ui.screens.settings.ThemeSamples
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
    Permissions(1),
    Audiobooks(2),
    TouchActions(3),
    Sync(4),
    Backups(5);
}

@Suppress("AssignedValueIsNeverRead")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    viewModel: SettingsViewModel,
    isCovered: () -> Boolean,
    onComplete: () -> Unit,
    onRequestAllFilesAccess: () -> Unit
) {
    val properties by viewModel.properties.collectAsState()
    val pagerState = rememberPagerState(pageCount = { 6 })
    val scope = rememberCoroutineScope()
    val isLastPage = pagerState.currentPage == OnboardingPage.Backups.index
    val isFirstPage = pagerState.currentPage == 0
    val isPermissionPage = pagerState.currentPage == OnboardingPage.Permissions.index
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
    val canSwipe = !isPermissionPage
    val entrance = rememberEntrance(isCovered)
    val batteryIntent = remember(context) { BatteryOptimizationHelper.createRequestIntent(context) }
    val batteryOptimizationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { }
    val allFilesAccessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        allFilesGranted = AndroidUtils.checkStoragePermissions(context)
        if (allFilesGranted && pagerState.currentPage == OnboardingPage.Permissions.index) {
            scope.launch { pagerState.animateScrollToPage(OnboardingPage.Permissions.index + 1) }
        }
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
            allFilesGranted = true
            if (pagerState.currentPage == OnboardingPage.Permissions.index) {
                scope.launch { pagerState.animateScrollToPage(OnboardingPage.Permissions.index + 1) }
            }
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
                        } else if (pagerState.currentPage == OnboardingPage.Permissions.index && !allFilesGranted) {
                            onRequestAllFilesAccess()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                        }
                    }, enabled = !isPermissionPage || allFilesGranted) {
                        Text(
                            when {
                                isLastPage -> stringResource(Res.string.onboarding_finish)
                                pagerState.currentPage == OnboardingPage.Sync.index && selectedSyncDir.isBlank() ->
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
            when (page) {
                0 -> ThemePage(viewModel, properties, entrance)
                1 -> PermissionsPage(
                    hasAllFilesAccess = allFilesGranted,
                    onRequestAllFilesAccess = { requestAllFilesAccess() }
                )
                2 -> AudiobooksPage(viewModel, properties)
                3 -> TouchActionsPage(viewModel)
                4 -> SyncPage(
                    syncDir = selectedSyncDir,
                    viewModel = viewModel,
                    properties = properties,
                    hasAllFilesAccess = allFilesGranted,
                    onRequestAllFilesAccess = { requestAllFilesAccess() },
                    onChangeLocation = { syncDirLauncher.launch(null) }
                )
                5 -> BackupPage(viewModel, properties, batteryIntent, batteryOptimizationLauncher)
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
private fun PermissionsPage(
    hasAllFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit
) {
    Step(
        title = stringResource(Res.string.onboarding_permissions_title),
        subtitle = stringResource(Res.string.onboarding_permissions_subtitle)
    ) {
        if (!hasAllFilesAccess) {
            Text(
                text = stringResource(Res.string.for_this_to_work_you_must_grant_permission_to_access_external_storage),
                style = MaterialTheme.typography.bodyMedium
            )
            Button(onClick = onRequestAllFilesAccess, modifier = Modifier.padding(vertical = 8.dp)) {
                Text(stringResource(Res.string.request_permissions))
            }
        }

        Text(
            text = if (hasAllFilesAccess) stringResource(Res.string.permissions_granted) else stringResource(Res.string.permissions_not_granted),
            style = MaterialTheme.typography.labelMedium,
            color = if (hasAllFilesAccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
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

/** One step, under the marbled paper of a cover. The first one has the [banner] there. */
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
            modifier = Modifier.fillMaxWidth().height(if (banner != null) statusBar + 200.dp else 170.dp),
            contentAlignment = Alignment.Center
        ) {
            if (banner != null) Box(Modifier.padding(top = statusBar)) { banner() }
            else Endpaper(BookColors.HOUSE.marble, 2f, modifier = Modifier.matchParentSize())
        }
        Column(
            modifier = Modifier.widthIn(max = 620.dp).fillMaxWidth().padding(start = 28.dp, top = 12.dp, end = 28.dp),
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
        Text(
            text = stringResource(Res.string.touch_screen_actions_single_tap),
            style = MaterialTheme.typography.titleMedium
        )
        TapActionsEditor(viewModel = viewModel, type = SettingsManager.PressOrTapType.NORMAL)

        Spacer(Modifier.height(12.dp))

        Text(
            text = stringResource(Res.string.touch_screen_actions_double_tap),
            style = MaterialTheme.typography.titleMedium
        )
        TapActionsEditor(viewModel = viewModel, type = SettingsManager.PressOrTapType.DOUBLE)
    }
}

@Composable
private fun AudiobooksPage(
    viewModel: SettingsViewModel,
    properties: org.eu.nl.syu.yareader.settings.SRProperties
) {
    Step(
        title = stringResource(Res.string.onboarding_audiobooks_title),
        subtitle = stringResource(Res.string.onboarding_audiobooks_subtitle)
    ) {
        ListItem(
            leadingContent = {
                Icon(imageVector = Icons.Outlined.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            headlineContent = { Text(stringResource(Res.string.audiobooks_enabled_title)) },
            supportingContent = { Text(stringResource(Res.string.audiobooks_enabled_summary)) },
            trailingContent = {
                Switch(
                    checked = properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true),
                    onCheckedChange = { viewModel.setSetting(PropNames.App.AUDIOBOOKS_ENABLED, if (it) "1" else "0") }
                )
            },
            modifier = Modifier.clickable {
                viewModel.setSetting(
                    PropNames.App.AUDIOBOOKS_ENABLED,
                    if (!properties.getBool(PropNames.App.AUDIOBOOKS_ENABLED, true)) "1" else "0"
                )
            }
        )
    }
}

@Composable
private fun SyncPage(
    syncDir: String,
    viewModel: SettingsViewModel,
    properties: org.eu.nl.syu.yareader.settings.SRProperties,
    hasAllFilesAccess: Boolean,
    onRequestAllFilesAccess: () -> Unit,
    onChangeLocation: () -> Unit,
) {
    Step(
        title = stringResource(Res.string.onboarding_sync_title),
        subtitle = stringResource(Res.string.onboarding_sync_subtitle)
    ) {
        ListItem(
            headlineContent = {
                Text(stringResource(Res.string.onboarding_sync_select_dir))
            },
            supportingContent = {
                if (syncDir.isNotEmpty()) {
                    Text(stringResource(Res.string.onboarding_sync_selected, syncDir))
                } else {
                    Text(stringResource(Res.string.sync_dir_summary))
                }
            },
            modifier = Modifier.clickable(enabled = hasAllFilesAccess) {
                if (hasAllFilesAccess) onChangeLocation() else onRequestAllFilesAccess()
            }
        )

        if (!hasAllFilesAccess) {
            Text(
                text = stringResource(Res.string.permissions_not_granted),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error
            )
        }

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

        Button(
            onClick = { if (hasAllFilesAccess) onChangeLocation() else onRequestAllFilesAccess() },
            modifier = Modifier.padding(top = 12.dp)
        ) {
            Text(stringResource(if (syncDir.isBlank()) Res.string.onboarding_sync_select_dir else Res.string.change_location))
        }
    }
}

@Composable
private fun BackupPage(
    viewModel: SettingsViewModel,
    properties: org.eu.nl.syu.yareader.settings.SRProperties,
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

        if (batteryIntent != null) {
            ListItem(
                leadingContent = { Icon(imageVector = Icons.Outlined.Storage, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                headlineContent = { Text(stringResource(Res.string.onboarding_battery_title)) },
                supportingContent = { Text(stringResource(Res.string.onboarding_battery_subtitle)) },
                trailingContent = { Icon(imageVector = Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                modifier = Modifier.clickable {
                    batteryOptimizationLauncher.launch(batteryIntent)
                }
            )
        }
    }
}

@Composable
private fun SwitchPreferenceSimple(
    title: String,
    summary: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        leadingContent = { Icon(imageVector = Icons.Outlined.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = {
            androidx.compose.material3.Switch(
                checked = checked,
                onCheckedChange = onCheckedChange
            )
        },
        modifier = Modifier.clickable { onCheckedChange(!checked) }
    )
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
