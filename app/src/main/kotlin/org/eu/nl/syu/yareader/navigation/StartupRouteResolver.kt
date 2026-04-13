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

package org.eu.nl.syu.yareader.navigation

import org.eu.nl.syu.yareader.LibraryActivity
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.PropNames

sealed interface StartupDecision {
    data class Navigate(
        val event: AppNavigationEvent,
        val closeCurrentAfterNavigate: Boolean = false
    ) : StartupDecision
}

object StartupRouteResolver {

    private val log = SRLog.create("startup.route")

    fun resolve(startupAction: Int): StartupDecision {
        val normalizedAction = normalize(startupAction)
        val decision = when (normalizedAction) {
            PropNames.App.STARTUP_ACTION_LIBRARY -> StartupDecision.Navigate(
                event = AppNavigationEvent.OpenLibrary(
                    pageNo = 1,
                    launchSource = LibraryLaunchSource.STARTUP,
                    returnTarget = LibraryReturnTarget.NONE
                ),
                closeCurrentAfterNavigate = true
            )

            PropNames.App.STARTUP_ACTION_RECENT_BOOKS -> StartupDecision.Navigate(
                event = AppNavigationEvent.OpenLibrary(
                    pageNo = 0,
                    launchSource = LibraryLaunchSource.STARTUP,
                    returnTarget = LibraryReturnTarget.NONE
                ),
                closeCurrentAfterNavigate = true
            )

            else -> StartupDecision.Navigate(
                event = AppNavigationEvent.OpenLibrary(
                    pageNo = 0,
                    launchSource = LibraryLaunchSource.STARTUP,
                    returnTarget = LibraryReturnTarget.NONE,
                    initialRoute = LibraryActivity.ROUTE_READER,
                    readerStartupMode = ReaderStartupMode.LAST_BOOK
                ),
                closeCurrentAfterNavigate = true
            )
        }
        log.info("resolve(): startupAction=$startupAction normalized=$normalizedAction decision=$decision")
        return decision
    }

    private fun normalize(startupAction: Int): Int {
        return if (startupAction < PropNames.App.STARTUP_ACTION_LAST_BOOK ||
            startupAction > PropNames.App.STARTUP_ACTION_LIBRARY
        ) {
            PropNames.App.STARTUP_ACTION_LAST_BOOK
        } else {
            startupAction
        }
    }
}
