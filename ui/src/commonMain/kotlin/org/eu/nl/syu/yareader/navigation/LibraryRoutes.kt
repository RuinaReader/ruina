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

package org.eu.nl.syu.yareader.navigation

/** Screens that need nothing to be opened. Those of a book have a class of their own, such as `BookOverviewRoute`. */
object LibraryRoutes {
    const val Library = "library"
    const val History = "history"
    const val Bookmarks = "bookmarks"
    const val Import = "import"
    const val Browse = "browse"
    const val Settings = "settings"
    const val HomeSettings = "homeSettings"
    const val Devices = "devices"
    const val ConnectDevice = "connectDevice"
    const val SyncQuestions = "syncQuestions"
    const val About = "about"
    const val OpenSourceLicenses = "openSourceLicenses"
    const val Onboarding = "onboarding"
    const val Debug = "debug"
    const val DebugNavigation = "debug/navigation"
    const val DebugProgress = "debug/progress"
    const val DebugStartup = "debug/startup"
    const val DebugBook = "debug/book"

    // Only what a start of the app can ask for: these screens are opened with a class
    const val BookInfo = "bookInfo"
    const val Reader = "reader"
    const val Search = "search"
}
