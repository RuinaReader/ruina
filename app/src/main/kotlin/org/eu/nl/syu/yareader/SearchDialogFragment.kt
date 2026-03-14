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
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.DialogFragment
import org.eu.nl.syu.yareader.db.DBServiceAccessor
import org.eu.nl.syu.yareader.ui.screens.SearchScreen
import org.eu.nl.syu.yareader.ui.theme.LxReaderTheme

class SearchDialogFragment(private var bookInfo: BookInfo? = null) : DialogFragment() {

    interface OnActionsListener {
        fun onJumpTo(bookInfo: BookInfo, searchResult: SearchResultItem)
    }

    var onActionsListener: OnActionsListener? = null
    internal var dbServiceAccessor: DBServiceAccessor? = null
    internal var docView: LVDocViewWrapper? = null
    private var mShowAsDialog = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (null == bookInfo) {
            bookInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                savedInstanceState?.getParcelable("bookInfo", BookInfo::class.java)
            else {
                @Suppress("DEPRECATION")
                savedInstanceState?.getParcelable("bookInfo")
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
                LxReaderTheme {
                    SearchScreen(
                        dbServiceAccessor = dbServiceAccessor,
                        docView = docView,
                        bookInfo = bookInfo,
                        onNavigateBack = {
                            if (mShowAsDialog) dismiss() else parentFragmentManager.popBackStack()
                        },
                        onSearchResultClick = { item ->
                            bookInfo?.let { onActionsListener?.onJumpTo(it, item) }
                            if (mShowAsDialog) dismiss() else parentFragmentManager.popBackStack()
                        }
                    )
                }
            }
        }
    }

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val dialog = super.onCreateDialog(savedInstanceState)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE or Window.FEATURE_LEFT_ICON)
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        return dialog
    }

    override fun onStart() {
        super.onStart()
        if (mShowAsDialog) {
            dialog?.let { dialog ->
                val metrics = resources.displayMetrics
                val displayWidth = metrics.widthPixels
                val displayHeight = metrics.heightPixels
                val layoutParams = WindowManager.LayoutParams()
                val oldParams = dialog.window?.attributes
                if (null != oldParams)
                    layoutParams.copyFrom(dialog.window?.attributes)
                else
                    layoutParams.height = 8 * displayHeight / 10
                layoutParams.width = 8 * displayWidth / 10
                dialog.window?.attributes = layoutParams
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        bookInfo?.let { outState.putParcelable("bookInfo", it) }
    }
}