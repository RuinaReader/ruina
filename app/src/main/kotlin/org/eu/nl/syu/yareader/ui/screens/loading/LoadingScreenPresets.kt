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

package org.eu.nl.syu.yareader.ui.screens.loading

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.ViewModule
import org.eu.nl.syu.yareader.viewmodel.ReaderViewModel
import org.eu.nl.syu.yareader.viewmodel.StartupPhase

fun startupLoadingSteps(storageEnabled: Boolean = true): List<LoadingScreenStep<StartupPhase>> = listOf(
    LoadingScreenStep("Launch", Icons.Outlined.PlayArrow, StartupPhase.ResolvingIntent),
    LoadingScreenStep("Settings", Icons.Outlined.Settings, StartupPhase.LoadingSettings),
    LoadingScreenStep("DB", Icons.Outlined.Storage, StartupPhase.BindingDatabase),
    LoadingScreenStep("Storage", Icons.Outlined.FolderOpen, StartupPhase.ScanningStorage, enabled = storageEnabled),
    LoadingScreenStep("Engine", Icons.Outlined.AutoFixHigh, StartupPhase.InitializingEngine),
    LoadingScreenStep("UI", Icons.Outlined.ViewModule, StartupPhase.PreparingUi),
)

fun readerLoadingSteps(): List<LoadingScreenStep<ReaderViewModel.ReaderLoadingPhase>> = listOf(
    LoadingScreenStep("Resolve", Icons.Outlined.PlayArrow, ReaderViewModel.ReaderLoadingPhase.ResolvingSource),
    LoadingScreenStep("Access", Icons.Outlined.LockOpen, ReaderViewModel.ReaderLoadingPhase.CheckingAccess),
    LoadingScreenStep("Metadata", Icons.Outlined.Description, ReaderViewModel.ReaderLoadingPhase.LoadingMetadata),
    LoadingScreenStep("Engine", Icons.Outlined.AutoFixHigh, ReaderViewModel.ReaderLoadingPhase.PreparingEngine),
    LoadingScreenStep("Settings", Icons.Outlined.Settings, ReaderViewModel.ReaderLoadingPhase.ApplyingSettings),
    LoadingScreenStep("Ready", Icons.Outlined.CheckCircleOutline, ReaderViewModel.ReaderLoadingPhase.RenderingFirstPage),
)
