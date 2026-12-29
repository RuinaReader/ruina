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

package org.eu.nl.syu.yareader.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackupFileNamesTest {
    private val twoDays = TimeUnit.DAYS.toMillis(2)

    private fun kept(names: List<String>, count: Int, interval: Long) = names - BackupFileNames.outdatedAutoBackups(names, count, interval).toSet()

    @Test
    fun knowsItsOwnFilesWhateverAndroidHasAddedToTheName() {
        assertTrue(BackupFileNames.isAutoBackupFileName(BackupFileNames.fileName(auto = true)))
        assertTrue(BackupFileNames.isAutoBackupFileName("yareader_2026-12-16_13-51-05_auto.json.gz.json"))
        assertTrue(BackupFileNames.isAutoBackupFileName("yareader_2026-04-02_22-16-04_auto (1).json"))
        assertTrue(BackupFileNames.isAutoBackupFileName("ruina_2027-01-02_22-16-04_auto (1).json"))
    }

    @Test
    fun leavesAloneWhatTheUserHasMade() {
        val names = listOf(BackupFileNames.fileName(auto = false), "yareader_2026-04-05_20-29-50.json", "my_auto.json", "yareader_auto.json.gz")
        names.forEach { assertFalse(it, BackupFileNames.isAutoBackupFileName(it)) }
        assertEquals(emptyList<String>(), BackupFileNames.outdatedAutoBackups(names, 1, twoDays))
    }

    @Test
    fun manyOnOneDayDoNotDisplaceTheOlderOnes() {
        val spaced = listOf("12-16_13-51-05", "12-18_13-51-30", "12-20_10-47-11", "12-22_10-49-33", "12-24_10-49-40")
        val sameDay = listOf("12-25_10-10-59", "12-25_10-25-49", "12-25_11-02-48", "12-25_11-03-00")
        val names = (spaced + sameDay).map { "yareader_2026-${it}_auto.json.gz.json" }
        assertEquals(
            listOf("12-18_13-51-30", "12-20_10-47-11", "12-22_10-49-33", "12-24_10-49-40", "12-25_11-03-00"),
            kept(names, 5, twoDays).map { it.removePrefix("yareader_2026-").removeSuffix("_auto.json.gz.json") }
        )
    }

    @Test
    fun alwaysKeepsTheNewest() {
        val names = listOf("yareader_2026-12-24_10-49-40_auto.json.gz", "yareader_2026-12-25_11-03-00_auto.json.gz")
        assertEquals(names.takeLast(1), kept(names, 0, twoDays))
        assertEquals(names, kept(names, 5, 0L))
    }

    @Test
    fun leavesTheBackupsOfOtherDevicesAlone() {
        val old = listOf("yareader_2026-12-20_10-49-40_auto.json.gz", "ruina_2026-12-22_10-49-40_auto.json.gz")
        val mine = listOf("ruina_2026-12-24_10-49-40_auto_ab12cd.json.gz", "ruina_2026-12-26_10-49-40_auto_ab12cd (1).json.gz")
        val theirs = listOf("ruina_2026-12-21_10-49-40_auto_00ff00.json.gz", "ruina_2026-12-27_10-49-40_auto_00ff00.json.gz")
        assertEquals((old + mine.take(1)).toSet(), BackupFileNames.outdatedAutoBackups(old + mine + theirs, 1, twoDays, "ab12cd").toSet())
        assertTrue(BackupFileNames.isAutoBackupFileName(BackupFileNames.fileName(auto = true, device = "ab12cd")))
    }
}
