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

package org.eu.nl.syu.yareader.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.core.net.toUri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.library.DocumentFolder
import org.eu.nl.syu.yareader.library.FolderAccess
import org.eu.nl.syu.yareader.library.FolderEntry

/** @param folder the address of the library folder, null if there is none. */
class AndroidAudiobookFiles(private val context: Context, private val folder: () -> String?) : AudiobookFiles {

    /** Always by its address, even where its path could be read: books are known by the addresses of their files. */
    override fun library(): FolderAccess? = folder()?.let { DocumentFolder(context.contentResolver, it.toUri()) }

    override fun openCover(address: String): InputStream? {
        val uri = address.toUri()
        return if (uri.scheme.isNullOrEmpty()) File(address).inputStream() else context.contentResolver.openInputStream(uri)
    }

    override fun read(file: FolderEntry): AudioTrackMetadata {
        val uri = file.platformId?.toUri() ?: return audioTrackMetadata(null, file.name)
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.open(uri)
            fun tag(key: Int) = retriever.extractMetadata(key)?.trim()?.ifEmpty { null }
            val tags = AudioFileTags(
                title = tag(MediaMetadataRetriever.METADATA_KEY_TITLE),
                artist = tag(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                album = tag(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                albumArtist = tag(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: tag(MediaMetadataRetriever.METADATA_KEY_AUTHOR),
                trackNumber = parseTrackNumber(tag(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)),
                durationMillis = tag(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            )
            audioTrackMetadata(tags, file.name, retriever.embeddedPicture?.let { savePicture(uri, it) })
        } catch (e: Exception) {
            log.error("can't read the tags of '${file.name}'", e)
            audioTrackMetadata(null, file.name)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun MediaMetadataRetriever.open(uri: Uri) {
        try {
            val file = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return setDataSource(context, uri)
            file.use { if (it.length > 0L) setDataSource(it.fileDescriptor, it.startOffset, it.length) else setDataSource(it.fileDescriptor) }
        } catch (e: Exception) {
            log.warn("can't open '$uri' directly: $e")
            setDataSource(context, uri)
        }
    }

    private fun savePicture(source: Uri, picture: ByteArray): String? {
        val file = File(File(context.cacheDir, "audio_covers").apply { mkdirs() }, "${sha256("$source:${picture.contentHashCode()}")}.jpg")
        return try {
            if (file.length() != picture.size.toLong()) file.writeBytes(picture)
            Uri.fromFile(file).toString()
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object {
        val log = SRLog.create("audiotags")
    }
}
