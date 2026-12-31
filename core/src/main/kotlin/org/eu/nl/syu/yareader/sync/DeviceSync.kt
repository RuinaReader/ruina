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
import org.eu.nl.syu.yareader.backup.ReadingHistoryEntry
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.BooksSorting
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.awaitBookList
import org.eu.nl.syu.yareader.db.awaitCurrentBook
import org.eu.nl.syu.yareader.db.awaitDeleteReadingSessionsByBookAndDay
import org.eu.nl.syu.yareader.db.awaitGlobalReadingHistory
import org.eu.nl.syu.yareader.db.awaitLoadSeriesIcons
import org.eu.nl.syu.yareader.db.awaitRemoveMultipleBookInfo
import org.eu.nl.syu.yareader.db.awaitRestoreReadingInfo
import org.eu.nl.syu.yareader.db.awaitSaveBookInfo
import org.eu.nl.syu.yareader.db.awaitWriteCount
import org.eu.nl.syu.yareader.library.DecryptedSources
import org.eu.nl.syu.yareader.library.BookStorage
import org.eu.nl.syu.yareader.library.DeleteResult
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.models.BookAddress
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.models.normalizeSeriesName
import org.eu.nl.syu.yareader.sync.direct.DirectPlatform
import org.eu.nl.syu.yareader.sync.direct.DirectSync
import java.io.File
import java.io.IOException
import java.util.UUID

/** What the exchange needs from the app that it runs in. */
interface SyncPlatform {
    /** What is remembered about the other devices. It must not get into a backup: two devices with the same id would ruin everything. */
    val memoryFile: File

    /** What the user has called this device. */
    val defaultName: String

    val storage: BookStorage
    val sources: DecryptedSources

    /** @return null if there is no folder that can be used now. */
    fun openStore(): SyncStore?

    /** What the direct connection needs, null if there can't be one here. */
    val direct: DirectPlatform? get() = null

    /** "phone", "tablet", "laptop" or "computer", for the picture of this device. */
    val kind: String

    /** The app icon that is chosen here, null if it is the usual one. */
    val icon: String?

    /** Whoever asks for it closes it. */
    fun connect(): Connection

    /** Another device has removed these books: whatever else is kept about them can go. */
    suspend fun onBooksRemoved(library: LibraryAccess, books: Collection<BookInfo>)

    interface Connection : LibraryAccess, AutoCloseable {
        /** @return false if the database can't be used. */
        suspend fun awaitReady(): Boolean
        override fun close()
    }
}

/**
 * Keeps what the user has read, marked and rated the same on all of their devices.
 *
 * Each device writes one file into a folder that all of them share, and reads the files of the others.
 * No file is written by two devices, so whatever carries the folder around never finds a conflict in it.
 */
class DeviceSync(private val platform: SyncPlatform) {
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

    /** What this device is, as the others see it. */
    val kind: String get() = platform.kind

    /** Without another app in between. */
    val direct = DirectSync(platform.direct, this)

    private class CachedPeer(val stamp: String, val isShared: Boolean, val device: Device, val state: DeviceState?)

    private class RunKey(
        val writeCount: Long,
        val seen: String,
        val icon: String?,
        val name: String,
        val hasLibrary: Boolean,
        val holdGeneration: Long
    )

    private val peerCache = HashMap<String, CachedPeer>()
    private var lastRunKey: RunKey? = null
    private var lastRunHadQuestions = false
    private var lastRunHadMissing = false
    private var holdGeneration = 0L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var memory: Memory? = null
    private var hasValidMemoryFile = false
    private var isClosed = false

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

    private val requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        scope.launch {
            // Files often arrive one after the other
            requests.collectLatest {
                delay(REQUEST_DELAY_MS)
                // From here on it must not be interrupted by the next request
                scope.launch { run() }.join()
            }
        }
    }

    /** What tells this device from all others, also if nothing is exchanged. */
    suspend fun ownId(): String = withContext(Dispatchers.IO) {
        mutex.withLock { remember().also { if (!platform.memoryFile.exists()) keep(it) }.device }
    }

    /** Reads the settings, for the screens. */
    fun load() {
        scope.launch { mutex.withLock { remember() } }
    }

    /** Something may have changed, here or on another device. */
    fun request() {
        requests.tryEmit(Unit)
    }

    /** As [runNow], and returns when it is done. */
    suspend fun runAndWait() = scope.launch { run(isForced = true) }.join()

    /** For a program that ends: what was read last still goes out, to the devices that are there. */
    suspend fun finish() {
        withTimeoutOrNull(SAVE_TIMEOUT_MS) { while (synchronized(holds) { holds.isNotEmpty() }) delay(SAVE_CHECK_MS) }
        scope.launch { run() }.join()
        withTimeoutOrNull(SENDING_MS) { direct.awaitSent() }
        close()
    }

    /** Lets an exchange that is running finish; no other begins afterwards. */
    suspend fun close() = mutex.withLock { isClosed = true }

    /** When the icon of each series was chosen, as far as it is known from any device. Empty if nothing is exchanged. */
    suspend fun iconChoices(): Map<String, Long> = withContext(Dispatchers.IO) {
        mutex.withLock { remember().takeIf { it.isEnabled }?.icons?.shared?.mapValues { it.value.at }.orEmpty() }
    }

    fun runNow() {
        scope.launch { run(isForced = true) }
    }

    /** At the start of the app and when it comes back: only if another device has something new. */
    fun check() {
        scope.launch { run(onlyIfNews = true) }
    }

    fun setEnabled(isEnabled: Boolean) {
        scope.launch {
            mutex.withLock {
                keep(remember().copy(isEnabled = isEnabled))
                if (!isEnabled) _state.update { it.copy(devices = emptyList(), questions = emptyList(), problem = null) }
            }
            if (isEnabled) run(isForced = true)
        }
    }

    /** The id and the name of this device. */
    internal suspend fun identity(): Pair<String, String> = mutex.withLock { remember().let { it.device to it.name } }

    fun setName(name: String) {
        scope.launch {
            val clean = name.trim().take(MAX_NAME_LENGTH).ifEmpty { platform.defaultName }
            mutex.withLock { keep(remember().copy(name = clean, isUnshared = true)) }
            run(isForced = true)
        }
    }

    /** Forgets a device that isn't used any more. If it still is, it comes back by itself. */
    fun removeDevice(id: String) {
        scope.launch {
            mutex.withLock {
                openStore(remember().device)?.let { store ->
                    store.delete(fileName(id))
                    store.list().filter { PictureName.parse(it.name)?.device == id }.forEach { store.delete(it.name) }
                }
            }
            run(isForced = true)
        }
    }

    /** @param deviceId the version that is right for the user. */
    fun answer(fingerprint: String, deviceId: String) = answerAll(mapOf(fingerprint to deviceId))

    fun answerAll(choices: Map<String, String>) {
        if (choices.isEmpty()) return
        _state.update { state -> state.copy(questions = state.questions.filter { it.fingerprint !in choices }) }
        if (_arrival.value?.fingerprint in choices) _arrival.value = null
        scope.launch { run(choices.map { Answer(it.key, it.value) }) }
    }

    /** Whether there is another device on which a book could be deleted too. */
    val hasOthers: Boolean get() = _state.value.isEnabled && otherIds().isNotEmpty()

    private fun otherIds(): Set<String> =
        (_state.value.devices.map { it.id } + direct.state.value.devices.map { it.id }).toSet() - _state.value.id

    /**
     * The user has picked these books to be on all devices, or not any more. Nothing is deleted by that.
     */
    fun choose(books: Collection<BookInfo>, isChosen: Boolean) {
        scope.launch {
            mutex.withLock {
                val before = remember()
                val known = HashMap(before.books)
                val now = System.currentTimeMillis()
                for (fingerprint in books.mapNotNullTo(HashSet()) { it.fileInfo.fingerprint?.ifEmpty { null } }) {
                    val state = known[fingerprint] ?: continue
                    if (state.chosen.value != isChosen || isChosen) known[fingerprint] = state.copy(chosen = SyncMerge.change(state.chosen, isChosen, before.device, now))
                }
                keep(before.copy(books = known, isUnshared = true))
            }
            run()
        }
    }

    /**
     * The user has removed these books from the library. What was read in them is kept, for when they come back.
     *
     * @param isEverywhere whether the other devices that are known now shall do the same.
     */
    suspend fun onBooksRemoved(books: Collection<BookInfo>, isEverywhere: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val before = remember()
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
            keep(before.copy(books = known, records = before.records - books.mapNotNull { it.fileInfo.fingerprint }.toSet(), isUnshared = true))
        }
        request()
    }

    /**
     * A book that is open in the reader, or being edited. Whoever does that has a copy of everything that is
     * stored about it and would overwrite any change, so nothing is changed until it is released.
     *
     * @param address null as long as it isn't known which book of the library it is: then it could be any.
     * @param bookId of the library, if it is known
     */
    class Hold internal constructor(
        private val address: BookAddress?,
        internal val isReader: Boolean,
        internal val isWholeLibrary: Boolean = false,
        bookId: Long? = null,
    ) {
        private class Known(val id: Long?, val fingerprint: String?)

        @Volatile
        private var known: Known? = bookId?.let { Known(it, null) }

        @Volatile
        private var isAnyBook = false

        /** The book isn't used any more, but is still being saved. */
        @Volatile
        internal var isBeingSaved = false

        internal fun isOf(book: BookInfo): Boolean {
            if (isWholeLibrary) return true
            // The library may still have another fingerprint for it, or have it at another place by now
            known?.id?.let { if (it == book.id) return true }
            known?.fingerprint?.let { return it == book.fileInfo.fingerprint }
            // What another app has given may well be a file of the library
            if (isAnyBook || address == null || address.place is BookAddress.Place.FromOutside) return true
            return address.file == book.fileInfo.address?.file
        }

        /** Now it is known which one it is. */
        fun becomes(book: BookInfo) {
            known = Known(book.id, book.fileInfo.fingerprint?.ifEmpty { null })
        }

        /** It isn't the book that it seemed to be. Until it [becomes] another one, it could be any. */
        fun becomesUnknown() {
            isAnyBook = true
            known = null
        }
    }

    /** Call it on the main thread, before the book is loaded. */
    fun hold(address: BookAddress?, isReader: Boolean = false, bookId: Long? = null): Hold = Hold(address, isReader, bookId = bookId).also(::add)

    private fun add(hold: Hold) {
        synchronized(holds) {
            holds.add(hold)
            recentHolds.add(hold)
            holdGeneration++
        }
    }

    /** Call it on the main thread, after whoever used the book has begun to save it. */
    fun releaseWhenSaved(hold: Hold) {
        hold.isBeingSaved = true
        scope.launch {
            val database = platform.connect()
            try {
                // What was asked for before this is done when these have answered: first the engine, then the database
                withTimeoutOrNull(SAVE_TIMEOUT_MS) {
                    BackgroundThread.await { }
                    database.awaitCurrentBook()
                }
            } finally {
                database.close()
                release(hold)
            }
        }
    }

    /**
     * Changes many books at once in the database. An exchange that is running has read them before, and would
     * put back what it knows. Call it on the main thread.
     */
    suspend fun <T> holdingAll(change: suspend () -> T): T {
        val hold = Hold(null, isReader = false, isWholeLibrary = true).also(::add)
        try {
            // A book that was closed just now is saved as it was before the change, so that has to come first
            withTimeoutOrNull(SAVE_TIMEOUT_MS) { while (isAnyBeingSaved()) delay(SAVE_CHECK_MS) }
            return change()
        } finally {
            release(hold)
        }
    }

    private fun release(hold: Hold) {
        synchronized(holds) {
            holds.remove(hold)
            holdGeneration++
        }
        if (hold.isReader) _arrival.value = null
        request()
    }

    private fun isOpen(book: BookInfo): Boolean = synchronized(holds) { recentHolds.any { it.isOf(book) } }

    /** Books or series are being changed all at once, or were at any time since the exchange began. */
    private fun isLibraryHeld(): Boolean = synchronized(holds) { recentHolds.any { it.isWholeLibrary } }

    private fun isAnyBeingSaved(): Boolean = synchronized(holds) { holds.any { it.isBeingSaved } }

    private fun openInReader(): Boolean = synchronized(holds) { holds.any { it.isReader } }

    private suspend fun run(answers: List<Answer> = emptyList(), isForced: Boolean = false, onlyIfNews: Boolean = false) {
        mutex.withLock {
            val before = remember()
            if (!before.isEnabled || isClosed) return
            val startHoldGeneration: Long
            val hasActiveHold: Boolean
            synchronized(holds) {
                recentHolds.clear()
                recentHolds.addAll(holds)
                startHoldGeneration = holdGeneration
                hasActiveHold = holds.isNotEmpty()
            }
            _state.update { it.copy(isRunning = true) }
            val database = platform.connect()
            var problem: Problem? = null
            try {
                val store = openStore(before.device)
                if (store == null) {
                    problem = Problem.NoFolder
                } else {
                    val files = store.list()
                    val seen = files.filter { !it.name.startsWith(before.device) }.sortedBy { it.name }.joinToString("|") { "${it.name}:${it.stamp}:${if (it.isShared) 's' else 'h'}" }
                    val hasOwnFile = files.any { it.name == fileName(before.device) }
                    val hasLibrary = platform.storage.hasLibrary
                    // The questions are not kept, so the first look after the start is always a complete one
                    val isKnown = onlyIfNews && !isForced && hasOwnFile && !before.isUnshared && seen == before.seen && platform.icon == before.icon && _state.value.lastRun != 0L
                    if (!isKnown) {
                        if (database.awaitReady()) {
                            val startWriteCount = database.awaitWriteCount()
                            val prev = lastRunKey
                            val isClean = !isForced && hasOwnFile && !before.isUnshared && answers.isEmpty() &&
                                _state.value.lastRun != 0L && !lastRunHadQuestions && !lastRunHadMissing &&
                                !hasActiveHold && startWriteCount >= 0L && prev != null &&
                                prev.writeCount == startWriteCount && prev.seen == seen &&
                                prev.icon == platform.icon && prev.name == before.name &&
                                prev.hasLibrary == hasLibrary && prev.holdGeneration == startHoldGeneration
                            if (!isClean) {
                                exchange(store, files, seen, before, database, answers, isForced || !hasOwnFile, startWriteCount, hasLibrary, startHoldGeneration)
                            }
                        } else {
                            problem = Problem.Database
                        }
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
                database.close()
                _state.update { it.copy(isRunning = false, problem = problem) }
            }
        }
    }

    private suspend fun exchange(
        store: SyncStore,
        files: List<SyncStore.Entry>,
        seen: String,
        before: Memory,
        database: LibraryAccess,
        answers: List<Answer>,
        isForced: Boolean,
        startWriteCount: Long,
        hasLibrary: Boolean,
        startHoldGeneration: Long
    ) {
        if (isForced) peerCache.clear()
        val own = fileName(before.device)
        val devices = ArrayList<Device>()
        val others = ArrayList<DeviceState>()
        val liveNames = HashSet<String>()
        var peersChanged = false
        for (file in files) {
            if (file.name == own || !file.isStatus) continue
            liveNames.add(file.name)
            val cached = peerCache[file.name]
            if (cached != null && cached.stamp == file.stamp && cached.isShared == file.isShared) {
                devices.add(cached.device)
                cached.state?.let(others::add)
                continue
            }
            peersChanged = true
            try {
                val text = file.read() ?: continue
                val parsed = try {
                    SyncJson.decodeFromString<DeviceState>(text)
                } catch (_: IllegalArgumentException) {
                    null
                }
                if (parsed != null && parsed.format <= DeviceState.FORMAT) {
                    val device = Device(parsed.device, parsed.name, parsed.updatedAt, false, isShared = file.isShared)
                    peerCache[file.name] = CachedPeer(file.stamp, file.isShared, device, parsed)
                    devices.add(device)
                    others.add(parsed)
                } else {
                    val header = parsed?.let { DeviceHeader(it.format, it.device, it.name, it.updatedAt) }
                        ?: SyncJson.decodeFromString<DeviceHeader>(text)
                    val isTooNew = header.format > DeviceState.FORMAT
                    val device = Device(header.device, header.name, header.updatedAt, isTooNew, isShared = file.isShared)
                    peerCache[file.name] = CachedPeer(file.stamp, file.isShared, device, null)
                    devices.add(device)
                }
            } catch (e: IllegalArgumentException) {
                // It may have been caught while it was being written; the next change of it brings us back
                log.warn("cannot read ${file.name}: ${e.message?.take(120)}")
            }
        }
        if (peerCache.keys.retainAll(liveNames)) peersChanged = true
        others.sortBy { it.device }

        val sessions = database.awaitGlobalReadingHistory().groupBy { it.bookId }
        val icons = database.awaitLoadSeriesIcons()
        var bookList = database.awaitBookList(BooksSorting(), BookFilters())
        if (platform.storage.hasLibrary && PrivateBooks.move(platform.storage, database, ::isOpen, platform.sources::moved, bookList)) {
            bookList = database.awaitBookList(BooksSorting(), BookFilters())
        }
        val known = HashMap(before.books)
        val records = HashMap(before.records)
        val iconExchange = SeriesIconExchange(database, store, files, before.device, ::isLibraryHeld)
        var iconMemory = before.icons
        // Without any books or icons they could not be read, rather than that there are none
        if (icons != null && bookList.isNotEmpty() && (icons.isNotEmpty() || iconMemory.shared.isNotEmpty() || iconMemory.shown.isNotEmpty())) {
            val seriesBefore = before.books.filterValues { !it.removed.value }.mapValues { (_, book) -> normalizeSeriesName(book.about.value.series) }
            iconMemory = iconExchange.look(iconMemory, seriesBefore, icons, bookList, System.currentTimeMillis())
            // If a series gets another name below, its picture is gone from the database
            iconExchange.writePictures(iconMemory)
        }
        val questions = ArrayList<Question>()
        val newSessions = ArrayList<ReadingHistoryEntry>()
        var arrival: Arrival? = null
        var changed = 0
        val now = System.currentTimeMillis()
        // Where the books are whose files are there
        val shelf = HashMap<String, String>()
        val byFingerprint = HashMap<String, MutableList<BookInfo>>(bookList.size)
        for (item in bookList) {
            val fp = item.fileInfo.fingerprint
            if (!fp.isNullOrEmpty()) byFingerprint.getOrPut(fp) { ArrayList(1) }.add(item)
        }

        for ((fingerprint, copies) in byFingerprint) {
            val book = if (copies.size == 1) copies[0]
            else copies.firstOrNull { it.id == records[fingerprint] }
                ?: copies.sortedWith(compareBy({ it.isFileMissing }, { -it.fileInfo.lastAccessTime })).first()
            val bookId = book.id ?: continue
            val ids = if (copies.size == 1) null else copies.mapNotNullTo(HashSet()) { it.id }
            val old = known[fingerprint]
            val history = when {
                sessions.isEmpty() -> emptyMap()
                ids == null -> sessions[bookId]?.associate { it.startTime to it.duration } ?: emptyMap()
                else -> {
                    val map = HashMap<Long, Long>()
                    for (id in ids) sessions[id]?.forEach { map[it.startTime] = it.duration }
                    map
                }
            }
            val pace = HashMap<Long, Pace>()
            for (id in ids ?: setOf(bookId)) sessions[id]?.forEach { if (it.wordsTime > 0) pace[it.startTime] = Pace(it.words, it.wordsTime) }
            // No sessions at all means that they could not be read, rather than that all were deleted
            val facts = BookFactsMapper.read(book, if (sessions.isEmpty()) old?.sessions?.filterValues { it != BookState.DELETED }.orEmpty() else history, pace)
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
            val unversionedAbout = versions.filter { !it.book.removed.value && it.book.about.versions.isEmpty() }
            val hasThreeWayAbout = unversionedAbout.isNotEmpty() && local.about.versions.isEmpty() &&
                (unversionedAbout.map { it.book.about.value } + local.about.value).distinct().size > 2
            for (version in versions) {
                if (version.book.removed.value && version.book.isBlank) {
                    // It has nothing to say but that, and where else the book has to go
                    val result = SyncMerge.merge(merged, version.book).book
                    merged = merged.copy(removed = result.removed, chosen = result.chosen, deleteFrom = result.deleteFrom)
                    continue
                }
                var result = SyncMerge.merge(merged, version.book)
                if (SyncQuestionField.About in result.questions && !isOpen(book) && !hasThreeWayAbout) {
                    BookFiles.about(platform.storage, book)?.let { SyncMerge.edited(merged.about, before.device, version.book.about, version.deviceId, it) }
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
                if (!deleteHere(database, copies)) continue
                val removed = if (merged.removed.value) merged.removed else SyncMerge.change(merged.removed, true, before.device, now)
                known[fingerprint] = merged.copy(removed = removed)
                records.remove(fingerprint)
                shelf.remove(fingerprint)
                changed++
                continue
            }

            var removedQuestion: Question? = null
            if (merged.removed.value && !local.removed.value) {
                val answer = answers.firstOrNull { it.fingerprint == fingerprint }
                val hasReadingData = facts.place != null || facts.marks.isNotEmpty() ||
                    facts.status != 0 || facts.rating != 0 || facts.readingTime > 0 ||
                    old?.about?.versions?.isNotEmpty() == true
                val removal = versions.firstOrNull { it.book.removed.value }
                when {
                    // Its file may still be on the way out, or it is one that isn't shared
                    !book.isFileMissing -> merged = merged.copy(removed = local.removed)
                    (!hasReadingData && answer == null) || (answer != null && answer.deviceId != before.device) -> {
                        removeHere(database, copies)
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
                        removedQuestion = Question(
                            fingerprint, facts.about.title ?: facts.fileName, setOf(SyncQuestionField.Removed),
                            listOf(Version(before.device, before.name, true, local), removal!!)
                        )
                    }
                }
            }

            if (open.isNotEmpty()) {
                val answer = answers.firstOrNull { it.fingerprint == fingerprint }
                val chosen = answer?.let { given -> if (given.deviceId == before.device) merged else versions.firstOrNull { it.deviceId == given.deviceId }?.book }
                if (chosen != null) {
                    merged = SyncMerge.resolve(merged, chosen, versions.map { it.book }, open, before.device, now)
                } else if (removedQuestion != null) {
                    // Keep one question per fingerprint; the UI uses fingerprint as its key
                    questions.add(removedQuestion)
                    removedQuestion = null
                } else {
                    val differing = versions.filter { version ->
                        !version.book.removed.value && SyncMerge.merge(merged, version.book).questions.any { it in open }
                    }
                    questions.add(
                        Question(fingerprint, facts.about.title ?: facts.fileName, open, listOf(Version(before.device, before.name, true, merged)) + differing)
                    )
                }
            }
            if (removedQuestion != null) questions.add(removedQuestion)

            if (!apply(database, book, stored, merged)) continue
            if (merged !== stored && merged != stored) changed++
            if (merged.sessions.isNotEmpty()) {
                for ((start, duration) in merged.sessions) {
                    val here = facts.sessions[start]
                    if (duration == BookState.DELETED) {
                        if (here != null) {
                            if (ids == null) database.awaitDeleteReadingSessionsByBookAndDay(bookId, start, start + 1)
                            else for (id in ids) database.awaitDeleteReadingSessionsByBookAndDay(id, start, start + 1)
                        }
                    } else {
                        val read = merged.pace[start]
                        if (here == null || here < duration || (read?.time ?: 0L) > (facts.pace[start]?.time ?: 0L))
                            newSessions.add(ReadingHistoryEntry(fingerprint, start, duration, read?.words ?: 0, read?.time ?: 0L))
                    }
                }
            }
            known[fingerprint] = merged
            records[fingerprint] = bookId
        }
        val inLibrary = byFingerprint.keys
        for (other in others) for ((fingerprint, book) in other.books) {
            // So that it isn't taken from a third device that has not deleted it yet
            if (before.device in book.deleteFrom.value && fingerprint !in known) {
                known[fingerprint] = BookState(fileName = book.fileName, removed = book.removed)
            }
        }
        for (fingerprint in known.keys) {
            if (fingerprint in inLibrary) continue
            val prev = known.getValue(fingerprint)
            val next = others.mapNotNull { it.books[fingerprint] }.fold(prev, SyncMerge::mergeAway)
            if (next !== prev && next != prev) {
                known[fingerprint] = next
            }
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
                booksNow = database.awaitBookList(BooksSorting(), BookFilters())
                if (iconsNow != null && booksNow.isNotEmpty())
                    iconMemory = iconExchange.look(iconMemory, SeriesIconExchange.seriesOf(bookList), iconsNow, booksNow, now)
            }
            iconMemory = iconExchange.take(iconMemory, booksNow, others)
            changed += iconExchange.changed
        }

        val icon = platform.icon
        val hasOwnFile = files.any { it.name == own }
        val booksChanged = !booksEqual(before.books, known)
        val isNews = (isForced && (!hasOwnFile || before.revision == 0L)) || before.isUnshared || booksChanged || iconMemory.shared != before.icons.shared || icon != before.icon
        val memoryChanged = isNews || seen != before.seen || records != before.records || iconMemory != before.icons || icon != before.icon
        val memory = if (memoryChanged) before.copy(books = known, records = records, seen = seen, lastRun = now, isUnshared = isNews, icons = iconMemory, icon = icon) else before
        // First what is remembered: a file that is ahead of it would look like a change made by nobody
        if (memoryChanged) keep(memory)
        iconExchange.writePictures(iconMemory)
        if (isNews) {
            val revision = memory.revision + 1
            val state = DeviceState(device = memory.device, name = memory.name, updatedAt = now, revision = revision, kind = platform.kind, icon = icon, books = known, series = iconMemory.shared)
            store.write(own, SyncJson.encodeToString(DeviceState.serializer(), state).toByteArray())
            keepRevision(memory.copy(isUnshared = false, revision = revision))
            direct.onStatusWritten()
        }
        iconExchange.deleteOldPictures(iconMemory)
        // Without any books they could not be read, and then nothing is missing
        if (bookList.isNotEmpty() || before.books.isEmpty()) direct.onLibraryKnown(BookDelivery.Shelf(shelf, known))
        log.info("${others.size} other devices, ${bookList.size} books, $changed changed here, ${questions.size} questions")
        _arrival.value = arrival?.takeIf { openInReader() }
        if (peersChanged || booksChanged || _state.value.lastRun == 0L || answers.isNotEmpty()) {
            val all = others.associateBy({ it.device }, { it.books }) + (before.device to known)
            val allIds = all.keys.toList()
            val sameByDevice = HashMap<String, MutableSet<String>>(allIds.size)
            for (id in allIds) sameByDevice[id] = HashSet()
            for (i in allIds.indices) {
                val idA = allIds[i]
                val booksA = all.getValue(idA)
                for (j in i + 1 until allIds.size) {
                    val idB = allIds[j]
                    val booksB = all.getValue(idB)
                    if (isSame(idA, booksA, idB, booksB) && isSame(idB, booksB, idA, booksA)) {
                        sameByDevice.getValue(idA).add(idB)
                        sameByDevice.getValue(idB).add(idA)
                    }
                }
            }
            val mineActive = known.filterValues { !it.removed.value }.keys
            val described = devices.map { device ->
                val own = all[device.id] ?: return@map device
                val state = others.firstOrNull { it.device == device.id }
                device.copy(
                    kind = state?.kind, icon = state?.icon, same = sameByDevice[device.id].orEmpty(),
                    books = shares(mineActive, own)
                )
            }
            _state.update { it.copy(devices = described.sortedBy { device -> device.name.lowercase() }, books = bookList.size, questions = questions, lastRun = now) }
        } else {
            _state.update { it.copy(books = bookList.size, questions = questions, lastRun = now) }
        }
        lastRunKey = RunKey(startWriteCount, seen, icon, memory.name, hasLibrary, startHoldGeneration)
        lastRunHadQuestions = questions.isNotEmpty()
        lastRunHadMissing = bookList.any { it.isFileMissing }
        if (changed > 0) _libraryChanges.tryEmit(Unit)
    }

    private fun booksEqual(a: Map<String, BookState>, b: Map<String, BookState>): Boolean {
        if (a.size != b.size) return false
        for ((key, value) in b) {
            val old = a[key]
            if (old !== value && old != value) return false
        }
        return true
    }

    /** The path below the folder for books, if the file of this book is there. */
    private fun sharedPath(book: BookInfo): String? {
        val place = book.fileInfo.address?.place as? BookAddress.Place.InLibrary ?: return null
        return place.path.takeIf { !book.isFileMissing && it.startsWith(SHARED_PATH) }?.removePrefix(SHARED_PATH)
    }

    /** A book that only one of them has makes no difference: the files of books don't go everywhere by themselves. */
    private fun isSame(idA: String, a: Map<String, BookState>, idB: String, b: Map<String, BookState>): Boolean {
        for ((fingerprint, book) in a) {
            val other = b[fingerprint] ?: continue
            if (book === other) continue
            // It has still to be deleted
            if ((!book.removed.value && idA in other.deleteFrom.value) || (!other.removed.value && idB in book.deleteFrom.value)) return false
            if (!book.removed.value && !other.removed.value && !(SyncMerge.knowsAll(other, book) && SyncMerge.knowsAll(book, other))) return false
        }
        return true
    }

    private fun shares(mine: Set<String>, there: Map<String, BookState>): Shares {
        var both = 0
        var onlyThere: ArrayList<Elsewhere>? = null
        for ((fingerprint, book) in there) {
            if (book.removed.value) continue
            if (fingerprint in mine) {
                both++
            } else {
                val about = book.about.value
                (onlyThere ?: ArrayList<Elsewhere>().also { onlyThere = it })
                    .add(Elsewhere(fingerprint, about.title?.ifBlank { null } ?: book.fileName.orEmpty(), about.authors.joinToString(", ")))
            }
        }
        return Shares(both, mine.size - both, onlyThere?.sortedBy { it.title.lowercase() }.orEmpty())
    }

    /** @return false if it could not be saved, or the book has been opened in the meantime. */
    private suspend fun apply(database: LibraryAccess, book: BookInfo, before: BookState, after: BookState): Boolean {
        if (!BookFactsMapper.hasChanges(before, after)) return true
        val copy = BookInfo(book)
        if (!BookFactsMapper.write(copy, before, after)) return true
        // Books are opened on the main thread: there, no book can be opened between the question and the saving
        return withContext(TaskQueues.main.asDispatcher()) {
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
    private suspend fun deleteHere(database: LibraryAccess, books: List<BookInfo>): Boolean {
        // Books are opened on the main thread, so this is the last moment at which one could have been
        if (withContext(TaskQueues.main.asDispatcher()) { books.any(::isOpen) }) return false
        if (books.any { book -> book.fileInfo.address?.let { platform.storage.delete(it, book.title) } == DeleteResult.FAILED }) return false
        removeHere(database, books)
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

    private suspend fun removeHere(database: LibraryAccess, books: List<BookInfo>) {
        database.awaitRemoveMultipleBookInfo(books)
        platform.onBooksRemoved(database, books)
    }

    private fun openStore(device: String): SyncStore? = direct.join(platform.openStore(), device)

    private fun fileName(device: String) = "$device.json"

    private val revisionFile get() = File(platform.memoryFile.path + ".rev")

    private fun remember(): Memory {
        memory?.let { return it }
        val file = platform.memoryFile
        val loaded = StateFiles.read(file, Memory.serializer(), "sync memory")
        val stored = loaded?.first
        hasValidMemoryFile = loaded?.second == true
        val applied = stored?.let { mem ->
            val rev = try {
                if (revisionFile.exists()) revisionFile.readText().trim().toLongOrNull() else null
            } catch (_: IOException) {
                null
            }
            when {
                // The copy is older than what the others got last, and has to go above that
                !hasValidMemoryFile -> mem.copy(revision = maxOf(rev ?: 0L, mem.revision) + 1, isUnshared = true)
                rev != null && rev > mem.revision -> mem.copy(revision = rev, isUnshared = false)
                else -> mem
            }
        }
        return (applied ?: Memory(device = UUID.randomUUID().toString().replace("-", "").take(16), name = platform.defaultName))
            .also(::show)
    }

    private fun keepRevision(new: Memory) {
        try {
            val part = File(revisionFile.path + ".tmp")
            part.outputStream().use {
                it.write(new.revision.toString().toByteArray())
                it.fd.sync()
            }
            if (!part.renameTo(revisionFile)) throw IOException("cannot replace $revisionFile")
        } catch (_: IOException) {
            keep(new)
            return
        }
        show(new)
    }

    private fun keep(new: Memory) {
        val file = platform.memoryFile
        StateFiles.write(file, Memory.serializer(), new, backupPrevious = hasValidMemoryFile)
        hasValidMemoryFile = true
        if (revisionFile.exists()) revisionFile.delete()
        show(new)
    }

    private fun show(new: Memory) {
        memory = new
        val chosen = new.books.filterValues { it.chosen.value }.keys.toSet()
        _state.update { it.copy(isEnabled = new.isEnabled, id = new.device, name = new.name, chosen = chosen) }
    }

    @Serializable
    private data class DeviceHeader(val format: Int = DeviceState.FORMAT, val device: String, val name: String, val updatedAt: Long = 0L)

    companion object {
        private val log = SRLog.create("devicesync")
        const val MAX_NAME_LENGTH = 40
        private const val SHARED_PATH = "${SyncFolder.BOOKS}/"
        private const val REQUEST_DELAY_MS = 700L
        private const val SAVE_TIMEOUT_MS = 10_000L
        private const val SENDING_MS = 4_000L
        private const val SAVE_CHECK_MS = 50L

        /** The one of the app, set at its start. */
        lateinit var current: DeviceSync
    }
}
