package org.eu.nl.syu.yareader.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.incognitoScaffoldContentWindowInsets
import org.eu.nl.syu.yareader.ui.components.incognitoStatusBarsPadding
import org.eu.nl.syu.yareader.ui.components.incognitoTopAppBarWindowInsets
import org.eu.nl.syu.yareader.ui.components.WavyHorizontalDivider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    version: String,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit
    ) {
    val context = LocalContext.current

    Scaffold(
        contentWindowInsets = incognitoScaffoldContentWindowInsets(showIncognitoStrip),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.title_activity_about)) },
                windowInsets = incognitoTopAppBarWindowInsets(showIncognitoStrip),
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .incognitoStatusBarsPadding(showIncognitoStrip)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(0.dp, 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Surface(
                    modifier = Modifier.size(108.dp),
                ) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_logo),
                            contentDescription = stringResource(R.string.app_name),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            Text(stringResource(R.string.app_name), fontSize = 28.sp, fontWeight = FontWeight.Bold)

            WavyHorizontalDivider(
                modifier = Modifier.fillMaxWidth().height(10.dp)
            )

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.version_s, version), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.build_type_s, BuildConfig.BUILD_TYPE), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            WavyHorizontalDivider(
                modifier = Modifier.fillMaxWidth().height(10.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                IconButton(onClick = {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://gitlab.com/syulze/YAReader"))
                    context.startActivity(intent)
                }) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_gitlab),
                        contentDescription = "GitLab",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}
