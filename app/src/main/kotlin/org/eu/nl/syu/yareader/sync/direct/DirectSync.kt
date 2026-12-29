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

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
import org.eu.nl.syu.yareader.sync.BookMode
import org.eu.nl.syu.yareader.sync.BookState
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.sync.SyncJson
import org.eu.nl.syu.yareader.sync.SyncStore
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Exchanges the status files and the books with the user's other devices, without another app in between. It only carries
 * them; what they mean is the business of [DeviceSync].
 *
 * It is active while the app is open, and for a short while after that.
 */
object DirectSync {
    enum class Link { Away, Connecting, Direct, Relayed }

    data class Device(val id: String, val name: String, val link: Link, val lastMet: Long)

    /** What the page for connecting a new device shows. */
    sealed interface Meeting {
        data object Preparing : Meeting

        /** This device shows the code. */
        data class Showing(val code: String, val until: Long) : Meeting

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
        var attempts = 0
        val answer = CompletableDeferred<Boolean>()
    }

    /** iroh needs Android 7, and what is used here Android 8. */
    val isPossible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O

    private val log = SRLog.create("directsync")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var memory: Memory? = null
    private lateinit var app: Context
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
    private val connections = ConcurrentHashMap<String, Closeable>()
    private val found = ConcurrentHashMap<String, String>()

    /** Can still be used. */
    @Volatile
    private var offer: Offer? = null

    /** Was used by a device, about which the user is asked. */
    @Volatile
    private var asked: Offer? = null
    private var meeting: Job? = null

    /** The app is on the screen. */
    fun onShown(context: Context) {
        isShown = true
        stopping?.cancel()
        load(context) { update() }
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

    fun setOn(context: Context, isOn: Boolean) = load(context) {
        keep(it.copy(isOn = isOn))
        update()
        if (isOn) DeviceSync.request(app)
    }

    fun setOnlyNearby(context: Context, onlyNearby: Boolean) = load(context) {
        keep(it.copy(onlyNearby = onlyNearby))
        halt()
        update()
    }

    fun remove(context: Context, id: String) = load(context) { memory ->
        files?.forget(id)
        keep(memory.copy(peers = memory.peers.filter { it.id != id }))
        connections.remove(id)?.close()
        DeviceSync.removeDevice(app, id)
    }

    /** [DeviceSync] has written something new. */
    fun onStatusWritten() {
        changes.tryEmit(Unit)
    }

    /** [DeviceSync] knows what is in the library. */
    internal fun onLibraryKnown(context: Context, shelf: BookDelivery.Shelf) {
        if (!isPossible || !remember(context).isOn) return
        val delivery = delivery ?: openDelivery(context)
        val before = delivery.shelf
        delivery.shelf = shelf
        if (before == null || before.files != shelf.files || before.states.mapValues { it.value.wishes() } != shelf.states.mapValues { it.value.wishes() }) bookChanges.tryEmit(Unit)
    }

    private fun BookState.wishes() = Triple(removed, chosen, deleteFrom)

    /** The user has decided anew which books shall go to other devices, or when. */
    fun onBookModeChanged() {
        bookChanges.tryEmit(Unit)
    }

    /** Gets these books from whichever device has them, also those that were removed here. */
    fun fetch(context: Context, fingerprints: Collection<String>) {
        val app = context.applicationContext
        scope.launch {
            mutex.withLock { remember(app) }
            (delivery ?: openDelivery(app)).fetch(fingerprints)
            bookChanges.tryEmit(Unit)
        }
    }

    /** @return the shared folder together with what came directly. */
    internal fun join(context: Context, shared: SyncStore?, device: String): SyncStore? {
        if (!isPossible || !remember(context).isOn) return shared
        ownId = device
        val files = files ?: openFiles(context)
        return files.Store(shared).also { files.store = it }
    }

    // ---- connecting a new device

    /** Shows a code that another device can scan. */
    fun offer(context: Context) = meet(context) {
        val carrier = awaitCarrier() ?: return@meet fail(Failure.NoNetwork)
        // Without a meeting point the code would only work in this network, so it waits a little for one
        withTimeoutOrNull(MEETING_POINT_MS) { while (!it.onlyNearby && carrier.address.meetingPoint == null) delay(100) }
        val code = PairingCode(carrier.address, Pairing.random(PairingCode.SEED_SIZE))
        val offer = Offer(code.secret, System.currentTimeMillis() + CODE_LASTS_MS)
        this.offer = offer
        show(Meeting.Showing(code.toString(), offer.until))
        delay(CODE_LASTS_MS)
        if (this.offer === offer) fail(Failure.Expired)
    }

    /** The user says whether the device that has the code is the right one. */
    fun answer(isRight: Boolean) {
        asked?.answer?.complete(isRight)
    }

    /** @param text what was read from the code of another device. */
    fun ask(context: Context, text: String) = meet(context) {
        val code = PairingCode.parse(text) ?: return@meet fail(Failure.NotACode)
        show(Meeting.Asking(null))
        val carrier = awaitCarrier() ?: return@meet fail(Failure.NoNetwork)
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

    private fun meet(context: Context, block: suspend (Memory) -> Unit) {
        meeting?.cancel()
        offer = null
        show(Meeting.Preparing)
        meeting = scope.launch {
            val memory = mutex.withLock {
                remember(context.applicationContext).let { if (!it.isOn) keep(it.copy(isOn = true)) }
                update()
                this@DirectSync.memory!!
            }
            block(memory)
        }
    }

    private fun show(meeting: Meeting) = _state.update { it.copy(meeting = meeting) }

    private fun fail(reason: Failure) {
        offer = null
        show(Meeting.Failed(reason))
    }

    private suspend fun introduction(carrier: Carrier): Introduction {
        val address = carrier.address
        val (id, name) = DeviceSync.identity(app)
        return Introduction(id, name, address.key, address.meetingPoint)
    }

    private suspend fun welcome(peer: Peer) {
        mutex.withLock {
            val memory = remember(app)
            keep(memory.copy(peers = memory.peers.filter { it.id != peer.id && it.key != peer.key } + peer))
        }
        connections.remove(peer.id)?.close()
        show(Meeting.Done(peer.name))
        // It is switched on for whoever connects a device
        DeviceSync.setEnabled(app, true)
        news.tryEmit(Unit)
    }

    private suspend fun awaitCarrier(): Carrier? = withTimeoutOrNull(CARRIER_MS) { carrier.first { it != null } }

    // ---- while it is on

    private fun load(context: Context, block: suspend (Memory) -> Unit) {
        if (!isPossible) return
        val app = context.applicationContext
        scope.launch { mutex.withLock { block(remember(app)) } }
    }

    /** Starts or stops what has to run. */
    private fun update() {
        val memory = memory ?: return
        val shouldRun = memory.isOn && (isShown || stopping?.isActive == true) && (memory.peers.isNotEmpty() || _state.value.meeting != null)
        if (!shouldRun) halt()
        else if (running?.isActive != true) {
            val before = running
            running = scope.launch {
                before?.join()
                live(memory)
            }
        }
    }

    private fun halt() {
        running?.cancel()
    }

    private suspend fun live(memory: Memory) {
        var carrier: Carrier? = null
        var nearby: Nearby? = null
        val networks = app.getSystemService(ConnectivityManager::class.java)
        val watcher = object : ConnectivityManager.NetworkCallback() {
            private var isFree: Boolean? = null

            override fun onAvailable(network: Network) {
                news.tryEmit(Unit)
                bookChanges.tryEmit(Unit)
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                // Books may have been waiting for that
                val isFreeNow = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                if (isFreeNow != isFree) bookChanges.tryEmit(Unit)
                isFree = isFreeNow
            }
        }
        try {
            ownId = DeviceSync.identity(app).first
            carrier = IrohCarrier.open(memory.key!!.hexToByteArray(), memory.onlyNearby)
            this.carrier.value = carrier
            val address = carrier.address
            log.info("on, with ${memory.peers.size} devices")
            address.nearby.firstNotNullOfOrNull { it.substringAfterLast(':').toIntOrNull() }?.let { port ->
                nearby = Nearby(app, address.key, port) { key, at -> if (found.put(key, at) != at) news.tryEmit(Unit) }
            }
            networks.registerDefaultNetworkCallback(watcher)
            coroutineScope {
                launch { while (true) { val pipe = carrier.accept() ?: break; launch { receive(carrier, pipe) } } }
                launch { callAll(carrier) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            log.error("the direct connection can't be used", e)
        } catch (e: UnsatisfiedLinkError) {
            log.error("there is no iroh for this processor: ${e.message}")
        } finally {
            runCatching { networks.unregisterNetworkCallback(watcher) }
            nearby?.close()
            this.carrier.value = null
            connections.values.forEach { runCatching { it.close() } }
            connections.clear()
            found.clear()
            carrier?.close()
            _state.update { state -> state.copy(devices = state.devices.map { it.copy(link = Link.Away) }) }
        }
    }

    /** One caller for each device, also for those that are added later. */
    private suspend fun callAll(carrier: Carrier) = coroutineScope {
        val callers = HashMap<String, Job>()
        while (true) {
            val peers = memory?.peers.orEmpty()
            for (peer in peers) if (callers[peer.id]?.isActive != true) callers[peer.id] = launch { keepCalling(carrier, peer.id) }
            callers.keys.filter { id -> peers.none { it.id == id } }.forEach { callers.remove(it)?.cancel() }
            withTimeoutOrNull(5_000) { news.first() }
        }
    }

    private suspend fun keepCalling(carrier: Carrier, id: String) {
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
                        talk(peer, SealedPipe.open(pipe, peer.secret.hexToByteArray(), PURPOSE, isCaller = true))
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

    private suspend fun receive(carrier: Carrier, pipe: Pipe) = pipe.use {
        try {
            val purpose = withTimeout(ANSWER_MS) { pipe.read(1) }[0]
            if (purpose == FOR_MEETING) return@use receiveNewDevice(carrier, pipe)
            val peer = memory?.peers?.firstOrNull { it.key == pipe.remoteKey }
            if (purpose != FOR_FILES || peer == null) return@use log.info("a device that isn't known was sent away")
            talk(peer, withTimeout(ANSWER_MS) { SealedPipe.open(pipe, peer.secret.hexToByteArray(), PURPOSE, isCaller = false) })
        } catch (e: IOException) {
            log.debug("a connection has ended: ${e.message?.take(160)}")
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            log.debug("a connection without a word")
        }
    }

    private suspend fun receiveNewDevice(carrier: Carrier, pipe: Pipe) {
        val offer = offer?.takeIf { System.currentTimeMillis() < it.until && it.attempts++ < MAX_ATTEMPTS } ?: return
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

    private suspend fun talk(peer: Peer, pipe: SealedPipe) {
        connections.put(peer.id, pipe)?.close()
        try {
            coroutineScope {
                val watch = launch {
                    while (true) {
                        setLink(peer.id, if (pipe.isDirect == false) Link.Relayed else Link.Direct)
                        delay(2_000)
                    }
                }
                val files = files ?: openFiles(app)
                PeerTalk(
                    pipe, files,
                    onReceived = { received ->
                        log.info("${received.size} files from ${peer.name}")
                        _passages.tryEmit(Passage(peer.id, isToHere = true))
                        DeviceSync.request(app)
                        // For a third device
                        changes.tryEmit(Unit)
                    },
                    books = delivery ?: openDelivery(app),
                    onSent = { _passages.tryEmit(Passage(peer.id, isToHere = false)) },
                    onSettled = { met(peer.id) }
                ).run(changes, bookChanges)
                watch.cancel()
            }
        } finally {
            if (connections.remove(peer.id, pipe)) setLink(peer.id, Link.Away)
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
    private fun openFiles(context: Context): ReceivedFiles =
        ReceivedFiles(File(folder(context), "received")) { ownId }.also { files = it }

    @Synchronized
    private fun openDelivery(context: Context): BookDelivery = delivery ?: BookDelivery(
        File(folder(context), "books"),
        store = { files?.store },
        mode = { BookMode.current(context) },
        isMetered = { context.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered },
        onArrived = {
            log.info("a book has arrived")
            _arrivedBooks.tryEmit(Unit)
        },
        onProgress = { _coming.value = it },
        log = { log.warn(it) }
    ).also { delivery = it }

    private fun folder(context: Context) = File(context.noBackupFilesDir, "devicesync").apply { mkdirs() }

    @Synchronized
    private fun remember(context: Context): Memory {
        app = context
        memory?.let { return it }
        val file = File(folder(context), "direct.json")
        val stored = try {
            if (file.exists()) SyncJson.decodeFromString(Memory.serializer(), file.readText()) else null
        } catch (e: Exception) {
            log.error("cannot read which devices are connected", e)
            null
        }
        val memory = stored ?: Memory()
        // The key is only made when it is needed
        if (memory.isOn && memory.key == null) keep(memory) else show(memory)
        return this.memory!!
    }

    private fun keep(new: Memory) {
        val complete = if (new.isOn && new.key == null) new.copy(key = IrohCarrier.newKey().toHexString()) else new
        val file = File(folder(app), "direct.json")
        val part = File(file.path + ".tmp")
        part.outputStream().use {
            it.write(SyncJson.encodeToString(Memory.serializer(), complete).toByteArray())
            it.fd.sync()
        }
        if (!part.renameTo(file)) throw IOException("cannot replace $file")
        show(complete)
    }

    private fun show(new: Memory) {
        memory = new
        _state.update { state ->
            val links = state.devices.associate { it.id to it.link }
            state.copy(isOn = new.isOn, onlyNearby = new.onlyNearby, devices = new.peers.map { Device(it.id, it.name, links[it.id] ?: Link.Away, it.lastMet) })
        }
    }

    private const val PURPOSE = "sync/1"

    // The first byte of a connection says what it is for
    private const val FOR_MEETING: Byte = 'M'.code.toByte()
    private const val FOR_FILES: Byte = 'F'.code.toByte()
    private const val CODE_LASTS_MS = 10 * 60_000L
    private const val MAX_ATTEMPTS = 20
    private const val STAY_MS = 3 * 60_000L
    private const val ANSWER_MS = 15_000L
    private const val CARRIER_MS = 15_000L
    private const val MEETING_POINT_MS = 6_000L
    private val PAUSES = longArrayOf(3_000, 8_000, 20_000, 60_000)
}
