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

package org.eu.nl.syu.yareader.ui.screens.importexport

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.icons.Icons
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.jetbrains.compose.resources.stringResource

/**
 * The ways to get books into the library.
 *
 * @param folderName of the library, null if there is none
 * @param isPermissionGranted whether the app may read folders; asked for with [onRequestPermission]
 * @param booksFound how many the app has copies of
 * @param onLinkFolder null if books can't stay where they are
 */
@Composable
fun ImportChoices(
    folderName: String?,
    isPermissionGranted: Boolean,
    isAutoImportEnabled: Boolean,
    onAutoImportChanged: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onSelectFolder: () -> Unit,
    onSync: () -> Unit,
    onForceImport: () -> Unit,
    booksFound: Int,
    onCopyFolder: () -> Unit,
    onCopyFiles: () -> Unit,
    onLinkFolder: (() -> Unit)?,
    fontsFound: Int,
    onImportFonts: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    showIncognitoStrip: Boolean = false
) {
    ChapterScreen(
        title = stringResource(Res.string.import_title),
        onBack = onBack,
        modifier = modifier,
        showIncognitoStrip = showIncognitoStrip
    ) {
        item {
            SyncFolder(
                folderName, isPermissionGranted, isAutoImportEnabled,
                onAutoImportChanged, onRequestPermission, onSelectFolder, onSync, onForceImport
            )
        }
        item {
            ChapterSection(stringResource(Res.string.import_other_ways))
            ClickablePreference(
                title = stringResource(Res.string.import_copy_folder_title),
                summary = stringResource(Res.string.import_copy_folder_description, booksFound),
                onClick = onCopyFolder
            )
            ClickablePreference(
                title = stringResource(Res.string.import_copy_file_title),
                summary = stringResource(Res.string.import_copy_file_description),
                onClick = onCopyFiles
            )
            if (onLinkFolder != null) {
                ClickablePreference(
                    title = stringResource(Res.string.import_link_folder_title),
                    summary = stringResource(
                        if (isPermissionGranted) Res.string.import_link_folder_description else Res.string.import_permission_needed
                    ),
                    onClick = onLinkFolder
                )
            }
        }
        item {
            ChapterSection(stringResource(Res.string.import_fonts_title))
            ClickablePreference(
                title = stringResource(Res.string.import_fonts_action_title),
                summary = stringResource(Res.string.import_fonts_action_description, fontsFound),
                onClick = onImportFonts
            )
        }
    }
}

/** The folder whose books are the library: most people never need anything else on this screen. */
@Composable
private fun SyncFolder(
    folderName: String?,
    isPermissionGranted: Boolean,
    isAutoImportEnabled: Boolean,
    onAutoImportChanged: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onSelectFolder: () -> Unit,
    onSync: () -> Unit,
    onForceImport: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            text = stringResource(
                if (isPermissionGranted) Res.string.import_sync_folder_description
                else Res.string.for_this_to_work_you_must_grant_permission_to_access_external_storage
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (isPermissionGranted && folderName != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(onClickLabel = stringResource(Res.string.change_folder), onClick = onSelectFolder)
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = folderName,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = Literata,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = stringResource(Res.string.import_change),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        val (label, action) = when {
            !isPermissionGranted -> Res.string.request_permissions to onRequestPermission
            folderName == null -> Res.string.select_sync_folder to onSelectFolder
            else -> Res.string.import_look_for_books to onSync
        }
        Button(onClick = action, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = MaterialTheme.shapes.small) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
        }
    }
    if (isPermissionGranted && folderName != null) {
        SwitchPreference(
            title = stringResource(Res.string.auto_import_on_start),
            summary = stringResource(Res.string.import_auto_summary),
            checked = isAutoImportEnabled,
            onCheckedChange = onAutoImportChanged
        )
        ClickablePreference(
            title = stringResource(Res.string.import_read_again),
            summary = stringResource(Res.string.import_read_again_summary),
            onClick = onForceImport
        )
    }
}
