package org.eu.nl.syu.yareader.viewmodel

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import org.eu.nl.syu.yareader.ui.screens.reader.ReaderRoute
import java.util.UUID

/**
 * Manages reader state across Compose routes and process recreation.
 *
 * Phase 2: Reader is owned by Compose navigation, not by ReaderActivity fields.
 * This ViewModel:
 * - Backs reader route arguments with SavedStateHandle for persistence
 * - Manages reader session lifecycle (init, teardown, restoration)
 * - Provides read-only state interfaces for Compose observability
 */
class ReaderViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {
    
    companion object {
        private const val KEY_READER_ROUTE = "readerRoute"
        private const val KEY_ENGINE_INITIALIZED = "engineInitialized"
    }
    
    /**
     * Current reader route (immutable). Persisted via SavedStateHandle.
     */
    val readerRoute: State<ReaderRoute?> = mutableStateOf(
        savedStateHandle.get<ReaderRoute>(KEY_READER_ROUTE)
    )
    
    /**
     * Whether reader engine has been initialized for this route.
     * Used to skip redundant engine init on configuration changes.
     */
    val isEngineInitialized: State<Boolean> = mutableStateOf(
        savedStateHandle.get<Boolean>(KEY_ENGINE_INITIALIZED) ?: false
    )
    
    /**
     * Initialize or restore reader route.
     * Called by ReaderScreen on first entry with SavedState fallback.
     *
     * @param route ReaderRoute from navigation args or null to use SavedStateHandle value
     */
    fun initializeRoute(route: ReaderRoute) {
        savedStateHandle[KEY_READER_ROUTE] = route
        (readerRoute as androidx.compose.runtime.MutableState).value = route
    }
    
    /**
     * Mark reader engine as initialized.
     * Persisted so configuration changes don't re-init engine.
     */
    fun markEngineInitialized() {
        savedStateHandle[KEY_ENGINE_INITIALIZED] = true
        (isEngineInitialized as androidx.compose.runtime.MutableState).value = true
    }
    
    /**
     * Clear engine initialized flag.
     * Called on route exit or when switching books.
     */
    fun clearEngineInitialized() {
        savedStateHandle[KEY_ENGINE_INITIALIZED] = false
        (isEngineInitialized as androidx.compose.runtime.MutableState).value = false
    }
    
    /**
     * Get current reader session ID, or generate new one if not set.
     */
    fun getOrGenerateSessionId(): String {
        val route = readerRoute.value ?: return UUID.randomUUID().toString()
        return if (route.readerSessionId.isEmpty()) {
            UUID.randomUUID().toString()
        } else {
            route.readerSessionId
        }
    }
    
    /**
     * Update page number in reader route.
     * Persists to SavedStateHandle for restoration after process kill.
     */
    fun updatePageNumber(pageNo: Int) {
        val current = readerRoute.value ?: return
        val updated = current.copy(pageNo = pageNo)
        initializeRoute(updated)
    }
    
    override fun onCleared() {
        super.onCleared()
        // Cleanup any reader-related resources here
        // Engine teardown is handled in DisposableEffect in ReaderScreen
    }
}
