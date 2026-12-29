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

package org.eu.nl.syu.yareader.reader

import java.io.File
import org.eu.nl.syu.yareader.core.AppResources
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.settings.SettingsManager.PageBackgroundInfo
import org.eu.nl.syu.yareader.settings.SettingsManager

/**
 * The pictures that can lie behind the text: those of the app, and those of the user.
 *
 * @param folder with those of the user. A picture with "tiled" in its name is repeated.
 */
class PageBackgrounds(private val folder: File, private val resources: AppResources) {

    fun all(): List<PageBackgroundInfo> = SettingsManager.INTERNAL_BACKGROUNDS.toList() + folder.listFiles().orEmpty()
        .filter { it.isFile && it.extension.lowercase() in PICTURES }
        .map { PageBackgroundInfo(it.absolutePath, it.nameWithoutExtension, tiled = "tiled" in it.nameWithoutExtension, filePath = it.absolutePath) }

    /** One without a picture if there is none with this [id]. */
    fun find(id: String): PageBackgroundInfo = all().firstOrNull { it.id == id } ?: SettingsManager.BACKGROUND_NONE

    fun read(background: PageBackgroundInfo): ByteArray? =
        background.resource?.let(resources::read) ?: background.filePath?.ifEmpty { null }?.let { Utils.readFromFile(File(it)) }

    private companion object {
        val PICTURES = setOf("png", "jpg", "jpeg", "gif")
    }
}
