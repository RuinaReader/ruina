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
package org.eu.nl.syu.yareader.sync

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.backup.ReadingInfoBackup
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.db.DatabaseStartupResult
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitDatabaseReady
import org.eu.nl.syu.yareader.db.awaitDeleteReadingSessionsByBookAndDay
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRestoreReadingInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.FileInfo
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import org.eu.nl.syu.yareader.ui.screens.library.BookOverviewCache
import org.eu.nl.syu.yareader.ui.screens.library.normalizeSeriesName
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookSnapshot
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Keeps what the user has read, marked and rated the same on all of their devices.
 *
 * Each device writes one file into a folder that all of them share, and reads the files of the others.
 * No file is written by two devices, so whatever carries the folder around never finds a conflict in it.
 */
object DeviceSync {
    /**
     * @property isTooNew it has a newer version of the app, whose file can't be read here.
     * @property isShared its file is in the shared folder, and has not only come through a direct connection.
     * @property icon the code of the app icon that is chosen there.
     * @property same the devices that know the same as this one about all the books they share.
     */
    data class Device(val id: String, val name: String, val updatedAt: Long, val isTooNew: Boolean, val kind: String? = null, val icon: String? = null, val same: Set<String> = emptySet(), val isShared: Boolean = true, val books: Shares = Shares())

    /** How many books two devices have in common, and how many only one of them has. */
    data class Shares(val both: Int = 0, val onlyHere: Int = 0, val onlyThere: List<Elsewhere> = emptyList())

    /** A book that isn't on this device. */
    data class Elsewhere(val fingerprint: String, val title: String, val authors: String)

    /** What one device says about a book. */
    data class Version(val deviceId: String, val deviceName: String, val isHere: Boolean, val book: BookState)

    data class Question(
        val fingerprint: String,
        val title: String?,
        val fields: Set<SyncQuestionField>,
        val versions: List<Version>
    )

    /** For the book that is open: it has been read further, or elsewhere, on another device. */
    data class Arrival(val fingerprint: String, val deviceId: String, val deviceName: String, val place: Place, val at: Long)

    enum class Problem { NoFolder, CannotWrite, Database }

    data class State(
        val isEnabled: Boolean = false,
        val id: String = "",
        val name: String = "",
        val books: Int = 0,
        val devices: List<Device> = emptyList(),
        val questions: List<Question> = emptyList(),
        /** The books that the user has picked to be on all devices. */
        val chosen: Set<String> = emptySet(),
        val lastRun: Long = 0L,
        val isRunning: Boolean = false,
        val problem: Problem? = null
    )

    /** Kept on this device only, and out of Android's backups: two devices with the same id would ruin everything. */
    @Serializable
    private data class Memory(
        val isEnabled: Boolean = false,
        val device: String,
        val name: String,
        val books: Map<String, BookState> = emptyMap(),
        /** The record of each book, to notice when it is another one. */
        val records: Map<String, Long> = emptyMap(),
        /** What the files of the other devices looked like when they were read last. */
        val seen: String = "",
        val lastRun: Long = 0L,
        /** [books] contains something that the other devices can't know yet. */
        val isUnshared: Boolean = false,
        val icons: IconMemory = IconMemory(),
        /** How often this device has written its file. */
        val revision: Long = 0L,
        /** The icon that the other devices show for this one. */
        val icon: String? = null
    )

    private class Answer(val fingerprint: String, val deviceId: String)

    private val log = SRLog.create("devicesync")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var memory: Memory? = null

    // Books that are in use, and those that were at any time since the last exchange began
    private val holds = ArrayList<Hold>()
    private val recentHolds = ArrayList<Hold>()

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val _arrival = MutableStateFlow<Arrival?>(null)
    val arrival: StateFlow<Arrival?> = _arrival.asStateFlow()

    private val _libraryChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when books have been changed by another device. */
    val libraryChanges: SharedFlow<Unit> = _libraryChanges.asSharedFlow()

    private val requests = MutableSharedFlow<Context>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            // Files often arrive one after the other
            requests.collectLatest { context ->
                delay(REQUEST_DELAY_MS)
                // From here on it must not be interrupted by the next request
                scope.launch { run(context) }.join()
            }
        }
    }

    /** Reads the settings, for the screens. */
    fun load(context: Context) {
        val app = context.applicationContext
        scope.launch { mutex.withLock { remember(app) } }
    }

    /** Something may have changed, here or on another device. */
    fun request(context: Context) {
        requests.tryEmit(context.applicationContext)
    }

    fun runNow(context: Context) {
        val app = context.applicationContext
        scope.launch { run(app, isForced = true) }
    }

    /** At the start of the app and when it comes back: only if another device has something new. */
    fun check(context: Context) {
        val app = context.applicationContext
        scope.launch { run(app, onlyIfNews = true) }
    }

    fun setEnabled(context: Context, isEnabled: Boolean) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                keep(app, remember(app).copy(isEnabled = isEnabled))
                if (!isEnabled) _state.update { it.copy(devices = emptyList(), questions = emptyList(), problem = null) }
            }
            if (isEnabled) run(app, isForced = true)
        }
    }

    /** The id and the name of this device. */
    internal suspend fun identity(context: Context): Pair<String, String> =
        mutex.withLock { remember(context.applicationContext).let { it.device to it.name } }

    fun setName(context: Context, name: String) {
        val app = context.applicationContext
        scope.launch {
            val clean = name.trim().take(MAX_NAME_LENGTH).ifEmpty { defaultName(app) }
            mutex.withLock { keep(app, remember(app).copy(name = clean)) }
            run(app, isForced = true)
        }
    }

    /** Forgets a device that isn't used any more. If it still is, it comes back by itself. */
    fun removeDevice(context: Context, id: String) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                openStore(app, remember(app).device)?.let { store ->
                    store.delete(fileName(id))
                    store.list().filter { PictureName.parse(it.name)?.device == id }.forEach { store.delete(it.name) }
                }
            }
            run(app, isForced = true)
        }
    }

    /** @param deviceId the version that is right for the user. */
    fun answer(context: Context, fingerprint: String, deviceId: String) = answerAll(context, mapOf(fingerprint to deviceId))

    fun answerAll(context: Context, choices: Map<String, String>) {
        if (choices.isEmpty()) return
        val app = context.applicationContext
        _state.update { state -> state.copy(questions = state.questions.filter { it.fingerprint !in choices }) }
        if (_arrival.value?.fingerprint in choices) _arrival.value = null
        scope.launch { run(app, choices.map { Answer(it.key, it.value) }) }
    }

    /** Whether there is another device on which a book could be deleted too. */
    val hasOthers: Boolean get() = _state.value.isEnabled && otherIds().isNotEmpty()

    private fun otherIds(): Set<String> =
        (_state.value.devices.map { it.id } + DirectSync.state.value.devices.map { it.id }).toSet() - _state.value.id

    /**
     * The user has picked these books to be on all devices, or not any more. Nothing is deleted by that.
     */
    fun choose(context: Context, books: Collection<BookInfo>, isChosen: Boolean) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock {
                val before = remember(app)
                val known = HashMap(before.books)
                val now = System.currentTimeMillis()
                for (fingerprint in books.mapNotNullTo(HashSet()) { it.fileInfo.fingerprint?.ifEmpty { null } }) {
                    val state = known[fingerprint] ?: continue
                    if (state.chosen.value != isChosen || isChosen) known[fingerprint] = state.copy(chosen = SyncMerge.change(state.chosen, isChosen, before.device, now))
                }
                keep(app, before.copy(books = known, isUnshared = true))
            }
            run(app)
        }
    }

    /**
     * The user has removed these books from the library. What was read in them is kept, for when they come back.
     *
     * @param isEverywhere whether the other devices that are known now shall do the same.
     */
    suspend fun onBooksRemoved(context: Context, books: Collection<BookInfo>, isEverywhere: Boolean = false) = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        mutex.withLock {
            val before = remember(app)
            if (!before.isEnabled) return@withLock
            val known = HashMap(before.books)
            val now = System.currentTimeMillis()
            for (book in books) {
                val fingerprint = book.fileInfo.fingerprint?.ifEmpty { null } ?: continue
                val state = known[fingerprint] ?: BookState(fileName = book.fileInfo.fileName, about = Stamped(About(title = book.title)))
                known[fingerprint] = state.copy(
                    removed = SyncMerge.change(state.removed, true, before.device, now),
                    chosen = if (state.chosen.value && isEverywhere) SyncMerge.change(state.chosen, false, before.device, now) else state.chosen,
                    deleteFrom = if (isEverywhere) SyncMerge.change(state.deleteFrom, otherIds(), before.device, now) else state.deleteFrom
                )
            }
            keep(app, before.copy(books = known, records = before.records - books.mapNotNull { it.fileInfo.fingerprint }.toSet(), isUnshared = true))
        }
        request(app)
    }

    /**
     * A book that is open in the reader, or being edited. Whoever does that has a copy of everything that is
     * stored about it and would overwrite any change, so nothing is changed until it is released.
     *
     * @param path as the library knows it, or an address of which it isn't known yet what book it belongs to.
     */
    class Hold internal constructor(internal val path: String, internal val isReader: Boolean) {
        @Volatile
        var fingerprint: String? = null

        /** The book isn't used any more, but is still being saved. */
        @Volatile
        internal var isBeingSaved = false

        internal fun isOf(book: BookInfo): Boolean {
            fingerprint?.let { return it == book.fileInfo.fingerprint }
            if (path.startsWith(ANY_BOOK)) return true // also an address like "content://…"
            fun String.clean() = removePrefix("file://").removePrefix("/").substringBefore(FileInfo.ARC_SEPARATOR)
            return path.clean() == book.fileInfo.pathNameWA?.clean()
        }
    }

    /** Call it on the main thread, before the book is loaded. */
    fun hold(path: String, isReader: Boolean = false): Hold = Hold(path, isReader).also {
        synchronized(holds) {
            holds.add(it)
            recentHolds.add(it)
        }
    }

    /** Call it on the main thread, after whoever used the book has begun to save it. */
    fun releaseWhenSaved(context: Context, hold: Hold) {
        val app = context.applicationContext
        hold.isBeingSaved = true
        scope.launch {
            val database = DBServiceAccessor(app as ContextWrapper)
            try {
                // What was asked for before this is done when these have answered: first the engine, then the database
                withTimeoutOrNull(SAVE_TIMEOUT_MS) {
                    BackgroundThread.await { }
                    database.awaitCurrentBook()
                }
            } finally {
                database.unbind()
                release(app, hold)
            }
        }
    }

    /**
     * Changes many books at once in the database. An exchange that is running has read them before, and would
     * put back what it knows. Call it on the main thread.
     */
    suspend fun <T> holdingAll(context: Context, change: suspend () -> T): T {
        val hold = hold(ANY_BOOK)
        try {
            // A book that was closed just now is saved as it was before the change, so that has to come first
            withTimeoutOrNull(SAVE_TIMEOUT_MS) { while (isAnyBeingSaved()) delay(SAVE_CHECK_MS) }
            return change()
        } finally {
            release(context.applicationContext, hold)
        }
    }

    private fun release(context: Context, hold: Hold) {
        synchronized(holds) { holds.remove(hold) }
        if (hold.isReader) _arrival.value = null
        request(context)
    }

    private fun isOpen(book: BookInfo): Boolean = synchronized(holds) { recentHolds.any { it.isOf(book) } }

    /** Books or series are being changed all at once, or were at any time since the exchange began. */
    private fun isLibraryHeld(): Boolean = synchronized(holds) { recentHolds.any { it.path == ANY_BOOK } }

    private fun isAnyBeingSaved(): Boolean = synchronized(holds) { holds.any { it.isBeingSaved } }

    private fun openInReader(): Boolean = synchronized(holds) { holds.any { it.isReader } }

    private suspend fun run(context: Context, answers: List<Answer> = emptyList(), isForced: Boolean = false, onlyIfNews: Boolean = false) {
        mutex.withLock {
            val before = remember(context)
            if (!before.isEnabled) return
            synchronized(holds) {
                recentHolds.clear()
                recentHolds.addAll(holds)
            }
            _state.update { it.copy(isRunning = true) }
            val database = DBServiceAccessor(context as ContextWrapper)
            var problem: Problem? = null
            try {
                val store = openStore(context, before.device)
                if (store == null) {
                    problem = Problem.NoFolder
                } else {
                    val files = store.list()
                    val seen = files.filter { !it.name.startsWith(before.device) }.sortedBy { it.name }.joinToString("|") { "${it.name}:${it.stamp}" }
                    val hasOwnFile = files.any { it.name == fileName(before.device) }
                    // The questions are not kept, so the first look after the start is always a complete one
                    val isKnown = onlyIfNews && hasOwnFile && !before.isUnshared && seen == before.seen && iconOf(context) == before.icon && _state.value.lastRun != 0L
                    if (!isKnown) {
                        if (database.awaitDatabaseReady() is DatabaseStartupResult.Ready)
                            exchange(context, store, files, seen, before, database, answers, isForced || !hasOwnFile)
                        else
                            problem = Problem.Database
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                log.error("cannot use the shared folder", e)
                problem = Problem.CannotWrite
            } catch (e: SecurityException) {
                log.error("no access to the shared folder", e)
                problem = Problem.NoFolder
            } catch (e: Exception) {
                log.error("the exchange with other devices failed", e)
                problem = Problem.Database
            } finally {
                database.unbind()
                _state.update { it.copy(isRunning = false, problem = problem) }
            }
        }
    }

    private suspend fun exchange(
        context: Context,
        store: SyncStore,
        files: List<SyncStore.Entry>,
        seen: String,
        before: Memory,
        database: DBServiceAccessor,
        answers: List<Answer>,
        isForced: Boolean
    ) {
        if (store.hasBooks) PrivateBooks.move(context, store, database, ::isOpen)

        val own = fileName(before.device)
        val devices = ArrayList<Device>()
        val others = ArrayList<DeviceState>()
        for (file in files) {
            if (file.name == own || !file.isStatus) continue
            try {
                val text = file.read() ?: continue
                val device = SyncJson.decodeFromString<DeviceHeader>(text)
                val isTooNew = device.format > DeviceState.FORMAT
                devices.add(Device(device.device, device.name, device.updatedAt, isTooNew, isShared = file.isShared))
                if (!isTooNew) others.add(SyncJson.decodeFromString<DeviceState>(text))
            } catch (e: IllegalArgumentException) {
                // It may have been caught while it was being written; the next change of it brings us back
                log.warn("cannot read ${file.name}: ${e.message?.take(120)}")
            }
        }
        others.sortBy { it.device }

        val sessions = database.awaitGlobalReadingHistory().groupBy { it.bookId }
        val icons = database.awaitLoadSeriesIcons()
        val bookList = database.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
        val known = HashMap(before.books)
        val records = HashMap(before.records)
        val iconExchange = SeriesIconExchange(database, store, files, before.device, ::isLibraryHeld)
        var iconMemory = before.icons
        // Without any books or icons they could not be read, rather than that there are none
        if (icons != null && bookList.isNotEmpty()) {
            val seriesBefore = before.books.filterValues { !it.removed.value }.mapValues { (_, book) -> normalizeSeriesName(book.about.value.series) }
            iconMemory = iconExchange.look(iconMemory, seriesBefore, icons, bookList, System.currentTimeMillis())
            // If a series gets another name below, its picture is gone from the database
            iconExchange.writePictures(iconMemory)
        }
        val questions = ArrayList<Question>()
        val newSessions = ArrayList<ReadingInfoBackup.ReadingHistoryEntry>()
        var arrival: Arrival? = null
        var changed = 0
        val now = System.currentTimeMillis()
        // Where the books are whose files are there
        val shelf = HashMap<String, String>()

        for ((fingerprint, copies) in bookList.filter { !it.fileInfo.fingerprint.isNullOrEmpty() }.groupBy { it.fileInfo.fingerprint!! }) {
            val book = copies.firstOrNull { it.id == records[fingerprint] }
                ?: copies.sortedWith(compareBy({ it.isFileMissing }, { -it.fileInfo.lastAccessTime })).first()
            val bookId = book.id ?: continue
            val ids = copies.mapNotNullTo(HashSet()) { it.id }
            val old = known[fingerprint]
            val history = ids.flatMap { sessions[it].orEmpty() }.associate { it.startTime to it.duration }
            // No sessions at all means that they could not be read, rather than that all were deleted
            val facts = BookFactsMapper.read(book, if (sessions.isEmpty()) old?.sessions?.filterValues { it != BookState.DELETED }.orEmpty() else history)
            val wasHere = old != null && records[fingerprint] == bookId && !old.removed.value && (old.position.value == null || facts.place != null)
            var local = when {
                old == null -> ChangeFinder.first(facts, before.device)
                wasHere -> ChangeFinder.next(old, facts, before.device, now)
                else -> comeBack(ChangeFinder.first(facts, before.device), old, before.device, now)
            }
            // What is in the database now; it differs from [local] if the book has come back
            val stored = if (wasHere || old == null) local else ChangeFinder.first(facts, before.device)

            val versions = others.mapNotNull { other -> other.books[fingerprint]?.let { Version(other.device, other.name, false, it) } }
            if (old == null) local = withoutCopiedTime(local, versions, before.device)
            var merged = local
            val open = HashSet<SyncQuestionField>()
            for (version in versions) {
                if (version.book.removed.value && version.book.isBlank) {
                    // It has nothing to say but that, and where else the book has to go
                    val result = SyncMerge.merge(merged, version.book).book
                    merged = merged.copy(removed = result.removed, chosen = result.chosen, deleteFrom = result.deleteFrom)
                    continue
                }
                var result = SyncMerge.merge(merged, version.book)
                if (SyncQuestionField.About in result.questions && !isOpen(book)) {
                    BookFiles.about(context, book)?.let { SyncMerge.edited(merged.about, before.device, version.book.about, version.deviceId, it) }
                        ?.let { result = SyncMerge.merge(merged.copy(about = it), version.book) }
                }
                merged = result.book
                if (!version.book.removed.value) open.addAll(result.questions)
            }
            copies.sortedBy { it.id != bookId }.firstNotNullOfOrNull(::sharedPath)?.let { shelf[fingerprint] = it }

            if (isOpen(book)) {
                val answer = answers.firstOrNull { it.fingerprint == fingerprint }
                val here = local
                if (answer != null) {
                    val chosen = versions.firstOrNull { it.deviceId == answer.deviceId }?.book ?: here
                    local = SyncMerge.resolve(here, chosen, versions.map { it.book }, setOf(SyncQuestionField.Position), before.device, now)
                } else {
                    arrival = findArrival(fingerprint, here, versions)
                }
                // The rest waits until the book is closed
                known[fingerprint] = local
                records[fingerprint] = bookId
                continue
            }

            if (before.device in merged.deleteFrom.value && before.device !in local.deleteFrom.value) {
                if (!deleteHere(context, database, copies)) continue
                val removed = if (merged.removed.value) merged.removed else SyncMerge.change(merged.removed, true, before.device, now)
                known[fingerprint] = merged.copy(removed = removed)
                records.remove(fingerprint)
                shelf.remove(fingerprint)
                changed++
                continue
            }

            if (merged.removed.value && !local.removed.value) {
                val answer = answers.firstOrNull { it.fingerprint == fingerprint }
                val hasReadingData = facts.place != null || facts.marks.isNotEmpty()
                val removal = versions.firstOrNull { it.book.removed.value }
                when {
                    // Its file may still be on the way out, or it is one that isn't shared
                    !book.isFileMissing -> merged = merged.copy(removed = local.removed)
                    (!hasReadingData && answer == null) || (answer != null && answer.deviceId != before.device) -> {
                        removeHere(context, database, copies)
                        known[fingerprint] = merged
                        records.remove(fingerprint)
                        changed++
                        continue
                    }
                    answer != null -> {
                        val versionsOfAll = versions.map { it.book }
                        merged = SyncMerge.resolve(merged, local, versionsOfAll, setOf(SyncQuestionField.Removed), before.device, now)
                    }
                    else -> {
                        merged = merged.copy(removed = local.removed)
                        questions.add(
                            Question(
                                fingerprint, facts.about.title ?: facts.fileName, setOf(SyncQuestionField.Removed),
                                listOf(Version(before.device, before.name, true, local), removal!!)
                            )
                        )
                    }
                }
            }

            if (open.isNotEmpty()) {
                val answer = answers.firstOrNull { it.fingerprint == fingerprint }
                val chosen = answer?.let { given -> if (given.deviceId == before.device) merged else versions.firstOrNull { it.deviceId == given.deviceId }?.book }
                if (chosen != null) {
                    merged = SyncMerge.resolve(merged, chosen, versions.map { it.book }, open, before.device, now)
                } else {
                    val differing = versions.filter { version ->
                        !version.book.removed.value && SyncMerge.merge(merged, version.book).questions.any { it in open }
                    }
                    questions.add(
                        Question(fingerprint, facts.about.title ?: facts.fileName, open, listOf(Version(before.device, before.name, true, merged)) + differing)
                    )
                }
            }

            if (!apply(database, book, stored, merged)) continue
            if (merged != stored) changed++
            for ((start, duration) in merged.sessions) {
                val here = facts.sessions[start]
                if (duration == BookState.DELETED) {
                    if (here != null) for (id in ids) database.awaitDeleteReadingSessionsByBookAndDay(id, start, start + 1)
                } else if (here == null) {
                    newSessions.add(ReadingInfoBackup.ReadingHistoryEntry(fingerprint, start, duration))
                }
            }
            known[fingerprint] = merged
            records[fingerprint] = bookId
        }
        val inLibrary = bookList.mapNotNullTo(HashSet()) { it.fileInfo.fingerprint }
        for (other in others) for ((fingerprint, book) in other.books) {
            // So that it isn't taken from a third device that has not deleted it yet
            if (before.device in book.deleteFrom.value && fingerprint !in known) known[fingerprint] = BookState(fileName = book.fileName, removed = book.removed)
        }
        for (fingerprint in known.keys - inLibrary) {
            known[fingerprint] = others.mapNotNull { it.books[fingerprint] }.fold(known.getValue(fingerprint), SyncMerge::mergeAway)
        }
        if (newSessions.isNotEmpty()) {
            database.awaitRestoreReadingInfo(emptyList(), newSessions)
            changed++
        }

        if (icons != null && bookList.isNotEmpty()) {
            var booksNow = bookList
            if (changed > 0) {
                // The books may belong to other series now
                val iconsNow = database.awaitLoadSeriesIcons()
                booksNow = database.awaitBookList(DBService.BooksSorting(), DBService.BookFilters())
                if (iconsNow != null && booksNow.isNotEmpty())
                    iconMemory = iconExchange.look(iconMemory, SeriesIconExchange.seriesOf(bookList), iconsNow, booksNow, now)
            }
            iconMemory = iconExchange.take(iconMemory, booksNow, others)
            changed += iconExchange.changed
        }

        val icon = iconOf(context)
        val isNews = isForced || before.isUnshared || known != before.books || iconMemory.shared != before.icons.shared || icon != before.icon
        val memory = before.copy(books = known, records = records, seen = seen, lastRun = now, isUnshared = isNews, icons = iconMemory, icon = icon)
        // First what is remembered: a file that is ahead of it would look like a change made by nobody
        keep(context, memory)
        iconExchange.writePictures(iconMemory)
        if (isNews) {
            val revision = memory.revision + 1
            val state = DeviceState(device = memory.device, name = memory.name, updatedAt = now, revision = revision, kind = kindOf(context), icon = icon, books = known, series = iconMemory.shared)
            store.write(own, SyncJson.encodeToString(DeviceState.serializer(), state).toByteArray())
            keep(context, memory.copy(isUnshared = false, revision = revision))
            DirectSync.onStatusWritten()
        }
        iconExchange.deleteOldPictures(iconMemory)
        // Without any books they could not be read, and then nothing is missing
        if (bookList.isNotEmpty() || before.books.isEmpty()) DirectSync.onLibraryKnown(context, BookDelivery.Shelf(shelf, HashMap(known)))
        log.info("${others.size} other devices, ${bookList.size} books, $changed changed here, ${questions.size} questions")
        _arrival.value = arrival?.takeIf { openInReader() }
        val all = others.associateBy({ it.device }, { it.books }) + (before.device to known)
        val described = devices.map { device ->
            val own = all[device.id] ?: return@map device
            val state = others.firstOrNull { it.device == device.id }
            device.copy(
                kind = state?.kind, icon = state?.icon, same = all.filter { (id, books) -> id != device.id && isSame(device.id, own, id, books) }.keys,
                books = shares(known, own)
            )
        }
        _state.update { it.copy(devices = described.sortedBy { device -> device.name.lowercase() }, books = bookList.size, questions = questions, lastRun = now) }
        if (changed > 0) _libraryChanges.tryEmit(Unit)
    }

    /** The path below the folder for books, if the file of this book is there. */
    private fun sharedPath(book: BookInfo): String? {
        val path = book.fileInfo.pathNameWA?.removePrefix("/")?.takeIf { !book.isFileMissing && it.startsWith(SHARED_PATH) } ?: return null
        return path.removePrefix(SHARED_PATH).substringBefore(FileInfo.ARC_SEPARATOR)
    }

    /** A book that only one of them has makes no difference: the files of books don't go everywhere by themselves. */
    private fun isSame(idA: String, a: Map<String, BookState>, idB: String, b: Map<String, BookState>): Boolean = a.all { (fingerprint, book) ->
        val other = b[fingerprint] ?: return@all true
        // It has still to be deleted
        if ((!book.removed.value && idA in other.deleteFrom.value) || (!other.removed.value && idB in book.deleteFrom.value)) return@all false
        book.removed.value || other.removed.value || SyncMerge.knowsAll(other, book) && SyncMerge.knowsAll(book, other)
    }

    private fun shares(here: Map<String, BookState>, there: Map<String, BookState>): Shares {
        val mine = here.filterValues { !it.removed.value }.keys
        val theirs = there.filterValues { !it.removed.value }.keys
        val both = mine.count { it in theirs }
        val onlyThere = (theirs - mine).map { fingerprint ->
            val book = there.getValue(fingerprint)
            val about = book.about.value
            Elsewhere(fingerprint, about.title?.ifBlank { null } ?: book.fileName.orEmpty(), about.authors.joinToString(", "))
        }
        return Shares(both, mine.size - both, onlyThere.sortedBy { it.title.lowercase() })
    }

    private fun iconOf(context: Context): String? =
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).getString(PropNames.App.APP_ICON, null)?.ifEmpty { null }

    private fun kindOf(context: Context) = if (context.resources.configuration.smallestScreenWidthDp >= 600) "tablet" else "phone"

    /** @return false if it could not be saved, or the book has been opened in the meantime. */
    private suspend fun apply(database: DBServiceAccessor, book: BookInfo, before: BookState, after: BookState): Boolean {
        val copy = BookInfo(book)
        if (!BookFactsMapper.write(copy, before, after)) return true
        // Books are opened on the main thread: there, no book can be opened between the question and the saving
        return withContext(Dispatchers.Main.immediate) {
            if (isOpen(book)) false else database.awaitSaveBookInfo(copy)
        }
    }

    /** A book that was gone from the library: what is remembered about it, unless it has been read anew since. */
    private fun comeBack(now: BookState, old: BookState, device: String, time: Long): BookState {
        val back = now.copy(
            removed = if (old.removed.value) SyncMerge.change(old.removed, false, device, time) else old.removed,
            chosen = old.chosen,
            deleteFrom = if (old.deleteFrom.value.isEmpty()) old.deleteFrom else SyncMerge.change(old.deleteFrom, emptySet(), device, time)
        )
        if (old.isBlank) return back
        val result = SyncMerge.merge(back, old)
        return SyncMerge.resolve(result.book, back, listOf(old), result.questions, device, time)
    }

    /**
     * The user has deleted the book on another device, and wants the same here.
     *
     * @return false if it could not be done now.
     */
    private suspend fun deleteHere(context: Context, database: DBServiceAccessor, books: List<BookInfo>): Boolean {
        // Books are opened on the main thread, so this is the last moment at which one could have been
        if (withContext(Dispatchers.Main.immediate) { books.any(::isOpen) }) return false
        if (books.any { it.deleteBookFile(context) == FileInfo.DeleteResult.MOVE_FAILED }) return false
        removeHere(context, database, books)
        return true
    }

    /** If the reading data was copied from another device, with a backup, its reading time must not count twice. */
    private fun withoutCopiedTime(book: BookState, others: List<Version>, device: String): BookState {
        val own = book.readingTime[device] ?: return book
        val source = others.map { it.book }.filter { other -> other.sessions.keys.any { it in book.sessions } }
            .maxByOrNull { it.totalReadingTime } ?: return book
        return book.copy(readingTime = book.readingTime + (device to own.copy(duration = (own.duration - source.totalReadingTime).coerceAtLeast(0L))))
    }

    private fun findArrival(fingerprint: String, here: BookState, versions: List<Version>): Arrival? = versions.mapNotNull { version ->
        val place = version.book.position.value ?: return@mapNotNull null
        val result = SyncMerge.merge(here, version.book)
        val isElsewhere = SyncQuestionField.Position in result.questions ||
            (result.book.position.value == place && place != here.position.value && isFar(place, here.position.value))
        if (isElsewhere) Arrival(fingerprint, version.deviceId, version.deviceName, place, version.book.position.at) else null
    }.maxByOrNull { it.at }

    private fun isFar(a: Place, b: Place?) = b == null || !SyncMerge.isNearby(a, b)

    private suspend fun removeHere(context: Context, database: DBServiceAccessor, books: List<BookInfo>) {
        database.awaitRemoveMultipleBookInfo(books)
        LastBookSnapshot.forget(context, books)
        books.forEach { BookOverviewCache.forget(database, it) }
    }

    private fun openStore(context: Context, device: String): SyncStore? =
        DirectSync.join(context, SyncFolder.uri(context)?.let { SyncStore.open(context, it) }, device)

    private fun fileName(device: String) = "$device.json"

    private fun memoryFile(context: Context) = File(File(context.noBackupFilesDir, "devicesync").apply { mkdirs() }, "memory.json")

    private fun remember(context: Context): Memory {
        memory?.let { return it }
        val file = memoryFile(context)
        val stored = if (file.exists()) try {
            SyncJson.decodeFromString<Memory>(file.readText())
        } catch (e: Exception) {
            log.error("cannot read what is remembered about other devices", e)
            null
        } else null
        return (stored ?: Memory(device = UUID.randomUUID().toString().replace("-", "").take(16), name = defaultName(context)))
            .also(::show)
    }

    private fun keep(context: Context, new: Memory) {
        val file = memoryFile(context)
        val part = File(file.path + ".tmp")
        part.outputStream().use {
            it.write(SyncJson.encodeToString(Memory.serializer(), new).toByteArray())
            it.fd.sync()
        }
        if (!part.renameTo(file)) throw IOException("cannot replace $file")
        show(new)
    }

    private fun show(new: Memory) {
        memory = new
        val chosen = new.books.filterValues { it.chosen.value }.keys.toSet()
        _state.update { it.copy(isEnabled = new.isEnabled, id = new.device, name = new.name, chosen = chosen) }
    }

    /** What the user has called the device in the settings of Android. */
    private fun defaultName(context: Context): String =
        (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) else null)
            ?.trim()?.ifEmpty { null } ?: Build.MODEL

    @Serializable
    private data class DeviceHeader(val format: Int = DeviceState.FORMAT, val device: String, val name: String, val updatedAt: Long = 0L)

    const val MAX_NAME_LENGTH = 40
    private const val SHARED_PATH = "stream:/${SyncFolder.BOOKS}/"
    /** The address of a book of which it isn't known yet which one it is, so it could be any. */
    private const val ANY_BOOK = "content:"
    private const val REQUEST_DELAY_MS = 700L
    private const val SAVE_TIMEOUT_MS = 10_000L
    private const val SAVE_CHECK_MS = 50L
}
