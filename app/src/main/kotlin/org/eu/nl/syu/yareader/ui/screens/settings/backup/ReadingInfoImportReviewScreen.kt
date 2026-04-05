/*
 * book reader based on crengine-ng
 * Copyright (C) 2024,2025 by Aleksey Chernov <valexlin@gmail.com>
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

@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package org.eu.nl.syu.yareader.ui.screens.settings.backup

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Percent
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoice
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoiceKey
import org.eu.nl.syu.yareader.backup.ReadingInfoImportConflict
import org.eu.nl.syu.yareader.backup.ReadingInfoImportField
import org.eu.nl.syu.yareader.backup.ReadingInfoImportMode
import org.eu.nl.syu.yareader.backup.ReadingInfoImportPreview
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel

@Composable
fun ReadingInfoImportReviewScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
) {
    val preview by viewModel.importPreview.collectAsState()

    when {
        preview.loading -> LoadingState(modifier, R.string.import_review_loading)
        preview.committing -> LoadingState(modifier, R.string.import_review_committing)
        else -> LazyColumn(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { ImportReviewHeader(preview = preview, viewModel = viewModel) }

            preview.errorMessage?.let { error ->
                item {
                    Text(
                        text = error,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            }

            if (preview.conflicts.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.import_review_no_conflicts),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }
            } else {
                items(preview.conflicts, key = { it.fingerprint }) { conflict ->
                    ImportConflictCard(
                        conflict = conflict,
                        choice = preview.choiceByFingerprint[conflict.fingerprint] ?: ReadingInfoImportChoice.Imported,
                        fieldChoices = preview.choiceByFieldKey,
                        onChoiceChange = { viewModel.setReadingInfoImportChoice(conflict.fingerprint, it) },
                        onFieldChoiceChange = { field, choice -> viewModel.setReadingInfoImportChoice(conflict.fingerprint, field, choice) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LoadingState(modifier: Modifier, titleResId: Int) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(modifier = Modifier.height(16.dp))
        Text(stringResource(titleResId))
    }
}

@Composable
private fun ImportReviewHeader(
    preview: ReadingInfoImportPreview,
    viewModel: SettingsViewModel,
) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.import_review_title), style = MaterialTheme.typography.titleLarge)

            /*
            Text(
                text = stringResource(R.string.import_review_summary, preview.importedCount, preview.conflictCount),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            */

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StatPill(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.import_review_books_changed),
                    value = preview.conflictCount.toString()
                )
                Text(text = "/", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 8.dp))
                StatPill(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.import_review_books_found),
                    value = preview.importedCount.toString()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                IncludedStatus(stringResource(R.string.export_app_settings), preview.settingsIncluded)
                IncludedStatus(stringResource(R.string.export_reading_history), preview.historyIncluded)
            }

            Text(
                text = stringResource(R.string.import_review_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            SectionLabel(text = stringResource(R.string.import_review_bulk_actions))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Imported) }
                ) {
                    IconWithLabel(icon = Icons.Outlined.DoneAll, text = stringResource(R.string.import_review_use_imported_all))
                }
                OutlinedButton(
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Local) }
                ) {
                    IconWithLabel(icon = Icons.Outlined.Devices, text = stringResource(R.string.import_review_keep_local_all))
                }
            }

            SectionLabel(text = stringResource(R.string.import_review_import_strategy))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = preview.mode == ReadingInfoImportMode.Merge,
                    onClick = { viewModel.setReadingInfoImportMode(ReadingInfoImportMode.Merge) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    icon = { Icon(imageVector = Icons.Outlined.SwapHoriz, contentDescription = null) },
                    label = { Text(stringResource(R.string.import_mode_merge)) }
                )
                SegmentedButton(
                    selected = preview.mode == ReadingInfoImportMode.Overwrite,
                    onClick = { viewModel.setReadingInfoImportMode(ReadingInfoImportMode.Overwrite) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    icon = { Icon(imageVector = Icons.Outlined.DeleteOutline, contentDescription = null) },
                    label = { Text(stringResource(R.string.import_mode_overwrite)) }
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(
                    modifier = Modifier.weight(1f),
                    onClick = { viewModel.confirmReadingInfoImport() }
                ) {
                    IconWithLabel(icon = Icons.Filled.CheckCircle, text = stringResource(R.string.import_review_apply))
                }
                TextButton(onClick = { viewModel.cancelReadingInfoImport() }) {
                    IconWithLabel(icon = Icons.Filled.Close, text = stringResource(R.string.cancel))
                }
            }
        }
    }
}

@Composable
private fun ImportConflictCard(
    conflict: ReadingInfoImportConflict,
    choice: ReadingInfoImportChoice,
    fieldChoices: Map<ReadingInfoImportChoiceKey, ReadingInfoImportChoice>,
    onChoiceChange: (ReadingInfoImportChoice) -> Unit,
    onFieldChoiceChange: (ReadingInfoImportField, ReadingInfoImportChoice) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = conflict.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = conflict.importedBook.fileInfo.fileName?.take(48).orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(
                        text = conflict.changes.size.toString(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = choice == ReadingInfoImportChoice.Local,
                    onClick = { onChoiceChange(ReadingInfoImportChoice.Local) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    icon = { Icon(imageVector = Icons.Outlined.Devices, contentDescription = null) },
                    label = { Text(stringResource(R.string.import_review_source_local)) }
                )
                SegmentedButton(
                    selected = choice == ReadingInfoImportChoice.Imported,
                    onClick = { onChoiceChange(ReadingInfoImportChoice.Imported) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    icon = { Icon(imageVector = Icons.Outlined.CloudDownload, contentDescription = null) },
                    label = { Text(stringResource(R.string.import_review_source_imported)) }
                )
                SegmentedButton(
                    selected = choice == ReadingInfoImportChoice.Custom,
                    onClick = { onChoiceChange(ReadingInfoImportChoice.Custom) },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    icon = { Icon(imageVector = Icons.Outlined.Settings, contentDescription = null) },
                    label = { Text(stringResource(R.string.import_review_source_custom)) }
                )
            }

            HorizontalDivider()

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                conflict.changes.forEach { change ->
                    val field = change.field
                    val fieldChoice = field?.let { fieldChoices[ReadingInfoImportChoiceKey(conflict.fingerprint, it)] }
                        ?: choice
                    FieldTile(
                        title = stringResource(change.labelResId),
                        field = field,
                        selected = fieldChoice,
                        localValue = change.localValue,
                        importedValue = change.importedValue,
                        onToggle = field?.let {
                            {
                                onFieldChoiceChange(
                                    it,
                                    if (fieldChoice == ReadingInfoImportChoice.Local) ReadingInfoImportChoice.Imported else ReadingInfoImportChoice.Local
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FieldTile(
    title: String,
    field: ReadingInfoImportField?,
    selected: ReadingInfoImportChoice,
    localValue: String,
    importedValue: String,
    onToggle: (() -> Unit)?,
) {
    val containerColor = when (selected) {
        ReadingInfoImportChoice.Local -> MaterialTheme.colorScheme.primaryContainer
        ReadingInfoImportChoice.Imported -> MaterialTheme.colorScheme.surfaceVariant
        ReadingInfoImportChoice.Custom -> MaterialTheme.colorScheme.tertiaryContainer
    }

    Surface(
        onClick = { onToggle?.invoke() },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(imageVector = fieldIcon(field), contentDescription = null)
                Text(text = title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                SourceBadge(selected)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ValueBox(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.import_review_local),
                    value = localValue,
                    active = selected == ReadingInfoImportChoice.Local
                )
                ValueBox(
                    modifier = Modifier.weight(1f),
                    label = stringResource(R.string.import_review_imported),
                    value = importedValue,
                    active = selected == ReadingInfoImportChoice.Imported || selected == ReadingInfoImportChoice.Custom
                )
            }
        }
    }
}

@Composable
private fun ValueBox(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    active: Boolean,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value.ifEmpty { stringResource(R.string.import_review_empty_value) }, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StatPill(modifier: Modifier = Modifier, label: String, value: String) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text = text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun IconWithLabel(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(imageVector = icon, contentDescription = null)
        Text(text)
    }
}

@Composable
private fun SourceBadge(choice: ReadingInfoImportChoice) {
    val (label, color) = when (choice) {
        ReadingInfoImportChoice.Local -> stringResource(R.string.import_review_source_local) to MaterialTheme.colorScheme.primaryContainer
        ReadingInfoImportChoice.Imported -> stringResource(R.string.import_review_source_imported) to MaterialTheme.colorScheme.surfaceVariant
        ReadingInfoImportChoice.Custom -> stringResource(R.string.import_review_source_custom) to MaterialTheme.colorScheme.tertiaryContainer
    }
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall
        )
    }
}

private fun fieldIcon(field: ReadingInfoImportField?): ImageVector {
    return when (field) {
        ReadingInfoImportField.Title -> Icons.Outlined.Book
        ReadingInfoImportField.Authors -> Icons.Outlined.Edit
        ReadingInfoImportField.Series -> Icons.Outlined.Book
        ReadingInfoImportField.ReadingStatus -> Icons.Outlined.Info
        ReadingInfoImportField.Rating -> Icons.Outlined.StarOutline
        ReadingInfoImportField.PercentRead -> Icons.Outlined.Percent
        ReadingInfoImportField.ReadingTime -> Icons.Outlined.Schedule
        ReadingInfoImportField.Bookmarks -> Icons.Outlined.BookmarkBorder
        null -> Icons.Outlined.Settings
    }
}

@Composable
private fun IncludedStatus(label: String, included: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (included) Icons.Filled.CheckCircle else Icons.Filled.Close,
            contentDescription = null,
            tint = if (included) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp)
        )
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

