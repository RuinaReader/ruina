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
package org.eu.nl.syu.yareader.sync

import java.io.File
import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StateFilesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Serializable
    private data class Sample(val id: String, val rev: Int)

    @Test
    fun recoversFromBackupAndPreservesDamagedFile() {
        val file = File(temp.root, "memory.json")
        StateFiles.write(file, Sample.serializer(), Sample("dev-1", 1), backupPrevious = false)
        assertFalse(File(file.path + ".bak").exists())

        StateFiles.write(file, Sample.serializer(), Sample("dev-1", 2), backupPrevious = true)
        assertTrue(File(file.path + ".bak").exists())

        // Corrupt the main file
        file.writeText("{corrupt")
        val recovered = StateFiles.read(file, Sample.serializer(), "sample")
        assertEquals(Sample("dev-1", 1), recovered?.first)
        assertFalse("recovered from backup must report main invalid", recovered!!.second)
        assertEquals("{corrupt", File(file.path + ".damaged").readText())

        // Writing a new good state must NOT overwrite .bak with the corrupt file
        StateFiles.write(file, Sample.serializer(), Sample("dev-1", 3), backupPrevious = recovered.second)
        assertEquals(Sample("dev-1", 1), StateFiles.read(File(file.path + ".bak"), Sample.serializer(), "bak")?.first)
    }

    @Test
    fun damagedWithoutBackupReturnsNullAndSavesDamaged() {
        val file = File(temp.root, "direct.json")
        file.writeText("not-json")
        assertNull(StateFiles.read(file, Sample.serializer(), "direct"))
        assertEquals("not-json", File(file.path + ".damaged").readText())
    }
}
