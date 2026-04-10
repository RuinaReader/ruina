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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.navigation.NavigationCoordinator
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden

@Composable
fun NavigationDebugScreen(
    launchSource: String,
    returnTarget: String,
    readerSessionId: String?,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit
) {
    val entriesState = remember { mutableStateOf(NavigationCoordinator.getRecentTraceEntries().asReversed()) }

    Surface(modifier = Modifier.fillMaxSize().statusBarPaddingIfHidden(showIncognitoStrip)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Navigation Debug",
                style = MaterialTheme.typography.headlineSmall
            )

            Text(text = "launchSource: $launchSource", style = MaterialTheme.typography.bodyMedium)
            Text(text = "returnTarget: $returnTarget", style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "readerSessionId: ${readerSessionId ?: "<none>"}",
                style = MaterialTheme.typography.bodyMedium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = {
                    entriesState.value = NavigationCoordinator.getRecentTraceEntries().asReversed()
                }) {
                    Text("Refresh")
                }
                OutlinedButton(onClick = onNavigateBack) {
                    Text("Back")
                }
            }

            HorizontalDivider()

            if (entriesState.value.isEmpty()) {
                Text(
                    text = "No navigation events recorded yet.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entriesState.value) { entry ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${NavigationCoordinator.formatTimestamp(entry.timestampMs)} - ${entry.from}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(text = entry.event, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
