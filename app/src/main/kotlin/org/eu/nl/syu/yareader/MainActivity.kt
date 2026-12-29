/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader

import android.content.Intent
import android.os.Bundle
import org.eu.nl.syu.yareader.navigation.LibraryRoutes
import org.eu.nl.syu.yareader.navigation.AppNavigationEvent
import org.eu.nl.syu.yareader.navigation.LibraryLaunchSource
import org.eu.nl.syu.yareader.navigation.LibraryReturnTarget
import org.eu.nl.syu.yareader.navigation.NavigationCoordinator
import org.eu.nl.syu.yareader.navigation.ReaderStartupMode
import org.eu.nl.syu.yareader.navigation.StartupDecision
import org.eu.nl.syu.yareader.navigation.StartupRouteResolver
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.androidSettings

class MainActivity : LibraryActivity() {

    private val log = SRLog.create("startup.activity")

    override fun onCreate(savedInstanceState: Bundle?) {
        // After a change of the icon, some home screens start the app again instead of going back to it
        if (savedInstanceState == null && !isTaskRoot && intent?.action == Intent.ACTION_MAIN &&
            intent.hasCategory(Intent.CATEGORY_LAUNCHER) && !hasLibraryNavigationExtras(intent)
        ) {
            isSecondStart = true
            super.onCreate(null)
            return
        }

        if (savedInstanceState == null && intent?.action == Intent.ACTION_VIEW && !hasLibraryNavigationExtras(intent)) {
            val incoming = intent
            val openUri = incoming?.data
            if (openUri != null) {
                setIntent(Intent(incoming).apply {
                    putExtra(LibraryActivity.EXTRA_PAGE_NO, 0)
                    putExtra(LibraryActivity.EXTRA_LAUNCH_SOURCE, LibraryLaunchSource.EXTERNAL.name)
                    putExtra(LibraryActivity.EXTRA_RETURN_TARGET, LibraryReturnTarget.NONE.name)
                    putExtra(LibraryActivity.EXTRA_INITIAL_ROUTE, LibraryRoutes.Reader)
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

        val settingsManager = androidSettings(this)
        val startupAction = settingsManager.properties.getInt(PropNames.App.STARTUP_ACTION, 0)
        log.info(
            "onCreate(): startupAction=$startupAction, intentAction=${intent?.action}, " +
                "hasExtras=${hasLibraryNavigationExtras(intent)}, savedState=${savedInstanceState}"
        )
        val startupDecision = StartupRouteResolver.resolve(startupAction)
        log.info("onCreate(): startupDecision=$startupDecision")

        when (startupDecision) {
            is StartupDecision.Navigate -> {
                when (val event = startupDecision.event) {
                    is AppNavigationEvent.OpenLibrary -> {
                        log.info(
                            "onCreate(): open library pageNo=${event.pageNo}, launchSource=${event.launchSource}, " +
                                "returnTarget=${event.returnTarget}, initialRoute=${event.initialRoute}, " +
                                "startupMode=${event.readerStartupMode}, initialBookPath=${event.initialBookPath.isNullOrBlank()}")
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
                        log.info("onCreate(): direct navigation event=$event")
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
