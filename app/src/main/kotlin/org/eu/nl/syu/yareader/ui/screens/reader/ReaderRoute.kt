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

package org.eu.nl.syu.yareader.ui.screens.reader

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable

/**
 * Represents navigation arguments for the Reader destination.
 *
 * Phase 2: Reader is a Compose route instead of a separate Activity.
 * This data class captures all reader entry points:
 * - Library book selection → filePath + returnTarget
 * - Deep link file open → filePath + null returnTarget
 * - Session restore → all fields from SavedStateHandle
 */
@Serializable
@Parcelize
data class ReaderRoute(
    /** The address of the book as the library writes it, or that of a file */
    val filePath: String,

    /** Of the library; with it, the book is also found if its file has been moved */
    val bookId: Long? = null,
    
    /** Reading position (page number or offset) */
    val pageNo: Int = 0,

    /** Optional bookmark xpointer to restore after load */
    val startPos: String? = null,
    
    /** Session ID for tracking multi-session scenarios */
    val readerSessionId: String = "",
    
    /** Where to return after reader closes (READER, LIBRARY, null) */
    val returnTarget: String? = null,
    
    /** Error message if reader failed to load (for error handling) */
    val errorMessage: String? = null
) : Parcelable {
    companion object {
        const val ROUTE_NAME = "reader"
        
        /**
         * Build a reader route from library book selection.
         * @param filePath book file absolute path
         * @param sessionId unique session ID
         * @return ReaderRoute ready for navigation
         */
        fun fromLibrarySelection(filePath: String, sessionId: String): ReaderRoute {
            return ReaderRoute(
                filePath = filePath,
                readerSessionId = sessionId,
                returnTarget = "LIBRARY"
            )
        }
        
        /**
         * Build a reader route from deep link/external intent.
         * @param filePath book file from intent
         * @return ReaderRoute with no return target (will exit app on close)
         */
        fun fromDeepLink(filePath: String): ReaderRoute {
            return ReaderRoute(
                filePath = filePath,
                returnTarget = null
            )
        }
    }
}
