package org.eu.nl.syu.yareader.ui.screens.reader

import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.SRLog
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel

private val log = SRLog.create("ReaderScreen")

/**
 * Composable wrapper for Reader destination.
 *
 * Phase 2 Stage A (Reader Destination Skeleton):
 * - Creates a Compose route for the reader that embeds the native reader engine
 * - Manages reader lifecycle (engine init on entry, teardown on exit)
 * - Handles back navigation via NavController (not activity finish)
 * - Currently displays a placeholder; integration with actual ReaderView will happen in Stage B
 *
 * @param route Reader route arguments (filePath, pageNo, sessionId, returnTarget)
 * @param navController Parent NavController for route-based navigation
 * @param onClose Callback when reader route should close (back button or explicit close)
 */
@Composable
fun ReaderScreen(
    route: ReaderRoute,
    navController: NavController,
    onOpenSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCreateNativeHost: (FrameLayout) -> Unit = {},
    onDisposeNativeHost: () -> Unit = {},
    onClose: () -> Unit = { navController.popBackStack() }
) {
    val viewModel: ReaderViewModel = viewModel()
    var debugPanelOpen by remember { mutableStateOf(false) }
    
    log.debug("ReaderScreen: entered with route=${route.filePath}")
    
    // Initialize route arguments in ViewModel (persists across config changes)
    LaunchedEffect(route.filePath) {
        viewModel.initializeRoute(route)
    }
    
    // Handle reader lifecycle: engine init on entry, teardown on exit
    DisposableEffect(route.filePath) {
        log.debug("ReaderScreen: initializing reader engine for ${route.filePath}")
        
        // TODO Phase 2 Stage A: Initialize reader engine
        //  - Load ReaderEngineObjectsAccessor
        //  - Create ReaderView instance
        //  - Load book file
        //  - Restore page position from route.pageNo
        viewModel.markEngineInitialized()
        
        onDispose {
            log.debug("ReaderScreen: disposing reader engine")
            onDisposeNativeHost()
            
            // TODO Phase 2 Stage A: Teardown reader engine
            //  - Cleanup ReaderView
            //  - Save current page position
            //  - Release engine objects
            viewModel.clearEngineInitialized()
        }
    }
    
    // Back navigation: when system back is pressed, pop this route
    BackHandler(enabled = true) {
        log.debug("ReaderScreen: back pressed, closing reader")
        onClose()
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.BottomCenter
    ) {
        if (ENABLE_STAGE_B_EMBEDDED_HOST) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    FrameLayout(context).apply {
                        id = View.generateViewId()
                        onCreateNativeHost(this)
                    }
                }
            )
        }

        if (BuildConfig.DEBUG) {
            if (!debugPanelOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(onClick = { debugPanelOpen = true }) {
                        Text("Debug")
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Reader Route Active",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "File: ${route.filePath}\nPage: ${route.pageNo}\nSession: ${route.readerSessionId.take(8)}...",
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenSearch) {
                            Text("Search")
                        }
                        OutlinedButton(onClick = onOpenSettings) {
                            Text("Settings")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenAbout) {
                            Text("About")
                        }
                        OutlinedButton(onClick = onClose) {
                            Text("Back")
                        }
                        OutlinedButton(onClick = { debugPanelOpen = false }) {
                            Text("Hide")
                        }
                    }
                }
            }
        }
    }
}

private const val ENABLE_STAGE_B_EMBEDDED_HOST = true
