package com.programmersbox.kmpuiviews.presentation.details

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.VerticalDragHandle
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope

private val SpatialWindow = DpSize(420.dp, 700.dp)
private val SpatialChaptersWidth = 400.dp

/** The chapter panes on screen, oldest first. During a crossfade between two states of Details there are two. */
@Stable
private class ChapterPanes {
    private val panes = mutableStateListOf<State<@Composable () -> Unit>>()

    val isEmpty: Boolean get() = panes.isEmpty()

    /** The newest pane. The last one stays after it is removed, so the panel isn't empty while it fades out. */
    var shown by mutableStateOf<State<@Composable () -> Unit>?>(null)
        private set

    fun add(pane: State<@Composable () -> Unit>) {
        panes.add(pane)
        shown = pane
    }

    fun remove(pane: State<@Composable () -> Unit>) {
        panes.remove(pane)
        panes.lastOrNull()?.let { shown = it }
    }
}

private val LocalChapterPanes = staticCompositionLocalOf<ChapterPanes> { error("DetailsPanes needs a DetailsPanesHost") }

/**
 * Registers one chapter panel in Full Space for every [DetailsPanes] in [content], so the panel stays in place when
 * loading ends or a refresh brings changes.
 */
@Composable
internal fun DetailsPanesHost(content: @Composable () -> Unit) {
    val panes = remember { ChapterPanes() }
    val spatialLayout = LocalSpatialLayout.current
    if (spatialLayout != null && !panes.isEmpty) {
        spatialLayout.Panels(
            main = SpatialWindow,
            end = {
                // The panel has its own entrance, so the chapters don't also animate with the screen's navigation.
                CompositionLocalProvider(LocalNavigationAnimatedScope provides null) {
                    panes.shown?.let { key(it) { it.value() } }
                }
            },
            sideWidth = SpatialChaptersWidth,
        )
    }
    CompositionLocalProvider(LocalChapterPanes provides panes, content = content)
}

/**
 * [header] and [chapters] side by side in the window, with a divider that can be dragged when [resizable]. In Full Space
 * [chapters] move to a panel beside the window, and what is remembered inside either pane starts over, so state that
 * matters has to live in the caller. That panel is drawn with the composition locals of the [DetailsPanesHost].
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DetailsPanes(
    header: @Composable () -> Unit,
    chapters: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    resizable: Boolean = true,
) {
    if (LocalSpatialLayout.current != null) {
        val panes = LocalChapterPanes.current
        val pane = rememberUpdatedState(chapters)
        DisposableEffect(panes, pane) {
            panes.add(pane)
            onDispose { panes.remove(pane) }
        }
        Box(modifier, propagateMinConstraints = true) { header() }
        return
    }

    val state = rememberListDetailPaneScaffoldNavigator<Int>()
    ListDetailPaneScaffold(
        directive = state.scaffoldDirective,
        value = state.scaffoldValue,
        paneExpansionState = rememberPaneExpansionState(keyProvider = state.scaffoldValue),
        paneExpansionDragHandle = { state ->
            if (resizable) {
                val interactionSource = remember { MutableInteractionSource() }
                VerticalDragHandle(
                    interactionSource = interactionSource,
                    modifier = Modifier.paneExpansionDraggable(
                        state = state,
                        minTouchTargetSize = LocalMinimumInteractiveComponentSize.current,
                        interactionSource = interactionSource,
                    )
                )
            } else {
                VerticalDragHandle()
            }
        },
        listPane = { header() },
        detailPane = { chapters() },
        modifier = modifier,
    )
}
