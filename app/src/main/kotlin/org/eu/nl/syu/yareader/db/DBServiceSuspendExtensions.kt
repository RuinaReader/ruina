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

package org.eu.nl.syu.yareader.db

import android.database.SQLException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.models.BookEncryption
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.models.SeriesIcon
import org.eu.nl.syu.yareader.reader.ReadingSession
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.db.OverviewCacheRecord
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed class DatabaseStartupResult {
    data object Ready : DatabaseStartupResult()
    data object BindFailed : DatabaseStartupResult()
    data class OpenFailed(val error: SQLException) : DatabaseStartupResult()
    data class TimedOut(val timeoutMs: Long) : DatabaseStartupResult()
}

private fun <T> resumeIfActive(
    continuation: CancellableContinuation<T>,
    value: T
) {
    if (continuation.isActive) {
        continuation.resume(value)
    }
}

private suspend inline fun <T> DBServiceAccessor.awaitResult(
    crossinline call: (DBServiceBinder, CancellableContinuation<T>) -> Unit
): T = suspendCancellableCoroutine { continuation ->
    runWithService(object : DBServiceAccessor.Callback {
        override fun run(binder: DBServiceBinder) {
            try {
                call(binder, continuation)
            } catch (throwable: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWithException(throwable)
                }
            }
        }
    })
}

suspend fun DBServiceAccessor.awaitLoadBookInfo(fileInfo: FileInfo): BookInfo? =
    awaitResult { binder, continuation ->
        binder.loadBookInfo(FileInfo(fileInfo), object : DBService.BookInfoLoadingCallback {
            override fun onBooksInfoLoaded(bookInfo: BookInfo?) {
                resumeIfActive(continuation, bookInfo)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadOverviewCacheRecord(cacheKey: String): OverviewCacheRecord? =
    awaitResult { binder, continuation ->
        binder.loadOverviewCacheRecord(cacheKey, object : DBService.OverviewCacheRecordLoadingCallback {
            override fun onRecordLoaded(record: OverviewCacheRecord?) {
                resumeIfActive(continuation, record)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadRecentOverviewCacheRecords(maxCount: Int): List<OverviewCacheRecord> =
    awaitResult { binder, continuation ->
        binder.loadRecentOverviewCacheRecords(maxCount, object : DBService.OverviewCacheRecordsLoadingCallback {
            override fun onRecordsLoaded(records: Collection<OverviewCacheRecord>?) {
                resumeIfActive(continuation, records?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitClearOverviewCacheByType(cacheType: String): Boolean =
    awaitResult { binder, continuation ->
        binder.clearOverviewCacheByType(cacheType, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitDatabaseReady(
    timeoutMs: Long = 15_000L,
    pollDelayMs: Long = 50L
): DatabaseStartupResult {
    if (!bind()) {
        return DatabaseStartupResult.BindFailed
    }

    return withTimeoutOrNull(timeoutMs) {
        while (!isDatabaseReady()) {
            databaseOpenError()?.let { error ->
                // The next attempt starts the service again
                unbind()
                return@withTimeoutOrNull DatabaseStartupResult.OpenFailed(error)
            }
            delay(pollDelayMs)
        }
        DatabaseStartupResult.Ready
    } ?: run {
        unbind()
        DatabaseStartupResult.TimedOut(timeoutMs)
    }
}

suspend fun DBServiceAccessor.awaitFindBooks(bookInfo: BookInfo): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.findBooks(BookInfo(bookInfo), object : DBService.BookSearchCallback {
            override fun onBooksFound(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitFindBooksByPathName(path: String): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.findBooksByPathName(path, object : DBService.BookSearchCallback {
            override fun onBooksFound(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitFindBooksByFingerprint(fingerprint: String): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.findBooksByFingerprint(fingerprint, object : DBService.BookSearchCallback {
            override fun onBooksFound(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadAllReadingInfo(): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.loadAllReadingInfo(object : DBService.BooksLoadingCallback {
            override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

/** Adds the reading data of [books] and the [sessions] that are not known yet. */
suspend fun DBServiceAccessor.awaitRestoreReadingInfo(
    books: Collection<BookInfo>,
    sessions: Collection<ReadingInfoBackup.ReadingHistoryEntry>
): Boolean = awaitResult { binder, continuation ->
    binder.restoreReadingInfo(books, true, sessions, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

/** For a file that has been moved: it is recognized by its contents. */
suspend fun DBServiceAccessor.awaitUpdateBookPath(fingerprint: String, path: String, folder: String?, name: String?): Boolean =
    awaitResult { binder, continuation ->
        binder.updateBookPathByFingerprint(fingerprint, path, folder, name, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitCurrentBook(): String =
    awaitResult { binder, continuation ->
        binder.getCurrentBook(object : DBService.StringResultCallback {
            override fun onResult(result: String) {
                resumeIfActive(continuation, result)
            }
        })
    }

/** Makes the book at this path the one that is read now. */
suspend fun DBServiceAccessor.awaitSetCurrentBook(path: String): Boolean =
    awaitResult { binder, continuation ->
        binder.setCurrentBook(path, Utils.timeStamp(), object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitRecentBooks(maxCount: Int): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.loadRecentBooks(maxCount, object : DBService.BooksLoadingCallback {
            override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitBookList(
    sorting: DBService.BooksSorting,
    filters: DBService.BookFilters
): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.loadBookList(sorting, filters.copy(), object : DBService.BooksLoadingCallback {
            override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitSearchBooks(
    query: String,
    sorting: DBService.BooksSorting
): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.searchBooks(query, sorting, object : DBService.BookSearchCallback {
            override fun onBooksFound(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitHandbook(type: DBService.HandbookType): Handbook? =
    awaitResult { binder, continuation ->
        binder.getHandbook(type, object : DBService.HandbookLoadingCallback {
            override fun onHandbookLoaded(handbook: Handbook?) {
                resumeIfActive(continuation, handbook)
            }
        })
    }

suspend fun DBServiceAccessor.awaitBookReadingHistory(bookId: Long): List<ReadingSession> =
    awaitResult { binder, continuation ->
        binder.loadBookReadingHistory(bookId, object : DBService.ReadingSessionsLoadingCallback {
            override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                resumeIfActive(continuation, sessions)
            }
        })
    }

suspend fun DBServiceAccessor.awaitGlobalReadingHistory(): List<ReadingSession> =
    awaitResult { binder, continuation ->
        binder.loadGlobalReadingHistory(object : DBService.ReadingSessionsLoadingCallback {
            override fun onSessionsLoaded(sessions: List<ReadingSession>) {
                resumeIfActive(continuation, sessions)
            }
        })
    }

suspend fun DBServiceAccessor.awaitDeleteReadingSessionsByBookAndDay(
    bookId: Long,
    dayStart: Long,
    dayEnd: Long
): Boolean = awaitResult { binder, continuation ->
    binder.deleteReadingSessionsByBookAndDay(
        bookId,
        dayStart,
        dayEnd,
        object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        }
    )
}

suspend fun DBServiceAccessor.awaitTextSearchHistory(maxCount: Int): List<DBService.SearchHistoryItem> =
    awaitResult { binder, continuation ->
        binder.loadTextSearchHistory(maxCount, object : DBService.SearchHistoryLoadingCallback {
            override fun onHistoryLoaded(history: Collection<DBService.SearchHistoryItem>?) {
                resumeIfActive(continuation, history?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitDefinitionHistory(maxCount: Int): List<DBService.SearchHistoryItem> =
    awaitResult { binder, continuation ->
        binder.loadDefinitionHistory(maxCount, object : DBService.SearchHistoryLoadingCallback {
            override fun onHistoryLoaded(history: Collection<DBService.SearchHistoryItem>?) {
                resumeIfActive(continuation, history?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveTextSearchHistoryItem(
    searchItem: DBService.SearchHistoryItem
): Boolean = awaitResult { binder, continuation ->
    binder.saveTextSearchHistoryItem(searchItem, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

suspend fun DBServiceAccessor.awaitClearTextSearchHistory(): Boolean =
    awaitResult { binder, continuation ->
        binder.clearTextSearchHistoryItem(object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveDefinitionHistoryItem(
    searchItem: DBService.SearchHistoryItem
): Boolean = awaitResult { binder, continuation ->
    binder.saveDefinitionHistoryItem(searchItem, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

suspend fun DBServiceAccessor.awaitRemoveDefinitionHistoryItem(
    item: DBService.SearchHistoryItem
): Boolean = awaitResult { binder, continuation ->
    binder.removeDefinitionHistoryItem(item, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

suspend fun DBServiceAccessor.awaitClearDefinitionHistory(): Boolean =
    awaitResult { binder, continuation ->
        binder.clearDefinitionHistoryItem(object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadBookPaths(): Set<String> =
    awaitResult { binder, continuation ->
        binder.loadBookPaths(object : DBService.BookPathsCallback {
            override fun onBookPathsLoaded(paths: Set<String>) {
                resumeIfActive(continuation, paths)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadMissingBooks(): List<BookInfo> =
    awaitResult { binder, continuation ->
        binder.loadMissingBooks(object : DBService.BooksLoadingCallback {
            override fun onBooksListLoaded(books: Collection<BookInfo>?) {
                resumeIfActive(continuation, books?.toList().orEmpty())
            }
        })
    }

suspend fun DBServiceAccessor.awaitUpdateMissingBooks(foundPaths: Set<String>): Int =
    awaitResult { binder, continuation ->
        binder.updateMissingBooks(foundPaths, object : DBService.StringResultCallback {
            override fun onResult(result: String) {
                resumeIfActive(continuation, result.toIntOrNull() ?: 0)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveBookInfo(bookInfo: BookInfo): Boolean =
    awaitResult { binder, continuation ->
        binder.saveBookInfo(BookInfo(bookInfo), object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveBookCoverData(bookInfo: BookInfo, data: ByteArray?): Boolean =
    awaitResult { binder, continuation ->
        binder.saveBookCoverData(bookInfo, data, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitRemoveMultipleBooksFromRecent(
    books: Collection<BookInfo>
): Map<BookInfo, Boolean> = awaitResult { binder, continuation ->
    binder.removeMultipleBooksFromRecent(books.toList(), object : DBService.BooksOperationCallback {
        override fun onBooksProcessed(result: Map<BookInfo, Boolean>?) {
            resumeIfActive(continuation, result.orEmpty())
        }
    })
}

suspend fun DBServiceAccessor.awaitRemoveMultipleBookInfo(
    books: Collection<BookInfo>
): Map<BookInfo, Boolean> = awaitResult { binder, continuation ->
    binder.removeMultipleBookInfo(books.toList(), object : DBService.BooksOperationCallback {
        override fun onBooksProcessed(result: Map<BookInfo, Boolean>?) {
            resumeIfActive(continuation, result.orEmpty())
        }
    })
}

suspend fun DBServiceAccessor.awaitSetBookEncryption(
    bookId: Long,
    encryption: BookEncryption
): Boolean = awaitResult { binder, continuation ->
    binder.setBookEncryption(bookId, encryption, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

suspend fun DBServiceAccessor.awaitPortBookInfo(
    sourceBookId: Long,
    targetBookId: Long
): Boolean = awaitResult { binder, continuation ->
    binder.portBookInfo(sourceBookId, targetBookId, object : DBService.BooleanResultCallback {
        override fun onResult(result: Boolean) {
            resumeIfActive(continuation, result)
        }
    })
}

suspend fun DBServiceAccessor.awaitLoadAudiobooks(): List<AudiobookInfo> =
    awaitResult { binder, continuation ->
        binder.loadAudiobooks(object : DBService.AudiobooksLoadingCallback {
            override fun onAudiobooksLoaded(audiobooks: List<AudiobookInfo>) {
                resumeIfActive(continuation, audiobooks)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadAudiobookById(audiobookId: Long): AudiobookInfo? =
    awaitResult { binder, continuation ->
        binder.loadAudiobookById(audiobookId, object : DBService.AudiobookLoadingCallback {
            override fun onAudiobookLoaded(audiobook: AudiobookInfo?) {
                resumeIfActive(continuation, audiobook)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveAudiobooks(audiobooks: Collection<AudiobookInfo>): Boolean =
    awaitResult { binder, continuation ->
        binder.saveAudiobooks(audiobooks, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveAudiobookProgress(progress: AudiobookProgress): Boolean =
    awaitResult { binder, continuation ->
        binder.saveAudiobookProgress(progress, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitLoadAudiobookProgress(audiobookId: Long): AudiobookProgress? =
    awaitResult { binder, continuation ->
        binder.loadAudiobookProgress(audiobookId, object : DBService.AudiobookProgressLoadingCallback {
            override fun onProgressLoaded(progress: AudiobookProgress?) {
                resumeIfActive(continuation, progress)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveAudiobookSeries(series: AudioSeries): Long? =
    awaitResult { binder, continuation ->
        binder.saveAudiobookSeries(series, object : DBService.LongResultCallback {
            override fun onResult(result: Long?) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitSaveReadingSession(session: ReadingSession): Boolean =
    awaitResult { binder, continuation ->
        binder.saveReadingSession(session, object : DBService.BooleanResultCallback {
            override fun onResult(result: Boolean) {
                resumeIfActive(continuation, result)
            }
        })
    }

suspend fun DBServiceAccessor.awaitRenameSeries(name: String, newName: String): Boolean =
    awaitResult { binder, continuation -> binder.renameSeries(name, newName, resuming(continuation)) }

suspend fun DBServiceAccessor.awaitDisbandSeries(name: String): Boolean =
    awaitResult { binder, continuation -> binder.disbandSeries(name, resuming(continuation)) }

suspend fun DBServiceAccessor.awaitSaveSeriesIcon(name: String, bookId: Long?, picture: ByteArray?, changed: Long): Boolean =
    awaitResult { binder, continuation -> binder.saveSeriesIcon(name, bookId, picture, changed, resuming(continuation)) }

private fun resuming(continuation: CancellableContinuation<Boolean>) = object : DBService.BooleanResultCallback {
    override fun onResult(result: Boolean) = resumeIfActive(continuation, result)
}

suspend fun DBServiceAccessor.awaitGroupIntoSeries(name: String, numbers: Map<Long, Int?>, canMove: Boolean): Boolean =
    awaitResult { binder, continuation -> binder.groupIntoSeries(name, numbers, canMove, resuming(continuation)) }

suspend fun DBServiceAccessor.awaitAddBooksToSeries(bookIds: Collection<Long>, name: String): Boolean =
    awaitResult { binder, continuation -> binder.addBooksToSeries(bookIds, name, resuming(continuation)) }

/** @return null if they could not be read. */
suspend fun DBServiceAccessor.awaitLoadSeriesIcons(): Map<String, SeriesIcon>? =
    awaitResult { binder, continuation ->
        binder.loadSeriesIcons(object : DBService.SeriesIconsLoadingCallback {
            override fun onSeriesIconsLoaded(icons: Map<String, SeriesIcon>?) = resumeIfActive(continuation, icons)
        })
    }

suspend fun DBServiceAccessor.awaitLoadSeriesPicture(name: String): ByteArray? =
    awaitResult { binder, continuation ->
        binder.loadSeriesPicture(name, object : DBService.BookCoverDataResultCallback {
            override fun onResult(data: ByteArray?) = resumeIfActive(continuation, data)
        })
    }
