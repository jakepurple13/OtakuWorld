package com.programmersbox.anime.shared.cast

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.framework.CastContext
import com.programmersbox.anime.shared.link.LinkedTv
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import kotlinx.coroutines.flow.drop
import org.koin.compose.koinInject

@Composable
fun CastButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val controller = koinInject<RemotePlayer>()
    val state by controller.state.collectAsStateWithLifecycle()
    if (state.connection == CastConnection.Unavailable || state.connection == CastConnection.NoDevices) return
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            if (state.connection == CastConnection.Connected) Icons.Default.CastConnected else Icons.Default.Cast,
            contentDescription = "Cast",
        )
    }
}

/**
 * "Cast to" sheet. [onConnected] fires only when the connection becomes `Connected` after the sheet
 * opened; if already connected on open, the sheet shows "Connected to <device>" and "Stop casting" instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastDevicePickerSheet(onDismiss: () -> Unit, onConnected: () -> Unit) {
    val context = LocalContext.current
    val controller = koinInject<PlaybackTargets>()
    val state by controller.state.collectAsStateWithLifecycle()
    val tvs by controller.openTvs.collectAsStateWithLifecycle()
    val chosenTv by controller.chosenTv.collectAsStateWithLifecycle()
    val currentOnConnected by rememberUpdatedState(onConnected)

    LaunchedEffect(Unit) {
        snapshotFlow { state.connection }
            .drop(1)
            .collect { if (it == CastConnection.Connected) currentOnConnected() }
    }

    val router = remember(context) { MediaRouter.getInstance(context) }
    val selector = remember(context) {
        runCatching { CastContext.getSharedInstance(context).mergedSelector }.getOrNull()
    }
    var routes by remember { mutableStateOf(emptyList<MediaRouter.RouteInfo>()) }

    DisposableEffect(router, selector) {
        if (selector == null) return@DisposableEffect onDispose { }
        fun refresh() {
            routes = router.routes.filter { !it.isDefault && it.matchesSelector(selector) && it.isEnabled }
        }

        val callback = object : MediaRouter.Callback() {
            override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refresh()
        }
        router.addCallback(selector, callback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refresh()
        onDispose { router.removeCallback(callback) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Cast to", style = MaterialTheme.typography.titleLarge)
            Text(
                "Same Wi-Fi as this phone",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            AnimatedContent(
                targetState = state.connection == CastConnection.Connected,
                transitionSpec = stateSwapTransition(),
            ) { connected ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (connected) {
                        Text(
                            "Connected to ${state.deviceName ?: "device"}",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        OutlinedButton(onClick = { controller.stop(); onDismiss() }) { Text("Stop casting") }
                    } else {
                        val isConnecting = state.connection == CastConnection.Connecting
                        CastDevices(
                            tvs = tvs,
                            routes = routes,
                            connectingTv = chosenTv.takeIf { isConnecting },
                            connectingRoute = state.deviceName.takeIf { isConnecting && chosenTv == null },
                            onTv = { controller.chooseTv(it.deviceId) },
                            onRoute = { route ->
                                controller.leaveTv()
                                router.selectRoute(route)
                            },
                        )
                        AnimatedVisibility(routes.isEmpty() && tvs.isEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    "No TVs found on this Wi-Fi",
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                OutlinedButton(
                                    onClick = {
                                        try {
                                            context.startActivity(
                                                Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        } catch (_: ActivityNotFoundException) {
                                            // Some devices (TV boxes, locked-down builds) have no Wi-Fi settings screen.
                                        }
                                    }
                                ) { Text("Wi-Fi settings") }
                            }
                        }
                        AnimatedVisibility(selector != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(vertical = 8.dp),
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text(
                                    "Looking for more devices…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The TVs with this app, then the Chromecasts. */
@Composable
internal fun CastDevices(
    tvs: List<LinkedTv>,
    routes: List<MediaRouter.RouteInfo>,
    connectingTv: String?,
    connectingRoute: String?,
    onTv: (LinkedTv) -> Unit,
    onRoute: (MediaRouter.RouteInfo) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tvs.forEach { tv ->
            DeviceRow(
                name = tv.name,
                kind = "AnimeWorld TV",
                isTv = true,
                selected = tv.deviceId == connectingTv,
                onClick = { onTv(tv) },
            )
        }
        routes.forEach { route ->
            val isTv = route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV
            DeviceRow(
                name = route.name,
                kind = if (isTv) "Google TV" else "Chromecast",
                isTv = isTv,
                selected = route.isSelected || route.name == connectingRoute,
                onClick = { onRoute(route) },
            )
        }
    }
}

@Composable
private fun DeviceRow(name: String, kind: String, isTv: Boolean, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Icon(if (isTv) Icons.Default.Tv else Icons.Default.Cast, contentDescription = null)
            Column {
                Text(name, style = MaterialTheme.typography.bodyLarge)
                Text(
                    kind,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
