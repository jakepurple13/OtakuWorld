package com.programmersbox.animeworldtv.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.anime.shared.link.SetupStep
import com.programmersbox.anime.shared.videoplayer.videoPlayerStyle
import com.programmersbox.animeworldtv.details.RowGrowth
import com.programmersbox.animeworldtv.extensions.InstallPagePanel
import com.programmersbox.animeworldtv.extensions.openInstallPage
import com.programmersbox.animeworldtv.settings.PlayerStylePicker
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.ui.KeepFocusInView
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvFocusMemory
import com.programmersbox.animeworldtv.ui.TvRow
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.ignoreHeldOk
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.koin.compose.koinInject

// Focus keys. A row's begins with a prefix, so it can't be one of these.
private const val ALLOW = "allow"
private const val DONE = "done"
private const val SKIP_EXTENSIONS = "skip-extensions"
private const val SKIP_SYNC = "skip-sync"
private const val SHOW_CODE = "show-code"
private const val GO_ON = "go-on"

private const val IGNORE_OK_MILLIS = 500L

// Headers, which can't have focus
private const val EXTENSIONS = "extensions"
private const val MISSING = "missing"

private val SetupKind.key get() = "step:$name"
private val ExtensionInstall.key get() = "extension:$packageName"

/**
 * What the page shows.
 *
 * @param state null while it waits for the phone
 * @param rows the extensions, which can change after the setup has ended
 */
data class SetupProgressInfo(
    val state: SetupState?,
    val rows: List<ExtensionInstall> = emptyList(),
    val isReceiving: Boolean = false,
    val isReadingAccount: Boolean = false,
    val needsPermission: Boolean = false,
    val isSkipped: Boolean = false,
)

/** @param openInstallPage opens Android's "Install unknown apps" page. False if this TV has none. */
class SetupActions(
    val openInstallPage: () -> Boolean,
    val skip: (SetupKind) -> Unit,
    val tryAgain: (packageName: String) -> Unit,
    val showCode: () -> Unit,
    val done: () -> Unit,
)

/** How far the setup from the phone is. It goes on without this page. */
@Composable
fun SetupScreen(
    pages: SetupPages = koinInject(),
    receiver: SetupReceiver = koinInject(),
    extensions: ExtensionSetup = koinInject(),
) {
    val context = LocalContext.current
    val state by pages.shown.collectAsState()
    val rows by extensions.rows.collectAsState()
    val isReceiving by receiver.fromPhone.collectAsState()
    val isReadingAccount by receiver.isReadingAccount.collectAsState()
    val needsPermission by extensions.needsPermission.collectAsState()
    val isSkipped by extensions.isSkipped.collectAsState()
    // There is nothing to come back for
    BackHandler(enabled = state?.isFinished == true, onBack = pages::done)
    SetupContent(
        info = SetupProgressInfo(state, rows, isReceiving, isReadingAccount, needsPermission, isSkipped),
        actions = remember(pages, receiver, extensions, context) {
            SetupActions(context::openInstallPage, receiver::skip, extensions::tryAgain, pages::showCode, pages::done)
        },
    )
}

/** The last page of a new TV, right before Home. The first run is saved as done by then. */
@Composable
fun SetupStyleScreen() {
    val navActions = LocalNavActions.current
    val save = rememberSave()
    val style = videoPlayerStyle.stored { asFlow() } ?: return
    PlayerStylePicker(
        selected = style,
        onSelect = { save { videoPlayerStyle.set(it) } },
        onStart = { navActions.remove(SetupStyleKey) },
    )
}

@Composable
internal fun SetupContent(info: SetupProgressInfo, actions: SetupActions) {
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()
    var missingInstallPage by remember { mutableStateOf(false) }

    // Without a setup that got here, there are only the ways to go on
    val state = info.state?.takeIf { it.problem == null }
    val isOver = state?.isOver == true
    val steps = state?.steps.orEmpty()
    val (missing, listed) = remember(info) {
        (if (state == null) emptyList() else info.rows).partition { it.status == InstallStatus.Missing && it.detail == NOT_IN_ANY_REPO }
    }
    val buttons = buildList {
        if (state == null) {
            add(SHOW_CODE)
            add(GO_ON)
            return@buildList
        }
        if (info.needsPermission) add(ALLOW)
        if (isOver) add(DONE)
        if (!isOver && steps.any { it.kind == SetupKind.Extensions && it.canBeSkipped } && !info.isSkipped) add(SKIP_EXTENSIONS)
        if (steps.any { it.isPasswordNeeded }) add(SKIP_SYNC)
    }
    val listKeys = remember(steps, listed, missing) {
        buildList {
            steps.forEach { add(it.kind.key) }
            if (listed.isNotEmpty()) add(EXTENSIONS)
            listed.forEach { add(it.key) }
            if (missing.isNotEmpty()) add(MISSING)
            missing.forEach { add(it.key) }
        }
    }

    // "Done" gets focus by itself, and OK may have been meant for what had it before
    Box(Modifier.fillMaxSize().ignoreHeldOk(isOver, if (isOver) IGNORE_OK_MILLIS else 0)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, top = TvSizes.SafeY),
        ) {
            Text(
                when {
                    info.state == null -> "Choose on your phone what to send"
                    state == null -> info.state.problem.orEmpty()
                    isOver -> "This TV is set up"
                    else -> "Setting up this TV"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                info.whatItDoes(steps),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                buttons.forEach { key ->
                    key(key) {
                        val (text, onClick) = when (key) {
                            ALLOW -> "Allow installs" to { missingInstallPage = !actions.openInstallPage() }
                            DONE -> "Done" to actions.done
                            SKIP_EXTENSIONS -> "Skip extensions" to { actions.skip(SetupKind.Extensions) }
                            SKIP_SYNC -> "Skip sync" to { actions.skip(SetupKind.Sync) }
                            SHOW_CODE -> "Show the code again" to actions.showCode
                            else -> "Go on without it" to actions.done
                        }
                        TvButton(
                            text = text,
                            primary = key == ALLOW || key == DONE || key == SHOW_CODE,
                            onClick = onClick,
                            modifier = Modifier.focusMemory(memory, key),
                        )
                    }
                }
            }
            if (state != null) {
                KeepFocusInView(listState, memory, listKeys)
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(start = RowGrowth, end = RowGrowth, top = 4.dp, bottom = TvSizes.SafeY),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .padding(end = TvSizes.SafeX - RowGrowth * 2)
                        .offset(x = -RowGrowth)
                        .fillMaxSize(),
                ) {
                    items(steps, key = { it.kind.key }) { step ->
                        TvRow(
                            title = step.kind.title,
                            detail = step.text,
                            leading = step.icon,
                            onClick = {},
                            modifier = Modifier.animateItem().focusMemory(memory, step.kind.key),
                        )
                    }
                    extensionRows(EXTENSIONS, "Extensions", listed, memory, actions.tryAgain)
                    extensionRows(MISSING, "Not in any repo", missing, memory, actions.tryAgain)
                }
            }
        }
        InstallPagePanel(missingInstallPage, "go on here", onDismiss = { missingInstallPage = false })
    }

    val start = when {
        state == null -> SHOW_CODE
        isOver -> DONE
        // Never on a button that skips something: this page opens by itself, and the user may be pressing OK
        else -> listKeys.firstOrNull() ?: buttons.firstOrNull()
    }
    RestoreFocus(memory, keys = remember(buttons, listKeys) { buttons + listKeys }, first = start)

    LaunchedEffect(isOver) { if (isOver) memory.goTo(DONE) }
    // After the one above, so that it wins. Android's page may have ended the activity, and then this page starts anew.
    val needed = when {
        info.needsPermission -> ALLOW
        else -> listed.find { it.status == InstallStatus.Confirm }?.key ?: steps.find { it.isPasswordNeeded }?.kind?.key
    }
    LaunchedEffect(needed) {
        if (needed == null) return@LaunchedEffect
        val index = listKeys.indexOf(needed)
        if (index >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.key == needed }) listState.scrollToItem(index)
        memory.goTo(needed)
    }
}

private fun LazyListScope.extensionRows(
    header: String,
    title: String,
    rows: List<ExtensionInstall>,
    memory: TvFocusMemory,
    tryAgain: (packageName: String) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = header) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.animateItem().padding(top = 14.dp, bottom = 4.dp))
    }
    items(rows, key = { it.key }) { row ->
        TvRow(
            title = row.name,
            detail = row.text,
            leading = row.icon,
            onClick = { if (row.canTryAgain) tryAgain(row.packageName) },
            modifier = Modifier.animateItem().focusMemory(memory, row.key),
        )
    }
}

private fun SetupProgressInfo.whatItDoes(steps: List<SetupStep>): String {
    fun isAt(kind: SetupKind, vararg status: SetupStatus) = steps.any { it.kind == kind && it.status in status }
    return when {
        state == null -> "If your phone shows nothing, open Link a TV in its settings and press \"Set up this TV\"."
        state.problem != null -> "What was on this TV is still there."
        needsPermission -> "Android wants you to allow AnimeWorldTV to install extensions first."
        rows.any { it.status == InstallStatus.Confirm } -> ANDROID_ASKS
        state.isOver && rows.any { it.isOpen } -> "Installing your extensions"
        state.isOver -> if (steps.all { it.status == SetupStatus.Done }) "Everything from your phone is here." else "Some of it isn't here. See below."
        isReceiving -> "Getting everything from your phone. Keep AnimeWorld open there."
        steps.any { it.isPasswordNeeded } -> "Type the password of your sync account on your phone"
        isReadingAccount -> "Checking your sync account"
        isAt(SetupKind.Sync, SetupStatus.Running) -> "Signing in to your sync account"
        isAt(SetupKind.Extensions, SetupStatus.NeedsYou) -> ANDROID_ASKS
        isAt(SetupKind.Extensions, SetupStatus.Running) -> "Installing your extensions"
        else -> "Adding what your phone sent"
    }
}

private const val ANDROID_ASKS = "Android asks about each extension. Say yes to install it."

private val SetupStep.isPasswordNeeded get() = kind == SetupKind.Sync && status == SetupStatus.NeedsYou
private val SetupStep.canBeSkipped get() = status != SetupStatus.Done && status != SetupStatus.Failed

// The names that the phone uses too
private val SetupKind.title
    get() = when (this) {
        SetupKind.Backup -> "Your data"
        SetupKind.Continue -> "Continue watching"
        SetupKind.Extensions -> "Extensions and repos"
        SetupKind.Sync -> "Your sync account"
    }

private val SetupStep.text
    get() = detail ?: when (status) {
        SetupStatus.Waiting -> "Waiting"
        SetupStatus.Running -> "Working on it"
        SetupStatus.NeedsYou -> "Needs your OK"
        SetupStatus.Done -> "Done"
        SetupStatus.Failed -> "Something went wrong"
    }

private val SetupStep.icon: ImageVector
    get() = when (status) {
        SetupStatus.Waiting -> Icons.Default.Schedule
        SetupStatus.Running -> Icons.Default.Sync
        SetupStatus.NeedsYou -> Icons.Default.TouchApp
        SetupStatus.Done -> Icons.Default.Check
        SetupStatus.Failed -> Icons.Default.ErrorOutline
    }

private val ExtensionInstall.text
    get() = when (status) {
        InstallStatus.Waiting -> "Waiting"
        InstallStatus.Installing -> "Installing"
        InstallStatus.Confirm -> detail ?: "Needs your OK"
        InstallStatus.Installed -> "Installed"
        InstallStatus.Skipped -> "Skipped. Press OK to try again"
        InstallStatus.Failed -> "${detail ?: "Couldn't be installed"}. Press OK to try again"
        // The header says why
        InstallStatus.Missing -> detail.takeIf { it != NOT_IN_ANY_REPO }
    }

private val ExtensionInstall.icon: ImageVector
    get() = when (status) {
        InstallStatus.Waiting -> Icons.Default.Schedule
        InstallStatus.Installing -> Icons.Default.Download
        InstallStatus.Confirm -> Icons.Default.TouchApp
        InstallStatus.Installed -> Icons.Default.Check
        InstallStatus.Skipped -> Icons.Default.SkipNext
        InstallStatus.Failed -> Icons.Default.ErrorOutline
        InstallStatus.Missing -> Icons.Default.SearchOff
    }
