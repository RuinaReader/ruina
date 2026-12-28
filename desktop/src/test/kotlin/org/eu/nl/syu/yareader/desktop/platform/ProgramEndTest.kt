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

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import org.eu.nl.syu.yareader.desktop.OtherProgram
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout

class ProgramEndTest {

    @get:Rule
    val timeout: Timeout = Timeout(30, TimeUnit.SECONDS)

    @Test
    fun `steps run in their order, whatever happens in one`() {
        val done = ArrayList<String>()
        val reports = ArrayList<String>()
        var status = -1
        val end = ProgramEnd({ message, cause -> reports += message; cause?.message?.let(reports::add) }, { status = it })
        end.addStep("reader", 1.seconds) { done += "reader" }
        end.addStep("sync", 100.milliseconds) { CountDownLatch(1).await() }
        end.addStep("speech", 1.seconds) { throw OutOfMemoryError("no") }
        end.addStep("database", 1.seconds) { done += "database" }
        try {
            end.end(3)
        } catch (_: IllegalStateException) {
            // Only because this one doesn't really end the program
        }
        assertEquals(listOf("reader", "database"), done)
        assertEquals(listOf("'sync' isn't done after 100ms", "'speech' has failed", "no"), reports)
        assertEquals(3, status)
    }

    @Test
    fun `the end runs no shutdown hooks and waits for no thread`() {
        OtherProgram(EndingProgram, "end").use {
            assertEquals(listOf("ready", "sync", "database"), it.readAll())
            assertEquals(7, it.waitForStatus())
        }
    }

    @Test
    fun `at a shutdown only the urgent steps run, with a short limit`() {
        OtherProgram(EndingProgram, "wait").use {
            assertEquals("ready", it.readLine())
            val start = System.nanoTime()
            it.askToEnd()
            assertEquals(listOf("database"), it.readAll())
            assertEquals(143, it.waitForStatus())
            assertTrue(System.nanoTime() - start < 5_000_000_000)
        }
    }
}

object EndingProgram {
    @JvmStatic
    fun main(args: Array<String>) {
        val isShutdown = args[0] == "wait"
        val end = ProgramEnd { _, _ -> }
        if (isShutdown) {
            end.handleShutdown()
        } else {
            Runtime.getRuntime().addShutdownHook(Thread { println("hook") })
        }
        end.addStep("sync", 10.seconds) { println("sync") }
        if (isShutdown) end.addStep("position", 30.seconds, isUrgent = true) { CountDownLatch(1).await() }
        end.addStep("database", 10.seconds, isUrgent = true) { println("database") }
        thread { CountDownLatch(1).await() }
        println("ready")
        if (!isShutdown) end.end(7)
    }
}
