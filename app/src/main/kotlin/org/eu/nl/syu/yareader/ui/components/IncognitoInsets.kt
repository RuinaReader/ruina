package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R

fun Modifier.statusBarPaddingIfHidden(showStatusBar: Boolean): Modifier =
    if (showStatusBar) this else this.statusBarsPadding()

@Deprecated("Use statusBarPaddingIfHidden")
fun Modifier.incognitoStatusBarsPadding(showIncognitoStrip: Boolean): Modifier =
    if (showIncognitoStrip) this else this.statusBarsPadding()

@Composable
fun statusBarScaffoldContentWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Deprecated("Use statusBarScaffoldContentWindowInsets")
@Composable
fun incognitoScaffoldContentWindowInsets(showIncognitoStrip: Boolean): WindowInsets =
    if (showIncognitoStrip) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets

@Composable
fun statusBarTopAppBarWindowInsets(showStatusBar: Boolean): WindowInsets =
    if (showStatusBar) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets

@Deprecated("Use statusBarTopAppBarWindowInsets")
@Composable
fun incognitoTopAppBarWindowInsets(showIncognitoStrip: Boolean): WindowInsets =
    if (showIncognitoStrip) WindowInsets(0, 0, 0, 0) else TopAppBarDefaults.windowInsets

@Composable
fun IncognitoModeStrip(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.statusBarsPadding(),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.VisibilityOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.incognito_mode),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
