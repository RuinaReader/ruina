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

package org.eu.nl.syu.yareader.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import java.util.LinkedHashSet
import org.eu.nl.syu.yareader.BuildConfig
import org.eu.nl.syu.yareader.core.SRLog

object SettingsPrefs {
    private val log = SRLog.create("settings.prefs")

    fun persistProperties(context: Context, properties: SRProperties) {
        val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        appPrefs.edit {
            for (entry in properties.entries) {
                putString(normalizeKey(entry.key.toString()), entry.value.toString())
            }
        }
    }

    fun persistTypedPreferences(context: Context, properties: java.util.Properties) {
        val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        appPrefs.edit {
            for ((key, value) in properties) {
                putString(normalizeKey(key.toString()), value.toString())
            }
        }
    }

    fun normalizeKey(key: String): String {
        return legacyKeyMap[key] ?: key
    }

    fun migrateSharedPreferences(sharedPreferences: SharedPreferences): Boolean {
        val currentValues = sharedPreferences.all
        var changed = false
        val editor = sharedPreferences.edit()
        val migratedKeys = ArrayList<String>()

        for ((legacyKey, canonicalKey) in legacyKeyMap) {
            val legacyValue = currentValues[legacyKey] ?: continue
            if (!currentValues.containsKey(canonicalKey)) {
                editor.putAny(canonicalKey, legacyValue)
            }
            editor.remove(legacyKey)
            migratedKeys.add("$legacyKey->$canonicalKey")
            changed = true
        }

        // Everything used to be logged by default. The default is stored as if the user had chosen it.
        if (!BuildConfig.DEBUG && !currentValues.containsKey(PREF_KEY_LOGGING_DEFAULT_LOWERED)) {
            if ("${SettingsManager.LoggingLevel.VERBOSE.code}" == currentValues[PropNames.App.LOGGING_LEVEL]?.toString())
                editor.putString(PropNames.App.LOGGING_LEVEL, "${SettingsManager.LoggingLevel.DEFAULT.code}")
            editor.putString(PREF_KEY_LOGGING_DEFAULT_LOWERED, "1")
            changed = true
        }

        if (migratedKeys.isNotEmpty()) {
            log.info("migrateSharedPreferences(): migrated ${migratedKeys.size} legacy keys: ${migratedKeys.joinToString()}")
        } else {
            log.verbose("migrateSharedPreferences(): no legacy keys found")
        }

        return if (changed) editor.commit() else false
    }

    private const val PREF_KEY_LOGGING_DEFAULT_LOWERED = "app.logging.default.lowered"
    const val PREF_KEY_THEME = "app.ui.theme"
    const val PREF_KEY_LANG = "app.locale.name"
    const val PREF_KEY_FULLSCREEN = "app.fullscreen"
    const val PREF_KEY_TOOLBAR_POS = "app.toolbar.location"
    const val PREF_KEY_SCREEN_ORIENTATION = "app.screen.orientation"
    const val PREF_KEY_LANDSCAPE_PAGES = "app.engine.landscape.pages"
    const val PREF_KEY_GFF = "app.generic.font.families"
    const val PREF_KEY_GFF_SERIF_FONT = "app.generic.font.serif"
    const val PREF_KEY_GFF_SANS_SERIF_FONT = "app.generic.font.sans.serif"
    const val PREF_KEY_GFF_CURSIVE_FONT = "app.generic.font.cursive"
    const val PREF_KEY_GFF_FANTASY_FONT = "app.generic.font.fantasy"
    const val PREF_KEY_GFF_MONOSPACE_FONT = "app.generic.font.monospace"
    const val PREF_KEY_FALLBACK_FONTS = "app.font.fallbacks"
    const val PREF_KEY_SHOW_BOOKMARKS = "app.library.show.bookmarks"
    const val PREF_KEY_VIEW_MODE = "app.view.mode"
    const val PREF_KEY_PAGE_FLIP_ANIM_TYPE = "app.page.anim.type"
    const val PREF_KEY_DOUBLE_TAP_MODE = "app.touch.double.tap.mode"
    const val PREF_KEY_LONG_TAP_MODE = "app.touch.long.tap.mode"
    const val PREF_KEY_ALLOW_VOLUME_KEYS = "app.keys.volume.keys.enabled"
    const val PREF_KEY_HANDLE_LONG_KEY_PRESS = "app.keys.handle.long.press"
    const val PREF_KEY_SCREEN_LOCK = "app.screen.backlight.lock"
    const val PREF_KEY_TSA_ST = "app.touch.screen.actions.st"
    const val PREF_KEY_TSA_LT = "app.touch.screen.actions.lt"
    const val PREF_KEY_TSA_DT = "app.touch.screen.actions.dt"
    const val PREF_KEY_TSA_ST_0 = "app.touch.screen.actions.st.0"
    const val PREF_KEY_TSA_ST_1 = "app.touch.screen.actions.st.1"
    const val PREF_KEY_TSA_ST_2 = "app.touch.screen.actions.st.2"
    const val PREF_KEY_TSA_ST_3 = "app.touch.screen.actions.st.3"
    const val PREF_KEY_TSA_ST_4 = "app.touch.screen.actions.st.4"
    const val PREF_KEY_TSA_ST_5 = "app.touch.screen.actions.st.5"
    const val PREF_KEY_TSA_ST_6 = "app.touch.screen.actions.st.6"
    const val PREF_KEY_TSA_ST_7 = "app.touch.screen.actions.st.7"
    const val PREF_KEY_TSA_ST_8 = "app.touch.screen.actions.st.8"
    const val PREF_KEY_TSA_LT_0 = "app.touch.screen.actions.lt.0"
    const val PREF_KEY_TSA_LT_1 = "app.touch.screen.actions.lt.1"
    const val PREF_KEY_TSA_LT_2 = "app.touch.screen.actions.lt.2"
    const val PREF_KEY_TSA_LT_3 = "app.touch.screen.actions.lt.3"
    const val PREF_KEY_TSA_LT_4 = "app.touch.screen.actions.lt.4"
    const val PREF_KEY_TSA_LT_5 = "app.touch.screen.actions.lt.5"
    const val PREF_KEY_TSA_LT_6 = "app.touch.screen.actions.lt.6"
    const val PREF_KEY_TSA_LT_7 = "app.touch.screen.actions.lt.7"
    const val PREF_KEY_TSA_LT_8 = "app.touch.screen.actions.lt.8"
    const val PREF_KEY_TSA_DT_0 = "app.touch.screen.actions.dt.0"
    const val PREF_KEY_TSA_DT_1 = "app.touch.screen.actions.dt.1"
    const val PREF_KEY_TSA_DT_2 = "app.touch.screen.actions.dt.2"
    const val PREF_KEY_TSA_DT_3 = "app.touch.screen.actions.dt.3"
    const val PREF_KEY_TSA_DT_4 = "app.touch.screen.actions.dt.4"
    const val PREF_KEY_TSA_DT_5 = "app.touch.screen.actions.dt.5"
    const val PREF_KEY_TSA_DT_6 = "app.touch.screen.actions.dt.6"
    const val PREF_KEY_TSA_DT_7 = "app.touch.screen.actions.dt.7"
    const val PREF_KEY_TSA_DT_8 = "app.touch.screen.actions.dt.8"
    const val PREF_KEY_KEYS_SP = "app.key.actions.sp"
    const val PREF_KEY_KEYS_LP = "app.key.actions.lp"
    const val PREF_KEY_KEYS_SP_MENU = "app.key.actions.sp.menu"
    const val PREF_KEY_KEYS_SP_BACK = "app.key.actions.sp.back"
    const val PREF_KEY_KEYS_SP_LEFT = "app.key.actions.sp.left"
    const val PREF_KEY_KEYS_SP_RIGHT = "app.key.actions.sp.right"
    const val PREF_KEY_KEYS_SP_UP = "app.key.actions.sp.up"
    const val PREF_KEY_KEYS_SP_DOWN = "app.key.actions.sp.down"
    const val PREF_KEY_KEYS_SP_SEARCH = "app.key.actions.sp.search"
    const val PREF_KEY_KEYS_SP_PAGE_UP = "app.key.actions.sp.page.up"
    const val PREF_KEY_KEYS_SP_PAGE_DOWN = "app.key.actions.sp.page.down"
    const val PREF_KEY_KEYS_SP_VOLUME_UP = "app.key.actions.sp.volume.up"
    const val PREF_KEY_KEYS_SP_VOLUME_DOWN = "app.key.actions.sp.volume.down"
    const val PREF_KEY_KEYS_SP_CAMERA = "app.key.actions.sp.camera"
    const val PREF_KEY_KEYS_LP_MENU = "app.key.actions.lp.menu"
    const val PREF_KEY_KEYS_LP_BACK = "app.key.actions.lp.back"
    const val PREF_KEY_KEYS_LP_LEFT = "app.key.actions.lp.left"
    const val PREF_KEY_KEYS_LP_RIGHT = "app.key.actions.lp.right"
    const val PREF_KEY_KEYS_LP_UP = "app.key.actions.lp.up"
    const val PREF_KEY_KEYS_LP_DOWN = "app.key.actions.lp.down"
    const val PREF_KEY_KEYS_LP_SEARCH = "app.key.actions.lp.search"
    const val PREF_KEY_KEYS_LP_PAGE_UP = "app.key.actions.lp.page.up"
    const val PREF_KEY_KEYS_LP_PAGE_DOWN = "app.key.actions.lp.page.down"
    const val PREF_KEY_KEYS_LP_VOLUME_UP = "app.key.actions.lp.volume.up"
    const val PREF_KEY_KEYS_LP_VOLUME_DOWN = "app.key.actions.lp.volume.down"
    const val PREF_KEY_KEYS_LP_CAMERA = "app.key.actions.lp.camera"
    const val PREF_KEY_DICTIONARY = "app.dictionary.current"
    const val PREF_KEY_DEBUG_ENABLE_LOG = "app.logging.always"
    const val PREF_KEY_DEBUG_EXPORT_LOGS = "app.logging.export.logs"
    const val PREF_KEY_DEBUG_CLEAR_COVER_CACHE = "app.debug.clear.cover.cache"
    const val PREF_KEY_TTS = "app.tts.entry"
    const val PREF_KEY_TTS_ENGINE = "app.tts.engine"
    const val PREF_KEY_TTS_AUTOSET_LANGUAGE = "app.tts.autoset.language"
    const val PREF_KEY_TTS_LANGUAGE = "app.tts.language"
    const val PREF_KEY_TTS_VOICE = "app.tts.voice"
    const val PREF_KEY_TTS_END_SENTENCE_WORKAROUND = "app.tts.sentence.end.workaround"
    const val PREF_KEY_TTS_USE_DICTIONARY = "app.tts.use.dictionary"
    const val PREF_KEY_TTS_IMPORT_DICT = "app.tts.import.dict"
    const val PREF_KEY_TTS_USE_IMMOBILITY_TIMEOUT = "app.tts.use.immobility.timeout"
    const val PREF_KEY_TTS_IMMOBILITY_TIMEOUT_VALUE = "app.tts.immobility.timeout.value"
    const val PREF_KEY_STARTUP_ACTION = "app.startup.action"
    const val PREF_BRIGHTNESS_CONTROL_TYPE = "app.brightness.control.type"
    const val PREF_KEY_BACKUP_EXPORT_READING_INFO = "app.backup.export.reading.info"
    const val PREF_KEY_BACKUP_IMPORT_READING_INFO = "app.backup.import.reading.info"
    const val PREF_KEY_IGNORE_READING_TIME_WHEN_FINISHED = "app.ignore.reading.time.when.finished"
    const val PREF_KEY_AUDIOBOOKS_ENABLED = "app.audiobooks.enabled"
    const val PREF_KEY_BOOK_COLORS_OFFERED = "app.ui.theme.color.book.offered"
    const val PREF_KEY_OVERVIEW_PALETTE_SWATCH = "app.overview.palette.swatch"
    const val PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS = "app.overview.palette.brightness"
    const val PREF_KEY_LIBRARY_REMEMBER_FILTER = "app.library.remember.filter"
    const val PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY = "app.library.remember.search.query"
    const val PREF_KEY_LIBRARY_REMEMBER_LAST_TAB = "app.library.remember.last.tab"
    const val PREF_KEY_LIBRARY_SEARCH_QUERY = "app.library.search.query"
    const val PREF_KEY_LIBRARY_LAST_TAB = "app.library.last.tab"
    const val PREF_KEY_LIBRARY_FILTERS = "app.library.filters"
    const val PREF_KEY_LIBRARY_SORT_TYPE = "app.library.sort.type"
    const val PREF_KEY_LIBRARY_SORT_DESC = "app.library.sort.desc"
    const val PREF_KEY_ONBOARDING_COMPLETE = "app.onboarding.complete"

    private val legacyKeyMap: Map<String, String> by lazy {
        mapOf(
            "pref_theme" to PREF_KEY_THEME,
            "pref_language" to PREF_KEY_LANG,
            "pref_fullscreen" to PREF_KEY_FULLSCREEN,
            "pref_toolbar_position" to PREF_KEY_TOOLBAR_POS,
            "pref_screen_orientation" to PREF_KEY_SCREEN_ORIENTATION,
            "pref_landscape_pages" to PREF_KEY_LANDSCAPE_PAGES,
            "generic_font_families" to PREF_KEY_GFF,
            "pref_gff_serif_font" to PREF_KEY_GFF_SERIF_FONT,
            "pref_gff_sans_serif_font" to PREF_KEY_GFF_SANS_SERIF_FONT,
            "pref_gff_cursive_font" to PREF_KEY_GFF_CURSIVE_FONT,
            "pref_gff_fantasy_font" to PREF_KEY_GFF_FANTASY_FONT,
            "pref_gff_monospace_font" to PREF_KEY_GFF_MONOSPACE_FONT,
            "pref_fallback_fonts" to PREF_KEY_FALLBACK_FONTS,
            "pref_show_bookmarks" to PREF_KEY_SHOW_BOOKMARKS,
            "pref_viewMode" to PREF_KEY_VIEW_MODE,
            "pref_page_flip_anim_type" to PREF_KEY_PAGE_FLIP_ANIM_TYPE,
            "pref_dbltap_mode" to PREF_KEY_DOUBLE_TAP_MODE,
            "pref_longtap_mode" to PREF_KEY_LONG_TAP_MODE,
            "pref_allow_volume_keys" to PREF_KEY_ALLOW_VOLUME_KEYS,
            "pref_handle_long_key_press" to PREF_KEY_HANDLE_LONG_KEY_PRESS,
            "pref_screen_lock_duration" to PREF_KEY_SCREEN_LOCK,
            "touch_screen_actions_st" to PREF_KEY_TSA_ST,
            "touch_screen_actions_lt" to PREF_KEY_TSA_LT,
            "touch_screen_actions_dt" to PREF_KEY_TSA_DT,
            "pref_tsa_st_0" to PREF_KEY_TSA_ST_0,
            "pref_tsa_st_1" to PREF_KEY_TSA_ST_1,
            "pref_tsa_st_2" to PREF_KEY_TSA_ST_2,
            "pref_tsa_st_3" to PREF_KEY_TSA_ST_3,
            "pref_tsa_st_4" to PREF_KEY_TSA_ST_4,
            "pref_tsa_st_5" to PREF_KEY_TSA_ST_5,
            "pref_tsa_st_6" to PREF_KEY_TSA_ST_6,
            "pref_tsa_st_7" to PREF_KEY_TSA_ST_7,
            "pref_tsa_st_8" to PREF_KEY_TSA_ST_8,
            "pref_tsa_lt_0" to PREF_KEY_TSA_LT_0,
            "pref_tsa_lt_1" to PREF_KEY_TSA_LT_1,
            "pref_tsa_lt_2" to PREF_KEY_TSA_LT_2,
            "pref_tsa_lt_3" to PREF_KEY_TSA_LT_3,
            "pref_tsa_lt_4" to PREF_KEY_TSA_LT_4,
            "pref_tsa_lt_5" to PREF_KEY_TSA_LT_5,
            "pref_tsa_lt_6" to PREF_KEY_TSA_LT_6,
            "pref_tsa_lt_7" to PREF_KEY_TSA_LT_7,
            "pref_tsa_lt_8" to PREF_KEY_TSA_LT_8,
            "pref_tsa_dt_0" to PREF_KEY_TSA_DT_0,
            "pref_tsa_dt_1" to PREF_KEY_TSA_DT_1,
            "pref_tsa_dt_2" to PREF_KEY_TSA_DT_2,
            "pref_tsa_dt_3" to PREF_KEY_TSA_DT_3,
            "pref_tsa_dt_4" to PREF_KEY_TSA_DT_4,
            "pref_tsa_dt_5" to PREF_KEY_TSA_DT_5,
            "pref_tsa_dt_6" to PREF_KEY_TSA_DT_6,
            "pref_tsa_dt_7" to PREF_KEY_TSA_DT_7,
            "pref_tsa_dt_8" to PREF_KEY_TSA_DT_8,
            "keys_actions_sp" to PREF_KEY_KEYS_SP,
            "keys_actions_lp" to PREF_KEY_KEYS_LP,
            "pref_keys_sp_menu" to PREF_KEY_KEYS_SP_MENU,
            "pref_keys_sp_back" to PREF_KEY_KEYS_SP_BACK,
            "pref_keys_sp_left" to PREF_KEY_KEYS_SP_LEFT,
            "pref_keys_sp_right" to PREF_KEY_KEYS_SP_RIGHT,
            "pref_keys_sp_up" to PREF_KEY_KEYS_SP_UP,
            "pref_keys_sp_down" to PREF_KEY_KEYS_SP_DOWN,
            "pref_keys_sp_search" to PREF_KEY_KEYS_SP_SEARCH,
            "pref_keys_sp_page_up" to PREF_KEY_KEYS_SP_PAGE_UP,
            "pref_keys_sp_page_down" to PREF_KEY_KEYS_SP_PAGE_DOWN,
            "pref_keys_sp_volume_up" to PREF_KEY_KEYS_SP_VOLUME_UP,
            "pref_keys_sp_volume_down" to PREF_KEY_KEYS_SP_VOLUME_DOWN,
            "pref_keys_sp_camera" to PREF_KEY_KEYS_SP_CAMERA,
            "pref_keys_lp_menu" to PREF_KEY_KEYS_LP_MENU,
            "pref_keys_lp_back" to PREF_KEY_KEYS_LP_BACK,
            "pref_keys_lp_left" to PREF_KEY_KEYS_LP_LEFT,
            "pref_keys_lp_right" to PREF_KEY_KEYS_LP_RIGHT,
            "pref_keys_lp_up" to PREF_KEY_KEYS_LP_UP,
            "pref_keys_lp_down" to PREF_KEY_KEYS_LP_DOWN,
            "pref_keys_lp_search" to PREF_KEY_KEYS_LP_SEARCH,
            "pref_keys_lp_page_up" to PREF_KEY_KEYS_LP_PAGE_UP,
            "pref_keys_lp_page_down" to PREF_KEY_KEYS_LP_PAGE_DOWN,
            "pref_keys_lp_volume_up" to PREF_KEY_KEYS_LP_VOLUME_UP,
            "pref_keys_lp_volume_down" to PREF_KEY_KEYS_LP_VOLUME_DOWN,
            "pref_keys_lp_camera" to PREF_KEY_KEYS_LP_CAMERA,
            "pref_dictionary" to PREF_KEY_DICTIONARY,
            "pref_enable_log" to PREF_KEY_DEBUG_ENABLE_LOG,
            "pref_export_logs" to PREF_KEY_DEBUG_EXPORT_LOGS,
            "pref_clear_cover_cache" to PREF_KEY_DEBUG_CLEAR_COVER_CACHE,
            "pref_tts_entry" to PREF_KEY_TTS,
            "pref_tts_engine" to PREF_KEY_TTS_ENGINE,
            "pref_tts_autoset_language" to PREF_KEY_TTS_AUTOSET_LANGUAGE,
            "pref_tts_language" to PREF_KEY_TTS_LANGUAGE,
            "pref_tts_voice" to PREF_KEY_TTS_VOICE,
            "pref_tts_sentence_end_workaround" to PREF_KEY_TTS_END_SENTENCE_WORKAROUND,
            "pref_tts_use_dictionary" to PREF_KEY_TTS_USE_DICTIONARY,
            "pref_tts_import_dict" to PREF_KEY_TTS_IMPORT_DICT,
            "pref_tts_use_immobility_timeout" to PREF_KEY_TTS_USE_IMMOBILITY_TIMEOUT,
            "pref_tts_immobility_timeout_value" to PREF_KEY_TTS_IMMOBILITY_TIMEOUT_VALUE,
            "pref_startup_action" to PREF_KEY_STARTUP_ACTION,
            "pref_brightness_control_type" to PREF_BRIGHTNESS_CONTROL_TYPE,
            "pref_export_reading_info" to PREF_KEY_BACKUP_EXPORT_READING_INFO,
            "pref_import_reading_info" to PREF_KEY_BACKUP_IMPORT_READING_INFO,
            "pref_ignore_reading_time_when_finished" to PREF_KEY_IGNORE_READING_TIME_WHEN_FINISHED,
            "pref_overview_palette_swatch" to PREF_KEY_OVERVIEW_PALETTE_SWATCH,
            "pref_overview_palette_brightness" to PREF_KEY_OVERVIEW_PALETTE_BRIGHTNESS,
            "pref_library_remember_filter" to PREF_KEY_LIBRARY_REMEMBER_FILTER,
            "pref_library_remember_search_query" to PREF_KEY_LIBRARY_REMEMBER_SEARCH_QUERY,
            "pref_library_remember_last_tab" to PREF_KEY_LIBRARY_REMEMBER_LAST_TAB,
            "pref_library_search_query" to PREF_KEY_LIBRARY_SEARCH_QUERY,
            "pref_library_last_tab" to PREF_KEY_LIBRARY_LAST_TAB,
            "pref_library_filters" to PREF_KEY_LIBRARY_FILTERS,
            "pref_library_sort_type" to PREF_KEY_LIBRARY_SORT_TYPE,
            "pref_library_sort_desc" to PREF_KEY_LIBRARY_SORT_DESC,
            "pref_onboarding_complete" to PREF_KEY_ONBOARDING_COMPLETE,
        )
    }

    private fun SharedPreferences.Editor.putAny(key: String, value: Any?) {
        when (value) {
            null -> remove(key)
            is Boolean -> putBoolean(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            is Float -> putFloat(key, value)
            is Set<*> -> {
                val values = value.filterIsInstance<String>().toCollection(LinkedHashSet())
                putStringSet(key, values)
            }
            else -> putString(key, value.toString())
        }
    }
}
