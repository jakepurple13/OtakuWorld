package com.programmersbox.kmpuiviews.presentation.components.settings

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.programmersbox.kmpuiviews.presentation.components.BackButton
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuSharedElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.OtakuTitleElement
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.SharedItemKey
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement

/**
 * Key that hands a settings row label off to the sub-page title.
 * Null on Expanded, where the list and the page are both on screen and the key would be duplicated.
 */
fun settingsTitleKey(screen: Screen, widthSizeClass: WindowWidthSizeClass): OtakuSharedElement? =
    if (widthSizeClass == WindowWidthSizeClass.Expanded) null
    else OtakuTitleElement(SharedItemKey(url = screen.route, source = "settings"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScaffold(
    title: String,
    titleKey: OtakuSharedElement? = null,
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(rememberTopAppBarState()),
    topBar: @Composable (TopAppBarScrollBehavior) -> Unit = {
        TopAppBar(
            title = { Text(title, modifier = Modifier.customSharedElement(titleKey)) },
            navigationIcon = { BackButton() },
            scrollBehavior = it,
        )
    },
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    snackbarHost: @Composable () -> Unit = {},
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    OtakuScaffold(
        topBar = { topBar(scrollBehavior) },
        contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
        snackbarHost = snackbarHost,
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
    ) { p ->
        Column(
            verticalArrangement = verticalArrangement,
            content = content,
            modifier = Modifier
                .verticalScroll(scrollState)
                .padding(p)
                .animateContentSize()
        )
    }
}