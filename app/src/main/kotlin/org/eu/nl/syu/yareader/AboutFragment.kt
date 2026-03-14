package org.eu.nl.syu.yareader

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.fragment.app.Fragment
import org.eu.nl.syu.yareader.ui.screens.AboutScreen
import org.eu.nl.syu.yareader.ui.theme.YAReaderTheme

class AboutFragment : Fragment(), AbleBackwards {

    private var mVersion = "-0.0"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            mVersion = it.getString("version") ?: "-0.0"
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        return ComposeView(requireContext()).apply {
            setContent {
                YAReaderTheme {
                    AboutScreen(
                        version = mVersion,
                        onNavigateBack = {
                            if (parentFragmentManager.backStackEntryCount > 0) {
                                parentFragmentManager.popBackStack()
                            }
                        }
                    )
                }
            }
        }
    }

    override fun onBackPressed(): Boolean {
        // Compose handles its own back state if we use standard navigation, 
        // but here we just pop the fragment if needed.
        return false
    }

    companion object {
        private val log = SRLog.create("about")
    }
}

