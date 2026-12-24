package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.presentation.components.CoverLanding
import com.programmersbox.kmpuiviews.presentation.components.LocalCoverLanding
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion

internal enum class BrowseContent { Loading, Empty, List }

internal fun browseContent(sourcesLoaded: Boolean, hasSources: Boolean, hasItems: Boolean): BrowseContent = when {
    hasItems -> BrowseContent.List
    sourcesLoaded && !hasSources -> BrowseContent.Empty
    else -> BrowseContent.Loading
}

/** Shows the slot for [content]. The first [list] after [empty] lands its covers one by one, see [CoverLanding]. */
@Composable
internal fun BrowseContentSwitcher(
    content: BrowseContent,
    empty: @Composable () -> Unit,
    loading: @Composable () -> Unit,
    list: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    // Saved, because the first extension is usually installed from another screen
    var cameFromEmpty by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(content) {
        when (content) {
            BrowseContent.Empty -> cameFromEmpty = true
            BrowseContent.List -> cameFromEmpty = false
            BrowseContent.Loading -> Unit
        }
    }

    AnimatedContent(
        targetState = content,
        transitionSpec = {
            val enter = when {
                reducedMotion -> fadeIn()
                targetState == BrowseContent.Empty -> fadeIn() + scaleIn(initialScale = .96f)
                // The covers bring themselves in
                targetState == BrowseContent.List && cameFromEmpty -> EnterTransition.None
                else -> fadeIn()
            }
            val exit = if (initialState == BrowseContent.Empty && !reducedMotion) {
                fadeOut() + scaleOut(targetScale = .96f)
            } else {
                fadeOut()
            }
            (enter togetherWith exit).using(null)
        },
        modifier = modifier.fillMaxSize(),
    ) { target ->
        when (target) {
            BrowseContent.Empty -> empty()
            BrowseContent.Loading -> loading()
            BrowseContent.List -> {
                var landing by remember { mutableStateOf(if (cameFromEmpty && !reducedMotion) CoverLanding() else null) }
                LaunchedEffect(Unit) {
                    landing?.run()
                    landing = null
                }
                CompositionLocalProvider(LocalCoverLanding provides landing, content = list)
            }
        }
    }
}
