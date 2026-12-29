package com.programmersbox.animeworldtv.account

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Login
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.link.LinkServer
import com.programmersbox.animeworldtv.link.LinkedPhones
import com.programmersbox.animeworldtv.link.collectPhones
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.RowInset
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.StepRow
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.readAgain
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.setup.PollMillis
import com.programmersbox.animeworldtv.setup.PullFirstEngine
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.setup.SyncAccount
import com.programmersbox.animeworldtv.setup.SyncOutcome
import com.programmersbox.animeworldtv.setup.SyncProblem
import com.programmersbox.animeworldtv.setup.SyncSignIn
import com.programmersbox.animeworldtv.setup.Tries
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.supabaseintegration.sync.SyncConfigRepository
import com.programmersbox.supabaseintegration.sync.SyncConnectedStatus
import com.programmersbox.supabaseintegration.sync.SyncManager
import com.programmersbox.supabaseintegration.ui.viewmodel.BackupPreferencesViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The sync account: how to sign in, or how the sync is. */
@Serializable
data object AccountKey : NavKey

/** What is synced. */
@Serializable
data object SyncTablesKey : NavKey

/** How often the sync looks for changes, and how often it tries. */
@Serializable
data object SyncAdvancedKey : NavKey

/** On the help site, because a phone can't run the script from a file on GitHub. */
internal const val UPGRADE_PAGE = "https://jakepurple13.github.io/OtakuWorld/sync/#upgrading-from-an-older-version"

internal const val CHECKING = "Looking for your account…"
internal const val RAN_OUT = "The sync stopped, because the TV couldn't renew its sign in. It tries again when it has a connection."
internal const val OFFLINE = "The TV has no network. It syncs by itself once it has one."

/**
 * What [AccountContent] shows.
 *
 * @param account null until it is known
 * @param pollMillis how often the sync looks for changes on a metered network. Null until it is known.
 * @param phone the name of a linked phone that is connected
 */
internal data class AccountUi(
    val account: SyncAccount?,
    val status: SyncConnectedStatus = SyncConnectedStatus.Idle,
    val outcome: SyncOutcome = SyncOutcome(),
    val isSyncing: Boolean = false,
    val running: AccountTask? = null,
    val pollMillis: Long? = null,
    val phone: String? = null,
    /** Why the last sign in with the remote didn't work. */
    val failure: SyncProblem? = null,
)

internal class AccountActions(
    val showCode: () -> Unit,
    val type: () -> Unit,
    val syncNow: () -> Unit,
    val openTables: () -> Unit,
    /** How many changes weren't sent yet. */
    val countUnsent: suspend () -> Int,
    val signOut: () -> Unit,
)

@Composable
fun AccountScreen(
    signIn: SyncSignIn = koinInject(),
    work: AccountWork = koinInject(),
    engine: PullFirstEngine = koinInject(),
    manager: SyncManager = koinInject(),
    config: SyncConfigRepository = koinInject(),
    linkedPhones: LinkedPhones = koinInject(),
    connected: StateFlow<Set<String>> = koinInject<LinkServer>().connected,
    showCode: () -> Unit = koinInject<SetupPages>()::showCode,
) {
    val navActions = LocalNavActions.current
    val connectedPhones by connected.collectAsStateWithLifecycle()
    AccountContent(
        ui = rememberAccountUi(signIn, work, engine, manager).copy(
            pollMillis = config.stored { listenForChanges() }?.pollIntervalMs,
            phone = linkedPhones.collectPhones()?.find { !it.isComputer && it.id in connectedPhones }?.name,
        ),
        actions = AccountActions(
            showCode = showCode,
            type = { navActions.navigate(SignInKey) },
            syncNow = work::syncNow,
            openTables = { navActions.navigate(SyncTablesKey) },
            countUnsent = signIn::countUnsent,
            signOut = work::signOut,
        ),
    )
}

/** Without what only [AccountScreen] shows. */
@Composable
internal fun rememberAccountUi(
    signIn: SyncSignIn = koinInject(),
    work: AccountWork = koinInject(),
    engine: PullFirstEngine = koinInject(),
    manager: SyncManager = koinInject(),
): AccountUi {
    val account = signIn.rememberAccount()
    val status by manager.syncConnectedStatus.collectAsStateWithLifecycle()
    val outcome by engine.outcome.collectAsStateWithLifecycle()
    val isSyncing by remember(work) { work.isSyncing }.collectAsStateWithLifecycle(false)
    val state by work.state.collectAsStateWithLifecycle()
    return AccountUi(
        account = account,
        status = status,
        outcome = outcome,
        isSyncing = isSyncing,
        running = state.running,
        failure = state.problem.takeIf { state.last == AccountTask.SignIn || state.last == AccountTask.CreateAccount },
    )
}

/** How far signing in is, or that it failed. */
internal val AccountUi.signInText
    get() = when {
        running == AccountTask.SignIn || running == AccountTask.CreateAccount -> "Signing in…"
        else -> "It didn't work".takeIf { failure != null && failure != SyncProblem.ConfirmFirst }
    }

internal fun AccountUi.syncText(context: Context) =
    if (isSyncing) "Syncing…" else outcome.lastSync?.let(context::lastSyncText) ?: "Not synced since the app started"

/** Null until it is known. When the app comes back to the front the session is read again, and what was shown stays meanwhile. */
@Composable
internal fun SyncSignIn.rememberAccount(): SyncAccount? {
    val account by remember(this) { account.readAgain() }.collectAsStateWithLifecycle(null)
    val known = remember(this) { arrayOfNulls<SyncAccount>(1) }
    if (account != null && account != SyncAccount.Checking) known[0] = account
    return known[0] ?: account
}

@Composable
internal fun AccountContent(ui: AccountUi, actions: AccountActions) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asksPhone by remember { mutableStateOf(false) }
    var showsHelp by remember { mutableStateOf(false) }
    var question by remember { mutableStateOf<Question?>(null) }
    var counting by remember { mutableStateOf<Job?>(null) }

    fun askToSignOut() {
        if (counting?.isActive == true) return
        counting = scope.launch {
            val unsent = try {
                actions.countUnsent()
            } catch (e: Exception) {
                // The question matters more
                0
            }
            question = Question(
                title = "Sign out?",
                text = "Everything on this TV stays, and is added to the account that signs in next." + when (unsent) {
                    0 -> ""
                    1 -> " One change wasn't sent yet."
                    else -> " $unsent changes weren't sent yet."
                },
                yes = "Sign out",
                icon = Icons.AutoMirrored.Filled.Logout,
                onYes = actions.signOut,
            )
        }
    }

    val rows: List<SettingsRow> = when (val account = ui.account) {
        null -> emptyList()
        SyncAccount.Checking -> listOf(InfoRow("checking", CHECKING, icon = Icons.Default.CloudQueue))
        SyncAccount.SignedOut -> listOf(
            OpenRow(
                key = "phone",
                title = "Sign in with your phone",
                detail = "Sends your sync project and account to this TV, so there is nothing to type",
                icon = Icons.Default.Smartphone,
            ) { if (ui.phone == null) actions.showCode() else asksPhone = true },
            OpenRow(
                key = "type",
                title = "Type it with the remote",
                detail = ui.failure?.text ?: "Project address, key, email and password. A linked device can type them too.",
                icon = Icons.Default.Keyboard,
                value = ui.signInText,
                announces = true,
                onClick = actions.type,
            ),
        )

        is SyncAccount.Expired -> listOf(
            OpenRow(
                key = "again",
                title = "Sign in again",
                detail = ui.failure?.text ?: RAN_OUT,
                icon = Icons.AutoMirrored.Filled.Login,
                value = account.email,
                onClick = actions.type,
            ),
            signOutRow(ui, ::askToSignOut),
        )

        is SyncAccount.SignedIn -> listOfNotNull(
            OpenRow(
                key = "sync",
                title = "Sync now",
                detail = when {
                    ui.status == SyncConnectedStatus.Offline -> "Not without a network"
                    // The next row says why
                    else -> "Not everything was synced".takeIf { ui.outcome.problem != null && !ui.isSyncing }
                },
                icon = Icons.Default.Sync,
                value = ui.syncText(context),
                enabled = ui.status != SyncConnectedStatus.Offline,
                busy = ui.isSyncing,
                announces = true,
                // It tells to wait
                onBusy = actions.syncNow,
                onClick = actions.syncNow,
            ),
            // Offline says it already
            problemRow(ui.outcome) { showsHelp = true }.takeIf { ui.status != SyncConnectedStatus.Offline },
            statusRow(ui),
            OpenRow(
                key = "tables",
                title = "What syncs",
                detail = "Favorites, lists, watched episodes and more",
                icon = Icons.Default.Storage,
                onClick = actions.openTables,
            ),
            signOutRow(ui, ::askToSignOut),
        )
    }

    AccountPage(
        title = "Account and sync",
        text = when (val account = ui.account) {
            is SyncAccount.SignedIn -> account.email?.let { "Signed in as $it" } ?: "Signed in"
            is SyncAccount.Expired -> "Signed out by itself"
            SyncAccount.SignedOut -> "With a sync account, your favorites, lists and watched episodes are the same on this TV and your phone."
            SyncAccount.Checking, null -> ""
        },
        rows = rows,
    ) {
        TvPanel(
            visible = asksPhone,
            title = "Sign in with ${ui.phone ?: "your phone"}",
            subtitle = "On the phone, open AnimeWorld's settings and choose “TV”. Choose “Set up this TV”, and leave “Your sync account” " +
                "on. You can turn the rest off.",
            items = listOf(
                TvPanelItem("done", "OK") {},
                TvPanelItem("code", "Show a code instead", "For a phone that isn't linked", icon = Icons.Default.QrCode, onClick = actions.showCode),
            ),
            onDismiss = { asksPhone = false },
        )
        TvQrPanel(
            visible = showsHelp,
            title = "Update your sync database",
            choices = listOf(
                QrChoice(
                    label = "Help page",
                    hint = "Scan with any camera, or open $UPGRADE_PAGE on a computer. The page has a script to run once in your project.",
                    text = UPGRADE_PAGE,
                )
            ),
            onDismiss = { showsHelp = false },
        )
        QuestionPanel(question, onDismiss = { question = null })
    }
}

/** The time doesn't tick, so it needs no words like "just now". */
private fun Context.lastSyncText(time: Long): String {
    val isToday = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate() == LocalDate.now()
    return if (isToday) "Last sync at ${DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_TIME)}"
    else "Last sync on ${DateUtils.formatDateTime(this, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME)}"
}

private fun signOutRow(ui: AccountUi, onClick: () -> Unit) = OpenRow(
    key = "signOut",
    title = "Sign out",
    icon = Icons.AutoMirrored.Filled.Logout,
    busy = ui.running == AccountTask.SignOut,
    onClick = onClick,
)

private fun problemRow(outcome: SyncOutcome, onHelp: () -> Unit): SettingsRow? {
    val problem = outcome.problem ?: return null
    val title = when (problem) {
        SyncProblem.Outdated -> "Your sync database needs an update"
        else -> outcome.table?.let { "“${tableName(it) ?: it.replaceFirstChar(Char::uppercase)}” didn't sync" } ?: "The last sync didn't work"
    }
    return when (problem) {
        SyncProblem.Outdated -> OpenRow(
            "problem", title, "Shows how. Until then nothing syncs, and everything stays on this TV.", Icons.Default.ErrorOutline, onClick = onHelp,
        )

        SyncProblem.OldTables -> OpenRow(
            "problem", title, "The tables of your sync project are older than the app. Shows how to update them.", Icons.Default.ErrorOutline, onClick = onHelp,
        )

        else -> InfoRow("problem", title, problem.text, Icons.Default.ErrorOutline)
    }
}

private fun statusRow(ui: AccountUi): SettingsRow = when (ui.status) {
    SyncConnectedStatus.Realtime -> InfoRow(
        "status", "Realtime",
        if (ui.outcome.problem == null) "Changes come and go at once" else "The TV is connected, but not everything syncs",
        Icons.Default.CloudQueue,
    )
    SyncConnectedStatus.Polling -> InfoRow(
        key = "status",
        title = "Polling",
        detail = "This network is metered, so the TV looks for changes ${ui.pollMillis?.let { "every ${durationText(it)}" } ?: "now and then"}",
        icon = Icons.Default.CloudQueue,
    )

    SyncConnectedStatus.Offline -> InfoRow(
        "status", "Offline", OFFLINE, Icons.Default.CloudOff,
    )

    SyncConnectedStatus.Idle -> InfoRow("status", "Connecting…", icon = Icons.Default.CloudQueue)
}

/** A page beside the menu with a title and [SettingsRows]. [panels] are above both. */
@Composable
internal fun AccountPage(title: String, text: String, rows: List<SettingsRow>, panels: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.padding(top = TvSizes.SafeY)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            SettingsRows(rows, Modifier.padding(start = TvSizes.ContentStart - RowInset, end = TvSizes.SafeX - RowInset))
        }
        panels()
    }
}

// region What syncs

/** The app's names of the tables are from a reader, or short. Null for those that are fine. */
private fun tableName(table: String): String? = when (table) {
    "favorite_items" -> "Favorites"
    "chapters_watched" -> "Watched episodes"
    "bookmarked_chapters" -> "Bookmarks"
    "history" -> "Searches"
    "custom_list_items" -> "Lists"
    "custom_list_info" -> "Titles in lists"
    "heatmap_items" -> "Episodes per day"
    "activity_timer" -> "Watching time"
    else -> null
}

@Composable
fun SyncTablesScreen(viewModel: BackupPreferencesViewModel, onTurnedOn: () -> Unit) {
    val navActions = LocalNavActions.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val on = state.items.filter { it.enabled }.map { it.tableName }.toSet()
    var before by remember { mutableStateOf<Set<String>?>(null) }
    val isLoaded = state.items.isNotEmpty()
    // Both, because nothing is on before it is loaded either
    LaunchedEffect(on, isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        // What was turned on just now has changes to get
        if (before?.containsAll(on) == false) onTurnedOn()
        before = on
    }
    AccountPage(
        title = "What syncs",
        text = "Only for this TV. What is off stays on this TV, and doesn't change with your other devices.",
        rows = if (state.items.isEmpty()) emptyList() else state.items.map { table ->
            SwitchRow(table.tableName, tableName(table.tableName) ?: table.displayName, on = table.enabled) { viewModel.setBackupEnabled(table.tableName, it) }
        } + OpenRow(
            key = "advanced",
            title = "Advanced",
            detail = "How often the TV looks for changes and tries again",
            icon = Icons.Default.Tune,
        ) { navActions.navigate(SyncAdvancedKey) },
    )
}

// endregion

// region Advanced

private const val MINUTE = 60_000L
private val PollSteps = listOf(1, 2, 5, 10, 15, 30, 60, 120, 240, 480, 720, 1440).map { it * MINUTE }

/** The next of [PollSteps], also from a time between two of them. */
internal fun stepPoll(millis: Long, up: Boolean): Long =
    if (up) PollSteps.find { it > millis } ?: PollMillis.last else PollSteps.findLast { it < millis } ?: PollMillis.first

internal fun stepTries(tries: Int, up: Boolean): Int = (if (up) tries + 1 else tries - 1).coerceIn(Tries)

/** With all of its parts, because a phone can have set any. */
internal fun durationText(millis: Long): String {
    val seconds = millis / 1_000
    fun part(count: Long, name: String) = if (count == 0L) null else if (count == 1L) "1 $name" else "$count ${name}s"
    return listOfNotNull(part(seconds / 3_600, "hour"), part(seconds / 60 % 60, "minute"), part(seconds % 60, "second"))
        .joinToString(" ")
        .ifEmpty { "0 seconds" }
}

@Composable
fun SyncAdvancedScreen(repository: SyncConfigRepository = koinInject()) {
    val config = repository.stored { listenForChanges() }
    val save = rememberSave()
    // Reading and storing are two steps here, and the next press can come between them
    val oneAtATime = remember { Mutex() }
    AccountPage(
        title = "Advanced",
        text = "Only for this TV",
        rows = if (config == null) emptyList() else listOf(
            StepRow(
                key = "poll",
                title = "Look for changes every",
                detail = "Only on a metered network. Otherwise changes come at once.",
                icon = Icons.Default.Sync,
                value = durationText(config.pollIntervalMs),
            ) { up ->
                save {
                    oneAtATime.withLock { repository.updatePollIntervalMs(stepPoll(repository.listenForChanges().first().pollIntervalMs, up)) }
                }
            },
            StepRow(
                key = "tries",
                title = "Tries",
                detail = "How often a sync that fails is tried before the TV waits for the next one",
                icon = Icons.Default.Tune,
                value = "${config.maxRetries}",
            ) { up ->
                save { oneAtATime.withLock { repository.updateMaxRetries(stepTries(repository.listenForChanges().first().maxRetries, up)) } }
            },
        ),
    )
}

// endregion
