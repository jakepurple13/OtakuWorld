package com.programmersbox.anime.shared.link

import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import com.programmersbox.anime.shared.cast.CastRemoteRoute
import com.programmersbox.anime.shared.cast.CastUiState
import com.programmersbox.anime.shared.cast.PlaybackTargets
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.presentation.components.settings.PreferenceSetting
import com.programmersbox.kmpuiviews.presentation.components.settings.SettingsScaffold
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurGroupHeader
import com.programmersbox.kmpuiviews.utils.CategoryGroupScope
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.stateSwapTransition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

private const val TAG = "LinkTvScreen"
internal const val UNKNOWN_PHONE = "This TV doesn't know this phone anymore. Scan its code again."
private const val INSTALL_PAGE = "https://jakepurple13.github.io/OtakuWorld/setup/animeworld-tv/#install-it"
private const val HELP_PAGE = "https://jakepurple13.github.io/OtakuWorld/setup/animeworld-tv/#link-your-phone"
private const val NOT_REACHABLE = "Not on this Wi-Fi, or the app isn't open"

/** The page with the linked TVs. A code that was scanned is in [TvPairing], because it holds a secret and works once. */
@Serializable
data object LinkTv : NavKey

@Composable
fun LinkTvScreen(
    pairing: TvPairing = koinInject(),
    link: TvLink = koinInject(),
    linkedTvs: LinkedTvs = koinInject(),
    sender: SetupSender = koinInject(),
    targets: PlaybackTargets = koinInject(),
) {
    val navActions = LocalNavActions.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()
    val access = rememberLocalNetworkAccess()
    val pairingState by pairing.state.collectAsStateWithLifecycle()

    // Null until they are read
    val tvs by remember(linkedTvs) { linkedTvs.orNone() }.collectAsStateWithLifecycle(null)
    val status by remember(link) { link.status.calm() }.collectAsStateWithLifecycle(link.status.value)
    val openTvs by link.openTvs.collectAsStateWithLifecycle()
    var removing by remember { mutableStateOf<LinkedTv?>(null) }
    val setup by sender.state.collectAsStateWithLifecycle()
    // The ID of the TV
    var settingUp by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(pairingState, access.isAllowed) {
        if (access.isAllowed) pairing.start()
    }
    DisposableEffect(pairing) {
        onDispose { if (activity?.isChangingConfigurations != true) pairing.cancel() }
    }

    LaunchedEffect(pairingState) {
        val linked = pairingState as? PairingState.Linked
        if (linked?.wantsSetup == true) {
            settingUp = linked.tv.deviceId
            pairing.setupOpened()
        }
    }

    var wasKeptOut by remember { mutableStateOf(!access.isAllowed) }
    LaunchedEffect(access.isAllowed) {
        if (access.isAllowed && wasKeptOut) link.searchAgain()
        wasKeptOut = !access.isAllowed
    }

    val playing = targets.playingOnTv()
    val linked = tvs.orEmpty()
    // The TV can go on with its setup without the connection
    val main = mainTv(linked, listOf(playing?.first, setup?.tv?.deviceId, status.tv?.deviceId), openTvs)
    val canScan = pairingState !is PairingState.Linking
    val uriHandler = LocalUriHandler.current

    SettingsScaffold(title = "TV", verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (!access.isAllowed) {
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Your TV is on your local network. Android needs your permission before AnimeWorld can connect to it.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    access.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                    Button(onClick = access.ask) { Text("Allow local network") }
                }
            }
        }

        AnimatedContent(
            // Allowed, it starts at once
            targetState = pairingState.takeUnless { it is PairingState.Scanned && access.isAllowed } ?: PairingState.Nothing,
            transitionSpec = stateSwapTransition(),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        ) { PairingLine(it, onCancel = pairing::cancel) }

        if (tvs != null) {
            if (main == null) {
                NoTv(canScan, onScan = navActions::scanQrCode)
            } else {
                MainTv(
                    tv = main,
                    status = status,
                    openTvs = openTvs,
                    playing = playing?.second?.takeIf { playing.first == main.deviceId },
                    canSetUp = isConnectedTo(main, status) || setup?.tv?.deviceId == main.deviceId,
                    onSetUp = { settingUp = main.deviceId },
                    onScan = navActions::scanQrCode,
                    onRemote = { navActions.navigate(CastRemoteRoute) },
                )
                WhatYouCanDo()
                val others = linked.filter { it.deviceId != main.deviceId }
                if (others.isNotEmpty()) Section("Other TVs") {
                    others.forEach { tv ->
                        item {
                            PreferenceSetting(
                                settingTitle = { Text(tv.name) },
                                summaryValue = { Text(stateText(tv, status, openTvs)) },
                                settingIcon = { Icon(Icons.Default.Tv, null, modifier = Modifier.fillMaxSize()) },
                            )
                        }
                    }
                }
            }
            Section(if (main == null) null else "Manage") {
                if (main != null) item {
                    PreferenceSetting(
                        settingTitle = { Text("Link another TV") },
                        settingIcon = { Icon(Icons.Default.QrCodeScanner, null, modifier = Modifier.fillMaxSize()) },
                        onClick = { if (canScan) navActions.scanQrCode() },
                    )
                }
                item {
                    PreferenceSetting(
                        settingTitle = { Text(if (main == null) "How to install it on a TV" else "Help") },
                        settingIcon = { Icon(Icons.AutoMirrored.Filled.Help, null, modifier = Modifier.fillMaxSize()) },
                        onClick = { uriHandler.openUri(if (main == null) INSTALL_PAGE else HELP_PAGE) },
                    )
                }
                linked.forEach { tv ->
                    item {
                        PreferenceSetting(
                            settingTitle = { Text("Remove ${tv.name}") },
                            settingIcon = { Icon(Icons.Default.Delete, null, modifier = Modifier.fillMaxSize()) },
                            onClick = { removing = tv },
                        )
                    }
                }
            }
        }
    }

    tvs?.find { it.deviceId == settingUp }?.let { tv ->
        SetupSheet(tv, sender, onDismiss = { settingUp = null })
    }

    removing?.let { tv ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${tv.name}?") },
            text = { Text("This phone can't use the TV until you link it again. The TV goes on listing this phone until you remove it there too.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        removing = null
                        scope.launch {
                            try {
                                withContext(NonCancellable + Dispatchers.IO) { linkedTvs.remove(tv.deviceId) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                Log.w(TAG, "The TV can't be removed", e)
                            }
                        }
                    }
                ) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun PairingLine(state: PairingState, onCancel: () -> Unit) {
    when (state) {
        PairingState.Nothing -> Unit
        is PairingState.Scanned -> Text("Allow the local network to link with ${state.tvName}.")
        is PairingState.Linking -> Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            Text("Linking with ${state.tvName}…", modifier = Modifier.weight(1f))
            TextButton(onClick = onCancel) { Text("Cancel") }
        }

        is PairingState.Linked -> Text("Linked with ${state.tv.name}", style = MaterialTheme.typography.titleMedium)
        is PairingState.Failed -> Text(state.message, color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun Section(title: String?, content: CategoryGroupScope.() -> Unit) {
    Column {
        if (title != null) BlurGroupHeader(title)
        CategoryGroup(content = content)
    }
}

@Composable
private fun Hero(picture: TvPictureState, posterUrl: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
            TvPicture(picture, posterUrl, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            content()
        }
    }
}

@Composable
private fun NoTv(canScan: Boolean, onScan: () -> Unit) {
    Hero(TvPictureState.NotLinked) {
        Text("Watch on the big screen", style = MaterialTheme.typography.titleLarge)
        Text("AnimeWorld has its own app for Android TV and Google TV.", style = MaterialTheme.typography.bodyMedium)
        Button(onClick = onScan, enabled = canScan) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Scan the code on your TV", modifier = Modifier.padding(start = 8.dp))
        }
    }
    Section("How to link it") {
        listOf(
            "Install AnimeWorld TV on your TV.",
            "On the TV, choose Set up with phone. Or later, go to Settings, Account and sync, Linked phones, and choose Link a phone.",
            "Scan the code it shows. Both devices must be on the same Wi-Fi.",
        ).forEachIndexed { index, step ->
            item {
                PreferenceSetting(
                    settingTitle = { Text(step) },
                    settingIcon = { Text("${index + 1}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.align(Alignment.Center)) },
                )
            }
        }
    }
}

@Composable
private fun MainTv(
    tv: LinkedTv,
    status: LinkStatus,
    openTvs: List<LinkedTv>,
    playing: CastUiState?,
    canSetUp: Boolean,
    onSetUp: () -> Unit,
    onScan: () -> Unit,
    onRemote: () -> Unit,
) {
    val state = stateText(tv, status, openTvs)
    val picture = when {
        playing != null -> TvPictureState.Playing
        isOpen(tv, status, openTvs) -> TvPictureState.Open
        else -> TvPictureState.Closed
    }
    Hero(picture, playing?.posterUrl) {
        Text(tv.name, style = MaterialTheme.typography.titleLarge)
        Text(playing?.nowPlaying() ?: state, style = MaterialTheme.typography.bodyMedium)
        if (playing != null) {
            LinearProgressIndicator(
                progress = { (playing.positionMs.toFloat() / playing.durationMs).coerceIn(0f, 1f) },
                drawStopIndicator = {},
                modifier = Modifier.fillMaxWidth(),
            )
        } else if (state == NOT_REACHABLE) {
            Text("Open AnimeWorld on the TV and this phone connects by itself.", style = MaterialTheme.typography.bodyMedium)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (playing != null) Button(onClick = onRemote) { Text("Open the remote") }
            if (canSetUp) {
                if (playing != null) FilledTonalButton(onClick = onSetUp) { Text("Set up this TV") }
                else Button(onClick = onSetUp) { Text("Set up this TV") }
            }
            if (isUnknownTo(tv, status)) Button(onClick = onScan) { Text("Scan again") }
        }
    }
}

@Composable
private fun WhatYouCanDo() = Section("What you can do") {
    item {
        PreferenceSetting(
            settingTitle = { Text("Play on the TV") },
            summaryValue = { Text("Choose the TV with the cast button, then start an episode here") },
            settingIcon = { Icon(Icons.Default.PlayArrow, null, modifier = Modifier.fillMaxSize()) },
        )
    }
    item {
        PreferenceSetting(
            settingTitle = { Text("Type with this phone") },
            summaryValue = { Text("Open a text field on the TV, and this phone offers its keyboard") },
            settingIcon = { Icon(Icons.Default.Keyboard, null, modifier = Modifier.fillMaxSize()) },
        )
    }
}

internal fun isConnectedTo(tv: LinkedTv, status: LinkStatus): Boolean =
    status is LinkStatus.Connected && status.tv.deviceId == tv.deviceId

/** Whether the app is open on [tv]. A connection that was just lost says more than an earlier search. */
internal fun isOpen(tv: LinkedTv, status: LinkStatus, openTvs: List<LinkedTv>): Boolean =
    isConnectedTo(tv, status) ||
        openTvs.any { it.deviceId == tv.deviceId } && !(status is LinkStatus.Lost && status.tv.deviceId == tv.deviceId)

/** Whether [tv] refused this phone because it doesn't know it anymore. */
internal fun isUnknownTo(tv: LinkedTv, status: LinkStatus): Boolean =
    status is LinkStatus.Refused && status.tv?.deviceId == tv.deviceId && status.why == LinkRefusal.NotPaired

internal fun stateText(tv: LinkedTv, status: LinkStatus, openTvs: List<LinkedTv>): String {
    val isAbout = status.tv?.deviceId == tv.deviceId
    return when {
        isAbout && status is LinkStatus.Connected -> "Open and connected"
        isAbout && status is LinkStatus.Connecting -> "Connecting…"
        isAbout && status is LinkStatus.Lost -> NOT_REACHABLE
        isUnknownTo(tv, status) -> UNKNOWN_PHONE
        isAbout && status is LinkStatus.Refused -> status.why.explain()
        openTvs.any { it.deviceId == tv.deviceId } -> "Open on this Wi-Fi"
        else -> NOT_REACHABLE
    }
}

/** Without the tries that follow each other while a TV can't be reached. */
internal fun Flow<LinkStatus>.calm(): Flow<LinkStatus> = runningReduce { shown, new ->
    val isTryingAgain = shown is LinkStatus.Lost && new is LinkStatus.Connecting && shown.tv.deviceId == new.tv.deviceId
    if (isTryingAgain) shown else new
}
