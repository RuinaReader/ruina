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

package org.eu.nl.syu.yareader.sync.direct

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.sync.DeviceState
import org.eu.nl.syu.yareader.sync.PictureName
import org.eu.nl.syu.yareader.sync.SyncJson
import org.eu.nl.syu.yareader.sync.SyncStore
import java.io.File
import java.io.IOException

/**
 * The status files that came directly from other devices, and a copy of the one this device has written. They are kept
 * where only the app can see them, and not in the shared folder: if Syncthing brings the same files, two programs would
 * write one file.
 */
class ReceivedFiles(private val folder: File, private val ownDevice: () -> String) : SharedFiles {
    /** What makes one version of a status file newer than another. Only its own device writes it. */
    @Serializable
    private data class Stamp(val revision: Long = 0L, val updatedAt: Long = 0L) : Comparable<Stamp> {
        override fun compareTo(other: Stamp) =
            if (revision > 0 && other.revision > 0) revision.compareTo(other.revision) else updatedAt.compareTo(other.updatedAt)
    }

    @Serializable
    private data class Header(val device: String, val updatedAt: Long = 0L, val revision: Long = 0L)

    private class Known(val stamp: String, val file: SharedFile)

    private val log = SRLog.create("received")
    private val forgottenFile = File(folder, "forgotten.list")

    // By file name and stamp: a file is only looked into once per version, regardless of source
    private val known = HashMap<String, Known>()

    private fun own(): List<SyncStore.Entry> = folder.listFiles { file -> file.isFile && SyncStore.isOurs(file.name) }.orEmpty()
        .map { file -> SyncStore.Entry(file.name, "${file.lastModified()}:${file.length()}", isShared = false) { file.inputStream() } }

    /** The shared folder and what is here as if they were one, each file in its newest version. */
    inner class Store(private val shared: SyncStore?) : SyncStore {
        override fun list(): List<SyncStore.Entry> {
            val there = shared?.list().orEmpty()
            val here = own()
            if (here.isEmpty()) return there
            val byName = here.associateByTo(LinkedHashMap()) { it.name }
            for (entry in there) {
                val other = byName[entry.name]
                byName[entry.name] = if (other == null || !entry.isStatus || stampOf(entry) >= stampOf(other)) entry else other
            }
            return byName.values.toList()
        }

        override fun write(name: String, content: ByteArray) {
            save(name, content)
            shared?.write(name, content)
        }

        override fun delete(name: String): Boolean {
            val here = File(folder, name).delete()
            val there = shared?.delete(name) ?: false
            return here || there
        }
    }

    /** What is offered to other devices: also what came from a third one, so that it doesn't need to meet all of them. */
    @Volatile
    var store: SyncStore = Store(null)

    override fun list(): List<SharedFile> = store.list().mapNotNull { entry -> describe(entry) }

    override fun isWanted(file: SharedFile): Boolean {
        if (!SyncStore.isOurs(file.name)) return false
        val device = deviceOf(file.name)
        if (device == ownDevice()) return false
        val here = list().firstOrNull { it.name == file.name }
        if (PictureName.parse(file.name) != null) return here == null && device !in forgotten()
        val stamp = Stamp(file.revision, file.updatedAt)
        forgotten()[device]?.let { if (stamp <= it) return false }
        return here == null || (here.hash != file.hash && stamp > Stamp(here.revision, here.updatedAt))
    }

    override fun read(name: String): ByteArray? = if (SyncStore.isOurs(name)) store.list().firstOrNull { it.name == name }?.readBytes() else null

    override fun take(file: SharedFile, content: ByteArray) {
        PictureName.parse(file.name)?.let { picture ->
            if (picture.hash != file.hash || content.size > MAX_PICTURE_SIZE) throw IOException("a picture with the name of another one")
            save(file.name, content)
            return
        }
        val text = content.toString(Charsets.UTF_8)
        val state = try {
            SyncJson.decodeFromString(DeviceState.serializer(), text)
        } catch (_: IllegalArgumentException) {
            null
        }
        val header = if (state != null) Header(state.device, state.updatedAt, state.revision)
        else SyncJson.decodeFromString(Header.serializer(), text)
        if ("${header.device}.json" != file.name) throw IOException("a file with the name of another device")
        if (header.device == ownDevice()) throw IOException("nobody else can write this device's file")
        val actualStamp = Stamp(header.revision, header.updatedAt)
        val claimedStamp = Stamp(file.revision, file.updatedAt)
        if (actualStamp != claimedStamp) throw IOException("a file with a spoofed version")
        // Normal races (Syncthing arrived first, or peer was just forgotten): skip without dropping the connection
        if (forgotten()[header.device]?.let { actualStamp <= it } == true) return
        val here = list().firstOrNull { it.name == file.name }
        if (here != null && actualStamp <= Stamp(here.revision, here.updatedAt)) return
        save(file.name, content)
        if (state != null) deleteOldPictures(state.device, state)
        val forgotten = forgotten()
        if (header.device in forgotten) saveForgotten(forgotten - header.device)
    }

    /** Allows a re-paired device's status file to be accepted even if its revision hasn't grown yet. */
    fun unforget(device: String) {
        val current = forgotten()
        if (device in current) saveForgotten(current - device)
    }

    /** The device isn't used any more. What others still have of it isn't taken again, unless it writes something new. */
    fun forget(device: String) {
        val last = list().firstOrNull { it.name == "$device.json" } ?: return
        saveForgotten(forgotten() + (device to Stamp(last.revision, last.updatedAt)))
    }

    private fun deviceOf(name: String) = PictureName.parse(name)?.device ?: name.removeSuffix(".json")

    private fun cacheKey(entry: SyncStore.Entry) = if (entry.isShared) "s/${entry.name}" else "h/${entry.name}"

    private fun describe(entry: SyncStore.Entry): SharedFile? = synchronized(known) {
        val key = cacheKey(entry)
        known[key]?.takeIf { it.stamp == entry.stamp }?.let { return it.file }
        val content = try {
            entry.readBytes() ?: return null
        } catch (e: IOException) {
            log.warn("cannot read ${entry.name}: ${e.message}")
            return null
        }
        val header = if (!entry.isStatus) null else try {
            SyncJson.decodeFromString(Header.serializer(), content.toString(Charsets.UTF_8))
        } catch (_: IllegalArgumentException) {
            // It may just be written
            return null
        }
        SharedFile(entry.name, PeerTalk.hashOf(content), content.size, header?.revision ?: 0L, header?.updatedAt ?: 0L)
            .also { known[key] = Known(entry.stamp, it) }
    }

    private fun stampOf(entry: SyncStore.Entry): Stamp = describe(entry)?.let { Stamp(it.revision, it.updatedAt) } ?: Stamp(0, -1)

    private fun deleteOldPictures(device: String, state: DeviceState) {
        val used = state.series.values.mapNotNullTo(HashSet()) { it.value?.picture }
        for (entry in own()) PictureName.parse(entry.name)?.let { if (it.device == device && it.hash !in used) File(folder, entry.name).delete() }
    }

    private fun save(name: String, content: ByteArray) {
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("cannot create $folder")
        val part = File(folder, "$name.tmp")
        part.outputStream().use {
            it.write(content)
            it.fd.sync()
        }
        if (!part.renameTo(File(folder, name))) {
            part.delete()
            throw IOException("cannot replace $name")
        }
        // Written twice in the same moment, it would look the same from outside
        synchronized(known) { known.remove("h/$name"); known.remove("s/$name") }
    }

    private fun forgotten(): Map<String, Stamp> = try {
        if (forgottenFile.exists()) SyncJson.decodeFromString(FORGOTTEN, forgottenFile.readText()) else emptyMap()
    } catch (_: IllegalArgumentException) {
        emptyMap()
    }

    private fun saveForgotten(new: Map<String, Stamp>) = save(forgottenFile.name, SyncJson.encodeToString(FORGOTTEN, new).toByteArray())

    private companion object {
        val FORGOTTEN = MapSerializer(String.serializer(), Stamp.serializer())
        const val MAX_PICTURE_SIZE = 1_500_000
    }
}
