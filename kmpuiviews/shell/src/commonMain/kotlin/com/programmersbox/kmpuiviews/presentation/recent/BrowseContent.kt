package com.programmersbox.kmpuiviews.presentation.recent

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.IntOffset
import com.programmersbox.kmpuiviews.presentation.components.CoverLanding
import com.programmersbox.kmpuiviews.presentation.components.LocalCoverLanding
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion

internal enum class BrowseContent { Loading, Empty, List }

internal fun browseContent(sourcesLoaded: Boolean, hasSources: Boolean, hasItems: Boolean): BrowseContent = when {
    hasItems -> BrowseContent.List
    sourcesLoaded && !hasSources -> BrowseContent.Empty
    else -> BrowseContent.Loading
}

private const val FEED_SLIDE_MS = 420
private val FeedSlideEasing = CubicBezierEasing(.3f, 0f, .1f, 1f)

/**
 * Shows the slot for the [content] of the [selected] list, and slides sideways when another list is selected.
 * During the slide both lists are on screen, so [content] and [list] must use the list they are given.
 * The first [list] after [empty] lands its covers one by one, see [CoverLanding].
 */
@Composable
internal fun BrowseContentSwitcher(
    selected: BrowseList,
    content: (BrowseList) -> BrowseContent,
    empty: @Composable () -> Unit,
    loading: @Composable () -> Unit,
    list: @Composable (BrowseList) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reducedMotion = rememberReducedMotion()
    val selectedContent = content(selected)
    // Saved, because the first extension is usually installed from another screen
    var cameFromEmpty by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(selectedContent) {
        when (selectedContent) {
            BrowseContent.Empty -> cameFromEmpty = true
            BrowseContent.List -> cameFromEmpty = false
            BrowseContent.Loading -> Unit
        }
    }

    AnimatedContent(
        targetState = selectedContent == BrowseContent.Empty,
        transitionSpec = {
            val enter = when {
                reducedMotion -> fadeIn()
                targetState -> fadeIn() + scaleIn(initialScale = .96f)
                // The covers bring themselves in
                selectedContent == BrowseContent.List && cameFromEmpty -> EnterTransition.None
                else -> fadeIn()
            }
            val exit = if (initialState && !reducedMotion) fadeOut() + scaleOut(targetScale = .96f) else fadeOut()
            (enter togetherWith exit).using(null)
        },
        modifier = modifier.fillMaxSize(),
    ) { isEmpty ->
        if (isEmpty) {
            empty()
        } else {
            AnimatedContent(
                targetState = selected,
                transitionSpec = {
                    val slide = tween<IntOffset>(FEED_SLIDE_MS, easing = FeedSlideEasing)
                    val direction = if (targetState == BrowseList.Second) SlideDirection.Start else SlideDirection.End
                    val transform = if (reducedMotion) {
                        fadeIn() togetherWith fadeOut()
                    } else {
                        slideIntoContainer(direction, slide) togetherWith slideOutOfContainer(direction, slide)
                    }
                    transform.using(null)
                },
                // Keeps the sliding lists off the navigation beside Browse on wide windows
                modifier = Modifier.fillMaxSize().clipToBounds(),
            ) { shown ->
                FeedContent(
                    content = content(shown),
                    landCovers = cameFromEmpty && !reducedMotion,
                    loading = loading,
                    list = { list(shown) },
                )
            }
        }
    }
}

@Composable
private fun FeedContent(
    content: BrowseContent,
    landCovers: Boolean,
    loading: @Composable () -> Unit,
    list: @Composable () -> Unit,
) {
    AnimatedContent(
        targetState = content == BrowseContent.List,
        transitionSpec = {
            val enter = if (targetState && landCovers) EnterTransition.None else fadeIn()
            (enter togetherWith fadeOut()).using(null)
        },
        modifier = Modifier.fillMaxSize(),
    ) { hasItems ->
        if (hasItems) {
            var landing by remember { mutableStateOf(if (landCovers) CoverLanding() else null) }
            LaunchedEffect(Unit) {
                landing?.run()
                landing = null
            }
            CompositionLocalProvider(LocalCoverLanding provides landing, content = list)
        } else {
            loading()
        }
    }
}
