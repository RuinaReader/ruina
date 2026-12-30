/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import java.io.File
import java.io.IOException
import java.io.InputStream
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.KeyValueStore

private val log = SRLog.create("extensions")

/** A file that the user has chosen. The functions throw an [IOException] if it can't be read. */
interface ChosenFile {
    /** Null if it isn't known. */
    val name: String?
    fun open(): InputStream
}

/**
 * Keeps the installed extensions on the device, each in a folder that has its id as its name.
 *
 * @param settingFiles for the files that the user has chosen in settings, each with the key of its setting as its name, in a
 *   folder for each extension. They stay when an extension is replaced, unless the new version can reach more of the internet,
 *   see [install]. They may be secret, so they belong into no backup of the system.
 * @param general which extensions are off
 */
abstract class ExtensionStore(private val folder: File, private val settingFiles: File, private val general: KeyValueStore) {
    /** What is set and stored for one extension. */
    protected abstract fun values(id: String): KeyValueStore

    /** Deletes the file of [values], which is empty. */
    protected abstract fun removeValues(id: String)

    internal fun readOffer(file: ChosenFile, installed: (String) -> InstalledExtension?): ExtensionOffer {
        val data = try {
            file.open().use(ExtensionPackage::readFile)
        } catch (e: RuntimeException) {
            // From the app that has the file: no access, or whatever else went wrong there
            throw IOException("the file can't be opened", e)
        }
        val content = ExtensionPackage.parse(data)
        val current = installed(content.manifest.id)
        // What install() deletes. It decides again, from what is installed then.
        val losing = current?.takeIf { ExtensionUpdate.gainsNetworkReach(it.manifest, content.manifest) }
        val dropped = losing?.let { extension -> extension.manifest.files.filter { it.key in extension.files } }.orEmpty()
        return ExtensionOffer(content.manifest, current?.manifest, content.files, dropped, losing != null && hasData(losing))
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
                setting.key to (saved.getString(VALUE + setting.key)?.takeIf(setting::accepts) ?: setting.default)
            },
            files = manifest.files.filter { settingFile(manifest.id, it.key).isFile }.associate { setting ->
                setting.key to (saved.getString(FILE_NAME + setting.key) ?: setting.key)
            }
        )
    }

    fun readScript(manifest: ExtensionManifest): String? =
        manifest.main?.let { File(File(folder, manifest.id), it).readText().removePrefix("\uFEFF") }

    /**
     * The old version stays until the new one is complete. The files chosen for the old one, its texts and its storage are
     * deleted first if the new one can reach servers that the old one could not, or if there is no old one that can be read:
     * nothing then says that the user gave them to code like this.
     */
    fun install(offer: ExtensionOffer) {
        val id = offer.manifest.id
        val fresh = File(folder, NEW + id)
        val old = File(folder, OLD + id)
        val place = File(folder, id)
        val installed = installedManifest(place)
        // Before anything else: if they can't be deleted, the new version isn't installed
        if (installed == null || ExtensionUpdate.gainsNetworkReach(installed, offer.manifest)) {
            removeFiles(id)
            removePrivate(id, installed)
        }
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
        val values = values(id)
        values.change(values.all.mapValues { null })
        removeValues(id)
    }

    fun setEnabled(id: String, isEnabled: Boolean) {
        val disabled = disabled()
        general.changeSoon(DISABLED to if (isEnabled) disabled - id else disabled + id)
    }

    fun setValue(id: String, key: String, value: String) = values(id).changeSoon(VALUE + key to value)

    fun resetValues(id: String) = removeAll(id, VALUE)

    private fun removeAll(id: String, start: String) {
        val values = values(id)
        values.change(values.all.filterKeys { it.startsWith(start) }.mapValues { null })
    }

    /** @return the name of the file and what is in it. @throws ExtensionFileTooBigException if there is more than [limit]. */
    fun readChosenFile(file: ChosenFile, limit: Int): Pair<String, ByteArray> = try {
        val data = file.open().use {
            ExtensionToolkit.readUpTo(it, limit) ?: throw ExtensionFileTooBigException(limit)
        }
        file.name.orEmpty().substringAfterLast('/').filterNot { it.isISOControl() }.take(MAX_FILE_NAME_LENGTH).ifBlank { "?" } to data
    } catch (e: RuntimeException) {
        // From the app that has the file: no access, or whatever else went wrong there
        throw IOException("the file can't be opened", e)
    }

    fun saveFile(id: String, key: String, name: String, data: ByteArray) {
        val file = settingFile(id, key)
        val fresh = File(file.parentFile, NEW + key)
        // They may be private keys: closed to others before anything is in them
        file.parentFile?.let { if (it.mkdirs()) closeToOthers(it) }
        try {
            fresh.delete()
            if (!fresh.createNewFile()) throw IOException("the file can't be made")
            closeToOthers(fresh)
            fresh.writeBytes(data)
            if (!fresh.renameTo(file)) throw IOException("the file can't be put in its place")
        } finally {
            fresh.delete()
        }
        values(id).change(FILE_NAME + key to name)
    }

    /** Without the classes for that, which Android 6 doesn't have. */
    private fun closeToOthers(file: File) {
        file.setReadable(false, false)
        file.setWritable(false, false)
        file.setReadable(true, true)
        file.setWritable(true, true)
        if (file.isDirectory) {
            file.setExecutable(false, false)
            file.setExecutable(true, true)
        }
    }

    fun removeFile(id: String, key: String) {
        val file = settingFile(id, key)
        if (file.exists() && !file.delete()) throw IOException("the file can't be removed")
        values(id).change(FILE_NAME + key to null)
    }

    /** Deletes all files chosen for an extension, also those of settings that it doesn't have any more. @throws IOException */
    private fun removeFiles(id: String) {
        val files = File(settingFiles, id)
        if (!files.deleteRecursively() || files.exists()) throw IOException("the files of the old version can't be removed")
        removeAll(id, FILE_NAME)
    }

    /** A storage can have logins and keys, and a text a password. */
    private fun hasData(extension: InstalledExtension): Boolean =
        loadStorage(extension.manifest.id) != NO_STORAGE || extension.manifest.values.any { it is ExtensionSetting.Text && extension.values[it.key] != it.default }

    /** The storage and all texts that the user has written; without [manifest] nothing says which those are. */
    private fun removePrivate(id: String, manifest: ExtensionManifest?) {
        val others = manifest?.values.orEmpty().filterNot { it is ExtensionSetting.Text }.map { VALUE + it.key }
        val values = values(id)
        if (!values.change(values.all.filterKeys { it == STORAGE || it.startsWith(VALUE) && it !in others }.mapValues { null })) {
            throw IOException("the data of the old version can't be removed")
        }
    }

    /** @return null if there is no such file, or if it is too big since the extension was replaced. */
    fun readFile(id: String, setting: ExtensionSetting.File): ByteArray? {
        val file = settingFile(id, setting.key)
        return if (file.isFile) file.inputStream().use { ExtensionToolkit.readUpTo(it, setting.maxBytes) } else null
    }

    /** Ids and keys have been checked in the manifest: neither can leave the folder. */
    private fun settingFile(id: String, key: String) = File(File(settingFiles, id), key)

    fun loadStorage(id: String): String = values(id).getString(STORAGE) ?: NO_STORAGE

    fun saveStorage(id: String, json: String) = values(id).changeSoon(STORAGE to json)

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

    private fun disabled(): Set<String> = (general.all[DISABLED] as? Set<*>)?.filterIsInstanceTo(HashSet<String>()).orEmpty()

    private companion object {
        const val DISABLED = "disabled"
        const val VALUE = "value."
        const val FILE_NAME = "file."
        const val MAX_FILE_NAME_LENGTH = 200
        const val STORAGE = "storage"
        const val NO_STORAGE = "{}"
        const val NEW = ".new-"
        const val OLD = ".old-"
        const val REMOVED = ".removed-"
    }
}
