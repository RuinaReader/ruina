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

package org.eu.nl.syu.yareader.engine

import org.eu.nl.syu.yareader.models.DocumentFormat

@org.eu.nl.syu.yareader.engine.UsedInJNI
interface DocViewCallback {
    /// on starting file loading
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileStart(filename: String?)

    /// format detection finished
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileFormatDetected(fileFormat: DocumentFormat?): String?

    /// file loading is finished successfully - drawCoveTo() may be called there
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileEnd()

    /// first page is loaded from file an can be formatted for preview
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileFirstPagesReady()

    /// file progress indicator, called with values 0..100
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileProgress(percent: Int)

    /// document formatting started
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onFormatStart()

    /// document formatting finished
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onFormatEnd()

    /// format progress, called with values 0..100
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onFormatProgress(percent: Int)

    /// format progress, called with values 0..100
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onExportProgress(percent: Int)

    /// file load finiished with error
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onLoadFileError(message: String?)

    /// Override to handle external links
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onExternalLink(url: String?, nodeXPath: String?)

    /// Override to handle external links
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onImageCacheClear()

    /// Override to handle reload request, return true if request is processed
    @org.eu.nl.syu.yareader.engine.UsedInJNI
    fun onRequestReload(): Boolean
}
