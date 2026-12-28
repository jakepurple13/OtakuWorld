package com.programmersbox.animeworldtv.onboarding

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.programmersbox.anime.shared.link.SetupKind
import com.programmersbox.anime.shared.link.SetupStatus
import com.programmersbox.animeworldtv.account.AccountKey
import com.programmersbox.animeworldtv.account.AccountUi
import com.programmersbox.animeworldtv.account.AccountWork
import com.programmersbox.animeworldtv.account.CHECKING
import com.programmersbox.animeworldtv.account.OFFLINE
import com.programmersbox.animeworldtv.account.RAN_OUT
import com.programmersbox.animeworldtv.account.rememberAccountUi
import com.programmersbox.animeworldtv.account.signInText
import com.programmersbox.animeworldtv.account.syncText
import com.programmersbox.animeworldtv.data.BackupResult
import com.programmersbox.animeworldtv.data.BackupTask
import com.programmersbox.animeworldtv.data.BackupWork
import com.programmersbox.animeworldtv.data.RestoreKey
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.setup.SetupState
import com.programmersbox.animeworldtv.setup.SyncAccount
import com.programmersbox.animeworldtv.setup.SyncOutcome
import com.programmersbox.animeworldtv.setup.text
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.supabaseintegration.sync.SyncConnectedStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.koin.compose.koinInject

private const val RESTORING = "Restoring…"
private const val INTERRUPTED = "The restore was interrupted. Start it again."

/** What the user has elsewhere. Both go on without this page, so Next doesn't wait for them. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal object DataStep : StepContent {
    override val title = "Bring your data"
    override val text = "Get your favorites, lists and watched episodes from your sync account or from a backup."
    override val icon = Icons.Default.CloudSync
    override val shape = MaterialShapes.Sunny

    @Composable
    override fun Rows(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val onboarding = koinInject<TvOnboarding>()
        val setup by onboarding.setup.collectAsState()
        SettingsRows(
            listOf(
                syncRow(setup) { navActions.navigate(AccountKey) },
                // The user has just chosen settings, which those of a backup would replace
                restoreRow(setup, onboarding.wasRestoring) { navActions.navigate(RestoreKey(isSetup = true)) },
            ),
            modifier,
        )
    }

    /** Nothing is missing on a TV without an account, so this is never a warning. */
    @Composable
    override fun summary(): StepSummary? {
        val onboarding = koinInject<TvOnboarding>()
        val setup by onboarding.setup.collectAsState()
        val ui = rememberAccountUi()
        val fromPhone = setup.syncText()
        val restore = restoreSummary(setup, onboarding.wasRestoring)
        val sync = when (val account = ui.account) {
            null -> return null
            SyncAccount.Checking -> CHECKING
            SyncAccount.SignedOut -> ui.signInSummary ?: fromPhone
            is SyncAccount.Expired -> ui.signInSummary ?: RAN_OUT
            is SyncAccount.SignedIn -> listOfNotNull("Syncs with ${account.email ?: "your account"}", ui.syncProblem).joinToString(". ")
        }
        val lines = listOfNotNull(sync, restore)
        return StepSummary(lines.firstOrNull() ?: "Only on this TV", detail = lines.getOrNull(1))
    }
}

/** How the last sign in on this TV goes. Null if there was none, or if it went well. */
private val AccountUi.signInSummary
    get() = when {
        failure == null || running != null -> signInText
        // The user has to do something first
        signInText == null -> failure.text
        else -> "The sign in didn't work. ${failure.text}"
    }

/** Why the account isn't up to date. Null while it syncs, because that can end well. */
private val AccountUi.syncProblem
    get() = when {
        isSyncing -> null
        status == SyncConnectedStatus.Offline -> OFFLINE
        else -> outcome.problem?.text
    }

/** What has come from a backup, or why it hasn't. Null if there was none. */
@Composable
private fun restoreSummary(setup: SetupState?, wasRestoring: Boolean): String? {
    val work = koinInject<BackupWork>()
    val state by work.state.collectAsState()
    val last by work.lastRestore.collectAsState()
    val restore = last
    return when {
        state.running is BackupTask.Restore -> RESTORING
        restore != null -> listOfNotNull(restore.message.takeUnless { restore.isComplete }, restore.restoredText).joinToString("\n")
        wasRestoring && work.wasCutOff -> INTERRUPTED
        setup?.steps.orEmpty().any { it.kind == SetupKind.Backup && it.status == SetupStatus.Done } -> "From your phone"
        else -> setup.textOf(SetupKind.Backup)
    }
}

/** What came in, also with the restores before. */
private val BackupResult.restoredText get() = "Restored: ${restored.joinToString()}".takeIf { restored.isNotEmpty() }

@Composable
private fun syncRow(setup: SetupState?, onClick: () -> Unit): OpenRow {
    val context = LocalContext.current
    val ui = rememberAccountUi()
    val fromPhone = setup.syncText()
    val (value, detail) = when (val account = ui.account) {
        null -> null to null
        SyncAccount.Checking -> CHECKING to null
        SyncAccount.SignedOut -> (ui.signInText ?: "Not signed in") to
            (ui.failure?.text ?: fromPhone ?: "The same on this TV and all of your devices")

        is SyncAccount.Expired -> (ui.signInText ?: account.email ?: "Sign in again") to (ui.failure?.text ?: RAN_OUT)
        is SyncAccount.SignedIn -> (account.email ?: "Signed in") to (ui.syncProblem ?: ui.syncText(context))
    }
    return OpenRow(
        key = "sync",
        title = "Sign in to sync",
        detail = detail,
        icon = Icons.Default.Sync,
        value = value,
        busy = ui.isSyncing || ui.running != null,
        announces = true,
        onBusy = onClick,
        onClick = onClick,
    )
}

@Composable
private fun restoreRow(setup: SetupState?, wasRestoring: Boolean, onClick: () -> Unit): OpenRow {
    val work = koinInject<BackupWork>()
    val state by work.state.collectAsState()
    val last by work.lastRestore.collectAsState()
    val isRestoring = state.running is BackupTask.Restore
    val interrupted = INTERRUPTED.takeIf { wasRestoring && work.wasCutOff }
    return OpenRow(
        key = "restore",
        title = "Restore a backup",
        detail = when {
            isRestoring -> null
            last == null && interrupted != null -> null
            last == null -> setup.textOf(SetupKind.Backup) ?: "From this TV or a USB drive"
            // The value says that it is restored
            last?.isComplete == true -> last?.restored.orEmpty().joinToString()
            else -> last?.restoredText
        },
        icon = Icons.Default.Restore,
        value = if (isRestoring) RESTORING else last?.message ?: interrupted,
        busy = isRestoring,
        announces = true,
        onBusy = onClick,
        onClick = onClick,
    )
}

/** [textOf] for the account. Once the user has tried it here, the phone's try isn't the last one anymore. */
@Composable
private fun SetupState?.syncText(): String? {
    val work by koinInject<AccountWork>().state.collectAsState()
    return textOf(SetupKind.Sync).takeIf { work.running == null && work.last == null }
}

/** How that part of the phone's setup is going, or why it is missing. Null if it is here, or if the phone didn't send it. */
private fun SetupState?.textOf(kind: SetupKind): String? =
    // Of a setup that has ended, nothing waits anymore
    this?.asOf(rows = emptyList(), isSkipped = false)?.steps?.find { it.kind == kind && it.status != SetupStatus.Done }?.let { "From your phone: ${it.text}" }

/** Whether a restore has brought all that the user chose, or everything of an account is here. */
internal fun dataArrived(restores: Flow<BackupResult?>, sync: Flow<SyncOutcome>): Flow<Boolean> =
    combine(restores, sync) { restore, outcome -> restore?.isComplete == true || outcome.lastSync != null }
