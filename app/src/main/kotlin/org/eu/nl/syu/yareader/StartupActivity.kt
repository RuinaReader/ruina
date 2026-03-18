package org.eu.nl.syu.yareader

import android.content.Intent
import android.os.Bundle

class StartupActivity : LibraryActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState != null || hasLibraryNavigationExtras(intent)) {
            super.onCreate(savedInstanceState)
            return
        }

        val settingsManager = SettingsManager(this)
        val startupAction = settingsManager.properties.getInt(PropNames.App.STARTUP_ACTION, 0)
        val startupDecision = StartupRouteResolver.resolve(startupAction)

        when (startupDecision) {
            is StartupDecision.Navigate -> {
                when (val event = startupDecision.event) {
                    is AppNavigationEvent.OpenLibrary -> {
                        setIntent(Intent(intent).apply {
                            putExtra(LibraryActivity.EXTRA_PAGE_NO, event.pageNo)
                            putExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE, event.launchSource.name)
                            putExtra(LibraryActivity.EXTRA_RETURN_TARGET, event.returnTarget.name)
                            putExtra(LibraryActivity.EXTRA_READER_SESSION_ID, event.readerSessionId)
                        })
                        super.onCreate(savedInstanceState)
                    }

                    else -> {
                        if (event is AppNavigationEvent.OpenReader && event.startupMode == ReaderStartupMode.LAST_BOOK) {
                            // Map LAST_BOOK OpenReader event to LibraryActivity launch with EXTRA_STARTUP_MODE
                            setIntent(Intent(intent).apply {
                                putExtra(LibraryActivity.EXTRA_INITIAL_ROUTE, LibraryActivity.ROUTE_READER)
                                putExtra(LibraryActivity.EXTRA_STARTUP_MODE, event.startupMode.name)
                                putExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE, LibraryLaunchSource.STARTUP.name)
                                putExtra(LibraryActivity.EXTRA_RETURN_TARGET, LibraryReturnTarget.NONE.name)
                            })
                            super.onCreate(savedInstanceState)
                        } else {
                            NavigationCoordinator.navigate(this, event)
                            if (startupDecision.closeCurrentAfterNavigate) {
                                NavigationCoordinator.navigate(this, AppNavigationEvent.CloseCurrent)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun hasLibraryNavigationExtras(intent: Intent?): Boolean {
        if (intent == null) return false
        return intent.hasExtra(LibraryActivity.EXTRA_PAGE_NO) ||
            intent.hasExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE) ||
            intent.hasExtra(LibraryActivity.EXTRA_RETURN_TARGET) ||
            intent.hasExtra(LibraryActivity.EXTRA_READER_SESSION_ID)
    }
}