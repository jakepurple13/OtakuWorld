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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalNavigationAnimatedScope

private val SpatialWindow = DpSize(420.dp, 700.dp)
private val SpatialChaptersWidth = 400.dp

/**
 * [header] and [chapters] side by side in the window. In Full Space [chapters] move to a panel beside the window, and
 * what is remembered inside either pane starts over, so state that matters has to live in the caller.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun DetailsPanes(
    header: @Composable () -> Unit,
    chapters: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spatialLayout = LocalSpatialLayout.current
    if (spatialLayout != null) {
        spatialLayout.Panels(
            main = SpatialWindow,
            end = {
                // The panel has its own entrance, so the chapters don't also animate with the screen's navigation.
                CompositionLocalProvider(LocalNavigationAnimatedScope provides null, content = chapters)
            },
            sideWidth = SpatialChaptersWidth,
        )
        Box(modifier, propagateMinConstraints = true) { header() }
        return
    }

    val state = rememberListDetailPaneScaffoldNavigator<Int>()
    ListDetailPaneScaffold(
        directive = state.scaffoldDirective,
        value = state.scaffoldValue,
        paneExpansionState = rememberPaneExpansionState(keyProvider = state.scaffoldValue),
        paneExpansionDragHandle = { state ->
            val interactionSource = remember { MutableInteractionSource() }
            VerticalDragHandle(
                interactionSource = interactionSource,
                modifier = Modifier.paneExpansionDraggable(
                    state = state,
                    minTouchTargetSize = LocalMinimumInteractiveComponentSize.current,
                    interactionSource = interactionSource,
                )
            )
        },
        listPane = { header() },
        detailPane = { chapters() },
        modifier = modifier,
    )
}
