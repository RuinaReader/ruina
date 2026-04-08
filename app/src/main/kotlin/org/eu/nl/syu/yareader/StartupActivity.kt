package org.eu.nl.syu.yareader

import android.content.Intent
import android.os.Bundle
import org.eu.nl.syu.yareader.navigation.AppNavigationEvent
import org.eu.nl.syu.yareader.navigation.LibraryLaunchSource
import org.eu.nl.syu.yareader.navigation.LibraryReturnTarget
import org.eu.nl.syu.yareader.navigation.NavigationCoordinator
import org.eu.nl.syu.yareader.navigation.ReaderStartupMode
import org.eu.nl.syu.yareader.navigation.StartupDecision
import org.eu.nl.syu.yareader.navigation.StartupRouteResolver
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager

class StartupActivity : LibraryActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW && !hasLibraryNavigationExtras(intent)) {
            val incoming = intent
            val openUri = incoming?.data
            if (openUri != null) {
                setIntent(Intent(incoming).apply {
                    putExtra(LibraryActivity.EXTRA_PAGE_NO, 0)
                    putExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE, LibraryLaunchSource.EXTERNAL.name)
                    putExtra(LibraryActivity.EXTRA_RETURN_TARGET, LibraryReturnTarget.NONE.name)
                    putExtra(LibraryActivity.EXTRA_INITIAL_ROUTE, LibraryActivity.ROUTE_READER)
                    putExtra(LibraryActivity.EXTRA_INITIAL_BOOK_PATH, openUri.toString())
                    putExtra(LibraryActivity.EXTRA_STARTUP_MODE, ReaderStartupMode.NONE.name)
                })
                super.onCreate(savedInstanceState)
                return
            }
        }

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
                            putExtra(LibraryActivity.EXTRA_INITIAL_ROUTE, event.initialRoute)
                            putExtra(LibraryActivity.EXTRA_INITIAL_BOOK_PATH, event.initialBookPath)
                            putExtra(LibraryActivity.EXTRA_STARTUP_MODE, event.readerStartupMode.name)
                            if (event.initialBookId != null) {
                                putExtra(LibraryActivity.EXTRA_INITIAL_BOOK_ID, event.initialBookId)
                            }
                        })
                        super.onCreate(savedInstanceState)
                    }

                    else -> {
                        NavigationCoordinator.navigate(this, event)
                        if (startupDecision.closeCurrentAfterNavigate) {
                            NavigationCoordinator.navigate(this, AppNavigationEvent.CloseCurrent)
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
            intent.hasExtra(LibraryActivity.EXTRA_READER_SESSION_ID) ||
            intent.hasExtra(LibraryActivity.EXTRA_INITIAL_ROUTE) ||
            intent.hasExtra(LibraryActivity.EXTRA_INITIAL_BOOK_PATH) ||
            intent.hasExtra(LibraryActivity.EXTRA_INITIAL_BOOK_ID) ||
            intent.hasExtra(LibraryActivity.EXTRA_STARTUP_MODE)
    }
}
