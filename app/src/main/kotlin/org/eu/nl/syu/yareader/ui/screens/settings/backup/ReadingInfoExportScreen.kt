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

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.flow.collect
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.backup.BackupFileNames
import org.eu.nl.syu.yareader.backup.ReadingInfoExportOptions
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme

@Composable
fun ReadingInfoExportScreen(
    viewModel: SettingsViewModel,
    onCancel: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val exportState by viewModel.readingInfoExportState.collectAsState()
    var destinationUri by remember { mutableStateOf<Uri?>(null) }
    var destinationLabel by remember { mutableStateOf(viewModel.defaultReadingInfoExportPath()) }
    var exportOptions by remember { mutableStateOf(ReadingInfoExportOptions()) }

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            destinationUri = uri
            destinationLabel = DocumentFile.fromSingleUri(context, uri)?.name ?: uri.toString()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.resetReadingInfoExportState()
    }

    BackHandler(enabled = exportState.inProgress) { }
    BackHandler(enabled = !exportState.inProgress) { if (!exportState.success) onCancel() else onFinish() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        bottomBar = {
            if (!exportState.inProgress && !exportState.success) {
                Surface(tonalElevation = 2.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = onCancel
                        ) { Text(stringResource(R.string.cancel)) }

                        Button(
                            modifier = Modifier.weight(1f),
                            onClick = {
                                viewModel.exportReadingInfo(
                                    destination = destinationUri,
                                    options = exportOptions
                                )
                            }
                        ) { Text(stringResource(R.string.export)) }
                    }
                }
            }
        }
    ) { padding ->
        when {
            exportState.inProgress -> ExportProgressContent(
                modifier = Modifier.padding(padding),
                title = stringResource(R.string.exporting_reading_info)
            )
            exportState.success -> ExportSuccessContent(
                modifier = Modifier.padding(padding),
                destination = exportState.destinationLabel ?: destinationLabel,
                onDone = onFinish
            )
            else -> Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(text = stringResource(R.string.export_reading_info), style = androidx.compose.material3.MaterialTheme.typography.headlineSmall)
                Text(text = stringResource(R.string.tap_to_export_reading_info), style = MaterialTheme.typography.bodyMedium)
                exportState.errorMessage?.let { Text(text = it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }

                Card {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.export_destination), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = destinationLabel,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        OutlinedButton(onClick = {
                            val defaultName = viewModel.exportReadingInfoFileName(exportOptions.compressionEnabled)
                            createDocumentLauncher.launch(defaultName)
                        }) {
                            Icon(imageVector = Icons.Outlined.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.padding(4.dp))
                            Text(stringResource(R.string.change_location))
                        }
                    }
                }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Card {
                            Text(
                                stringResource(R.string.what_to_export),
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.fillMaxWidth().padding(16.dp)
                            )
                        }
                        ExportCheckItem(
                            text = stringResource(R.string.export_book_information),
                            checked = exportOptions.bookInformation,
                            onCheckedChange = { exportOptions = exportOptions.copy(bookInformation = it) }
                        )
                        ExportCheckItem(
                            text = stringResource(R.string.export_reading_history),
                            checked = exportOptions.readingHistory,
                            onCheckedChange = { exportOptions = exportOptions.copy(readingHistory = it) }
                        )
                        ExportCheckItem(
                            text = stringResource(R.string.export_app_settings),
                            checked = exportOptions.appSettings,
                            onCheckedChange = { exportOptions = exportOptions.copy(appSettings = it) }
                        )
                        ExportToggleItem(
                            text = stringResource(R.string.export_compression),
                            checked = exportOptions.compressionEnabled,
                            onCheckedChange = { exportOptions = exportOptions.copy(compressionEnabled = it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExportCheckItem(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = text, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun ExportToggleItem(
    text: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = text, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ExportProgressContent(
    modifier: Modifier = Modifier,
    title: String,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(modifier = Modifier.padding(8.dp))
        Text(title)
    }
}

@Composable
private fun ExportSuccessContent(
    modifier: Modifier = Modifier,
    destination: String,
    onDone: () -> Unit,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(imageVector = Icons.Outlined.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.padding(8.dp))
        Text(stringResource(R.string.successfully_exported))

        // Extra space between the success title and the exported path
        Spacer(modifier = Modifier.height(16.dp))

        // Destination path shown in a card and allowed to wrap fully (no ellipsis)
        Card(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = destination,
                modifier = Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        Spacer(modifier = Modifier.height(24.dp))
        Button(onClick = onDone) { Text(stringResource(R.string.done)) }
    }
}
