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

package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.speech.tts.TextToSpeech
import java.io.File
import java.io.IOException
import java.util.Date
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.dictionary.ExtDictionaryRegistry
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.settings.AndroidScreenUnits
import org.eu.nl.syu.yareader.settings.PreferencesStore
import org.eu.nl.syu.yareader.settings.PropNames.App
import org.eu.nl.syu.yareader.settings.ScreenUnits
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.sync.DeviceSync

private val log = SRLog.create("backup")

fun backup(context: Context, library: LibraryAccess): Backup {
    val app = context.applicationContext
    // Android's own backup leaves this folder out: it belongs to the library of this device
    val pending = File(app.noBackupFilesDir, "series-icons.json")
    return Backup(library, PreferencesStore(app, "settings"), AndroidBackupDevice(app), DeviceSync.current, pending)
}

/** @return false if it could not be written */
fun BackupContents.writeTo(context: Context, uri: Uri, options: ReadingInfoExportOptions = ReadingInfoExportOptions()): Boolean = try {
    // The file may exist already, and be longer
    context.contentResolver.openOutputStream(uri, "wt")?.use { BackupFile.write(it, this, options) } != null
} catch (e: Exception) {
    // Whatever provides the folder has its own ways to fail
    log.error("cannot write the backup", e)
    false
}

fun BackupContents.writeTo(file: File, options: ReadingInfoExportOptions = ReadingInfoExportOptions()): Boolean = try {
    file.parentFile?.mkdirs()
    file.outputStream().use { BackupFile.write(it, this, options) }
    true
} catch (e: IOException) {
    log.error("cannot write the backup", e)
    false
}

/** In the folder of the app, which is deleted together with it. */
fun defaultBackupFile(context: Context, compressed: Boolean = true): File {
    val folder = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    return File(folder, "${BackupFileNames.BACKUP_DIR_NAME}/${BackupFileNames.fileName(false, compressed, Date())}")
}

private class AndroidBackupDevice(private val app: Context) : BackupDevice {
    override val screen: ScreenUnits = AndroidScreenUnits(app)
    override val isPhone get() = true

    override suspend fun find(setting: String, name: String): String? = when (setting) {
        App.BACKGROUND_IMAGE, App.BACKGROUND_IMAGE_DAY, App.BACKGROUND_IMAGE_NIGHT -> findPicture(name)
        App.TTS_ENGINE -> name.takeIf { it in speechEngines() }
        // Only the engine knows its voices, and it does without one that is missing
        App.TTS_VOICE -> name
        App.DICTIONARY -> name.takeIf { id -> id == ExtDictionaryRegistry.DEFAULT.id }
        else -> name.takeIf { it in fonts() }
    }

    private fun findPicture(id: String): String? {
        if (id == SettingsManager.BACKGROUND_NONE.id) return id
        val all = AndroidUtils.getAvailableTextures(app)
        // Those of the user are called by their path, which is another one on each device
        return (all.firstOrNull { it.id == id } ?: all.firstOrNull { it.isFile() && File(it.id).name == File(id).name })?.id
    }

    private fun speechEngines(): List<String> =
        app.packageManager.queryIntentServices(Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE), 0).map { it.serviceInfo.packageName }

    private var fonts: Set<String>? = null

    private suspend fun fonts(): Set<String> = fonts ?: BackgroundThread.await {
        val engine = ReaderEngineObjectsAccessor.leaseEngineObjects()
        try {
            engine.engine?.getFontFaceList()?.toSet().orEmpty()
        } finally {
            ReaderEngineObjectsAccessor.releaseEngineObject(engine)
        }
    }.also { fonts = it }
}
