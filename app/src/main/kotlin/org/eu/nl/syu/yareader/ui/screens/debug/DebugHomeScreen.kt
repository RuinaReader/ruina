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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden

@Composable
fun DebugHomeScreen(
    showIncognitoStrip: Boolean = false,
    onNavigateToNavigation: () -> Unit,
    onNavigateToProgress: () -> Unit,
    onNavigateToStartup: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
    onNavigateToBook: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize().statusBarPaddingIfHidden(showIncognitoStrip)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(text = "Debug", modifier = Modifier.fillMaxWidth())
            HorizontalDivider()
            Button(onClick = onNavigateToNavigation, modifier = Modifier.fillMaxWidth()) {
                Text("Navigation debug")
            }
            Button(onClick = onNavigateToProgress, modifier = Modifier.fillMaxWidth()) {
                Text("Progress debug")
            }
            Button(onClick = onNavigateToStartup, modifier = Modifier.fillMaxWidth()) {
                Text("Startup debug")
            }
            Button(onClick = onNavigateToOnboarding, modifier = Modifier.fillMaxWidth()) {
                Text("Onboarding debug")
            }
            OutlinedButton(onClick = onNavigateToBook, modifier = Modifier.fillMaxWidth()) {
                Text("Book database debug")
            }
        }
    }
}
