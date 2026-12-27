/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

import org.eu.nl.syu.yareader.settings.PropNames

/** What the status bar of the reader can show. The engine knows them by [id]. */
enum class StatusBarItem(val id: String) {
    TITLE("title"),
    AUTHOR("author"),
    CHAPTER("chapter"),
    PAGE("page"),
    PERCENT("percent"),
    CHAPTER_LEFT("chapter.left"),
    CLOCK("clock"),
    BATTERY("battery"),
    BATTERY_PERCENT("battery.percent")
}

/** A part of the status bar, and the setting that says what is in it. */
enum class StatusBarSlot(val property: String) {
    LEFT(PropNames.Engine.PROP_STATUS_ITEMS_LEFT),
    CENTER(PropNames.Engine.PROP_STATUS_ITEMS_CENTER),
    RIGHT(PropNames.Engine.PROP_STATUS_ITEMS_RIGHT)
}

/** Which things the status bar of the reader shows, and where. */
data class StatusBarLayout(
    val left: List<StatusBarItem>,
    val center: List<StatusBarItem>,
    val right: List<StatusBarItem>
) {
    operator fun get(slot: StatusBarSlot): List<StatusBarItem> = when (slot) {
        StatusBarSlot.LEFT -> left
        StatusBarSlot.CENTER -> center
        StatusBarSlot.RIGHT -> right
    }

    operator fun contains(item: StatusBarItem): Boolean = StatusBarSlot.entries.any { item in this[it] }

    /** Puts [item] at the end of this [slot], or takes it out if it is there already. It is never in two places. */
    fun toggled(item: StatusBarItem, slot: StatusBarSlot): StatusBarLayout {
        fun itemsOf(other: StatusBarSlot): List<StatusBarItem> {
            val rest = this[other] - item
            return if (other == slot && item !in this[slot]) rest + item else rest
        }
        return StatusBarLayout(itemsOf(StatusBarSlot.LEFT), itemsOf(StatusBarSlot.CENTER), itemsOf(StatusBarSlot.RIGHT))
    }

    /** As it is saved. */
    fun toProperties(): Map<String, String> =
        StatusBarSlot.entries.associate { slot -> slot.property to this[slot].joinToString(",") { it.id } }

    companion object {
        /** Reads the saved layout. What is unknown is ignored, it may be from a newer version. */
        fun from(property: (String) -> String?): StatusBarLayout {
            fun itemsOf(slot: StatusBarSlot) = property(slot.property).orEmpty().split(',').mapNotNull { id ->
                StatusBarItem.entries.firstOrNull { it.id == id.trim() }
            }
            return StatusBarLayout(itemsOf(StatusBarSlot.LEFT), itemsOf(StatusBarSlot.CENTER), itemsOf(StatusBarSlot.RIGHT))
        }

        /**
         * To start with. There used to be only a switch for each thing: [isOn] says how it was set,
         * or null if nobody touched it.
         */
        fun fromSwitches(isOn: (String) -> Boolean?): StatusBarLayout {
            val hasBattery = isOn(PropNames.Engine.PROP_SHOW_BATTERY) != false
            return StatusBarLayout(
                left = listOfNotNull(
                    StatusBarItem.CLOCK.takeIf { isOn(PropNames.Engine.PROP_SHOW_TIME) != false },
                    StatusBarItem.BATTERY.takeIf { hasBattery },
                    StatusBarItem.BATTERY_PERCENT.takeIf { hasBattery && isOn(PropNames.Engine.PROP_SHOW_BATTERY_PERCENT) == true }
                ),
                center = listOfNotNull(
                    StatusBarItem.TITLE.takeIf { isOn(PropNames.Engine.PROP_SHOW_TITLE) != false }
                ),
                right = listOfNotNull(
                    StatusBarItem.PAGE.takeIf { isOn(PropNames.Engine.PROP_SHOW_PAGE_COUNT) != false },
                    StatusBarItem.PERCENT.takeIf { isOn(PropNames.Engine.PROP_SHOW_POS_PERCENT) == true }
                )
            )
        }
    }
}
