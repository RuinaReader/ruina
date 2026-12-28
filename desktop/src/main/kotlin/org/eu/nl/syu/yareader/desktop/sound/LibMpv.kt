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

package org.eu.nl.syu.yareader.desktop.sound

import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.SymbolLookup
import java.lang.foreign.ValueLayout.ADDRESS
import java.lang.foreign.ValueLayout.JAVA_DOUBLE
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.foreign.ValueLayout.JAVA_LONG
import java.lang.invoke.MethodHandle

/**
 * The few functions of libmpv that the app needs, from the library that the system has.
 * It isn't linked, so the app starts without it.
 */
internal class LibMpv private constructor(private val library: SymbolLookup) {
    private val create = function("mpv_create", FunctionDescriptor.of(ADDRESS))
    private val setLocale = LINKER.downcallHandle(
        LINKER.defaultLookup().find("setlocale").orElseThrow(), FunctionDescriptor.of(ADDRESS, JAVA_INT, ADDRESS)
    )
    val initialize = function("mpv_initialize", FunctionDescriptor.of(JAVA_INT, ADDRESS))
    val destroy = function("mpv_terminate_destroy", FunctionDescriptor.ofVoid(ADDRESS))
    val setOption = function("mpv_set_option_string", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS))
    val command = function("mpv_command", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS))
    val getString = function("mpv_get_property_string", FunctionDescriptor.of(ADDRESS, ADDRESS, ADDRESS))
    val getProperty = function("mpv_get_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS))
    val setProperty = function("mpv_set_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_INT, ADDRESS))
    val observe = function("mpv_observe_property", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, ADDRESS, JAVA_INT))
    val waitEvent = function("mpv_wait_event", FunctionDescriptor.of(ADDRESS, ADDRESS, JAVA_DOUBLE))
    val wakeUp = function("mpv_wakeup", FunctionDescriptor.ofVoid(ADDRESS))
    val free = function("mpv_free", FunctionDescriptor.ofVoid(ADDRESS))

    private fun function(name: String, type: FunctionDescriptor): MethodHandle =
        LINKER.downcallHandle(library.find(name).orElseThrow { UnsatisfiedLinkError(name) }, type)

    /**
     * A new player with the fixed options and [extra] ones, or null if libmpv refuses.
     *
     * @param extra may be refused by older versions, which then keep their default.
     */
    fun open(extra: List<Pair<String, String>>): MpvPlayer? {
        // Everything that must hold for each player is set here, so nobody can forget it
        val context = synchronized(LINKER) {
            Arena.ofConfined().use { arena ->
                // Java takes over the language of the system, and with it libmpv creates nothing unless numbers are
                // written as in C. Every time: GTK, which some dialogs start, sets it back
                setLocale.invoke(LC_NUMERIC, arena.allocateFrom("C")) as MemorySegment
            }
            create.invoke() as MemorySegment
        }
        if (context == MemorySegment.NULL) return null
        val player = MpvPlayer(this, context)
        val isRefused = REQUIRED_OPTIONS.any { (name, value) -> player.setOption(name, value) < 0 }
        for ((name, value) in NEWER_OPTIONS + extra) player.setOption(name, value)
        if (isRefused || player.initialize() < 0) {
            player.destroy()
            return null
        }
        return player
    }

    companion object {
        private val LINKER: Linker = Linker.nativeLinker()
        private const val LC_NUMERIC = 1
        private var loaded: LibMpv? = null

        /** Null if there is no usable libmpv. Asks again each time then, because it may be installed meanwhile. */
        @Synchronized
        fun load(): LibMpv? = loaded ?: load("libmpv.so.2", "libmpv.so.1").also { loaded = it }

        fun load(vararg names: String): LibMpv? = names.firstNotNullOfOrNull { name ->
            try {
                LibMpv(SymbolLookup.libraryLookup(name, Arena.global()))
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: UnsatisfiedLinkError) {
                null
            }
        }

        /** Without these libmpv does things that the app must not do, so a version that refuses one isn't used. */
        private val REQUIRED_OPTIONS = listOf(
            // Settings and scripts of the user's own mpv
            "config" to "no",
            "load-scripts" to "no",
            // Otherwise a playlist that is named .mp3 opens other files, and connections to the network
            "access-references" to "no",
            "ytdl" to "no",
            // No window, also not for the cover, and nothing that listens to keys or the terminal
            "vid" to "no",
            "audio-display" to "no",
            "sid" to "no",
            "force-window" to "no",
            "osc" to "no",
            "input-default-bindings" to "no",
            "input-vo-keyboard" to "no",
            "terminal" to "no",
            // It waits for the next file, and seeks to the exact place
            "idle" to "yes",
            "keep-open" to "no",
            "hr-seek" to "yes",
            "audio-pitch-correction" to "yes",
        )

        /** The same, but not every version knows them. */
        private val NEWER_OPTIONS = listOf(
            // Otherwise it connects to the screen to watch the clipboard
            "clipboard-backends" to "",
            "resume-playback" to "no",
            "cover-art-auto" to "no",
            "audio-file-auto" to "no",
            "sub-auto" to "no",
            "load-console" to "no",
            "load-stats-overlay" to "no",
            "load-auto-profiles" to "no",
            "load-select" to "no",
            "load-commands" to "no",
            "load-context-menu" to "no",
            "load-positioning" to "no",
        )
    }
}

internal sealed interface MpvEvent {
    data object None : MpvEvent
    data object Other : MpvEvent
    data object Shutdown : MpvEvent
    data class Started(val entry: Long) : MpvEvent
    data object Loaded : MpvEvent

    /** Playing goes on, or would if it weren't paused, after opening or seeking. */
    data object Ready : MpvEvent
    data class Ended(val entry: Long, val reason: Int, val error: Int) : MpvEvent {
        companion object {
            const val END_OF_FILE = 0
            const val STOPPED = 2
        }
    }

    /** [value] is null while the property has none. */
    data class Changed(val name: String, val value: Double?) : MpvEvent
}

/**
 * One player of libmpv. Numbers are passed as numbers, never as text, because another part of the program can change how
 * text is read.
 *
 * Only for one thread, except for [wakeUp]. After [destroy] nothing may be called any more.
 */
internal class MpvPlayer(private val lib: LibMpv, private val context: MemorySegment) {
    fun initialize(): Int = lib.initialize.invoke(context) as Int

    fun destroy() {
        lib.destroy.invoke(context)
    }

    fun setOption(name: String, value: String): Int = Arena.ofConfined().use {
        lib.setOption.invoke(context, it.allocateFrom(name), it.allocateFrom(value)) as Int
    }

    fun command(vararg words: String): Int = Arena.ofConfined().use { arena ->
        val array = arena.allocate(ADDRESS, words.size + 1L)
        words.forEachIndexed { i, word -> array.setAtIndex(ADDRESS, i.toLong(), arena.allocateFrom(word)) }
        array.setAtIndex(ADDRESS, words.size.toLong(), MemorySegment.NULL)
        lib.command.invoke(context, array) as Int
    }

    fun set(name: String, value: Double): Int = Arena.ofConfined().use {
        lib.setProperty.invoke(context, it.allocateFrom(name), FORMAT_DOUBLE, it.allocateFrom(JAVA_DOUBLE, value)) as Int
    }

    fun set(name: String, value: Boolean): Int = Arena.ofConfined().use {
        lib.setProperty.invoke(context, it.allocateFrom(name), FORMAT_FLAG, it.allocateFrom(JAVA_INT, if (value) 1 else 0)) as Int
    }

    fun string(name: String): String? = Arena.ofConfined().use {
        val text = lib.getString.invoke(context, it.allocateFrom(name)) as MemorySegment
        if (text == MemorySegment.NULL) return null
        try {
            text(text)
        } finally {
            lib.free.invoke(text)
        }
    }

    fun double(name: String): Double? = Arena.ofConfined().use {
        val out = it.allocate(JAVA_DOUBLE)
        val result = lib.getProperty.invoke(context, it.allocateFrom(name), FORMAT_DOUBLE, out) as Int
        if (result < 0) null else out.get(JAVA_DOUBLE, 0)
    }

    fun long(name: String): Long? = Arena.ofConfined().use {
        val out = it.allocate(JAVA_LONG)
        val result = lib.getProperty.invoke(context, it.allocateFrom(name), FORMAT_INT64, out) as Int
        if (result < 0) null else out.get(JAVA_LONG, 0)
    }

    fun flag(name: String): Boolean = Arena.ofConfined().use {
        val out = it.allocate(JAVA_INT)
        val result = lib.getProperty.invoke(context, it.allocateFrom(name), FORMAT_FLAG, out) as Int
        result >= 0 && out.get(JAVA_INT, 0) != 0
    }

    /** Reports a number each time it changes, as [MpvEvent.Changed]. */
    fun observe(name: String) {
        Arena.ofConfined().use { lib.observe.invoke(context, 0L, it.allocateFrom(name), FORMAT_DOUBLE) as Int }
    }

    /** Ends a [waitEvent] that is waiting, or the next one. */
    fun wakeUp() {
        lib.wakeUp.invoke(context)
    }

    fun waitEvent(seconds: Double): MpvEvent {
        // struct mpv_event { int event_id; int error; uint64_t reply_userdata; void *data; }
        val event = (lib.waitEvent.invoke(context, seconds) as MemorySegment).reinterpret(24)
        val data = event.get(ADDRESS, 16)
        return when (event.get(JAVA_INT, 0)) {
            0 -> MpvEvent.None
            1 -> MpvEvent.Shutdown
            // { int64_t playlist_entry_id; }
            6 -> MpvEvent.Started(data.reinterpret(8).get(JAVA_LONG, 0))
            // { int reason; int error; int64_t playlist_entry_id; … }
            7 -> data.reinterpret(16).let { MpvEvent.Ended(it.get(JAVA_LONG, 8), it.get(JAVA_INT, 0), it.get(JAVA_INT, 4)) }
            8 -> MpvEvent.Loaded
            21 -> MpvEvent.Ready
            // { const char *name; int format; void *data; }
            22 -> data.reinterpret(24).let {
                val value = if (it.get(JAVA_INT, 8) == FORMAT_DOUBLE) it.get(ADDRESS, 16).reinterpret(8).get(JAVA_DOUBLE, 0) else null
                MpvEvent.Changed(text(it.get(ADDRESS, 0)), value)
            }
            else -> MpvEvent.Other
        }
    }

    private fun text(address: MemorySegment): String = address.reinterpret(Long.MAX_VALUE).getString(0)

    companion object {
        private const val FORMAT_FLAG = 3
        private const val FORMAT_INT64 = 4
        private const val FORMAT_DOUBLE = 5

        const val ERROR_NO_DEVICE = -14
        const val ERROR_NOTHING_TO_PLAY = -16
        const val ERROR_UNKNOWN_FORMAT = -17
    }
}
