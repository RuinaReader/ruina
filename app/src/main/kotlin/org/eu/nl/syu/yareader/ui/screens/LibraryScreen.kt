package io.gitlab.coolreader_ng.project_s.ui.screens

import android.view.View
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.fragment.app.FragmentActivity
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commit
import io.gitlab.coolreader_ng.project_s.R
import io.gitlab.coolreader_ng.project_s.BuildConfig
import io.gitlab.coolreader_ng.project_s.LibraryFragmentBase
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    onShowSettings: () -> Unit,
    onShowHistory: () -> Unit,
    activity: FragmentActivity,
    getFragment: (Int) -> LibraryFragmentBase
) {
    val tabsCount = if (BuildConfig.ENABLE_INT_FM) 4 else 3
    val pagerState = rememberPagerState(pageCount = { tabsCount })
    val scope = rememberCoroutineScope()

    Scaffold(
        bottomBar = {
            Surface(
                tonalElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TabRow(
                        selectedTabIndex = pagerState.currentPage,
                        modifier = Modifier.weight(1f),
                        divider = {}
                    ) {
                        for (i in 0 until tabsCount) {
                            Tab(
                                selected = pagerState.currentPage == i,
                                onClick = { scope.launch { pagerState.animateScrollToPage(i) } },
                                text = {
                                    Text(
                                        when (i) {
                                            0 -> stringResource(R.string.tab_recent)
                                            1 -> stringResource(R.string.tab_library)
                                            2 -> stringResource(R.string.tab_import)
                                            3 -> stringResource(R.string.tab_filesystem)
                                            else -> ""
                                        }
                                    )
                                }
                            )
                        }
                    }
                    
                    IconButton(onClick = onShowHistory) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_bookmarks),
                            contentDescription = stringResource(R.string.reading_history)
                        )
                    }
                    
                    IconButton(onClick = onShowSettings) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_preferences),
                            contentDescription = stringResource(R.string.action_settings)
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) { page ->
            FragmentHost(page, activity, getFragment)
        }
    }
}

@Composable
fun FragmentHost(page: Int, activity: FragmentActivity, getFragment: (Int) -> LibraryFragmentBase) {
    val fragmentId = remember { View.generateViewId() }
    AndroidView(
        factory = { context ->
            FragmentContainerView(context).apply {
                id = fragmentId
            }
        },
        update = { view ->
            val fragment = getFragment(page)
            val manager = activity.supportFragmentManager
            if (manager.findFragmentByTag("page_$page") == null) {
                manager.commit {
                    replace(fragmentId, fragment, "page_$page")
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
