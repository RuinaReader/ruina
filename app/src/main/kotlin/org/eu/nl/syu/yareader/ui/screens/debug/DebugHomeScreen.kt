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
import org.eu.nl.syu.yareader.ui.components.incognitoStatusBarsPadding

@Composable
fun DebugHomeScreen(
    showIncognitoStrip: Boolean = false,
    onNavigateToNavigation: () -> Unit,
    onNavigateToProgress: () -> Unit,
    onNavigateToStartup: () -> Unit,
    onNavigateToOnboarding: () -> Unit,
    onNavigateToBook: () -> Unit
) {
    Surface(modifier = Modifier.fillMaxSize().incognitoStatusBarsPadding(showIncognitoStrip)) {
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
