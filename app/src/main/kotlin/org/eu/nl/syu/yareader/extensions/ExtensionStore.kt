/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.extensions

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.edit
import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog

private val log = SRLog.create("extensions")

/** Keeps the installed extensions on the device, each in a folder that has its id as its name. */
internal class ExtensionStore(private val context: Context) {
    private val folder = File(context.filesDir, "extensions")

    /**
     * The files that the user has chosen in settings, each with the key of its setting as its name, in a folder for each
     * extension. They stay when an extension is replaced, unless the new version can reach more of the internet, see
     * [install]. They may be secret, so they are not in the backup of Android.
     */
    private val settingFiles = File(context.noBackupFilesDir, "extension_files")
    private val prefs = context.getSharedPreferences("extensions", Context.MODE_PRIVATE)

    fun readOffer(uri: Uri, installed: (String) -> InstalledExtension?): ExtensionOffer {
        val data = try {
            context.contentResolver.openInputStream(uri)?.use(ExtensionPackage::readFile)
        } catch (e: RuntimeException) {
            // From the app that has the file: no access, or whatever else went wrong there
            throw IOException("the file can't be opened", e)
        } ?: throw IOException("the file can't be opened")
        val content = ExtensionPackage.parse(data)
        val current = installed(content.manifest.id)
        // What install() deletes. It decides again, from what is installed then.
        val dropped = current?.takeIf { ExtensionUpdate.gainsNetworkReach(it.manifest, content.manifest) }
            ?.let { extension -> extension.manifest.files.filter { it.key in extension.files } }
            .orEmpty()
        return ExtensionOffer(content.manifest, current?.manifest, content.files, dropped)
    }

    fun loadAll(): List<InstalledExtension> {
        finishChanges()
        return folder.listFiles().orEmpty().filter { it.isDirectory && !it.name.startsWith(".") }.mapNotNull { place ->
            try {
                val manifest = ExtensionPackage.parseManifest(File(place, ExtensionPackage.MANIFEST).readBytes())
                if (manifest.id == place.name) load(manifest) else null
            } catch (e: IOException) {
                log.error("${place.name} can't be read", e)
                null
            } catch (e: ExtensionFormatException) {
                log.error("${place.name} can't be used", e)
                null
            }
        }
    }

    fun load(manifest: ExtensionManifest): InstalledExtension {
        val saved = values(manifest.id)
        return InstalledExtension(
            manifest = manifest,
            isEnabled = manifest.id !in disabled(),
            values = manifest.values.associate { setting ->
                setting.key to (saved.getString(VALUE + setting.key, null)?.takeIf(setting::accepts) ?: setting.default)
            },
            files = manifest.files.filter { settingFile(manifest.id, it.key).isFile }.associate { setting ->
                setting.key to (saved.getString(FILE_NAME + setting.key, null) ?: setting.key)
            }
        )
    }

    fun readScript(manifest: ExtensionManifest): String? =
        manifest.main?.let { File(File(folder, manifest.id), it).readText().removePrefix("\uFEFF") }

    /**
     * The old version stays until the new one is complete. The files chosen for the old one are deleted first if the new one
     * can reach servers that the old one could not, or if there is no old one that can be read: nothing then says that the
     * user gave them to code like this.
     */
    fun install(offer: ExtensionOffer) {
        val id = offer.manifest.id
        val fresh = File(folder, NEW + id)
        val old = File(folder, OLD + id)
        val place = File(folder, id)
        val installed = installedManifest(place)
        // Before anything else: if they can't be deleted, the new version isn't installed
        if (installed == null || ExtensionUpdate.gainsNetworkReach(installed, offer.manifest)) removeFiles(id)
        fresh.deleteRecursively()
        old.deleteRecursively()
        try {
            for ((path, content) in offer.files) {
                val file = File(fresh, path)
                if (!file.canonicalPath.startsWith(fresh.canonicalPath + File.separator)) throw IOException("$path is outside of the extension")
                file.parentFile?.mkdirs()
                file.writeBytes(content)
            }
            if (place.exists() && !place.renameTo(old)) throw IOException("the old version can't be replaced")
            if (!fresh.renameTo(place)) {
                old.renameTo(place)
                throw IOException("the extension can't be put in its place")
            }
        } finally {
            fresh.deleteRecursively()
        }
        old.deleteRecursively()
    }

    /** @return null if there is none, or if it can't be read. */
    private fun installedManifest(place: File): ExtensionManifest? {
        val file = File(place, ExtensionPackage.MANIFEST)
        if (!file.isFile) return null
        return try {
            ExtensionPackage.parseManifest(file.readBytes()).takeIf { it.id == place.name }
        } catch (e: IOException) {
            log.error("${place.name} can't be read", e)
            null
        } catch (e: ExtensionFormatException) {
            log.error("${place.name} can't be used", e)
            null
        }
    }

    fun remove(id: String) {
        val place = File(folder, id)
        // Without its folder it is gone, whatever happens next
        val old = File(folder, REMOVED + id)
        old.deleteRecursively()
        if (place.exists() && !place.renameTo(old)) throw IOException("the extension can't be removed")
        removeData(id)
        old.deleteRecursively()
    }

    private fun removeData(id: String) {
        setEnabled(id, true)
        File(settingFiles, id).deleteRecursively()
        values(id).edit(commit = true) { clear() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) context.deleteSharedPreferences(VALUES_FILE + id)
    }

    fun setEnabled(id: String, isEnabled: Boolean) {
        val disabled = disabled()
        prefs.edit { putStringSet(DISABLED, if (isEnabled) disabled - id else disabled + id) }
    }

    fun setValue(id: String, key: String, value: String) = values(id).edit { putString(VALUE + key, value) }

    fun resetValues(id: String) = values(id).edit {
        values(id).all.keys.filter { it.startsWith(VALUE) }.forEach(::remove)
    }

    /** @return the name of the file and what is in it. @throws ExtensionFileTooBigException if there is more than [limit]. */
    fun readChosenFile(uri: Uri, limit: Int): Pair<String, ByteArray> = try {
        val data = context.contentResolver.openInputStream(uri)?.use {
            ExtensionToolkit.readUpTo(it, limit) ?: throw ExtensionFileTooBigException(limit)
        } ?: throw IOException("the file can't be opened")
        val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: uri.lastPathSegment
        name.orEmpty().substringAfterLast('/').filterNot { it.isISOControl() }.take(MAX_FILE_NAME_LENGTH).ifBlank { "?" } to data
    } catch (e: RuntimeException) {
        // From the app that has the file: no access, or whatever else went wrong there
        throw IOException("the file can't be opened", e)
    }

    fun saveFile(id: String, key: String, name: String, data: ByteArray) {
        val file = settingFile(id, key)
        val fresh = File(file.parentFile, NEW + key)
        file.parentFile?.mkdirs()
        try {
            fresh.writeBytes(data)
            if (!fresh.renameTo(file)) throw IOException("the file can't be put in its place")
        } finally {
            fresh.delete()
        }
        values(id).edit { putString(FILE_NAME + key, name) }
    }

    fun removeFile(id: String, key: String) {
        val file = settingFile(id, key)
        if (file.exists() && !file.delete()) throw IOException("the file can't be removed")
        values(id).edit { remove(FILE_NAME + key) }
    }

    /** Deletes all files chosen for an extension, also those of settings that it doesn't have any more. @throws IOException */
    private fun removeFiles(id: String) {
        val files = File(settingFiles, id)
        if (!files.deleteRecursively() || files.exists()) throw IOException("the files of the old version can't be removed")
        values(id).edit(commit = true) {
            values(id).all.keys.filter { it.startsWith(FILE_NAME) }.forEach(::remove)
        }
    }

    /** @return null if there is no such file, or if it is too big since the extension was replaced. */
    fun readFile(id: String, setting: ExtensionSetting.File): ByteArray? {
        val file = settingFile(id, setting.key)
        return if (file.isFile) file.inputStream().use { ExtensionToolkit.readUpTo(it, setting.maxBytes) } else null
    }

    /** Ids and keys have been checked in the manifest: neither can leave the folder. */
    private fun settingFile(id: String, key: String) = File(File(settingFiles, id), key)

    fun loadStorage(id: String): String = values(id).getString(STORAGE, null) ?: "{}"

    fun saveStorage(id: String, json: String) = values(id).edit { putString(STORAGE, json) }

    /** The app may have been stopped while an extension was being replaced or removed. */
    private fun finishChanges() {
        val files = folder.listFiles().orEmpty()
        for (old in files.filter { it.name.startsWith(OLD) }) {
            val place = File(folder, old.name.removePrefix(OLD))
            if (!place.exists()) old.renameTo(place)
        }
        for (removed in files.filter { it.name.startsWith(REMOVED) }) {
            val id = removed.name.removePrefix(REMOVED)
            if (!File(folder, id).exists()) removeData(id)
        }
        files.filter { it.name.startsWith(".") }.forEach { it.deleteRecursively() }
    }

    private fun disabled(): Set<String> = prefs.getStringSet(DISABLED, null).orEmpty().toSet()

    private fun values(id: String) = context.getSharedPreferences(VALUES_FILE + id, Context.MODE_PRIVATE)

    private companion object {
        const val DISABLED = "disabled"
        const val VALUES_FILE = "extension_"
        const val VALUE = "value."
        const val FILE_NAME = "file."
        const val MAX_FILE_NAME_LENGTH = 200
        const val STORAGE = "storage"
        const val NEW = ".new-"
        const val OLD = ".old-"
        const val REMOVED = ".removed-"
    }
}
