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

package org.eu.nl.syu.yareader.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringArrayResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.getStringArray

// Outside of screens, where stringResource() can't be used: for notifications, errors and messages.
// The texts are in the app's own files and stay in memory once they were read, so this doesn't have to wait for anything.

/** In the language of the app. */
fun textOf(text: StringResource, vararg arguments: Any): String = read { if (arguments.isEmpty()) getString(text) else getString(text, *arguments) }

fun textOf(text: PluralStringResource, count: Int, vararg arguments: Any): String = read { getPluralString(text, count, *arguments) }

fun textsOf(texts: StringArrayResource): List<String> = read { getStringArray(texts) }

/**
 * The texts are kept together with the place where they were first asked for. Without a dispatcher that would be the
 * thread, and with it everything that the thread knows, such as a window that was closed long ago.
 */
private fun <T> read(text: suspend CoroutineScope.() -> T): T = runBlocking(Dispatchers.Unconfined, text)
