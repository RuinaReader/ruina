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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.net.StandardProtocolFamily
import java.net.UnixDomainSocketAddress
import java.nio.channels.Channels
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.PosixFilePermissions
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * The right to use the app's folders. Two instances at once would lose data: each keeps the names of authors in
 * memory, so books of the other one would end up without an author.
 *
 * The system gives the lock back when the program ends, however it ends. A lock file that is still there says nothing.
 */
class SingleInstance private constructor(
    private val lock: FileLock,
    private val server: ServerSocketChannel?,
    private val socket: Path?
) : AutoCloseable {

    private val waiting = ArrayList<List<File>>()
    private var handler: ((List<File>) -> Unit)? = null
    private var isListening = server != null

    /** False if other starts of the app can't reach this one. They end all the same. */
    val isReachable: Boolean get() = server != null

    init {
        if (server != null) thread(name = "single-instance", isDaemon = true) { accept(server) }
    }

    /**
     * [handler] gets the files that later starts of the app were given, on a thread of its own; none means that the
     * user only wants to see the window. It also gets those that came before this call. It has to return at once: the
     * other start waits for it.
     */
    fun onOpen(handler: (List<File>) -> Unit) = synchronized(waiting) {
        this.handler = handler
        waiting.forEach(handler)
        waiting.clear()
    }

    /** For the beginning of the end: a start of the app from now on waits for the lock instead. */
    fun stopListening() {
        synchronized(waiting) { isListening = false }
        try {
            server?.close()
            socket?.let(Files::deleteIfExists)
        } catch (_: IOException) {
            // The next start removes it
        }
    }

    /** Last, when nothing uses the app's folders any more. */
    override fun close() {
        stopListening()
        lock.channel().use { lock.release() }
    }

    private fun accept(server: ServerSocketChannel) {
        while (true) {
            val connection = try {
                server.accept()
            } catch (_: IOException) {
                return
            }
            // One that says nothing must not keep out the others
            Thread.ofVirtual().start {
                try {
                    connection.use(::answer)
                } catch (_: IOException) {
                    // It has ended, or isn't one of ours
                }
            }
        }
    }

    private fun answer(connection: SocketChannel) {
        val input = DataInputStream(Channels.newInputStream(connection).buffered())
        if (input.readInt() != MESSAGE) return
        val count = input.readInt()
        if (count !in 0..MAX_FILES) return
        val files = List(count) { File(input.readUTF()) }
        synchronized(waiting) {
            if (!isListening) return
            handler?.invoke(files) ?: waiting.add(files)
        }
        Channels.newOutputStream(connection).write(ACCEPTED)
    }

    sealed interface Result {
        /** This is the only instance. Keep [instance] until the end. */
        class Started(val instance: SingleInstance) : Result

        /** The files are in the other instance now: end the program. */
        data object HandedOver : Result

        /** Another instance has the lock, but doesn't answer: tell the user and end the program. */
        data object NotAnswering : Result
    }

    companion object {
        private const val MESSAGE = 0x52754931 // RuI1
        private const val ACCEPTED = 1
        private const val MAX_FILES = 10_000

        // Linux allows 107 bytes
        private const val MAX_SOCKET_PATH = 100
        private val ANSWER_LIMIT = 5.seconds
        private val ONLY_OWNER = PosixFilePermissions.fromString("rwx------")

        /** Before everything else that touches the app's folders. */
        @Throws(IOException::class)
        fun start(folders: XdgFolders, files: List<File>): Result = start(folders.state, folders.runtime, files)

        /**
         * @param patience how long to wait for an instance that is just starting or ending. Ending can take ten
         * seconds, because the sync may finish
         * @throws IOException if there can't be a lock. The app must not start then
         */
        @Throws(IOException::class)
        internal fun start(state: File, runtime: File?, files: List<File>, patience: Duration = 15.seconds): Result {
            val folder = File(state, "instance")
            createPrivateFolder(folder)
            val sockets = socketPath(folder, runtime)
            val end = TimeSource.Monotonic.markNow() + patience
            while (true) {
                tryLock(File(folder, "lock"))?.let { lock ->
                    val server = sockets?.let(::listen)
                    return Result.Started(SingleInstance(lock, server, sockets.takeIf { server != null }))
                }
                if (sockets != null) handOver(sockets, files)?.let { return it }
                if (end.hasPassedNow()) return Result.NotAnswering
                Thread.sleep(100)
            }
        }

        /** Beside the lock, or in the system's folder for sockets if that path is too long. */
        private fun socketPath(folder: File, runtime: File?): Path? {
            val name = MessageDigest.getInstance("SHA-256").digest(folder.canonicalPath.toByteArray()).toHexString().take(16)
            return listOfNotNull(File(folder, "socket"), runtime?.let { File(it, "$name.socket") })
                .firstOrNull { it.absolutePath.toByteArray().size <= MAX_SOCKET_PATH }?.absoluteFile?.toPath()
        }

        private fun tryLock(file: File): FileLock? {
            // Never open this file elsewhere: closing it once would give back the lock of the whole program
            val channel = FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val lock = try {
                channel.tryLock()
            } catch (_: OverlappingFileLockException) {
                null // This program has it, which happens only in tests
            } catch (e: IOException) {
                channel.close()
                throw e
            }
            if (lock == null) channel.close()
            return lock
        }

        /** Null if other starts can't be heard. That is no reason not to start. */
        private fun listen(socket: Path): ServerSocketChannel? {
            var server: ServerSocketChannel? = null
            return try {
                val folder = socket.parent
                createPrivateFolder(folder.toFile())
                // Whoever can write to the socket can make the app open files. The folder keeps out everybody else
                Files.setPosixFilePermissions(folder, ONLY_OWNER)
                if (Files.getPosixFilePermissions(folder) != ONLY_OWNER) return null
                // Only the instance with the lock gets here, so this is left over from one that has crashed
                Files.deleteIfExists(socket)
                server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
                server.bind(UnixDomainSocketAddress.of(socket))
                Files.setPosixFilePermissions(socket, setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE))
                server
            } catch (_: IOException) {
                server?.close()
                null
            } catch (_: UnsupportedOperationException) {
                server?.close()
                null
            }
        }

        /** Null if nobody listens now. The other instance may be starting or ending, so it is worth another try. */
        private fun handOver(socket: Path, files: List<File>): Result? {
            val channel = try {
                SocketChannel.open(StandardProtocolFamily.UNIX)
            } catch (_: IOException) {
                return null
            }
            return channel.use {
                val answer = CompletableFuture<Boolean>()
                thread(isDaemon = true) {
                    try {
                        answer.complete(send(channel, socket, files))
                    } catch (e: IOException) {
                        answer.completeExceptionally(e)
                    }
                }
                try {
                    if (answer.get(ANSWER_LIMIT.inWholeMilliseconds, TimeUnit.MILLISECONDS)) Result.HandedOver else null
                } catch (_: TimeoutException) {
                    // It has the message. Sent again, it would open the files twice
                    Result.NotAnswering
                } catch (_: ExecutionException) {
                    null
                }
            }
        }

        private fun send(channel: SocketChannel, socket: Path, files: List<File>): Boolean {
            channel.connect(UnixDomainSocketAddress.of(socket))
            val output = DataOutputStream(Channels.newOutputStream(channel).buffered())
            output.writeInt(MESSAGE)
            output.writeInt(files.size)
            // The other instance was started in another folder
            files.forEach { output.writeUTF(it.absolutePath) }
            output.flush()
            return Channels.newInputStream(channel).read() == ACCEPTED
        }
    }
}
