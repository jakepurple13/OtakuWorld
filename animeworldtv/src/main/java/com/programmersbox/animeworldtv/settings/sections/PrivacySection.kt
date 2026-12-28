package com.programmersbox.animeworldtv.settings.sections

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.settings.ChoiceRow
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SectionContent
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.settings.SwitchRow
import com.programmersbox.animeworldtv.settings.incognitoCount
import com.programmersbox.animeworldtv.settings.rememberSave
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.datastore.DataStoreHandling
import com.programmersbox.favoritesdatabase.HistoryDao
import com.programmersbox.kmpuiviews.utils.LocalNav3Actions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import com.programmersbox.telemetry.Analytics
import com.programmersbox.telemetry.CrashReporter
import com.programmersbox.telemetry.events.HistoryCleared
import org.koin.compose.koinInject

/** As it is stored. The phone has every number up to 100. */
private const val NO_LIMIT = -1
private val Limits = listOf(NO_LIMIT, 100, 50, 20, 10, 0)

/** With the [stored] one, which can come from a phone. The most first. */
private fun limits(stored: Int) =
    if (stored in Limits) Limits else (Limits + stored).sortedByDescending { if (it == NO_LIMIT) Int.MAX_VALUE else it }

private fun limitText(limit: Int) = when (limit) {
    NO_LIMIT -> "No limit"
    0 -> "Nothing"
    1 -> "1 title"
    else -> "$limit titles"
}

private fun limitDetail(limit: Int) = when (limit) {
    NO_LIMIT -> "Older titles stay"
    0 -> "All of them go the next time you watch something. Continue watching stays."
    else -> "Older titles go the next time you watch something"
}

internal object PrivacySection : SectionContent {
    @Composable
    override fun state(): String? = incognitoCount()?.let { if (it == 0) "Nothing is incognito" else "$it incognito" }

    @Composable
    override fun Content(modifier: Modifier) {
        val navActions = checkNotNull(LocalNav3Actions.current)
        val settings = koinInject<DataStoreHandling>()
        val historyDao = koinInject<HistoryDao>()
        val notifier = koinInject<InAppNotifier>()
        val analytics = koinInject<Analytics>()
        val crashReporter = koinInject<CrashReporter>()
        val save = rememberSave()
        val clear = rememberSave(failed = "Couldn't clear the history")
        val limit = settings.historySave.stored { asFlow() }
        val sharesUsage = settings.shareUsageAnalytics.stored { asFlow() }
        val sendsCrashes = settings.sendCrashReports.stored { asFlow() }
        var question by remember { mutableStateOf<Question?>(null) }

        val rows = if (limit == null || sharesUsage == null || sendsCrashes == null) emptyList() else buildList {
            add(
                OpenRow(
                    key = "incognito",
                    title = "Incognito",
                    detail = "Sources and titles that leave nothing in the history",
                    icon = Icons.Default.VisibilityOff,
                    value = state(),
                    onClick = navActions::incognito,
                )
            )
            add(
                // A choice, because one step too far on the way to another number would delete titles
                ChoiceRow(
                    key = "limit",
                    title = "Keep in History",
                    detail = limitDetail(limit),
                    icon = Icons.Default.History,
                    options = limits(limit),
                    selected = limit,
                    label = ::limitText,
                    optionDetail = ::limitDetail,
                ) { save { settings.historySave.set(it) } }
            )
            add(
                OpenRow("clear", "Clear history", "Continue watching too", Icons.Default.DeleteSweep) {
                    question = Question(
                        title = "Clear history?",
                        // Neither of them is synced
                        text = "This empties History and Continue watching on this TV, and can't be undone. " +
                            "Favorites, watched episodes and lists stay.",
                        yes = "Clear",
                        icon = Icons.Default.Delete,
                    ) {
                        clear {
                            historyDao.deleteAllRecentHistory()
                            historyDao.deleteAllContinueWatching()
                            analytics.log(HistoryCleared(HistoryCleared.ALL))
                            notifier.success("History was cleared")
                        }
                    }
                }
            )
            // Not in a build that can't send anything
            if (analytics.isAvailable || crashReporter.isAvailable) {
                add(
                    SwitchRow(
                        key = "usage",
                        title = "Usage",
                        detail = "Sends which features, screens and sources you use, the settings you choose, and rounded counts and durations",
                        icon = Icons.Default.BarChart,
                        on = sharesUsage,
                    ) { save { settings.shareUsageAnalytics.set(it) } }
                )
                add(
                    SwitchRow(
                        key = "crashes",
                        title = "Crash reports",
                        detail = "Sends what went wrong, the last steps in the app, the current screen and source, and the version of the app" +
                            if (sendsCrashes) "" else ". Turning this off counts from the next time the app starts.",
                        icon = Icons.Default.BugReport,
                        on = sendsCrashes,
                    ) { save { settings.sendCrashReports.set(it) } }
                )
                add(
                    InfoRow(
                        key = "both",
                        title = "Sent with both",
                        detail = "Google's Firebase adds the model of the TV, its Android version, language and country, and an ID of this installation",
                        icon = Icons.Default.Info,
                    )
                )
                add(
                    InfoRow(
                        key = "never",
                        title = "Never sent",
                        detail = "Titles, links, searches, notes, names of lists, your email address and files. " +
                            "An incognito source is only called “incognito”.",
                        icon = Icons.Default.Block,
                    )
                )
            }
        }
        SettingsRows(rows, modifier)
        QuestionPanel(question, onDismiss = { question = null })
    }
}
