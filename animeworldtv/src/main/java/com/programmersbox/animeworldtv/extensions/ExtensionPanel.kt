package com.programmersbox.animeworldtv.extensions

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Update
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.cloudstream.UntrustedCloudstreamApiService
import com.programmersbox.kmpmodels.KmpConfigurableApiService
import com.programmersbox.kmpmodels.KmpRemoteSources
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.presentation.settings.extensions.InstalledItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItem
import com.programmersbox.kmpuiviews.presentation.settings.extensions.RemoteItemState
import com.programmersbox.kmpuiviews.presentation.settings.extensions.displayLang
import com.programmersbox.kmpuiviews.presentation.settings.extensions.statusText
import com.programmersbox.kmpuiviews.utils.DownloadAndInstallStatus

/** A question whose first answer is no, so that pressing OK too often does nothing. */
internal class Question(
    val title: String,
    val text: String,
    val yes: String,
    val icon: ImageVector,
    val onYes: () -> Unit,
)

@Composable
internal fun QuestionPanel(question: Question?, onDismiss: () -> Unit) = TvPanel(
    visible = question != null,
    title = question?.title.orEmpty(),
    subtitle = question?.text,
    items = if (question == null) emptyList() else listOf(
        TvPanelItem("no", "Cancel", icon = Icons.Default.Close) {},
        TvPanelItem("yes", question.yes, icon = question.icon, onClick = question.onYes),
    ),
    onDismiss = onDismiss,
)

/**
 * What can be done with an extension. Open while [row] isn't null.
 *
 * @param sources all that are installed, because an extension can have several
 * @param isSkipped whether the update checks leave out the package
 */
@Composable
internal fun ExtensionPanel(
    row: ExtensionRow?,
    sources: List<KmpSourceInformation>,
    isSkipped: (packageName: String) -> Boolean,
    actions: ExtensionsActions,
    onInstall: (KmpRemoteSources) -> Unit,
    onAsk: (Question) -> Unit,
    onDismiss: () -> Unit,
) {
    val installed = (row as? ExtensionRow.Installed)?.item
    val available = (row as? ExtensionRow.Available)?.item
    val untrusted = installed?.untrusted
    TvPanel(
        visible = row != null,
        title = installed?.info?.plainName ?: available?.remote?.name.orEmpty(),
        subtitle = if (untrusted?.canTrust == true) {
            "This extension is untrusted. It doesn't run until you trust it."
        } else {
            installed?.detail() ?: available?.detail()
        },
        items = when {
            installed != null -> installedItems(installed, sources, isSkipped, actions, onInstall, onAsk)
            available?.canInstall == true -> listOf(
                if (available.action == TRY_AGAIN) {
                    TvPanelItem("install", TRY_AGAIN, icon = Icons.Default.Refresh) { onInstall(available.remote) }
                } else {
                    TvPanelItem("install", "Install", icon = Icons.Default.Download) { onInstall(available.remote) }
                }
            )

            else -> emptyList()
        },
        onDismiss = onDismiss,
    )
}

private fun installedItems(
    item: InstalledItem,
    sources: List<KmpSourceInformation>,
    isSkipped: (packageName: String) -> Boolean,
    actions: ExtensionsActions,
    onInstall: (KmpRemoteSources) -> Unit,
    onAsk: (Question) -> Unit,
): List<TvPanelItem> = buildList {
    val info = item.info
    val packageName = info.packageName
    item.startableUpdate?.let {
        add(
            if (item.action == TRY_AGAIN) {
                TvPanelItem("update", TRY_AGAIN, "Update to ${it.version}", Icons.Default.Refresh) { onInstall(it) }
            } else {
                TvPanelItem("update", "Update to ${it.version}", icon = Icons.Default.Update) { onInstall(it) }
            }
        )
    }
    if (item.untrusted?.canTrust == true) {
        add(TvPanelItem("trust", "Trust", icon = Icons.Default.VerifiedUser) { onAsk(trustQuestion(info, actions)) })
    }
    val configurable = (sources.filter { packageName.isNotBlank() && it.packageName == packageName }.ifEmpty { listOf(info) })
        .map { it.apiService }
        .filter { it is KmpConfigurableApiService }
        .distinctBy { it.serviceName }
    configurable.mapTo(this) {
        val title = if (configurable.size == 1) "Preferences" else "Preferences of ${it.displayName}"
        TvPanelItem("preferences:${it.serviceName}", title, icon = Icons.Default.Tune) { actions.openPreferences(it) }
    }
    if (packageName.isNotBlank()) {
        val skipped = isSkipped(packageName)
        add(
            TvPanelItem(
                key = "skip",
                title = if (skipped) "Check for updates again" else "Skip in update checks",
                detail = if (skipped) null else "Your favorites from it aren't checked for new episodes",
                icon = if (skipped) Icons.Default.NotificationsActive else Icons.Default.NotificationsOff,
            ) { actions.setSkipped(packageName, !skipped) }
        )
    }
    if (actions.canUninstall(info)) {
        add(
            TvPanelItem("uninstall", "Uninstall", icon = Icons.Default.Delete) {
                onAsk(
                    Question(
                        title = "Uninstall ${info.plainName}?",
                        text = if (isBuiltIn(packageName)) "The app doesn't need it." else "Its titles can't be watched until you install it again.",
                        yes = "Uninstall",
                        icon = Icons.Default.Delete,
                        onYes = { actions.uninstall(info) },
                    )
                )
            }
        )
    }
}

private fun trustQuestion(info: KmpSourceInformation, actions: ExtensionsActions): Question {
    // CloudStream trusts repos, not single extensions
    val repo = (info.apiService as? UntrustedCloudstreamApiService)?.repoUrl
    return Question(
        title = if (repo == null) "Trust ${info.plainName}?" else "Trust this repo?",
        text = if (repo == null) {
            "Extensions run their own code on this TV. Only trust ones whose maker you know."
        } else {
            "${info.apiService.displayName} comes from $repo. This trusts the whole repo: everything installed " +
                "from it, now or later, will run its own code on this TV."
        },
        yes = if (repo == null) "Trust" else "Trust the repo",
        icon = Icons.Default.VerifiedUser,
        onYes = { actions.trust(info) },
    )
}

private const val TRY_AGAIN = "Try again"

private val RemoteItem.status get() = (state as? RemoteItemState.Installing)?.status

internal val RemoteItem.canInstall get() = remote.downloadLink.isNotBlank() && status.canStartAgain

/** What OK does, or null if it does nothing. */
internal val RemoteItem.action: String?
    get() = when {
        !canInstall -> null
        status == null -> "Install"
        else -> TRY_AGAIN
    }

/** Null while it is being installed too. */
internal val InstalledItem.startableUpdate get() = update?.takeIf { it.downloadLink.isNotBlank() && installing.canStartAgain }

internal val InstalledItem.action: String?
    get() = when {
        startableUpdate == null -> null
        installing == null -> "Update"
        else -> TRY_AGAIN
    }

private fun installText(status: DownloadAndInstallStatus) = when (status) {
    WaitingToInstall -> "Waiting"
    DownloadAndInstallStatus.Cancelled -> "Not confirmed, so it wasn't installed"
    else -> statusText(status)
}

internal fun RemoteItem.detail(): String {
    val status = status
    return when {
        remote.downloadLink.isBlank() -> "No download link"
        status != null -> installText(status)
        else -> listOfNotNull(
            remote.lang.takeIf { it.isNotBlank() }?.let(::displayLang),
            "Version ${remote.version}",
            "18+".takeIf { remote.nsfw },
        ).joinToString(" · ")
    }
}

/** Why it can't be used, for people. What the loaders say can have an exception, a path or a link in it. */
private fun plainReason(info: KmpSourceInformation, reason: String) = when {
    isBuiltIn(info.packageName) -> "the app does this itself now"
    reason.startsWith("Unsupported lib") -> "it was made for another version of the app"
    reason.startsWith("Untrusted repo") -> "its repo isn't known anymore. Install it again"
    reason == "Unsigned" -> "nobody has signed it"
    else -> "it couldn't be loaded"
}

internal fun InstalledItem.detail(): String? {
    val trust = untrusted?.let {
        if (it.canTrust) "Untrusted, so it doesn't run. Press OK to decide" else "Can't be used: ${plainReason(info, it.reason)}"
    }
    val newVersion = update?.version
    val state = when {
        installing != null -> installText(installing!!)
        newVersion != null -> listOf(version, newVersion).filter { it.isNotBlank() }.joinToString(" → ", prefix = "Update: ")
        version.isNotBlank() -> "Version $version"
        else -> null
    }
    return listOfNotNull(trust, state).joinToString(" · ").ifEmpty { null }
}
