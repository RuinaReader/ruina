/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.ui.screens.debug

import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.reader.Bookmark
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DBServiceBinder
import org.eu.nl.syu.yareader.ui.components.statusBarPaddingIfHidden

@Composable
fun DebugBookInfoScreen(
    initialPath: String? = null,
    initialFingerprint: String? = null,
    showIncognitoStrip: Boolean = false,
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current as ContextWrapper
    val accessor = remember(context) { DBServiceAccessor(context) }
    var pathQuery by rememberSaveable(initialPath) { mutableStateOf(initialPath.orEmpty()) }
    var fingerprintQuery by rememberSaveable(initialFingerprint) { mutableStateOf(initialFingerprint.orEmpty()) }
    var statusText by rememberSaveable { mutableStateOf("Enter a path or fingerprint.") }
    var dumpText by rememberSaveable { mutableStateOf("") }

    DisposableEffect(accessor) {
        accessor.bind()
        onDispose { accessor.unbind() }
    }

    fun renderDump(books: Collection<BookInfo>?, sessionsByBook: Map<Long, List<ReadingSession>>) {
        val items = books.orEmpty()
        dumpText = if (items.isEmpty()) {
            "No matching book found."
        } else {
            buildString {
                items.forEachIndexed { index, book ->
                    if (index > 0) appendLine("\n---\n")
                    appendLine(book.toRawDump(sessionsByBook[book.id]))
                }
            }
        }
    }

    fun loadBooks(loader: (DBServiceBinder, (Collection<BookInfo>?) -> Unit) -> Unit) {
        statusText = "Loading..."
        dumpText = ""
        accessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                loader(binder) { books ->
                    val foundBooks = books.orEmpty()
                    val ids = foundBooks.mapNotNull { it.id }
                    if (ids.isEmpty()) {
                        statusText = "No matching book found."
                        dumpText = ""
                        return@loader
                    }
                    val sessionsByBook = linkedMapOf<Long, List<ReadingSession>>()
                    var remaining = ids.size
                    ids.forEach { id ->
                        binder.loadBookReadingHistory(id, object : DBService.ReadingSessionsLoadingCallback {
                            override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                                sessionsByBook[id] = sessions
                                remaining -= 1
                                if (remaining == 0) {
                                    statusText = "Loaded ${foundBooks.size} book(s)."
                                    renderDump(foundBooks, sessionsByBook)
                                }
                            }
                        })
                    }
                }
            }
        })
    }

    fun loadByPath(path: String) {
        val normalized = path.trim()
        if (normalized.isEmpty()) {
            statusText = "Enter a path."
            return
        }
        loadBooks { binder, result ->
            binder.findBooksByPathName(normalized, object : DBService.BookSearchCallback {
                override fun onBooksFound(books: Collection<BookInfo>?) {
                    result(books)
                }
            })
        }
    }

    fun loadByFingerprint(fingerprint: String) {
        val normalized = fingerprint.trim()
        if (normalized.isEmpty()) {
            statusText = "Enter a fingerprint."
            return
        }
        loadBooks { binder, result ->
            binder.findBooksByFingerprint(normalized, object : DBService.BookSearchCallback {
                override fun onBooksFound(books: Collection<BookInfo>?) {
                    result(books)
                }
            })
        }
    }

    fun loadCurrentBook() {
        statusText = "Loading current book..."
        dumpText = ""
        accessor.runWithService(object : DBServiceAccessor.Callback {
            override fun run(binder: DBServiceBinder) {
                binder.getCurrentBook(object : DBService.StringResultCallback {
                    override fun onResult(result: String) {
                        pathQuery = result
                        if (result.isBlank()) {
                            statusText = "No current book stored."
                            dumpText = ""
                        } else {
                            loadByPath(result)
                        }
                    }
                })
            }
        })
    }

    LaunchedEffect(initialPath, initialFingerprint) {
        when {
            !initialPath.isNullOrBlank() -> loadByPath(initialPath)
            !initialFingerprint.isNullOrBlank() -> loadByFingerprint(initialFingerprint)
        }
    }

    Surface(modifier = Modifier.fillMaxSize().statusBarPaddingIfHidden(showIncognitoStrip)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Book database debug")
            Text(statusText)
            OutlinedTextField(
                value = pathQuery,
                onValueChange = { pathQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Book path") }
            )
            OutlinedTextField(
                value = fingerprintQuery,
                onValueChange = { fingerprintQuery = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Fingerprint") }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { loadByPath(pathQuery) }) { Text("Load path") }
                Button(onClick = { loadByFingerprint(fingerprintQuery) }) { Text("Load fingerprint") }
                OutlinedButton(onClick = { loadCurrentBook() }) { Text("Load current") }
            }
            HorizontalDivider()
            Text(
                text = dumpText.ifBlank { "Raw book data will appear here." },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp)
            )
            OutlinedButton(onClick = onNavigateBack) { Text("Back") }
        }
    }
}

private fun BookInfo.toRawDump(sessions: List<ReadingSession>? = null): String {
    return buildString {
        appendLine("BookInfo")
        appendLine("  id=$id")
        appendLine("  title=${title.orEmpty()}")
        appendLine("  authors=${authors?.joinToString(", ").orEmpty()}")
        appendLine("  series=${series.orEmpty()}")
        appendLine("  seriesNumber=${seriesNumber ?: ""}")
        appendLine("  keywords=${keywords?.joinToString(", ").orEmpty()}")
        appendLine("  genresIds=${genresIds?.joinToString(", ").orEmpty()}")
        appendLine("  unsupportedGenres=${unsupportedGenres?.joinToString(", ").orEmpty()}")
        appendLine("  language=${language.orEmpty()}")
        appendLine("  description=${description.orEmpty()}")
        appendLine("  format=$format")
        appendLine("  flags=$flags")
        appendLine("  domVersion=$domVersion")
        appendLine("  blockRenderingFlags=$blockRenderingFlags")
        appendLine("  readingStatus=$readingStatus")
        appendLine("  rating=$rating")
        appendLine("  extraData=${extraData?.let { "${it.size} bytes ${it.toHexPreview()}" } ?: "null"}")
        appendLine("fileInfo")
        appendLine("  dirPath=${fileInfo.dirPath.orEmpty()}")
        appendLine("  fileName=${fileInfo.fileName.orEmpty()}")
        appendLine("  pathName=${fileInfo.pathName.orEmpty()}")
        appendLine("  pathNameWA=${fileInfo.pathNameWA.orEmpty()}")
        appendLine("  basePathWA=${fileInfo.basePathWA.orEmpty()}")
        appendLine("  archiveName=${fileInfo.archiveName.orEmpty()}")
        appendLine("  isArchive=${fileInfo.isArchive}")
        appendLine("  isDirectory=${fileInfo.isDirectory}")
        appendLine("  size=${fileInfo.size}")
        appendLine("  arcSize=${fileInfo.arcSize}")
        appendLine("  packSize=${fileInfo.packSize}")
        appendLine("  modificationTime=${fileInfo.modificationTime}")
        appendLine("  lastAccessTime=${fileInfo.lastAccessTime}")
        appendLine("  fingerprint=${fileInfo.fingerprint.orEmpty()}")
        appendLine("bookmarks")
        appendLine("  lastPosition=${lastPosition?.toRawDump().orEmpty()}")
        allBookmarks.forEachIndexed { index, bookmark ->
            appendLine("  bookmark[$index]=${bookmark.toRawDump()}")
        }
        if (sessions != null) {
            appendLine("readingSessions")
            sessions.forEachIndexed { index, session ->
                appendLine("  session[$index]=id=${session.id}, bookId=${session.bookId}, startTime=${session.startTime}, duration=${session.duration}")
            }
        }
    }
}

private fun Bookmark.toRawDump(): String {
    return "id=$id, type=$type, percent=$percent, timeStamp=$timeStamp, startPos=${startPos.orEmpty()}, endPos=${endPos.orEmpty()}, titleText=${titleText.orEmpty()}, posText=${posText.orEmpty()}, commentText=${commentText.orEmpty()}, readingTime=$readingTime"
}

private fun ByteArray.toHexPreview(maxBytes: Int = 64): String {
    val limit = minOf(size, maxBytes)
    val hex = buildString {
        for (i in 0 until limit) {
            append("%02x".format(this@toHexPreview[i]))
        }
    }
    return if (size > maxBytes) "$hex..." else hex
}
