/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.screens.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden
import org.eu.nl.syu.yareader.ui.screens.reader.ProgressState
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderProgressOverlay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProgressDebugScreen(showIncognitoStrip: Boolean = false, onNavigateBack: () -> Unit) {
    var showOverlay by remember { mutableStateOf(false) }
    var taskName by remember { mutableStateOf("Loading book…") }
    var progress by remember { mutableStateOf(0f) }
    var isIndeterminate by remember { mutableStateOf(false) }
    var filePath by remember { mutableStateOf("/storage/emulated/0/Books/My Novel.epub") }
    var title by remember { mutableStateOf<String?>("The Great Novel") }
    var authors by remember { mutableStateOf<String?>("Jane Doe, John Smith") }
    var format by remember { mutableStateOf<String?>("EPUB") }

    val currentState = ProgressState(
        taskName = taskName,
        progress = progress.toInt(),
        isIndeterminate = isIndeterminate,
        filePath = filePath,
        title = title,
        authors = authors,
        format = format
    )

    Surface(modifier = Modifier.fillMaxSize().statusBarPaddingIfHidden(showIncognitoStrip)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Progress Overlay Debug",
                style = MaterialTheme.typography.headlineSmall
            )

            Text(
                text = "Configure and preview the progress overlay with various states.",
                style = MaterialTheme.typography.bodySmall
            )

            HorizontalDivider()

            Text(
                text = "Preset Scenarios",
                style = MaterialTheme.typography.titleMedium
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PresetChip("Indeterminate", onClick = {
                    taskName = "Saving images…"
                    isIndeterminate = true
                    progress = 0f
                    title = null
                    authors = null
                    format = null
                })
                PresetChip("Loading 25%", onClick = {
                    taskName = "Loading book…"
                    progress = 25f
                    isIndeterminate = false
                    title = "The Great Novel"
                    authors = "Jane Doe"
                    format = "EPUB"
                })
                PresetChip("Loading 75%", onClick = {
                    taskName = "Formatting…"
                    progress = 75f
                    isIndeterminate = false
                    title = "The Great Novel"
                    authors = "Jane Doe"
                    format = "EPUB"
                })
                PresetChip("Save Complete", onClick = {
                    taskName = "Saving images…"
                    progress = 100f
                    isIndeterminate = false
                    title = "My Book"
                    authors = null
                    format = null
                })
                PresetChip("Long Title", onClick = {
                    taskName = "Loading book…"
                    progress = 50f
                    isIndeterminate = false
                    title = "The Extremely Long and Very Descriptive Title of a Magnificent Book That Goes On and On"
                    authors = "A Very Long Author Name, Another Author, And Yet Another"
                    format = "PDF"
                })
                PresetChip("Minimal", onClick = {
                    taskName = "Loading…"
                    progress = 42f
                    isIndeterminate = false
                    title = null
                    authors = null
                    format = null
                })
            }

            HorizontalDivider()

            Text(
                text = "Task Name",
                style = MaterialTheme.typography.titleMedium
            )
            OutlinedTextField(
                value = taskName,
                onValueChange = { taskName = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Task name") }
            )

            Text(
                text = "Progress",
                style = MaterialTheme.typography.titleMedium
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Switch(
                    checked = isIndeterminate,
                    onCheckedChange = { isIndeterminate = it }
                )
                Text("Indeterminate")
            }
            if (!isIndeterminate) {
                Slider(
                    value = progress,
                    onValueChange = { progress = it },
                    valueRange = 0f..100f,
                    steps = 99,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "${progress.toInt()}%",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            Text(
                text = "Book Metadata",
                style = MaterialTheme.typography.titleMedium
            )

            OutlinedTextField(
                value = title ?: "",
                onValueChange = { title = it.ifBlank { null } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Title (blank to hide)") },
                singleLine = true
            )
            OutlinedTextField(
                value = authors ?: "",
                onValueChange = { authors = it.ifBlank { null } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Authors (blank to hide)") },
                singleLine = true
            )
            OutlinedTextField(
                value = format ?: "",
                onValueChange = { format = it.ifBlank { null } },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Format (blank to hide)") },
                singleLine = true
            )
            OutlinedTextField(
                value = filePath,
                onValueChange = { filePath = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("File path") },
                singleLine = true
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { showOverlay = true },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Show Overlay")
                }
                OutlinedButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Back")
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }

    if (showOverlay) {
        Dialog(
            onDismissRequest = { showOverlay = false },
            properties = DialogProperties(
                dismissOnBackPress = true,
                dismissOnClickOutside = false,
                usePlatformDefaultWidth = false
            )
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ReaderProgressOverlay(state = currentState)
            }
        }
    }
}

@Composable
private fun PresetChip(label: String, onClick: () -> Unit) {
    FilterChip(selected = false, onClick = onClick, label = { Text(label) })
}
