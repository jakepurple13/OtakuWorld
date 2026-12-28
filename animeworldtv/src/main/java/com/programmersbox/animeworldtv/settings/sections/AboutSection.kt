package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import com.programmersbox.animeworldtv.about.LicensesKey
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.setup.SetupPages
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.appVersion
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.versionCode
import org.koin.compose.currentKoinScope
import org.koin.compose.koinInject

private class Link(val key: String, val title: String, val icon: ImageVector, val url: String)

private val Links = listOf(
    Link("help", "Help", Icons.AutoMirrored.Filled.HelpOutline, "https://jakepurple13.github.io/OtakuWorld/"),
    Link("github", "GitHub", Icons.Default.Code, "https://github.com/jakepurple13/OtakuWorld"),
    Link("discord", "Discord", Icons.Default.Forum, "https://discord.gg/MhhHMWqryg"),
)

internal object AboutSection : SectionContent {
    @Composable
    override fun state(): String? {
        val offered by koinInject<AppUpdateRepository>().offered.collectAsState()
        return offered?.updateRealVersion?.let(::ready) ?: AppUpdate.displayVersion(appVersion())
    }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = LocalNavActions.current
        val koin = currentKoinScope()
        val updates = koinInject<AppUpdateRepository>()
        val offered by updates.offered.collectAsState()
        val isChecking by updates.isChecking.collectAsState()
        val lastChecked by updates.lastCheckedMillis.collectAsState()
        val hasFailed by updates.lastCheckFailed.collectAsState()
        var link by remember { mutableStateOf<Link?>(null) }
        SettingsRows(
            listOf(
                OpenRow(
                    key = "update",
                    title = "App update",
                    icon = Icons.Default.SystemUpdate,
                    value = offered?.updateRealVersion?.let(::ready) ?: when {
                        isChecking -> "Looking for an update"
                        hasFailed -> "Couldn't check"
                        lastChecked != null -> "Up to date"
                        else -> null
                    },
                ) { navActions.navigate(Screen.AppUpdate(startDownload = false)) },
                OpenRow("notes", "Release notes", "What changed on Android and on TV", Icons.Default.NewReleases) {
                    navActions.navigate(Screen.ReleaseNotesScreen)
                },
                OpenRow("tasks", "Background tasks", "What the app does by itself", Icons.Default.Schedule) {
                    navActions.navigate(Screen.WorkerInfoScreen)
                },
                OpenRow("errors", "Errors", "What went wrong in the app", Icons.Default.BugReport) {
                    navActions.navigate(Screen.ExceptionScreen)
                },
                OpenRow("setup", "Run setup again", "Go through the first steps once more. Nothing is deleted or reset.", Icons.Default.RestartAlt) {
                    koin.get<SetupPages>().runAgain()
                },
            ) + Links.map { OpenRow(it.key, it.title, it.url.removePrefix("https://").removeSuffix("/"), it.icon) { link = it } } + listOf(
                OpenRow("licenses", "Licenses", "The libraries in this app", Icons.Default.Gavel) { navActions.navigate(LicensesKey) },
                InfoRow(
                    key = "version",
                    title = "Version ${appVersion()}",
                    detail = "Build ${versionCode()}, commit ${BuildKonfig.COMMIT_SHA.take(7)}",
                    icon = Icons.Default.Info,
                ),
            ),
            modifier,
        )
        TvQrPanel(
            visible = link != null,
            title = link?.title.orEmpty(),
            choices = listOfNotNull(link?.let { QrChoice(it.title, "Scan with any camera to open it on your phone", it.url, address = it.url) }),
            onDismiss = { link = null },
        )
    }

    private fun ready(version: String) = "${AppUpdate.displayVersion(version)} is ready"
}
