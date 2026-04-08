package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.core.SRLog

class StartupViewModel(application: Application) : AndroidViewModel(application) {
    private val log = SRLog.create("startup.viewmodel")

    private val _uiState = MutableStateFlow(StartupUiState())
    val uiState: StateFlow<StartupUiState> = _uiState.asStateFlow()

    private val _completed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val completed: SharedFlow<Unit> = _completed.asSharedFlow()

    fun update(phase: StartupPhase, message: String, progress: Int, indeterminate: Boolean = progress < 100) {
        val previous = _uiState.value
        if (previous.phase == StartupPhase.Ready && phase != StartupPhase.Ready) {
            log.warn("ignoring startup regression after ready: ${previous.phase} -> $phase")
            return
        }

        val normalizedProgress = progress.coerceIn(0, 100)
        val next = StartupUiState(
            phase = phase,
            message = message,
            progress = normalizedProgress,
            indeterminate = indeterminate
        )
        if (previous.phase != next.phase ||
            (previous.progress != next.progress && (next.progress == 0 || next.progress == 100))
        ) {
            log.debug(
                "startup state: ${previous.phase}(${previous.progress}) -> " +
                    "${next.phase}(${next.progress}), message='${next.message}'"
            )
        }
        _uiState.value = next
    }

    fun markReady() {
        val previous = _uiState.value
        if (previous.phase == StartupPhase.Ready) {
            log.debug("markReady() ignored: already ready")
            return
        }
        _uiState.value = StartupUiState(
            phase = StartupPhase.Ready,
            message = "Ready",
            progress = 100,
            indeterminate = false
        )
        val emitted = _completed.tryEmit(Unit)
        log.info("startup marked ready (from ${previous.phase}); completion emitted=$emitted")
    }

    fun markFailed(message: String) {
        val previous = _uiState.value
        log.error("startup flow failed at ${previous.phase}: $message")
        _uiState.value = StartupUiState(
            phase = StartupPhase.Failed,
            message = "Startup failed",
            progress = 0,
            indeterminate = false,
            errorMessage = message
        )
    }

    fun reset() {
        log.info("startup state reset")
        _uiState.value = StartupUiState()
    }
}
