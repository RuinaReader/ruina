package org.eu.nl.syu.yareader.ui.screens.reader

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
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
    onClose: () -> Unit = { navController.popBackStack() }
) {
    val viewModel: ReaderViewModel = viewModel()
    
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
    
    // TODO Phase 2 Stage B: Replace placeholder with actual ReaderView
    // For now, show a placeholder to verify route integration works
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Reader Placeholder\n\n" +
                    "File: ${route.filePath}\n" +
                    "Page: ${route.pageNo}\n" +
                    "Session: ${route.readerSessionId.take(8)}...",
            modifier = Modifier.fillMaxSize(0.8f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
