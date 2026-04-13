/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.viewmodel

import org.eu.nl.syu.yareader.ui.screens.loading.LoadingUiState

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
    override val phase: StartupPhase = StartupPhase.Idle,
    override val message: String = "",
    override val defaultMessage: String = "Starting up",
    override val progress: Int = 0,
    override val indeterminate: Boolean = true,
    override val errorMessage: String? = null,
    override val errorDetails: String? = null,
) : LoadingUiState<StartupPhase> {
    override val isComplete: Boolean
        get() = phase == StartupPhase.Ready

    override val isFailed: Boolean
        get() = phase == StartupPhase.Failed

    val isReady: Boolean
        get() = isComplete
}
