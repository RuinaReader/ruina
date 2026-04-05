package org.eu.nl.syu.yareader.viewmodel

enum class StartupPhase {
    Idle,
    ResolvingIntent,
    LoadingSettings,
    BindingDatabase,
    InitializingEngine,
    ScanningStorage,
    PreparingUi,
    Ready,
    Failed
}

data class StartupUiState(
    val phase: StartupPhase = StartupPhase.Idle,
    val message: String = "",
    val progress: Int = 0,
    val indeterminate: Boolean = true,
    val errorMessage: String? = null,
) {
    val isReady: Boolean
        get() = phase == StartupPhase.Ready

    val isFailed: Boolean
        get() = phase == StartupPhase.Failed
}
