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

package org.eu.nl.syu.yareader.ui.screens.settings.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChange
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoice
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoiceKey
import org.eu.nl.syu.yareader.backup.ReadingInfoImportConflict
import org.eu.nl.syu.yareader.backup.ReadingInfoImportField
import org.eu.nl.syu.yareader.backup.ReadingInfoImportMode
import org.eu.nl.syu.yareader.backup.ReadingInfoImportPreview
import org.eu.nl.syu.yareader.ui.components.ChapterActions
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** What an import would change, and for every book which of the two versions to keep. */
@Composable
internal fun ReadingInfoImportReviewScreen(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val preview by viewModel.importPreview.collectAsState()
    val isBusy = preview.loading || preview.committing
    val isEmpty = preview.errorMessage != null && preview.importedCount == 0
    ChapterScreen(
        title = stringResource(Res.string.import_review_title),
        subtitle = when {
            preview.loading -> stringResource(Res.string.import_review_loading)
            preview.committing -> stringResource(Res.string.import_review_committing)
            isEmpty -> null
            else -> stringResource(Res.string.import_review_summary, preview.importedCount, preview.conflictCount)
        },
        onBack = onBack,
        showIncognitoStrip = showIncognitoStrip,
        bar = if (isBusy || isEmpty) null else {
            { ChapterActions(stringResource(Res.string.import_review_apply), viewModel::confirmReadingInfoImport, viewModel::cancelReadingInfoImport) }
        }
    ) {
        if (isBusy) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp)) }
            return@ChapterScreen
        }
        preview.errorMessage?.let { message ->
            item {
                Text(
                    text = message,
                    modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 12.dp),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (isEmpty) return@ChapterScreen
        item { ImportMode(preview, viewModel::setReadingInfoImportMode) }
        if (preview.conflicts.isNotEmpty()) {
            item {
                ChapterSection(stringResource(Res.string.import_review_differences))
                Row(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN - 12.dp)) {
                    TextButton(onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Local) }) {
                        Text(stringResource(Res.string.import_review_keep_local_all))
                    }
                    TextButton(onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Imported) }) {
                        Text(stringResource(Res.string.import_review_use_imported_all))
                    }
                }
            }
        }
        items(preview.conflicts, key = { it.fingerprint }) { conflict -> Conflict(conflict, preview, viewModel) }
    }
}

@Composable
private fun ImportMode(preview: ReadingInfoImportPreview, onChange: (ReadingInfoImportMode) -> Unit) {
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val also = listOfNotNull(
            stringResource(Res.string.export_app_settings).takeIf { preview.settingsIncluded },
            stringResource(Res.string.export_reading_history).takeIf { preview.historyIncluded }
        )
        if (also.isNotEmpty()) {
            Text(
                text = stringResource(Res.string.import_review_also, also.joinToString(", ")),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        val modes = listOf(ReadingInfoImportMode.Merge to Res.string.import_mode_merge, ReadingInfoImportMode.Overwrite to Res.string.import_mode_overwrite)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            modes.forEachIndexed { index, (mode, label) ->
                SegmentedButton(
                    selected = preview.mode == mode,
                    onClick = { onChange(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                    label = { Text(stringResource(label)) }
                )
            }
        }
        val isMerge = preview.mode == ReadingInfoImportMode.Merge
        Text(
            text = stringResource(if (isMerge) Res.string.import_mode_merge_description else Res.string.import_mode_overwrite_description),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isMerge) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun Conflict(conflict: ReadingInfoImportConflict, preview: ReadingInfoImportPreview, viewModel: SettingsViewModel) {
    val choice = preview.choiceByFingerprint[conflict.fingerprint] ?: ReadingInfoImportChoice.Imported
    Column(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = conflict.displayName,
            style = MaterialTheme.typography.titleMedium,
            fontFamily = Literata,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        for (change in conflict.changes) {
            val field = change.field
            val chosen = field?.let { preview.choiceByFieldKey[ReadingInfoImportChoiceKey(conflict.fingerprint, it)] }
                ?: if (choice == ReadingInfoImportChoice.Local) choice else ReadingInfoImportChoice.Imported
            Difference(change, chosen, onChoose = { version ->
                if (field == null) {
                    viewModel.setReadingInfoImportChoice(conflict.fingerprint, version)
                } else {
                    viewModel.setReadingInfoImportChoice(conflict.fingerprint, field, version)
                }
            })
        }
    }
    HorizontalDivider(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun Difference(change: ReadingInfoImportChange, chosen: ReadingInfoImportChoice, onChoose: (ReadingInfoImportChoice) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = stringResource(change.field.label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Version(
                stringResource(Res.string.import_review_on_device), change.localValue,
                isChosen = chosen == ReadingInfoImportChoice.Local, modifier = Modifier.weight(1f)
            ) { onChoose(ReadingInfoImportChoice.Local) }
            Version(
                stringResource(Res.string.import_review_in_backup), change.importedValue,
                isChosen = chosen != ReadingInfoImportChoice.Local, modifier = Modifier.weight(1f)
            ) { onChoose(ReadingInfoImportChoice.Imported) }
        }
    }
}

@Composable
private fun Version(source: String, value: String, isChosen: Boolean, modifier: Modifier, onChoose: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        selected = isChosen,
        onClick = onChoose,
        modifier = modifier.fillMaxHeight(),
        shape = MaterialTheme.shapes.small,
        color = if (isChosen) colors.primaryContainer else colors.surfaceContainerLow,
        contentColor = if (isChosen) colors.onPrimaryContainer else colors.onSurfaceVariant,
        border = BorderStroke(if (isChosen) 2.dp else 1.dp, if (isChosen) colors.primary else colors.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.Start) {
            Text(text = source, style = MaterialTheme.typography.labelMedium)
            Text(
                text = value.ifEmpty { stringResource(Res.string.import_review_empty_value) },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 6,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private val ReadingInfoImportField.label: StringResource
    get() = when (this) {
        ReadingInfoImportField.Title -> Res.string.title
        ReadingInfoImportField.Authors -> Res.string.authors
        ReadingInfoImportField.Series -> Res.string.series
        ReadingInfoImportField.ReadingStatus -> Res.string.reading_status
        ReadingInfoImportField.Rating -> Res.string.rating
        ReadingInfoImportField.PercentRead -> Res.string.import_review_percent_read
        ReadingInfoImportField.ReadingTime -> Res.string.import_review_reading_time
        ReadingInfoImportField.Bookmarks -> Res.string.action_bookmarks
    }
