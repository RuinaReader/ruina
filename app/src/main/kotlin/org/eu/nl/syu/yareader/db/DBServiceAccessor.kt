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

package org.eu.nl.syu.yareader.db

import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.core.SRLog

sealed class DatabaseStartupResult {
    data object Ready : DatabaseStartupResult()
    data object BindFailed : DatabaseStartupResult()
    data class OpenFailed(val error: SqlException) : DatabaseStartupResult()
    data class TimedOut(val timeoutMs: Long) : DatabaseStartupResult()
}

/** The connection to [DBService], which has the library's database. */
class DBServiceAccessor(private val contextWrapper: ContextWrapper) : LibraryConnection {

    /**
     * Not [contextWrapper] itself: a book is still being saved when its window is gone, and that would connect the dead
     * window again, for ever. There is none before the window is attached.
     */
    private val context: Context get() = contextWrapper.applicationContext ?: contextWrapper

    private var mLibrary: LibraryDatabase? = null
    private var mServiceBound = false
    private var bindIsCalled = false
    private val onConnectCallbacks = ArrayList<(LibraryDatabase) -> Unit>()
    private val mLocker = Any()

    override fun withLibrary(action: (LibraryDatabase) -> Unit) {
        bind(action)
    }

    fun isDatabaseReady(): Boolean = synchronized(mLocker) { mLibrary?.isOpen ?: false }

    /** Why the database couldn't be opened; null if it was, or if it is still being opened. */
    fun databaseOpenError(): SqlException? = synchronized(mLocker) { mLibrary?.openError }

    suspend fun awaitDatabaseReady(timeoutMs: Long = 15_000L, pollDelayMs: Long = 50L): DatabaseStartupResult {
        if (!bind()) {
            return DatabaseStartupResult.BindFailed
        }

        return withTimeoutOrNull(timeoutMs) {
            while (!isDatabaseReady()) {
                databaseOpenError()?.let { error ->
                    // The next attempt starts the service again
                    unbind()
                    return@withTimeoutOrNull DatabaseStartupResult.OpenFailed(error)
                }
                delay(pollDelayMs)
            }
            DatabaseStartupResult.Ready
        } ?: run {
            unbind()
            DatabaseStartupResult.TimedOut(timeoutMs)
        }
    }

    /**
     * Bind service to using initial contextWrapper
     */
    fun bind(boundCallback: ((LibraryDatabase) -> Unit)? = null): Boolean {
        synchronized(mLocker) {
            mLibrary?.let {
                log.verbose("DBService is already bound")
                boundCallback?.invoke(it)
                return true
            }
            //log.verbose("binding DBService");
            if (boundCallback != null) {
                synchronized(onConnectCallbacks) {
                    onConnectCallbacks.add(boundCallback)
                }
            }
            if (!bindIsCalled) {
                bindIsCalled = true
                if (context.bindService(
                        Intent(context, DBService::class.java),
                        mServiceConnection,
                        Context.BIND_AUTO_CREATE
                    )
                ) {
                    mServiceBound = true
                    log.verbose("binding DBService in progress...")
                    return true
                } else {
                    log.error("cannot bind DBService")
                    // Android keeps the connection even then
                    context.unbindService(mServiceConnection)
                    bindIsCalled = false
                    synchronized(onConnectCallbacks) {
                        onConnectCallbacks.clear()
                    }
                    return false
                }
            }
            return true
        }
    }

    override fun close() = unbind()

    fun unbind() {
        log.verbose("unbinding DBService")
        synchronized(mLocker) {
            if (mServiceBound) {
                // Detach our existing connection.
                context.unbindService(mServiceConnection)
            }
            mServiceBound = false
            bindIsCalled = false
            mLibrary = null
            synchronized(onConnectCallbacks) {
                onConnectCallbacks.clear()
            }
        }
    }

    private val mServiceConnection: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(className: ComponentName, service: IBinder) {
            synchronized(mLocker) {
                if (!bindIsCalled) {
                    log.warn("ignoring late DBService connection after unbind")
                    synchronized(onConnectCallbacks) {
                        onConnectCallbacks.clear()
                    }
                    return
                }
                val library = (service as DBService.Connection).library
                mLibrary = library
                log.info("connected to DBService")
                synchronized(onConnectCallbacks) {
                    if (onConnectCallbacks.isNotEmpty()) {
                        // run once
                        for (callback in onConnectCallbacks)
                            callback(library)
                        onConnectCallbacks.clear()
                    }
                }
            }
        }

        override fun onServiceDisconnected(className: ComponentName) {
            synchronized(mLocker) {
                // Still bound: Android connects again when the service is back, until unbind()
                mLibrary = null
            }
            log.info("disconnected from DBService")
        }
    }

    companion object {
        private val log = SRLog.create("dbsvc")
    }
}
