/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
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

import android.util.Log
import java.io.BufferedWriter
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SRLog private constructor(tag: String) {
    private var mTag: String = tag

    fun debug(msg: String): Int {
        return println(Log.DEBUG, mTag, msg);
    }

    fun debug(msg: String?, tr: Throwable?): Int {
        return println(Log.DEBUG, mTag, "$msg\n$tr");
    }

    fun error(msg: String): Int {
        return println(Log.ERROR, mTag, msg);
    }

    fun error(msg: String?, tr: Throwable?): Int {
        return println(Log.ERROR, mTag, "$msg\n$tr");
    }

    fun info(msg: String): Int {
        return println(Log.INFO, mTag, msg);
    }

    fun info(msg: String?, tr: Throwable?): Int {
        return println(Log.INFO, mTag, "$msg\n$tr");
    }

    fun verbose(msg: String): Int {
        return println(Log.VERBOSE, mTag, msg);
    }

    fun verbose(msg: String?, tr: Throwable?): Int {
        return println(Log.VERBOSE, mTag, "$msg\n$tr");
    }

    fun warn(msg: String): Int {
        return println(Log.WARN, mTag, msg);
    }

    fun warn(msg: String?, tr: Throwable?): Int {
        return println(Log.WARN, mTag, "$msg\n$tr");
    }

    companion object {
        @Volatile
        private var minimumPriority = Log.VERBOSE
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

        private fun println(priority: Int, tag: String, msg: String): Int {
            if (priority < minimumPriority) return 0
            writeToFile(priority, tag, msg)
            return Log.println(priority, tag, msg)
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
                Log.VERBOSE -> "V"
                Log.DEBUG -> "D"
                Log.INFO -> "I"
                Log.WARN -> "W"
                Log.ERROR -> "E"
                Log.ASSERT -> "A"
                else -> priority.toString()
            }
        }

        fun create(tag: String): SRLog {
            return SRLog(tag);
        }

    }

}
