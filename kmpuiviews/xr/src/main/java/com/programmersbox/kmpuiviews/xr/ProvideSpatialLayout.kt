package com.programmersbox.kmpuiviews.xr

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.xr.compose.platform.LocalSpatialCapabilities
import androidx.xr.compose.platform.SpaceRequestResult
import androidx.xr.compose.platform.SpatialConfiguration
import androidx.xr.compose.platform.requestFullSpace
import androidx.xr.compose.platform.requestHomeSpace
import com.programmersbox.kmpuiviews.spatial.ApplyOpenIn
import com.programmersbox.kmpuiviews.spatial.LocalSpaceController
import com.programmersbox.kmpuiviews.spatial.LocalSpatialLayout
import com.programmersbox.kmpuiviews.spatial.RegisteringSpatialLayout
import com.programmersbox.kmpuiviews.spatial.RequestingSpaceController
import com.programmersbox.kmpuiviews.spatial.Space
import com.programmersbox.kmpuiviews.spatial.SpaceResult
import com.programmersbox.kmpuiviews.spatial.SpatialSlots
import com.programmersbox.kmpuiviews.spatial.awaitCentered
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.koinInject

/** Wraps the app. On an XR device its screens can switch spaces, and float bars and panels in Full Space. */
@Composable
fun ProvideSpatialLayout(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val isXrDevice = remember(context) { SpatialConfiguration.hasXrSpatialFeature(context) }
    if (isXrDevice) XrHost(content) else content()
}

@Composable
private fun XrHost(content: @Composable () -> Unit) {
    val activity = LocalActivity.current as ComponentActivity
    val notifier = koinInject<InAppNotifier>()
    val scope = rememberCoroutineScope()
    val lowered = remember { mutableStateOf(0.dp) }
    val controller = remember(activity) {
        RequestingSpaceController(
            scope = scope,
            request = activity::requestSpace,
            onFailed = { notifier.error("Couldn't switch spaces", "Try again in a moment") },
            centerWindow = { awaitCentered(lowered.value) },
        )
    }
    val slots = remember { SpatialSlots() }
    val layout = remember(slots) { RegisteringSpatialLayout(slots) }
    val scene = remember { RegisteringXrScene() }

    val inFullSpace = LocalSpatialCapabilities.current.isSpatialUiEnabled
    SideEffect { controller.onSystemSpace(if (inFullSpace) Space.Full else Space.Home) }
    LifecycleResumeEffect(controller) {
        controller.onResumed(true)
        onPauseOrDispose { controller.onResumed(false) }
    }

    CompositionLocalProvider(
        LocalSpaceController provides controller,
        LocalSpatialLayout provides layout.takeIf { inFullSpace },
        LocalXrScene provides scene.takeIf { inFullSpace },
    ) {
        content()
        ApplyOpenIn(controller)
        // Beside the content, so that switching never rebuilds the app's screens.
        if (inFullSpace) {
            XrSpatialRoot(slots, scene, controller.leavingFullSpace, onLowered = { lowered.value = it })
            XrSurroundings(slots)
        }
    }
}

private suspend fun ComponentActivity.requestSpace(space: Space): SpaceResult {
    val result = when (space) {
        Space.Home -> requestHomeSpace()
        Space.Full -> requestFullSpace()
    }
    return when (result) {
        SpaceRequestResult.Success -> SpaceResult.Success
        SpaceRequestResult.Unsupported -> SpaceResult.Unsupported
        else -> SpaceResult.Error
    }
}
