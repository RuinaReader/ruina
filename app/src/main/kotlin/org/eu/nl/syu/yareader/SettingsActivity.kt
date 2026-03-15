/*
 * book reader based on crengine-ng
 * Copyright (C) 2024,2025 by Aleksey Chernov <valexlin@gmail.com>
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

package org.eu.nl.syu.yareader

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import org.eu.nl.syu.yareader.ui.screens.settings.SettingsScreen
import org.eu.nl.syu.yareader.ui.theme.YAReaderTheme
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import androidx.core.content.edit

class SettingsActivity : ComponentActivity() {

    private val viewModel: SettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val props by viewModel.properties.collectAsState()
            val themeCode = props.getProperty(PREF_KEY_THEME, "DAYNIGHT") ?: "DAYNIGHT"
            val theme = remember(themeCode) {
                try {
                    SettingsManager.Theme.valueOf(themeCode)
                } catch (e: Exception) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                        SettingsManager.Theme.DAYNIGHT
                    else
                        SettingsManager.Theme.LIGHT
                }
            }
            
            YAReaderTheme(themeMode = theme) {
                SettingsScreen(
                    viewModel = viewModel,
                    onBack = { finish() }
                )
            }
        }
    }

    private fun updateActivityTheme(themeCode: String) {
        val theme = try {
            SettingsManager.Theme.valueOf(themeCode)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                SettingsManager.Theme.DAYNIGHT
            else
                SettingsManager.Theme.LIGHT
        }
        // Themes are handled by YAReaderTheme in Compose,
        // but we might need to update the activity theme resid if we still use some system-level styling.
        // For now, let's just make sure YAReaderTheme responds to it.
    }

    companion object {
        private val log = SRLog.create("settings")

        fun persistProperties(context: Context, properties: SRProperties) {
            val appPrefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            appPrefs.edit {
                for (entry in properties.entries) {
                    putString(entry.key.toString(), entry.value.toString())
                }
            }
        }

        const val PREF_KEY_THEME = "pref_theme"
        const val PREF_KEY_LANG = "pref_language"
        const val PREF_KEY_FULLSCREEN = "pref_fullscreen"
        const val PREF_KEY_TOOLBAR_POS = "pref_toolbar_position"
        const val PREF_KEY_SCREEN_ORIENTATION = "pref_screen_orientation"
        const val PREF_KEY_LANDSCAPE_PAGES = "pref_landscape_pages"
        const val PREF_KEY_GFF = "generic_font_families"
        const val PREF_KEY_GFF_SERIF_FONT = "pref_gff_serif_font"
        const val PREF_KEY_GFF_SANS_SERIF_FONT = "pref_gff_sans_serif_font"
        const val PREF_KEY_GFF_CURSIVE_FONT = "pref_gff_cursive_font"
        const val PREF_KEY_GFF_FANTASY_FONT = "pref_gff_fantasy_font"
        const val PREF_KEY_GFF_MONOSPACE_FONT = "pref_gff_monospace_font"
        const val PREF_KEY_FALLBACK_FONTS = "pref_fallback_fonts"
        const val PREF_KEY_SHOW_BOOKMARKS = "pref_show_bookmarks"
        const val PREF_KEY_VIEW_MODE = "pref_viewMode"
        const val PREF_KEY_PAGE_FLIP_ANIM_TYPE = "pref_page_flip_anim_type"
        const val PREF_KEY_DOUBLE_TAP_MODE = "pref_dbltap_mode"
        const val PREF_KEY_LONG_TAP_MODE = "pref_longtap_mode"
        const val PREF_KEY_ALLOW_VOLUME_KEYS = "pref_allow_volume_keys"
        const val PREF_KEY_HANDLE_LONG_KEY_PRESS = "pref_handle_long_key_press"
        const val PREF_KEY_SCREEN_LOCK = "pref_screen_lock_duration"
        const val PREF_KEY_TSA_ST = "touch_screen_actions_st"
        const val PREF_KEY_TSA_LT = "touch_screen_actions_lt"
        const val PREF_KEY_TSA_DT = "touch_screen_actions_dt"
        const val PREF_KEY_TSA_ST_0 = "pref_tsa_st_0"
        const val PREF_KEY_TSA_ST_1 = "pref_tsa_st_1"
        const val PREF_KEY_TSA_ST_2 = "pref_tsa_st_2"
        const val PREF_KEY_TSA_ST_3 = "pref_tsa_st_3"
        const val PREF_KEY_TSA_ST_4 = "pref_tsa_st_4"
        const val PREF_KEY_TSA_ST_5 = "pref_tsa_st_5"
        const val PREF_KEY_TSA_ST_6 = "pref_tsa_st_6"
        const val PREF_KEY_TSA_ST_7 = "pref_tsa_st_7"
        const val PREF_KEY_TSA_ST_8 = "pref_tsa_st_8"
        const val PREF_KEY_TSA_LT_0 = "pref_tsa_lt_0"
        const val PREF_KEY_TSA_LT_1 = "pref_tsa_lt_1"
        const val PREF_KEY_TSA_LT_2 = "pref_tsa_lt_2"
        const val PREF_KEY_TSA_LT_3 = "pref_tsa_lt_3"
        const val PREF_KEY_TSA_LT_4 = "pref_tsa_lt_4"
        const val PREF_KEY_TSA_LT_5 = "pref_tsa_lt_5"
        const val PREF_KEY_TSA_LT_6 = "pref_tsa_lt_6"
        const val PREF_KEY_TSA_LT_7 = "pref_tsa_lt_7"
        const val PREF_KEY_TSA_LT_8 = "pref_tsa_lt_8"
        const val PREF_KEY_TSA_DT_0 = "pref_tsa_dt_0"
        const val PREF_KEY_TSA_DT_1 = "pref_tsa_dt_1"
        const val PREF_KEY_TSA_DT_2 = "pref_tsa_dt_2"
        const val PREF_KEY_TSA_DT_3 = "pref_tsa_dt_3"
        const val PREF_KEY_TSA_DT_4 = "pref_tsa_dt_4"
        const val PREF_KEY_TSA_DT_5 = "pref_tsa_dt_5"
        const val PREF_KEY_TSA_DT_6 = "pref_tsa_dt_6"
        const val PREF_KEY_TSA_DT_7 = "pref_tsa_dt_7"
        const val PREF_KEY_TSA_DT_8 = "pref_tsa_dt_8"
        const val PREF_KEY_KEYS_SP = "keys_actions_sp"
        const val PREF_KEY_KEYS_LP = "keys_actions_lp"
        const val PREF_KEY_KEYS_SP_MENU = "pref_keys_sp_menu"
        const val PREF_KEY_KEYS_SP_BACK = "pref_keys_sp_back"
        const val PREF_KEY_KEYS_SP_LEFT = "pref_keys_sp_left"
        const val PREF_KEY_KEYS_SP_RIGHT = "pref_keys_sp_right"
        const val PREF_KEY_KEYS_SP_UP = "pref_keys_sp_up"
        const val PREF_KEY_KEYS_SP_DOWN = "pref_keys_sp_down"
        const val PREF_KEY_KEYS_SP_SEARCH = "pref_keys_sp_search"
        const val PREF_KEY_KEYS_SP_PAGE_UP = "pref_keys_sp_page_up"
        const val PREF_KEY_KEYS_SP_PAGE_DOWN = "pref_keys_sp_page_down"
        const val PREF_KEY_KEYS_SP_VOLUME_UP = "pref_keys_sp_volume_up"
        const val PREF_KEY_KEYS_SP_VOLUME_DOWN = "pref_keys_sp_volume_down"
        const val PREF_KEY_KEYS_SP_CAMERA = "pref_keys_sp_camera"
        const val PREF_KEY_KEYS_LP_MENU = "pref_keys_lp_menu"
        const val PREF_KEY_KEYS_LP_BACK = "pref_keys_lp_back"
        const val PREF_KEY_KEYS_LP_LEFT = "pref_keys_lp_left"
        const val PREF_KEY_KEYS_LP_RIGHT = "pref_keys_lp_right"
        const val PREF_KEY_KEYS_LP_UP = "pref_keys_lp_up"
        const val PREF_KEY_KEYS_LP_DOWN = "pref_keys_lp_down"
        const val PREF_KEY_KEYS_LP_SEARCH = "pref_keys_lp_search"
        const val PREF_KEY_KEYS_LP_PAGE_UP = "pref_keys_lp_page_up"
        const val PREF_KEY_KEYS_LP_PAGE_DOWN = "pref_keys_lp_page_down"
        const val PREF_KEY_KEYS_LP_VOLUME_UP = "pref_keys_lp_volume_up"
        const val PREF_KEY_KEYS_LP_VOLUME_DOWN = "pref_keys_lp_volume_down"
        const val PREF_KEY_KEYS_LP_CAMERA = "pref_keys_lp_camera"
        const val PREF_KEY_DICTIONARY = "pref_dictionary"
        const val PREF_KEY_DEBUG_ENABLE_LOG = "pref_enable_log"
        const val PREF_KEY_DEBUG_EXPORT_LOGS = "pref_export_logs"
        const val PREF_KEY_DEBUG_CLEAR_COVER_CACHE = "pref_clear_cover_cache"
        const val PREF_KEY_TTS = "pref_tts_entry"
        const val PREF_KEY_TTS_ENGINE = "pref_tts_engine"
        const val PREF_KEY_TTS_AUTOSET_LANGUAGE = "pref_tts_autoset_language"
        const val PREF_KEY_TTS_LANGUAGE = "pref_tts_language"
        const val PREF_KEY_TTS_VOICE = "pref_tts_voice"
        const val PREF_KEY_TTS_END_SENTENCE_WORKAROUND = "pref_tts_sentence_end_workaround"
        const val PREF_KEY_TTS_USE_DICTIONARY = "pref_tts_use_dictionary"
        const val PREF_KEY_TTS_IMPORT_DICT = "pref_tts_import_dict"
        const val PREF_KEY_TTS_USE_IMMOBILITY_TIMEOUT = "pref_tts_use_immobility_timeout"
        const val PREF_KEY_TTS_IMMOBILITY_TIMEOUT_VALUE = "pref_tts_immobility_timeout_value"
        const val PREF_KEY_STARTUP_ACTION = "pref_startup_action"
        const val PREF_BRIGHTNESS_CONTROL_TYPE = "pref_brightness_control_type"
        const val PREF_KEY_BACKUP_EXPORT_READING_INFO = "pref_export_reading_info"
        const val PREF_KEY_BACKUP_IMPORT_READING_INFO = "pref_import_reading_info"

        interface SettingsFragmentStorageHolder {
            fun setProperties(props: SRProperties)
            fun resetToDefaults()
        }

        // Keep legacy data storage for compatibility if needed, but it's largely unused now
        class CREPropsDataStorage(val context: Context, val properties: SRProperties) : androidx.preference.PreferenceDataStore()
    }
}