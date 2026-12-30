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

package org.eu.nl.syu.yareader.settings

import android.content.Context
import android.util.TypedValue
import kotlin.math.roundToInt

/** The settings of the app, in Android's preference file `settings`. */
fun androidSettings(context: Context, listener: SettingsManager.OnSettingsChangeListener? = null) =
    SettingsManager(PreferencesStore(context, "settings"), AndroidScreenUnits(context), listener)

class AndroidScreenUnits(context: Context) : ScreenUnits {
    // The one of the app is the same for its windows and services, so they agree about the density
    private val resources = context.applicationContext.resources

    override val smallestWidthDp: Int
        get() = resources.configuration.smallestScreenWidthDp

    override fun dpToPx(dp: Int) = dp * resources.displayMetrics.density

    override fun spToPx(sp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)

    override val fontSize get() = spToPx(FONT_SIZE_SP).roundToInt()

    private companion object {
        const val FONT_SIZE_SP = 20f
    }
}
