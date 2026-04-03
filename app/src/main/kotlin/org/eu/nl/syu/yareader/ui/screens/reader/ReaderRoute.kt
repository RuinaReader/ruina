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
    /** Absolute path to the book file (EPUB, FB2, etc.) */
    val filePath: String,
    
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
