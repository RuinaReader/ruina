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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.ProgramLogging
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.ReaderEngine
import org.eu.nl.syu.yareader.engine.activeReaderEngine

/**
 * Gives access to the rendering engine, starting it on first use.
 *
 * Once started, the engine and its background thread live as long as the process. Shutting them
 * down when the last user is gone is not safe: the engine frees its fonts while book covers or
 * a recreated reader screen (for example, after a rotation) may still be using them.
 */
class ReaderEngineObjectsAccessor {

    class EngineObjects {
        var isBackgroundThreadInitialized: Boolean = false
        var engine: ReaderEngine? = null
    }

    companion object {
        private val log = SRLog.create("lifecycle")

        private val mLocker = Any()
        private val mData: EngineObjects = EngineObjects()
        private var mInstanceCount = 0

        private fun initData(data: EngineObjects) {
            log.verbose("Build main application objects: enter...")
            if (!data.isBackgroundThreadInitialized) {
                if (BackgroundThread.bootstrap())
                    data.isBackgroundThreadInitialized = true
                else
                    log.error("BackgroundThread bootstrap failed!")
            }
            if (null == data.engine)
                data.engine = activeReaderEngine.createEngine().apply {
                    setLogLevel(ProgramLogging.currentEngineLevel().engineLevel)
                }
            log.verbose("Build main application objects: leave...")
        }

        fun leaseEngineObjects(): EngineObjects {
            synchronized(mLocker) {
                if (null == mData.engine || !mData.isBackgroundThreadInitialized) {
                    initData(mData)
                }
                mInstanceCount++
                return mData
            }
        }

        fun peekEngineObjects(): EngineObjects? {
            synchronized(mLocker) {
                return if (null != mData.engine) mData else null
            }
        }

        fun releaseEngineObject(data: EngineObjects?) {
            synchronized(mLocker) {
                if (data === mData) {
                    if (mInstanceCount > 0)
                        mInstanceCount--
                    else
                        log.error("Program error: invalid instance counter ($mInstanceCount)!")
                } else {
                    log.error("Program error: Attempt to release unrelated data!")
                }
            }
        }
    }
}
