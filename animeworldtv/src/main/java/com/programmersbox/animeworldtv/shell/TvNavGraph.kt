package com.programmersbox.animeworldtv.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.presentation.Screen
import org.koin.core.annotation.KoinExperimentalAPI
import org.koin.core.module.Module
import org.koin.dsl.module
import org.koin.dsl.navigation3.navigation

/** The TV's own screens, in place of the phone's `buildKmpGraph()`. */
@OptIn(KoinExperimentalAPI::class)
fun tvNavGraph(): Module = module {
    navigation<Screen.RecentScreen> { Placeholder("Browse is not built yet") }
    navigation<Screen.ExtensionListScreen> { Placeholder("Extensions is not built yet") }
}

// Until the real screens are here
@Composable
private fun Placeholder(text: String) {
    val memory = rememberTvFocusMemory()
    Box(Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY)) {
        TvButton(text, onClick = {}, modifier = Modifier.focusMemory(memory, text))
    }
    RestoreFocus(memory, listOf(text), text)
}
