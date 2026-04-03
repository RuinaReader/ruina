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

package org.eu.nl.syu.yareader.ui.screens.settings.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.backup.ReadingInfoImportChoice
import org.eu.nl.syu.yareader.backup.ReadingInfoImportConflict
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
                        onChoiceChange = { viewModel.setReadingInfoImportChoice(conflict.fingerprint, it) }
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
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.import_review_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.import_review_summary, preview.importedCount, preview.conflictCount))
            if (preview.settingsIncluded) {
                Text(stringResource(R.string.import_review_settings_included), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.import_mode_review_description), style = MaterialTheme.typography.bodySmall)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Imported) }) {
                    Text(stringResource(R.string.import_review_use_imported_all))
                }
                OutlinedButton(onClick = { viewModel.setReadingInfoImportChoice(ReadingInfoImportChoice.Local) }) {
                    Text(stringResource(R.string.import_review_keep_local_all))
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.confirmReadingInfoImport() }) {
                    Text(stringResource(R.string.import_review_apply))
                }
                TextButton(onClick = { viewModel.setReadingInfoImportMode(ReadingInfoImportMode.Merge) }) {
                    Text(stringResource(R.string.import_mode_merge))
                }
                TextButton(onClick = { viewModel.setReadingInfoImportMode(ReadingInfoImportMode.Overwrite) }) {
                    Text(stringResource(R.string.import_mode_overwrite))
                }
                TextButton(onClick = { viewModel.cancelReadingInfoImport() }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        }
    }
}

@Composable
private fun ImportConflictCard(
    conflict: ReadingInfoImportConflict,
    choice: ReadingInfoImportChoice,
    onChoiceChange: (ReadingInfoImportChoice) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(conflict.displayName, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.import_review_conflict_count, conflict.changes.size))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = choice == ReadingInfoImportChoice.Local,
                    onClick = { onChoiceChange(ReadingInfoImportChoice.Local) },
                    label = { Text(stringResource(R.string.import_review_keep_local)) }
                )
                FilterChip(
                    selected = choice == ReadingInfoImportChoice.Imported,
                    onClick = { onChoiceChange(ReadingInfoImportChoice.Imported) },
                    label = { Text(stringResource(R.string.import_review_use_imported)) }
                )
            }

            HorizontalDivider()

            conflict.changes.forEach { change ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(change.labelResId), style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ValueColumn(title = stringResource(R.string.import_review_local), value = change.localValue)
                        ValueColumn(title = stringResource(R.string.import_review_imported), value = change.importedValue)
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.ValueColumn(title: String, value: String) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value.ifEmpty { stringResource(R.string.import_review_empty_value) })
    }
}
