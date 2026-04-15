package org.eu.nl.syu.yareader.ui.screens.licenses

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.R
import androidx.compose.ui.platform.LocalContext
import java.io.BufferedReader
import java.io.InputStreamReader
import androidx.core.text.HtmlCompat

@Composable
fun LicenseDetailScreen(
    license: LicenseEntry,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val text = remember(license.assetFileName) { loadAssetAsPlainText(context, "licenses/${license.assetFileName}") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(license.displayName) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(text = license.licenseName, style = MaterialTheme.typography.titleMedium)
            Text(text = "\n", modifier = Modifier.padding(4.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun loadAssetAsPlainText(context: Context, assetPath: String): String {
    return try {
        val html = context.assets.open(assetPath).use { input ->
            BufferedReader(InputStreamReader(input)).use { it.readText() }
        }
        // Convert HTML to plain text for Compose display
        HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
    } catch (e: Exception) {
        "(Failed to load license text: ${e.message})"
    }
}
