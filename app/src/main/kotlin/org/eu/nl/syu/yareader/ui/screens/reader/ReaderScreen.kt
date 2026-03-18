package org.eu.nl.syu.yareader.ui.screens.reader

import android.view.View
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import org.eu.nl.syu.yareader.ActivityControl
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
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    route: ReaderRoute,
    navController: NavController,
    activityControl: ActivityControl? = null,
    isFullscreen: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onCreateNativeHost: (FrameLayout) -> Unit = {},
    onDisposeNativeHost: () -> Unit = {},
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

    Scaffold(
        contentWindowInsets = if (isFullscreen) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
        topBar = {
            if (!isFullscreen) {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = route.filePath.substringAfterLast('/'),
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = onOpenSearch) {
                            Icon(Icons.Default.Search, contentDescription = "Search")
                        }
                        IconButton(onClick = { activityControl?.openReaderMenu() }) {
                            Icon(Icons.Default.Menu, contentDescription = "Menu")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)
                    )
                )
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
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

        }
    }
}

private const val ENABLE_STAGE_B_EMBEDDED_HOST = true
