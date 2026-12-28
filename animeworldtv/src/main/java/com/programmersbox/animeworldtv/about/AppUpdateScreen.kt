package com.programmersbox.animeworldtv.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.data.BackupKey
import com.programmersbox.animeworldtv.data.StorageKey
import com.programmersbox.animeworldtv.downloads.sizeText
import com.programmersbox.animeworldtv.extensions.InstallPagePanel
import com.programmersbox.animeworldtv.extensions.openInstallPage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.WatchedBar
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.domain.AppUpdateStatusStore
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateUiState
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.AppUpdateViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.update.UpdatePhase
import com.programmersbox.kmpuiviews.repository.DownloadStateInterface
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus
import com.programmersbox.kmpuiviews.utils.InstallErrorReason
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import java.io.File

// Focus keys. The first button is always there, so it keeps its key while the update goes on.
private const val MAIN = "main"
private const val AGAIN = "again"
private const val LATER = "later"
private const val SKIP = "skip"
private const val NOTES = "notes"

/** Of the only button while there is no update. It is in another place, so it isn't [MAIN]. */
private const val NO_UPDATE = "noUpdate"

private const val MAX_NOTES = 6

/** The button that goes on from where the update is. */
private class Step(val label: String, val onClick: () -> Unit)

/** The file is on this TV, and Android can install it. */
private val UpdatePhase.hasFile: Boolean
    get() = this == UpdatePhase.Cancelled || this == UpdatePhase.PermissionRequired ||
        this is UpdatePhase.InstallFailed && reason == InstallErrorReason.STORAGE

/** How long until the size is asked for again. Twice as long after each time, up to [MAX_SIZE_AGAIN_MILLIS]. */
private const val SIZE_AGAIN_MILLIS = 2_000L
private const val MAX_SIZE_AGAIN_MILLIS = 60_000L

private val UpdatePhase.isUnderWay: Boolean
    get() = this is UpdatePhase.Downloading || this == UpdatePhase.WaitingForConfirmation || this == UpdatePhase.Installing

/** What the page says about the update. Null before it starts. */
private fun UpdatePhase.text(): String? = when (this) {
    UpdatePhase.Checking, UpdatePhase.CheckFailed, UpdatePhase.UpToDate, UpdatePhase.Idle -> null
    is UpdatePhase.Downloading -> "Downloading"
    is UpdatePhase.DownloadFailed -> "The download failed. Check the TV's connection and try again."
    UpdatePhase.PermissionRequired -> "It is downloaded. Android has to allow installs from this app first."
    UpdatePhase.WaitingForConfirmation ->
        "Android asks whether to install it. If you don't see that page, stop here and start again."

    UpdatePhase.Installing -> "Installing. The app closes for it. Open it again from the TV's home screen."
    UpdatePhase.Cancelled -> "It is downloaded and ready to install."
    is UpdatePhase.InstallFailed -> when (reason) {
        InstallErrorReason.STORAGE -> "Android needs more free space to install it."
        InstallErrorReason.CONFLICT ->
            "The installed app is from somewhere else, and Android only updates an app from the same place. Back up " +
                "your data, uninstall the app, and install the new version."

        InstallErrorReason.INCOMPATIBLE -> "This version doesn't run on this TV."
        InstallErrorReason.INVALID -> "The downloaded file is damaged. Download it again."
        InstallErrorReason.BLOCKED -> "Android blocked the install. The TV's settings or its owner may not allow it."
        else -> "Android couldn't install it. Try again."
    }
}

/**
 * The way from an update that is offered to one that is installed.
 *
 * @param freeBytes of the drive that a folder is on
 */
@Composable
fun AppUpdateScreen(
    viewModel: AppUpdateViewModel = koinViewModel { parametersOf(false) },
    freeBytes: (File) -> Long = File::getUsableSpace,
) {
    val context = LocalContext.current
    val navActions = LocalNavActions.current
    val wanted = koinInject<WantedUpdate>()
    val repository = koinInject<AppUpdateRepository>()
    val downloads = koinInject<DownloadStateInterface>()
    val statuses = koinInject<AppUpdateStatusStore>()
    val genericInfo = koinInject<KmpGenericInfo>()
    val state by viewModel.state.collectAsState()
    val phase = state.phase

    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    // Both can have changed on another page or in Android's settings
    val isAllowed = remember(resumes) { context.packageManager.canRequestPackageInstalls() }
    val free = remember(resumes, phase::class) { freeBytes(context.cacheDir) }
    // The view model asks for it only once
    var sizeAgain by remember(state.offeredVersion) { mutableStateOf<Long?>(null) }
    val sizeBytes = state.sizeBytes ?: sizeAgain
    // Android copies the file to install it
    val missing = sizeBytes?.let { (if (phase.hasFile) it else it * 2) - free }?.takeIf { it > 0 }
    var missingInstallPage by remember { mutableStateOf(false) }

    /** Also right after one that failed: its work stays for some seconds, and nothing new would start next to it. */
    fun restart(status: DownloadAndInstallStatus, start: () -> Unit) {
        val url = repository.offered.value?.downloadUrl(genericInfo.apkString) ?: return
        downloads.cancelAppUpdate(url)
        // At once, because the work waits while the TV is offline
        statuses.update(url, status)
        start()
    }

    val scope = rememberCoroutineScope()
    // Somebody wants the update, and its size isn't known yet
    var goesOn by remember { mutableStateOf(false) }

    fun start() {
        goesOn = false
        val url = repository.offered.value?.downloadUrl(genericInfo.apkString) ?: return
        scope.launch {
            // Work that was stopped deletes the file, but only after the page has heard that it was stopped
            if (phase.hasFile && withContext(Dispatchers.IO) { downloads.hasDownloadedFile(url) }) {
                restart(DownloadAndInstallStatus.Installing, viewModel::install)
            } else {
                restart(DownloadAndInstallStatus.Downloading(0f), viewModel::download)
            }
        }
    }

    // The version on offer, or that there is none. Null while it looks.
    val answer = state.offeredVersion ?: phase.takeIf { it == UpdatePhase.UpToDate || it == UpdatePhase.CheckFailed }
    LaunchedEffect(resumes, answer) {
        if (resumes == 0 || answer == null || !wanted.isWanted) return@LaunchedEffect
        // Only this once. Whoever comes back without allowing it, or to no update, can press the button again.
        wanted.isWanted = false
        goesOn = isAllowed && state.offeredVersion != null
    }
    LaunchedEffect(goesOn, sizeBytes) {
        if (!goesOn) return@LaunchedEffect
        if (sizeBytes == null) {
            val url = repository.offered.value?.downloadUrl(genericInfo.apkString) ?: return@LaunchedEffect
            var wait = SIZE_AGAIN_MILLIS
            while (sizeAgain == null) {
                delay(wait)
                wait = (wait * 2).coerceAtMost(MAX_SIZE_AGAIN_MILLIS)
                sizeAgain = repository.apkSize(url)
            }
            return@LaunchedEffect
        }
        goesOn = false
        if (missing == null && !phase.isUnderWay) start()
    }

    val freeUpSpace = Step("Free up space") { navActions.navigate(StorageKey) }
    val goBack = Step("Go back") { navActions.popBackStack() }
    fun ready(label: String) = when {
        !isAllowed -> Step("Allow installs") {
            wanted.isWanted = true
            missingInstallPage = !context.openInstallPage()
        }

        missing != null -> freeUpSpace
        else -> Step(label, ::start)
    }

    val step = when (phase) {
        UpdatePhase.Checking, UpdatePhase.Installing -> goBack
        UpdatePhase.CheckFailed -> Step("Try again", viewModel::check)
        UpdatePhase.UpToDate -> Step("Check again", viewModel::check)
        UpdatePhase.Idle -> ready("Download and install")
        is UpdatePhase.Downloading, UpdatePhase.WaitingForConfirmation -> Step("Stop", viewModel::cancelDownload)
        is UpdatePhase.DownloadFailed -> ready("Try again")
        UpdatePhase.Cancelled, UpdatePhase.PermissionRequired -> ready("Install")
        is UpdatePhase.InstallFailed -> when (phase.reason) {
            InstallErrorReason.CONFLICT -> Step("Back up") { navActions.navigate(BackupKey) }
            InstallErrorReason.INCOMPATIBLE -> goBack
            InstallErrorReason.INVALID -> ready("Download again")
            // Android wants more than what is missing by this app's count
            InstallErrorReason.STORAGE -> freeUpSpace
            else -> ready("Try again")
        }
    }

    val memory = rememberTvFocusMemory()
    val offered = state.offeredVersion
    val others = if (offered == null) emptyList() else buildList {
        if (phase is UpdatePhase.InstallFailed && phase.reason == InstallErrorReason.STORAGE && missing == null) {
            add(AGAIN to ready("Try again"))
        }
        if (!phase.isUnderWay) {
            add(
                LATER to Step("Remind me later") {
                    viewModel.remindLater()
                    navActions.popBackStack()
                }
            )
            add(
                SKIP to if (state.skipped) Step("Don't skip this version", viewModel::undoSkip) else Step("Skip this version") {
                    viewModel.skip()
                    navActions.popBackStack()
                }
            )
        }
        add(NOTES to Step("All release notes") { navActions.navigate(Screen.ReleaseNotesScreen) })
    }

    Box(Modifier.fillMaxSize()) {
        if (offered == null) {
            TvPageMessage(
                title = when (phase) {
                    UpdatePhase.CheckFailed -> "Couldn't check"
                    UpdatePhase.UpToDate -> "Up to date"
                    else -> "Looking for an update"
                },
                text = when (phase) {
                    UpdatePhase.CheckFailed -> "The TV may be offline."
                    UpdatePhase.UpToDate -> "There is nothing newer than ${AppUpdate.displayVersion(state.installedVersion)} for this TV."
                    else -> null
                },
            ) {
                TvButton(step.label, step.onClick, Modifier.focusMemory(memory, NO_UPDATE), primary = true)
            }
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(44.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = TvSizes.ContentStart, top = TvSizes.SafeY, end = TvSizes.SafeX, bottom = TvSizes.SafeY),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    // For large text
                    modifier = Modifier.width(360.dp).verticalScroll(rememberScrollState()),
                ) {
                    Text(
                        "${AppUpdate.displayVersion(state.installedVersion)} to ${AppUpdate.displayVersion(offered)}",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        listOfNotNull(sizeBytes?.let { "${sizeText(it)}." }, "Your data stays as it is.").joinToString(" "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!phase.isUnderWay) {
                        Check(isAllowed, if (isAllowed) "Install allowed" else "Android doesn't allow installs from this app yet")
                        if (sizeBytes != null) Check(missing == null, if (missing == null) "Enough space" else "${sizeText(missing)} more space needed")
                    }
                    val fraction = (phase as? UpdatePhase.Downloading)?.fraction?.coerceIn(0f, 1f)
                    // Without space around a text that isn't there
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Always there, or a screen reader wouldn't notice the first step. Not with the percentage, or it
                            // would never stop talking.
                            Box(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                                phase.text()?.let { Text(it, Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.bodyLarge) }
                            }
                            if (fraction != null) Text("${(fraction * 100).toInt()}%", style = MaterialTheme.typography.bodyLarge)
                        }
                        if (fraction != null) WatchedBar(fraction, Modifier.padding(bottom = 12.dp))
                        TvButton(step.label, step.onClick, Modifier.focusMemory(memory, MAIN), primary = true)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        others.forEach { (key, other) -> TvButton(other.label, other.onClick, Modifier.focusMemory(memory, key)) }
                    }
                }
                News(state, Modifier.weight(1f))
            }
        }
        InstallPagePanel(missingInstallPage, then = "the update goes on", onDismiss = { missingInstallPage = false })
        val first = if (offered == null) NO_UPDATE else MAIN
        RestoreFocus(memory, keys = listOf(first) + others.map { it.first }, first = first)
    }
}

@Composable
private fun Check(isFine: Boolean, text: String) =
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (isFine) Icons.Default.CheckCircle else Icons.Default.Warning,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }

/** The first lines of what is new. All of them have a page of their own. */
@Composable
private fun News(state: AppUpdateUiState, modifier: Modifier) {
    val entries = state.notes.flatMap { version -> version.groups.flatMap { it.second } }
    if (entries.isEmpty()) return
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .background(Color.White.copy(alpha = .07f), RoundedCornerShape(16.dp))
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Text("What's new", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        entries.take(MAX_NOTES).forEach {
            Text(it.body.text.withoutMarkup(), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (entries.size > MAX_NOTES) Text("And ${entries.size - MAX_NOTES} more", style = MaterialTheme.typography.bodyMedium)
    }
}
