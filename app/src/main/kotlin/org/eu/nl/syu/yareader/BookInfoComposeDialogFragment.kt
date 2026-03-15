package org.eu.nl.syu.yareader

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.DialogFragment
import org.eu.nl.syu.yareader.ui.screens.library.BookInfoScreen

class BookInfoComposeDialogFragment(
    private var bookInfo: BookInfo? = null,
    internal var bookCoverManager: BookCoverManager? = null
) : DialogFragment() {

    interface OnActionsListener {
        fun onOpenBook(bookInfo: BookInfo)
        fun onInfoChanged(bookInfo: BookInfo)
        fun onShowReadingHistory(bookInfo: BookInfo) {}
    }

    var onActionsListener: OnActionsListener? = null

    private var showAsDialog: Boolean = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        showAsDialog = arguments?.getBoolean("asDialog") ?: false
        val sourceBookInfo = BookInfo(bookInfo ?: BookInfo())
        return ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                BookInfoScreen(
                    initialBookInfo = sourceBookInfo,
                    bookCoverManager = bookCoverManager,
                    onClose = {
                        if (showAsDialog) {
                            dismiss()
                        } else {
                            parentFragmentManager.popBackStack()
                        }
                    },
                    onOpenBook = { onActionsListener?.onOpenBook(it) },
                    onInfoChanged = { onActionsListener?.onInfoChanged(it) },
                    onShowReadingHistory = {
                        if (showAsDialog) {
                            dismissAllowingStateLoss()
                        } else {
                            parentFragmentManager.popBackStack()
                        }
                        onActionsListener?.onShowReadingHistory(it)
                    }
                )
            }
        }
    }
}
