package com.programmersbox.anime.shared.link

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.cast.DesktopTv
import com.programmersbox.anime.shared.cast.NetworkText
import com.programmersbox.anime.shared.cast.TvPicker
import com.programmersbox.anime.shared.logWarning
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private const val TAG = "DesktopTvScreen"

/** Settings › TV. */
@Serializable
data object DesktopTvRoute : NavKey

private sealed interface Tvs {
    data object Reading : Tvs
    data object Unreadable : Tvs
    class Read(val all: List<LinkedTv>) : Tvs
}

/** The TVs that this computer may control. */
@Composable
fun DesktopTvScreen(tv: DesktopTv = koinInject(), linkedTvs: LinkedTvs = koinInject(), notifier: InAppNotifier = koinInject()) {
    val link = tv.link
    LaunchedEffect(link) { link.readAgain() }
    val tvs by remember(linkedTvs) {
        linkedTvs.tvs.map<_, Tvs>(Tvs::Read).catch {
            logWarning(TAG, "The linked TVs can't be read", it)
            emit(Tvs.Unreadable)
        }.flowOn(Dispatchers.IO)
    }.collectAsStateWithLifecycle(Tvs.Reading)
    var removing by remember { mutableStateOf<LinkedTv?>(null) }
    var isLinking by remember { mutableStateOf(false) }

    SettingsScaffold(title = "TV", verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Play and type on a TV with this computer.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        when (val now = tvs) {
            Tvs.Reading -> Unit
            Tvs.Unreadable -> Text("The linked TVs on this computer can't be read.", Modifier.padding(horizontal = 16.dp))
            is Tvs.Read -> {
                if (now.all.isEmpty()) Text("No TV is linked yet.", Modifier.padding(horizontal = 16.dp))
                else LinkedList(now.all, link, onRemove = { removing = it })
                CategoryGroup {
                    item {
                        PreferenceSetting(
                            settingTitle = { Text(if (now.all.isEmpty()) "Link a TV" else "Link another TV") },
                            settingIcon = { Icon(Icons.Default.Add, null, modifier = Modifier.fillMaxSize()) },
                            onClick = { isLinking = true },
                        )
                    }
                }
            }
        }
    }

    // It only links here, so a TV that is linked already has nothing to do
    if (isLinking) Dialog(onDismissRequest = { isLinking = false }) {
        TvPicker(tv, onPick = { isLinking = false }, onDismiss = { isLinking = false }, title = "Link a TV")
    }

    removing?.let { RemoveDialog(it, tv, linkedTvs, notifier, onDismiss = { removing = null }) }
}

@Composable
private fun LinkedList(tvs: List<LinkedTv>, link: TvLink, onRemove: (LinkedTv) -> Unit) {
    val status by remember(link) { link.status.calm() }.collectAsStateWithLifecycle(link.status.value)
    // Several are looked for while this is shown, also when one of them is connected. A single one the link finds by itself
    val openTvs by (if (tvs.size > 1) link.openTvs else link.knownTvs).collectAsStateWithLifecycle()
    CategoryGroup {
        tvs.forEach { tv ->
            item {
                PreferenceSetting(
                    settingTitle = { NetworkText(tv.name, LocalTextStyle.current) },
                    summaryValue = { Text(stateText(tv, status, openTvs, network = "network", explain = LinkRefusal::explainToComputer)) },
                    settingIcon = { Icon(Icons.Default.Tv, null, modifier = Modifier.fillMaxSize()) },
                    endIcon = {
                        IconButton(onClick = { onRemove(tv) }) { Icon(Icons.Default.Delete, contentDescription = "Remove ${tv.name}") }
                    },
                )
            }
        }
    }
}

@Composable
private fun RemoveDialog(tv: LinkedTv, desktopTv: DesktopTv, linkedTvs: LinkedTvs, notifier: InAppNotifier, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { NetworkText("Remove ${tv.name}?", LocalTextStyle.current) },
        text = { Text("This computer can't use the TV until you link it again. The TV goes on listing this computer until you remove it there too.") },
        confirmButton = {
            TextButton(
                onClick = {
                    // The end of the dialog doesn't stop it
                    scope.launch(start = CoroutineStart.UNDISPATCHED) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            try {
                                // Without the link, nothing here could stop it anymore
                                desktopTv.stopOn(tv.deviceId)
                                linkedTvs.remove(tv.deviceId)
                            } catch (e: Exception) {
                                logWarning(TAG, "The TV can't be removed", e)
                                notifier.error("${tv.name} couldn't be removed")
                            }
                        }
                    }
                    onDismiss()
                },
            ) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
