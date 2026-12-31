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

package org.eu.nl.syu.yareader.sync.direct

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.sync.BookDelivery
import org.eu.nl.syu.yareader.sync.BookState
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.StateFiles
import org.eu.nl.syu.yareader.sync.SyncJson
import org.eu.nl.syu.yareader.sync.SyncStore
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Exchanges the status files and the books with the user's other devices, without another app in between. It only carries
 * them; what they mean is the business of [DeviceSync].
 *
 * It is active while the app is open, and for a short while after that.
 *
 * @param platform null if there is no such connection here. Everything can still be called then, and does nothing.
 */
class DirectSync(private val platform: DirectPlatform?, private val sync: DeviceSync) {
    enum class Link { Away, Connecting, Direct, Relayed }

    data class Device(val id: String, val name: String, val link: Link, val lastMet: Long)

    /** What the page for connecting a new device shows. */
    sealed interface Meeting {
        data object Preparing : Meeting

        /**
         * This device shows the code.
         *
         * @property letters the same for a device that can't scan it, see [ShortCode].
         */
        data class Showing(val code: String, val letters: String, val until: Long) : Meeting

        /** Another one has the code and wants to be let in. */
        data class Asked(val name: String, val digits: String) : Meeting

        /** This device has the code of another one, and waits for the yes there. */
        data class Asking(val digits: String?) : Meeting
        data class Done(val name: String) : Meeting
        data class Failed(val reason: Failure) : Meeting
    }

    enum class Failure { NotACode, NotReached, Refused, Expired, NoNetwork }

    data class State(
        val isOn: Boolean = false,
        val onlyNearby: Boolean = false,
        val devices: List<Device> = emptyList(),
        val meeting: Meeting? = null
    )

    /** Kept on this device only, and out of Android's backups: two devices with the same key would be taken for one. */
    @Serializable
    private data class Memory(val isOn: Boolean = false, val key: String? = null, val onlyNearby: Boolean = false, val peers: List<Peer> = emptyList())

    private class Offer(val secret: ByteArray, val until: Long) {
        val attempts = AtomicInteger(0)
        val answer = CompletableDeferred<Boolean>()
    }

    val isPossible get() = platform != null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var memory: Memory? = null
    private var hasValidMemoryFile = false
    private var files: ReceivedFiles? = null
    private var delivery: BookDelivery? = null

    @Volatile
    private var ownId = ""

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Something has just gone to a device, or come from it. */
    data class Passage(val device: String, val isToHere: Boolean)

    private val _passages = MutableSharedFlow<Passage>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val passages: SharedFlow<Passage> = _passages.asSharedFlow()

    /** When a book has last gone to a device, or come from it. */
    private val bookPassages = ConcurrentHashMap<String, Long>()

    /**
     * After every book that arrives, the devices tell each other what they have now. While books are on their way, only
     * those are shown: otherwise it looks as if they went back at once.
     */
    private fun show(passage: Passage, isBook: Boolean) {
        val now = System.nanoTime() / 1_000_000
        if (isBook) bookPassages[passage.device] = now
        else if (bookPassages[passage.device]?.let { now - it < AFTER_BOOKS_MS } == true) return
        _passages.tryEmit(passage)
    }

    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val bookChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val _coming = MutableStateFlow<BookDelivery.Progress?>(null)

    /** The book that is on its way to this device. */
    val coming: StateFlow<BookDelivery.Progress?> = _coming.asStateFlow()

    private val _arrivedBooks = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Emits when there are books in the folder that the library doesn't know yet. */
    val arrivedBooks: SharedFlow<Unit> = _arrivedBooks.asSharedFlow()

    /** Try again now, instead of when the pause is over: the network is another one, or a device was found. */
    private val news = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private var isShown = false
    private var running: Job? = null
    private var stopping: Job? = null
    private val carrier = MutableStateFlow<Carrier?>(null)
    private class LiveConnection(val pipe: SealedPipe, val isCaller: Boolean, val openedAtMs: Long) : Closeable by pipe

    private val connections = ConcurrentHashMap<String, LiveConnection>()
    private val found = ConcurrentHashMap<String, String>()

    /** Which version of this device's own file the others have, while they are connected. */
    private val reached = ConcurrentHashMap<String, String>()

    /** Can still be used. */
    @Volatile
    private var offer: Offer? = null

    /** Was used by a device, about which the user is asked. */
    @Volatile
    private var asked: Offer? = null
    private var meeting: Job? = null

    /** The app is on the screen. */
    fun onShown() {
        isShown = true
        stopping?.cancel()
        load { update() }
    }

    /** It isn't any more. What was read just now still has to go out. */
    fun onHidden() {
        isShown = false
        stopping?.cancel()
        stopping = scope.launch {
            delay(STAY_MS)
            mutex.withLock { update() }
        }
    }

    fun setOn(isOn: Boolean) = load {
        keep(it.copy(isOn = isOn))
        update()
        if (isOn) sync.request()
    }

    fun setOnlyNearby(onlyNearby: Boolean) = load {
        keep(it.copy(onlyNearby = onlyNearby))
        halt()
        update()
    }

    fun remove(id: String) = load { memory ->
        files?.forget(id)
        keep(memory.copy(peers = memory.peers.filter { it.id != id }))
        connections.remove(id)?.close()
        sync.removeDevice(id)
    }

    private val ownFile get() = "$ownId.json"

    /** Returns when all devices that are connected have what this one wrote last. */
    internal suspend fun awaitSent() {
        while (connections.isNotEmpty()) {
            val newest = files?.list()?.firstOrNull { it.name == ownFile } ?: return
            if (connections.keys.all { reached[it] == newest.hash }) return
            delay(50)
        }
    }

    /** [DeviceSync] has written something new. */
    fun onStatusWritten() {
        changes.tryEmit(Unit)
    }

    /** [DeviceSync] knows what is in the library. */
    internal fun onLibraryKnown(shelf: BookDelivery.Shelf) {
        if (platform == null || !remember(platform).isOn) return
        val delivery = delivery ?: openDelivery(platform)
        val before = delivery.shelf
        delivery.shelf = shelf
        if (before == null || before.files != shelf.files || !wishesEqual(before.states, shelf.states)) bookChanges.tryEmit(Unit)
    }

    private fun wishesEqual(a: Map<String, BookState>, b: Map<String, BookState>): Boolean {
        if (a === b) return true
        if (a.size != b.size) return false
        for ((key, stateA) in a) {
            val stateB = b[key] ?: return false
            if (stateA === stateB) continue
            if (stateA.removed != stateB.removed || stateA.chosen != stateB.chosen || stateA.deleteFrom != stateB.deleteFrom) return false
        }
        return true
    }

    /** The user has decided anew which books shall go to other devices, or when. */
    fun onBookModeChanged() {
        bookChanges.tryEmit(Unit)
    }

    /** Gets these books from whichever device has them, also those that were removed here. */
    fun fetch(fingerprints: Collection<String>) {
        if (platform == null) return
        scope.launch {
            mutex.withLock { remember(platform) }
            (delivery ?: openDelivery(platform)).fetch(fingerprints)
            bookChanges.tryEmit(Unit)
        }
    }

    /** @return the shared folder together with what came directly. */
    internal fun join(shared: SyncStore?, device: String): SyncStore? {
        if (platform == null || !remember(platform).isOn) return shared
        ownId = device
        val files = files ?: openFiles(platform)
        return files.Store(shared).also { files.store = it }
    }

    // ---- connecting a new device

    /** Shows a code that another device can scan, or its user type. */
    fun offer() = meet {
        val carrier = awaitCarrier() ?: return@meet fail(Failure.NoNetwork)
        // Without a meeting point the code would only work in this network, so it waits a little for one
        withTimeoutOrNull(MEETING_POINT_MS) { while (memory?.onlyNearby != true && carrier.address.meetingPoint == null) delay(100) }
        val code = PairingCode(carrier.address, Pairing.random(PairingCode.SEED_SIZE))
        val offer = Offer(code.secret, System.currentTimeMillis() + CODE_LASTS_MS)
        this@DirectSync.offer = offer
        val letters = ShortCode.random()
        show(Meeting.Showing(code.toString(), letters.letters, offer.until))
        withTimeoutOrNull(CODE_LASTS_MS) {
            launch { handOver(it, letters, code) { this@DirectSync.offer === offer } }
            awaitCancellation()
        }
        if (this@DirectSync.offer === offer) fail(Failure.Expired)
    }

    /** The user says whether the device that has the code is the right one. */
    fun answer(isRight: Boolean) {
        asked?.answer?.complete(isRight)
    }

    /**
     * Waits for a device whose user has typed the letters, and gives it the long code.
     *
     * @param isValid whether that one can still be used.
     */
    private suspend fun handOver(platform: DirectPlatform, letters: ShortCode, code: PairingCode, isValid: () -> Boolean) {
        var place: Carrier? = null
        var nearby: Closeable? = null
        try {
            place = IrohCarrier.open(letters.place, memory?.onlyNearby == true)
            val address = place.address
            address.nearby.firstNotNullOfOrNull { it.substringAfterLast(':').toIntOrNull() }?.let { port -> nearby = platform.lookNearby(address.key, port) { _, _ -> } }
            repeat(MAX_HANDOVER_ATTEMPTS) {
                val pipe = place.accept() ?: return
                try {
                    pipe.use {
                        val sealed = withTimeout(ANSWER_MS) { SealedPipe.open(pipe, letters.secret, FOR_LETTERS, isCaller = false) }
                        if (!isValid()) return
                        sealed.send(code.toString().toByteArray())
                        // The other side closes it when it has the code
                        withTimeoutOrNull(ANSWER_MS) { sealed.receive() }
                    }
                } catch (e: IOException) {
                    log.debug("the letters were asked for: ${e.message?.take(160)}")
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    log.debug("somebody asked for the letters and said nothing")
                }
            }
        } catch (e: IOException) {
            // The code can still be scanned
            log.warn("the code can't be typed: ${e.message}")
        } finally {
            runCatching { nearby?.close() }
            place?.close()
        }
    }

    /** @return the long code from the device that shows these letters, null if there is none. */
    private suspend fun fetch(carrier: Carrier, letters: ShortCode): PairingCode? {
        val key = IrohCarrier.nameOf(letters.place)
        return withTimeoutOrNull(LETTERS_MS) {
            while (true) {
                try {
                    // It is found in the same network, or else by a server of the carrier
                    val pipe = withTimeoutOrNull(LETTERS_ATTEMPT_MS) { carrier.connect(Address(key, null, listOfNotNull(found[key.take(Nearby.KEY_LENGTH)]))) }
                    if (pipe != null) return@withTimeoutOrNull pipe.use {
                        PairingCode.parse(SealedPipe.open(pipe, letters.secret, FOR_LETTERS, isCaller = true).receive().toString(Charsets.UTF_8))
                    }
                } catch (e: IOException) {
                    log.debug("nobody shows these letters yet: ${e.message?.take(160)}")
                }
                // It may only just have been found
                withTimeoutOrNull(1_000) { news.first() }
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }
    }

    /** @param text what was read from the code of another device, or typed. */
    fun ask(text: String) = meet {
        val letters = ShortCode.parse(text)
        val scanned = PairingCode.parse(text)
        if (letters == null && scanned == null) return@meet fail(Failure.NotACode)
        show(Meeting.Asking(null))
        val carrier = awaitCarrier() ?: return@meet fail(Failure.NoNetwork)
        val code = scanned ?: fetch(carrier, letters!!) ?: return@meet fail(Failure.NotReached)
        if (code.address.key == carrier.address.key) return@meet fail(Failure.NotACode)
        try {
            val pipe = carrier.connect(code.address)
            try {
                pipe.write(byteArrayOf(FOR_MEETING))
                val peer = withTimeout(CODE_LASTS_MS) { Pairing.ask(pipe, code, introduction(carrier)) { digits -> show(Meeting.Asking(digits)) } }
                if (peer == null) return@meet fail(Failure.Refused)
                welcome(peer.copy(nearby = code.address.nearby))
            } finally {
                pipe.close()
            }
        } catch (e: IOException) {
            log.warn("the other device can't be asked: ${e.message}")
            fail(if (_state.value.meeting is Meeting.Asking && (_state.value.meeting as Meeting.Asking).digits != null) Failure.Refused else Failure.NotReached)
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            fail(Failure.NotReached)
        }
    }

    /** The page was left. */
    fun endMeeting() {
        meeting?.cancel()
        asked?.answer?.complete(false)
        offer = null
        _state.update { it.copy(meeting = null) }
        scope.launch { mutex.withLock { update() } }
    }

    private fun meet(block: suspend CoroutineScope.(DirectPlatform) -> Unit) {
        if (platform == null) return
        meeting?.cancel()
        offer = null
        show(Meeting.Preparing)
        meeting = scope.launch {
            mutex.withLock {
                remember(platform).let { if (!it.isOn) keep(it.copy(isOn = true)) }
                update()
            }
            block(platform)
        }
    }

    private fun show(meeting: Meeting) = _state.update { it.copy(meeting = meeting) }

    private fun fail(reason: Failure) {
        offer = null
        show(Meeting.Failed(reason))
    }

    private suspend fun introduction(carrier: Carrier): Introduction {
        val address = carrier.address
        val (id, name) = sync.identity()
        return Introduction(id, name, address.key, address.meetingPoint)
    }

    private suspend fun welcome(peer: Peer) {
        files?.unforget(peer.id)
        mutex.withLock {
            val memory = memory ?: return
            keep(memory.copy(peers = memory.peers.filter { it.id != peer.id && it.key != peer.key } + peer))
        }
        connections.remove(peer.id)?.close()
        show(Meeting.Done(peer.name))
        // It is switched on for whoever connects a device
        sync.setEnabled(true)
        news.tryEmit(Unit)
    }

    private suspend fun awaitCarrier(): Carrier? = withTimeoutOrNull(CARRIER_MS) { carrier.first { it != null } }

    // ---- while it is on

    private fun load(block: suspend (Memory) -> Unit) {
        if (platform == null) return
        scope.launch { mutex.withLock { block(remember(platform)) } }
    }

    /** Starts or stops what has to run. */
    private fun update() {
        val memory = memory ?: return
        val platform = platform ?: return
        val shouldRun = memory.isOn && (isShown || stopping?.isActive == true) && (memory.peers.isNotEmpty() || _state.value.meeting != null)
        if (!shouldRun) halt()
        else if (running?.isActive != true) {
            val before = running
            running = scope.launch {
                before?.join()
                live(platform, memory)
            }
        }
    }

    private fun halt() {
        running?.cancel()
    }

    private suspend fun live(platform: DirectPlatform, memory: Memory) {
        var carrier: Carrier? = null
        var nearby: Closeable? = null
        var network: Closeable? = null
        try {
            ownId = sync.identity().first
            carrier = IrohCarrier.open(memory.key!!.hexToByteArray(), memory.onlyNearby)
            this.carrier.value = carrier
            val address = carrier.address
            log.info("on, with ${memory.peers.size} devices")
            address.nearby.firstNotNullOfOrNull { it.substringAfterLast(':').toIntOrNull() }?.let { port ->
                nearby = platform.lookNearby(address.key, port) { key, at -> if (found.put(key, at) != at) news.tryEmit(Unit) }
            }
            network = platform.watchNetwork {
                news.tryEmit(Unit)
                // Books may have been waiting for that
                bookChanges.tryEmit(Unit)
            }
            coroutineScope {
                launch { while (true) { val pipe = carrier.accept() ?: break; launch { receive(platform, carrier, pipe) } } }
                launch { callAll(platform, carrier) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("the direct connection can't be used", e)
        } catch (e: UnsatisfiedLinkError) {
            log.error("there is no iroh for this processor: ${e.message}")
        } finally {
            runCatching { network?.close() }
            runCatching { nearby?.close() }
            this.carrier.value = null
            connections.values.forEach { runCatching { it.close() } }
            connections.clear()
            found.clear()
            carrier?.close()
            _state.update { state -> state.copy(devices = state.devices.map { it.copy(link = Link.Away) }) }
        }
    }

    /** One caller for each device, also for those that are added later. */
    private suspend fun callAll(platform: DirectPlatform, carrier: Carrier) = coroutineScope {
        val callers = HashMap<String, Job>()
        while (true) {
            val peers = memory?.peers.orEmpty()
            for (peer in peers) if (callers[peer.id]?.isActive != true) callers[peer.id] = launch { keepCalling(platform, carrier, peer.id) }
            callers.keys.filter { id -> peers.none { it.id == id } }.forEach { callers.remove(it)?.cancel() }
            withTimeoutOrNull(5_000) { news.first() }
        }
    }

    private suspend fun keepCalling(platform: DirectPlatform, carrier: Carrier, id: String) {
        var pause = 0
        while (true) {
            val peer = memory?.peers?.firstOrNull { it.id == id } ?: return
            // Only one of the two calls at first. Otherwise there would often be two connections
            if (carrier.address.key > peer.key) delay(if (pause == 0) 4_000 else 1_000)
            if (connections[id] == null) {
                // It goes on trying for as long as the app is open, but that is no news
                if (pause == 0) setLink(id, Link.Connecting)
                try {
                    val nearby = listOfNotNull(found[peer.key.take(Nearby.KEY_LENGTH)]) + peer.nearby
                    val pipe = carrier.connect(peer.address.copy(nearby = nearby.distinct(), meetingPoint = peer.meetingPoint.takeIf { memory?.onlyNearby != true }))
                    pause = 0
                    pipe.use {
                        pipe.write(byteArrayOf(FOR_FILES))
                        talk(platform, peer, SealedPipe.open(pipe, peer.secret.hexToByteArray(), PURPOSE, isCaller = true), isCaller = true, carrierKey = carrier.address.key)
                    }
                } catch (e: IOException) {
                    log.debug("${peer.name}: ${e.message?.take(160)}")
                } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                    log.debug("${peer.name} doesn't answer")
                }
                if (connections[id] == null) setLink(id, Link.Away)
            }
            withTimeoutOrNull(PAUSES[pause.coerceAtMost(PAUSES.lastIndex)]) { news.first() }
            pause++
        }
    }

    private suspend fun receive(platform: DirectPlatform, carrier: Carrier, pipe: Pipe) = pipe.use {
        try {
            val purpose = withTimeout(ANSWER_MS) { pipe.read(1) }[0]
            if (purpose == FOR_MEETING) return@use receiveNewDevice(carrier, pipe)
            val peer = memory?.peers?.firstOrNull { it.key == pipe.remoteKey }
            if (purpose != FOR_FILES || peer == null) return@use log.info("a device that isn't known was sent away")
            talk(platform, peer, withTimeout(ANSWER_MS) { SealedPipe.open(pipe, peer.secret.hexToByteArray(), PURPOSE, isCaller = false) }, isCaller = false, carrierKey = carrier.address.key)
        } catch (e: IOException) {
            log.debug("a connection has ended: ${e.message?.take(160)}")
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            log.debug("a connection without a word")
        }
    }

    private suspend fun receiveNewDevice(carrier: Carrier, pipe: Pipe) {
        val offer = offer?.takeIf { System.currentTimeMillis() < it.until && it.attempts.incrementAndGet() <= MAX_HANDOVER_ATTEMPTS } ?: return
        val peer = Pairing.answer(pipe, offer.secret, introduction(carrier)) { device, digits ->
            // Whoever comes this far knows the secret. It is used up now, whatever the answer will be
            if (use(offer)) {
                show(Meeting.Asked(device.name, digits))
                withTimeoutOrNull(CODE_LASTS_MS) { offer.answer.await() } ?: false
            } else false
        }
        if (peer != null) {
            welcome(peer)
            // Closed too early, the other side would not get the answer
            delay(1_000)
        } else if (asked === offer && _state.value.meeting != null) fail(Failure.Refused)
    }

    private fun use(offer: Offer): Boolean = synchronized(this) {
        if (this.offer !== offer) return false
        this.offer = null
        asked = offer
        true
    }

    private suspend fun talk(platform: DirectPlatform, peer: Peer, pipe: SealedPipe, isCaller: Boolean, carrierKey: String) {
        val nowMs = System.nanoTime() / 1_000_000
        val live = LiveConnection(pipe, isCaller, nowMs)
        val existing = connections.putIfAbsent(peer.id, live)
        if (existing != null) {
            val prefersNew = shouldReplaceConnection(existing.isCaller, existing.openedAtMs, isCaller, carrierKey, peer.key, nowMs)
            if (!prefersNew) {
                pipe.close()
                return
            }
            if (!connections.replace(peer.id, existing, live)) {
                pipe.close()
                return
            }
            existing.close()
        }
        try {
            coroutineScope {
                val watch = launch {
                    while (true) {
                        setLink(peer.id, if (pipe.isDirect == false) Link.Relayed else Link.Direct)
                        delay(2_000)
                    }
                }
                val files = files ?: openFiles(platform)
                PeerTalk(
                    pipe, files,
                    onReceived = { received ->
                        log.info("${received.size} files from ${peer.name}")
                        show(Passage(peer.id, isToHere = true), isBook = false)
                        sync.request()
                        // For a third device
                        changes.tryEmit(Unit)
                    },
                    books = delivery ?: openDelivery(platform),
                    onSent = { isBook -> show(Passage(peer.id, isToHere = false), isBook) },
                    onBookReceived = { show(Passage(peer.id, isToHere = true), isBook = true) },
                    onSettled = { met(peer.id) },
                    onOffered = { offered -> offered.firstOrNull { it.name == ownFile }?.let { reached[peer.id] = it.hash } }
                ).run(changes, bookChanges)
                watch.cancel()
            }
        } finally {
            if (connections.remove(peer.id, live)) {
                reached.remove(peer.id)
                setLink(peer.id, Link.Away)
            }
            // Another device may have what was coming from this one
            bookChanges.tryEmit(Unit)
        }
    }

    private suspend fun met(id: String) = mutex.withLock {
        val memory = memory ?: return@withLock
        keep(memory.copy(peers = memory.peers.map { if (it.id == id) it.copy(lastMet = System.currentTimeMillis()) else it }))
    }

    private fun setLink(id: String, link: Link) = _state.update { state ->
        state.copy(devices = state.devices.map { if (it.id == id) it.copy(link = link) else it })
    }

    // ---- what is remembered

    @Synchronized
    private fun openFiles(platform: DirectPlatform): ReceivedFiles =
        ReceivedFiles(File(platform.folder, "received")) { ownId }.also { files = it }

    @Synchronized
    private fun openDelivery(platform: DirectPlatform): BookDelivery = delivery ?: BookDelivery(
        File(platform.folder, "books"),
        platform.storage,
        mode = { platform.bookMode },
        isMetered = { platform.isMetered },
        onArrived = {
            log.info("a book has arrived")
            _arrivedBooks.tryEmit(Unit)
        },
        onProgress = { _coming.value = it },
        log = { log.warn(it) }
    ).also { delivery = it }

    @Synchronized
    private fun remember(platform: DirectPlatform): Memory {
        memory?.let { return it }
        val file = File(platform.folder, "direct.json")
        val loaded = StateFiles.read(file, Memory.serializer(), "direct sync memory")
        hasValidMemoryFile = loaded?.second == true
        val memory = loaded?.first ?: Memory()
        // The key is only made when it is needed
        if (memory.isOn && memory.key == null) keep(memory) else show(memory)
        return this.memory!!
    }

    private fun keep(new: Memory) {
        val complete = if (new.isOn && new.key == null) new.copy(key = IrohCarrier.newKey().toHexString()) else new
        val file = File(checkNotNull(platform).folder, "direct.json")
        StateFiles.write(file, Memory.serializer(), complete, backupPrevious = hasValidMemoryFile)
        hasValidMemoryFile = true
        show(complete)
    }

    private fun show(new: Memory) {
        memory = new
        _state.update { state ->
            val links = state.devices.associate { it.id to it.link }
            state.copy(isOn = new.isOn, onlyNearby = new.onlyNearby, devices = new.peers.map { Device(it.id, it.name, links[it.id] ?: Link.Away, it.lastMet) })
        }
    }

    internal companion object {
        val log = SRLog.create("directsync")
        const val TIE_BREAK_MS = 5_000L

        /**
         * Only tie-break when the existing connection was opened in the opposite direction within [TIE_BREAK_MS].
         * Otherwise the new connection wins so a reconnecting device is never blocked by a dead pipe.
         */
        internal fun shouldReplaceConnection(
            existingIsCaller: Boolean, existingOpenedAtMs: Long,
            newIsCaller: Boolean, carrierKey: String, peerKey: String, nowMs: Long
        ): Boolean {
            if (existingIsCaller == newIsCaller || nowMs - existingOpenedAtMs >= TIE_BREAK_MS) return true
            return (newIsCaller && carrierKey < peerKey) || (!newIsCaller && carrierKey > peerKey)
        }
        const val PURPOSE = "sync/1"
        const val FOR_LETTERS = "letters/1"

        // The first byte of a connection says what it is for
        const val FOR_MEETING: Byte = 'M'.code.toByte()
        const val FOR_FILES: Byte = 'F'.code.toByte()
        const val CODE_LASTS_MS = 10 * 60_000L
        const val MAX_HANDOVER_ATTEMPTS = 200
        const val LETTERS_MS = 45_000L
        const val LETTERS_ATTEMPT_MS = 10_000L
        const val STAY_MS = 3 * 60_000L
        const val AFTER_BOOKS_MS = 15_000L
        const val ANSWER_MS = 15_000L
        const val CARRIER_MS = 15_000L
        const val MEETING_POINT_MS = 6_000L
        val PAUSES = longArrayOf(3_000, 8_000, 20_000, 60_000)
    }
}
