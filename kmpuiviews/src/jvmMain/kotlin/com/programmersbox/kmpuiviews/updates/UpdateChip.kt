package com.programmersbox.kmpuiviews.updates

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.programmersbox.kmpuiviews.utils.AppConfig
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import org.koin.compose.koinInject
import kotlin.math.roundToInt

/** Toolbar pill shown while an update downloads and once it is ready. Clicking opens the update dialog. */
@Composable
fun UpdateChip(
    modifier: Modifier = Modifier,
    updater: DesktopUpdater = koinInject(),
) {
    val state by updater.state.collectAsState()
    AnimatedVisibility(
        visible = state is DesktopUpdateState.Downloading || state is DesktopUpdateState.Ready,
        enter = scaleIn() + fadeIn(),
        exit = scaleOut() + fadeOut(),
        modifier = modifier,
    ) {
        Surface(
            onClick = updater::showDialog,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            AnimatedContent(
                targetState = state is DesktopUpdateState.Ready,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
            ) { ready ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
                ) {
                    if (ready) {
                        Icon(Icons.Default.RestartAlt, null, Modifier.size(16.dp))
                        Text("Restart to update", style = MaterialTheme.typography.labelMedium)
                    } else {
                        val s = state as? DesktopUpdateState.Downloading
                        val percent = s?.percent ?: 0f
                        CircularProgressIndicator(
                            progress = { (percent / 100f).coerceIn(0f, 1f) },
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            "${s?.version.orEmpty()} · ${percent.roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }
    }
}

internal data class ReadyBannerText(val title: String, val subtitle: String)

/** Short title so the version, the one useful detail, never gets cut off. */
internal fun readyBannerText(appName: String, version: String) = ReadyBannerText(
    title = "Update ready",
    subtitle = "$appName $version · downloaded in the background",
)

/** Sends the Ready banner when a background download finishes. Place once, in the main window. */
@Composable
fun BackgroundReadyBanner(updater: DesktopUpdater) {
    val notifier = koinInject<InAppNotifier>()
    val appName = koinInject<AppConfig>().appName
    LaunchedEffect(Unit) {
        updater.backgroundReady.collect { version ->
            val text = readyBannerText(appName, version)
            notifier.success(
                title = text.title,
                subtitle = text.subtitle,
                icon = Icons.Default.RestartAlt,
                action = "Restart",
                key = "background-update",
                onAction = { updater.showDialog() },
            )
        }
    }
}
