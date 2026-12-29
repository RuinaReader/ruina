/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.screens.audiobooks

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import org.eu.nl.syu.yareader.ui.AppScreens

fun NavGraphBuilder.audiobookGraph(app: AppScreens) {
    val navController = app.navController

    /** The user may have turned audiobooks off while one of these screens was behind the settings. */
    @Composable
    fun IfWanted(content: @Composable () -> Unit) {
        if (app.hasAudiobooks) Surface(modifier = Modifier.fillMaxSize(), content = content)
        else LaunchedEffect(Unit) { app.back() }
    }

    fun openPlayer(bookId: Long) = navController.navigate(AudioPlayerRoute(bookId)) { launchSingleTop = true }

    composable<AudiobooksRoute> {
        IfWanted {
            AudiobooksScreen(
                onOpenAudiobook = { bookId -> navController.navigate(AudiobookOverviewRoute(bookId)) },
                onOpenPlayer = ::openPlayer
            )
        }
    }

    composable<AudiobookOverviewRoute> { entry ->
        val bookId = entry.toRoute<AudiobookOverviewRoute>().bookId
        IfWanted {
            AudiobookScreen(
                bookId = bookId,
                showIncognitoStrip = app.hasStatusStrip,
                onBack = app::back,
                onOpenPlayer = { openPlayer(bookId) },
                onEdit = { navController.navigate(AudiobookInfoRoute(bookId)) },
                onOrderChapters = { navController.navigate(AudiobookChapterOrderRoute(bookId)) }
            )
        }
    }

    composable<AudiobookInfoRoute> { entry ->
        IfWanted { AudiobookEditScreen(entry.toRoute<AudiobookInfoRoute>().bookId, app.hasStatusStrip, onBack = app::back) }
    }

    composable<AudiobookChapterOrderRoute> { entry ->
        IfWanted { ChapterOrderScreen(entry.toRoute<AudiobookChapterOrderRoute>().bookId, app.hasStatusStrip, onBack = app::back) }
    }

    composable<AudioPlayerRoute> { entry ->
        Surface(modifier = Modifier.fillMaxSize()) {
            AudioPlayerScreen(entry.toRoute<AudioPlayerRoute>().bookId, app.hasStatusStrip, onBack = app::back)
        }
    }
}
