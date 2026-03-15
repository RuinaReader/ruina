package org.eu.nl.syu.yareader

import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.DialogFragment
import androidx.lifecycle.viewmodel.compose.viewModel
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.screens.library.LibraryFilterScreen
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel

internal class LibraryFilterFragment(
    private var filters: DBService.BookFilters? = null,
    internal var dbServiceAccessor: DBServiceAccessor? = null
) : DialogFragment(), AbleBackwards {
    interface OnActionsListener {
        fun onDismiss()
        fun onAccept(filters: DBService.BookFilters)
    }

    var onActionsListener: OnActionsListener? = null
    private var mShowAsDialog = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (null == filters) {
            filters = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                savedInstanceState?.getSerializable("filters", DBService.BookFilters::class.java)
            else {
                @Suppress("DEPRECATION")
                savedInstanceState?.getSerializable("filters") as DBService.BookFilters?
            }
        }
        mShowAsDialog = arguments?.getBoolean("asDialog") ?: false
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setContent {
                val viewModel: LibraryFilterViewModel = viewModel()
                
                // Initialize ViewModel once
                LaunchedEffect(Unit) {
                    viewModel.init(filters, dbServiceAccessor)
                }
                
                val settingsManager = remember { org.eu.nl.syu.yareader.SettingsManager(requireContext()) }
                val props = settingsManager.properties
                val themeCode = props.getProperty(org.eu.nl.syu.yareader.SettingsActivity.PREF_KEY_THEME, "DAYNIGHT") ?: "DAYNIGHT"
                val theme = remember(themeCode) {
                    try {
                        org.eu.nl.syu.yareader.SettingsManager.Theme.valueOf(themeCode)
                    } catch (e: Exception) {
                        org.eu.nl.syu.yareader.SettingsManager.Theme.DAYNIGHT
                    }
                }

                org.eu.nl.syu.yareader.ui.theme.YAReaderTheme(themeMode = theme) {
                    LibraryFilterScreen(
                        viewModel = viewModel,
                        onDismiss = { 
                            onActionsListener?.onDismiss()
                            dismiss() 
                        },
                        onAccept = { newFilters ->
                            onActionsListener?.onAccept(newFilters)
                            dismiss()
                        }
                    )
                }
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onStart() {
        super.onStart()
        if (mShowAsDialog) {
            dialog?.let { dialog ->
                val layoutParams = WindowManager.LayoutParams()
                val oldParams = dialog.window?.attributes
                if (null != oldParams)
                    layoutParams.copyFrom(oldParams)
                layoutParams.width = WindowManager.LayoutParams.MATCH_PARENT
                layoutParams.height = WindowManager.LayoutParams.MATCH_PARENT
                dialog.window?.attributes = layoutParams
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        filters?.let { outState.putSerializable("filters", it) }
    }

    override fun onBackPressed(): Boolean {
        // Compose handles back internally for selection mode via BackHandler in LibraryFilterScreen
        return false
    }
}
