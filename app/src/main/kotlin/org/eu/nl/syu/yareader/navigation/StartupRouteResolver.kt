package org.eu.nl.syu.yareader.navigation

import org.eu.nl.syu.yareader.LibraryActivity
import org.eu.nl.syu.yareader.settings.PropNames

sealed interface StartupDecision {
    data class Navigate(
        val event: AppNavigationEvent,
        val closeCurrentAfterNavigate: Boolean = false
    ) : StartupDecision
}

object StartupRouteResolver {

    fun resolve(startupAction: Int): StartupDecision {
        val normalizedAction = normalize(startupAction)
        return when (normalizedAction) {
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