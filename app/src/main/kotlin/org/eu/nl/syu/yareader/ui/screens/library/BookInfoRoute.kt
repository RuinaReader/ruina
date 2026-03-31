package org.eu.nl.syu.yareader.ui.screens.library

import kotlinx.serialization.Serializable

/**
 * Navigation route arguments for the BookInfo destination.
 * Each book gets its own entry in the navigation back stack.
 */
@Serializable
data class BookInfoRoute(
    /** Absolute path to the book file (or content URI as string) */
    val filePath: String,

    /** Whether this BookInfo was opened from the Reader screen */
    val fromReader: Boolean = false,

    /** Optional database id for an exact book lookup */
    val bookId: Long? = null
)
