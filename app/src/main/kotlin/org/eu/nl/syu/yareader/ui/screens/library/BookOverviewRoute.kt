/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */

package org.eu.nl.syu.yareader.ui.screens.library

import kotlinx.serialization.Serializable

@Serializable
data class BookOverviewRoute(
    val filePath: String,
    val fromReader: Boolean = false,
    val bookId: Long? = null
)
