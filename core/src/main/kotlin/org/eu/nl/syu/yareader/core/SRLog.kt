/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.core

import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where the lines of the log go besides a file: the system's log on Android. [priority] is one of those of [SRLog]. */
fun interface LogOutput {
    fun write(priority: Int, tag: String, message: String)
}

class SRLog private constructor(tag: String) {
    private var mTag: String = tag

    fun debug(msg: String) {
        println(DEBUG, mTag, msg)
    }

    fun debug(msg: String?, tr: Throwable?) {
        println(DEBUG, mTag, "$msg\n$tr")
    }

    fun error(msg: String) {
        println(ERROR, mTag, msg)
    }

    fun error(msg: String?, tr: Throwable?) {
        println(ERROR, mTag, "$msg\n$tr")
    }

    fun info(msg: String) {
        println(INFO, mTag, msg)
    }

    fun info(msg: String?, tr: Throwable?) {
        println(INFO, mTag, "$msg\n$tr")
    }

    fun verbose(msg: String) {
        println(VERBOSE, mTag, msg)
    }

    fun verbose(msg: String?, tr: Throwable?) {
        println(VERBOSE, mTag, "$msg\n$tr")
    }

    fun warn(msg: String) {
        println(WARN, mTag, msg)
    }

    fun warn(msg: String?, tr: Throwable?) {
        println(WARN, mTag, "$msg\n$tr")
    }

    companion object {
        // The same numbers as in android.util.Log
        const val VERBOSE = 2
        const val DEBUG = 3
        const val INFO = 4
        const val WARN = 5
        const val ERROR = 6
        const val ASSERT = 7

        /** Set by the platform at the start of the app. */
        @Volatile
        var output = LogOutput { priority, tag, message -> System.err.println(formatLine(priority, tag, message)) }

        @Volatile
        private var minimumPriority = VERBOSE
        private val fileSinkLock = Any()
        private var fileSink: BufferedWriter? = null

        fun setMinimumPriority(priority: Int) {
            minimumPriority = priority
        }

        fun setFileSink(outputStream: OutputStream?) {
            synchronized(fileSinkLock) {
                fileSink?.runCatching {
                    flush()
                    close()
                }
                fileSink = outputStream?.let {
                    BufferedWriter(OutputStreamWriter(it, Charsets.UTF_8))
                }
            }
        }

        private fun println(priority: Int, tag: String, msg: String) {
            if (priority < minimumPriority) return
            writeToFile(priority, tag, msg)
            output.write(priority, tag, msg)
        }

        private fun writeToFile(priority: Int, tag: String, msg: String) {
            synchronized(fileSinkLock) {
                val sink = fileSink ?: return
                try {
                    sink.write(formatLine(priority, tag, msg))
                    sink.newLine()
                    sink.flush()
                } catch (_: Exception) {
                    runCatching {
                        sink.close()
                    }
                    fileSink = null
                }
            }
        }

        private fun formatLine(priority: Int, tag: String, msg: String): String {
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
            return "$timestamp ${priorityToName(priority)}/$tag: $msg"
        }

        private fun priorityToName(priority: Int): String {
            return when (priority) {
                VERBOSE -> "V"
                DEBUG -> "D"
                INFO -> "I"
                WARN -> "W"
                ERROR -> "E"
                ASSERT -> "A"
                else -> priority.toString()
            }
        }

        fun create(tag: String): SRLog {
            return SRLog(tag)
        }

    }

}
