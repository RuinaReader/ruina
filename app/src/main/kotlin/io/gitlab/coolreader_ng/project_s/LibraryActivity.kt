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

package io.gitlab.coolreader_ng.project_s

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import io.gitlab.coolreader_ng.genrescollection.GenresCollection
import io.gitlab.coolreader_ng.project_s.db.DBServiceAccessor
import io.gitlab.coolreader_ng.project_s.ui.screens.LibraryScreen
import io.gitlab.coolreader_ng.project_s.ui.theme.LxReaderTheme
import io.gitlab.coolreader_ng.project_s.viewmodel.MainViewModel
import java.io.File
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import io.gitlab.coolreader_ng.project_s.ui.screens.FragmentHost
import androidx.compose.runtime.remember
import android.view.View
import android.widget.ImageButton
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.fragment.app.FragmentTransaction

class LibraryActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private var mSettingsManager: SettingsManager? = null
    private val settings: SRProperties
        get() = viewModel.settings.value
    
    private val mDBServiceAccessor = DBServiceAccessor(this)
    private var mEngineObjects: ReaderEngineObjectsAccessor.EngineObjects? = null
    private var mFinishWhenOpeningBook = false
    private var mBookCoverManager: BookCoverManager? = null
    private var mCurrentThemeResId: Int = -1

    private val mAppSettingsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            log.debug("received action: $action")
            when (action) {
                "${ReaderActivity::class.qualifiedName}.action" -> {
                    val appAction = intent.getStringExtra("action")
                    log.debug("received app action: $appAction")
                    if (appAction == "finish") {
                        log.debug("finish this activity")
                        this@LibraryActivity.finish()
                    }
                }

                "${SettingsActivity::class.qualifiedName}.get_settings" -> {
                    val bundle = intent.getBundleExtra("settings")
                    val props = bundle?.let { SRProperties(it) } ?: SRProperties()
                    if (props.isNotEmpty()) {
                        // new settings received from Settings activity
                        val changedProps =
                            props.diff(mSettingsManager?.properties ?: SRProperties())
                        log.debug("New settings received (size=${changedProps.size})")
                        mSettingsManager?.putSettings(changedProps, true)
                    } else {
                        // Canceled, do nothing
                        log.debug("Settings: canceled")
                    }
                }
            }
        }
    }

    override fun setTheme(resId: Int) {
        super.setTheme(resId)
        mCurrentThemeResId = resId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        log.debug("onCreate()")
        savedInstanceState?.let {
            mFinishWhenOpeningBook = it.getBoolean("finishWhenOpeningBook", false)
        }
        intent?.let {
            mFinishWhenOpeningBook = it.getBooleanExtra("finishWhenOpeningBook", false)
        }
        mSettingsManager = SettingsManager(this, object : SettingsManager.OnSettingsChangeListener {
            override fun onSettingsChanged(props: SRProperties, oldProps: SRProperties?) {
                // Firstly apply this activity options
                val changedProps = if (oldProps != null) props.diff(oldProps) else props
                for (prop in changedProps) {
                    onAppSettingChanged(prop.key.toString(), prop.value.toString())
                }
            }
        })
        val themeCode = mSettingsManager?.properties?.getProperty(PropNames.App.THEME)
        themeCode?.let { setActivityTheme(it) }
        val ifaceLangTag = mSettingsManager?.properties?.getProperty(PropNames.App.LOCALE)
        ifaceLangTag?.let { setLanguage(it) }

        enableEdgeToEdge()

        // Only after theme & language is set we can init UI
        super.onCreate(savedInstanceState)

        Utils.retrieveAndUseDPI(this)

        // bind to DBService
        mDBServiceAccessor.bind()

        StorageEnumerator.scan(this)
        for (entry in StorageEnumerator.storageEntries)
            log.verbose("storage entry: $entry")
        // get engine objects
        val engineObjects = ReaderEngineObjectsAccessor.leaseEngineObjects()
        // init objects this activity
        engineObjects.crEngineNGBinding?.setupEngineData(this)
        // Register non-system fonts in external storage
        for (entry in StorageEnumerator.storageEntries) {
            engineObjects.crEngineNGBinding?.initFontsFromDir(File(entry.path, "fonts"))
        }
        mEngineObjects = engineObjects
        mBookCoverManager = mEngineObjects?.crEngineNGBinding?.let {
            BookCoverManager(this, mDBServiceAccessor, it)
        }

        setContent {
            val settingsState by viewModel.settings.collectAsState()
            val themeCode = settingsState.getProperty(PropNames.App.THEME) ?: "DAYNIGHT"
            val theme = try { SettingsManager.Theme.valueOf(themeCode) } catch (e: Exception) { SettingsManager.Theme.DAYNIGHT }
            
            LxReaderTheme(themeMode = theme) {
                LibraryScreen(
                    onShowSettings = { showSettings() },
                    onShowHistory = { showGlobalReadingHistory() },
                    activity = this,
                    getFragment = { position ->
                        mTabFragments[position] ?: createLibraryFragment(position).also {
                            mTabFragments[position] = it
                        }
                    }
                )
            }
        }

        // Register OnBackPressedCallback
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    // TODO: Handle back press correctly in Compose or via the fragments
                    this@LibraryActivity.finish()
                }
            }
        )

        // Register broadcast receiver for ReaderActivity and SettingsActivity
        val filter = IntentFilter()
        filter.addAction("${ReaderActivity::class.qualifiedName}.action")
        filter.addAction("${SettingsActivity::class.qualifiedName}.get_settings")
        ContextCompat.registerReceiver(
            this,
            mAppSettingsReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("finishWhenOpeningBook", mFinishWhenOpeningBook)
    }

    override fun onResume() {
        super.onResume()
        mSettingsManager?.reloadSettings(true)
    }

    override fun onDestroy() {
        log.debug("onDestroy()")
        super.onDestroy()
        unregisterReceiver(mAppSettingsReceiver)
        mDBServiceAccessor.unbind()
        ReaderEngineObjectsAccessor.releaseEngineObject(mEngineObjects)
    }

    private fun onAppSettingChanged(key: String, value: String) {
        when (key) {
            PropNames.App.THEME -> setActivityTheme(value)
            PropNames.App.LOCALE -> setLanguage(value)
            // TODO: other library options
        }
    }

    private fun setLanguage(langName: String) {
        val lang = try {
            SettingsManager.Lang.valueOf(langName)
        } catch (e: Exception) {
            SettingsManager.Lang.SYSTEM
        }
        setLanguage(lang)
    }

    private fun setLanguage(lang: SettingsManager.Lang) {
        if (lang != SettingsManager.activeLang) {
            log.debug("setLanguage(): lang=${lang}")
            val locales =
                if (lang == SettingsManager.Lang.SYSTEM)
                    LocaleListCompat.getEmptyLocaleList()
                else
                    LocaleListCompat.create(lang.locale)
            AppCompatDelegate.setApplicationLocales(locales)
            SettingsManager.activeLang = lang
            GenresCollection.reloadGenresFromResource(this)
        } else {
            log.debug("  ...skipping since this language already applied")
        }
    }

    private fun setActivityTheme(themeCode: String) {
        var theme = try {
            SettingsManager.Theme.valueOf(themeCode)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                SettingsManager.Theme.DAYNIGHT
            else
                SettingsManager.Theme.LIGHT
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            if (theme == SettingsManager.Theme.DAYNIGHT)
                theme = SettingsManager.Theme.LIGHT
        }
        log.debug("setAppTheme(): theme=${theme}")
        if (mCurrentThemeResId != theme.themeId) {
            setTheme(theme.themeId)
        } else {
            log.debug("  ...skipping since this theme already applied")
        }
    }

    private fun showSettings() {
        startActivity(Intent(applicationContext, SettingsActivity::class.java).apply {
            setPackage(packageName)
            putExtra("parent", LibraryActivity::class.qualifiedName)
            putExtra("settings", settings.toBundle())
            putExtra("theme", settings.getProperty(PropNames.App.THEME))
            putExtra(
                "toolbar",
                settings.getInt(PropNames.App.TOOLBAR_LOCATION, PropNames.App.TOOLBAR_LOCATION_NONE)
            )
        })
    }

    private fun showGlobalReadingHistory() {
        val historyFragment = ReadingHistoryDialogFragment(mDBServiceAccessor, null)
        val isLargeLayout = resources.getBoolean(R.bool.large_layout)
        historyFragment.arguments = Bundle().apply { putBoolean("asDialog", isLargeLayout) }
        historyFragment.show(supportFragmentManager, "reading_history")
    }

    private val mTabFragments: HashMap<Int, LibraryFragmentBase> = HashMap()

    private fun createLibraryFragment(position: Int): LibraryFragmentBase {
        val fragment = when (position) {
            0 -> LibraryFragmentRecent(mDBServiceAccessor, mBookCoverManager, settings)
            1 -> LibraryFragmentContents(mDBServiceAccessor, mBookCoverManager, settings)
            2 -> LibraryFragmentImport(mDBServiceAccessor, mBookCoverManager, settings)
            3 -> LibraryFragmentFolderView(mDBServiceAccessor, mBookCoverManager, settings)
            else -> throw IllegalArgumentException("Invalid position $position")
        }
        fragment.finishWhenOpeningBook = mFinishWhenOpeningBook
        return fragment
    }

    companion object {
        val TABS_COUNT = if (BuildConfig.ENABLE_INT_FM) 4 else 3
        private val log = SRLog.create("library")
    }
}