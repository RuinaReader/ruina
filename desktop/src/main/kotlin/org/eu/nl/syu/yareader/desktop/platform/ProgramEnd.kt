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

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Closes everything in order and then ends the program at once, with C's `_exit`.
 *
 * Java's own way sometimes never ends: a library of the graphics driver waits for a lock that Java's window code still
 * holds. **Nothing runs after `_exit`**, no shutdown hooks and no removal of temporary files, so everything that has to
 * happen is a step here.
 *
 * @param report is told about steps that failed or took too long
 */
class ProgramEnd internal constructor(
    private val report: (message: String, cause: Throwable?) -> Unit,
    private val exit: (status: Int) -> Unit
) {
    constructor(report: (message: String, cause: Throwable?) -> Unit) : this(report, SystemExit()::now)

    private class Step(val name: String, val limit: Duration, val isUrgent: Boolean, val action: () -> Unit)

    private val steps = ArrayList<Step>()
    private val hasBegun = AtomicBoolean()

    /**
     * Adds a step after those that are already there.
     *
     * @param limit then the next step begins, although this one still runs
     * @param isUrgent it also runs when the computer is shut down, in at most two seconds. For what the user would lose
     */
    fun addStep(name: String, limit: Duration, isUrgent: Boolean = false, action: () -> Unit) {
        synchronized(steps) { steps += Step(name, limit, isUrgent, action) }
    }

    /** From now on, the urgent steps run when the system ends the program (SIGTERM). */
    fun handleShutdown() = Runtime.getRuntime().addShutdownHook(Thread({ run(STATUS_TERMINATED, isShutdown = true) }, "shutdown"))

    /** Never returns. Not for the thread of the window: a step may need it. */
    fun end(status: Int = 0): Nothing {
        run(status, isShutdown = false)
        throw IllegalStateException("the program should have ended")
    }

    private fun run(status: Int, isShutdown: Boolean) {
        if (!hasBegun.compareAndSet(false, true)) {
            // The other call ends the program. Java would do it too early if this one returned
            CountDownLatch(1).await()
        }
        // It would stop the waiting for the steps
        Thread.interrupted()
        val steps = synchronized(steps) { steps.toList() }
        for (step in steps) {
            if (isShutdown && !step.isUrgent) continue
            run(step, if (isShutdown) minOf(step.limit, SHUTDOWN_LIMIT) else step.limit)
        }
        System.out.flush()
        System.err.flush()
        exit(status)
    }

    private fun run(step: Step, limit: Duration) {
        val failure = AtomicReference<Throwable>()
        val runner = thread(name = "end: ${step.name}", isDaemon = true) {
            try {
                step.action()
            } catch (e: Throwable) {
                failure.set(e)
            }
        }
        runner.join(limit.inWholeMilliseconds.coerceAtLeast(1))
        try {
            if (runner.isAlive) report("'${step.name}' isn't done after $limit", null)
            failure.get()?.let { report("'${step.name}' has failed", it) }
        } catch (_: Exception) {
            // The log may be what is broken. The other steps matter more
        }
    }

    private companion object {
        val SHUTDOWN_LIMIT = 2.seconds

        // What a shell shows for a program that was ended by SIGTERM
        const val STATUS_TERMINATED = 128 + 15
    }
}

/** Found at the start of the program: at its end, too much may be gone already. */
private class SystemExit {
    private val function: MethodHandle? = try {
        val linker = Linker.nativeLinker()
        linker.defaultLookup().find("_exit").map {
            linker.downcallHandle(it, FunctionDescriptor.ofVoid(ValueLayout.JAVA_INT))
        }.orElse(null)
    } catch (_: Exception) {
        null
    }

    fun now(status: Int) {
        // While a package is made, Java records what the start needs, and only writes that at an end of its own
        if (System.getProperty("ruina.recording") != null) Runtime.getRuntime().halt(status)
        function?.invokeWithArguments(status)
        // Still better than waiting for the shutdown hooks
        Runtime.getRuntime().halt(status)
    }
}
