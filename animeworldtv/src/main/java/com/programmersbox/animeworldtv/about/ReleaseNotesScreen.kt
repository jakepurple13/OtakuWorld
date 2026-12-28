package com.programmersbox.animeworldtv.about

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.RowInset
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.SettingsRows
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.RestoreFocus
import com.programmersbox.animeworldtv.ui.TvButton
import com.programmersbox.animeworldtv.ui.TvPageMessage
import com.programmersbox.animeworldtv.ui.TvSizes
import com.programmersbox.animeworldtv.ui.focusMemory
import com.programmersbox.animeworldtv.ui.rememberTvFocusMemory
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.releasenotes.ReleaseNotesViewModel
import com.programmersbox.kmpuiviews.presentation.releasenotes.forApp
import com.programmersbox.kmpuiviews.releasenotes.ChangeKind
import com.programmersbox.kmpuiviews.releasenotes.ChangelogApp
import com.programmersbox.kmpuiviews.releasenotes.ChangelogEntry
import com.programmersbox.kmpuiviews.releasenotes.ChangelogPlatform
import com.programmersbox.kmpuiviews.releasenotes.ChangelogVersion
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesRepository
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/** As wide as a line can be to be read from a sofa. */
private val TextWidth = 640.dp

/** Longer than this, a row could be higher than the screen, and its end couldn't be scrolled to. */
internal const val PART_LENGTH = 600

private const val LOADING = "Loading the release notes"

/** The changelog marks bold text and code, which the TV shows as text. */
internal fun String.withoutMarkup() = replace("**", "").replace("`", "")

/** This text in rows that each fit on the screen, cut between words. */
internal fun String.inParts(): List<String> = buildList {
    var left = this@inParts.trim()
    while (left.length > PART_LENGTH) {
        val end = left.lastIndexOfAny(charArrayOf(' ', '\n'), PART_LENGTH).takeIf { it > 0 } ?: PART_LENGTH
        add(left.take(end))
        left = left.drop(end).trim()
    }
    if (left.isNotEmpty()) add(left)
}

/** What changed for the TV. Not the highlights, which don't say whether they are only for the desktop app. */
internal val ChangelogVersion.tvEntries: List<ChangelogEntry>
    get() = entries.forApp(ChangelogApp.AnimeWorld).filter { it.platform != ChangelogPlatform.Desktop }

private val ChangeKind.label: String?
    get() = when (this) {
        ChangeKind.New -> "New"
        ChangeKind.Improved -> "Improved"
        ChangeKind.Fixed -> "Fixed"
        ChangeKind.UnderTheHood -> "Under the hood"
        ChangeKind.Removed -> "Removed"
        ChangeKind.Other -> null
    }

/** Lines to read, one with focus at a time, so that the remote scrolls them. */
@Composable
internal fun TextPage(title: String, text: String?, rows: List<SettingsRow>) =
    Column(Modifier.padding(top = TvSizes.SafeY)) {
        Column(
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(start = TvSizes.ContentStart, end = TvSizes.SafeX, bottom = 8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, maxLines = 2)
            if (text != null) {
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        SettingsRows(rows, Modifier.padding(start = TvSizes.ContentStart - RowInset).width(TextWidth + RowInset * 2))
    }

/** Every version with something for the TV. */
@Composable
fun ReleaseNotesScreen(viewModel: ReleaseNotesViewModel = koinViewModel()) {
    val navActions = LocalNavActions.current
    val installed = AppUpdate.displayVersion(koinInject<ReleaseNotesBuildInfo>().version)
    val notes by koinInject<ReleaseNotesRepository>().state.collectAsState()
    val state by viewModel.state.collectAsState()
    // What isn't released yet isn't on this TV
    val versions = remember(notes.versions) {
        notes.versions.orEmpty().filter { !it.isUnreleased && it.tvEntries.isNotEmpty() }
    }
    if (versions.isEmpty()) {
        if (state.isFirstLoad) GoBackMessage(LOADING) else NoNotes(isMissing = false, viewModel::refresh)
        return
    }
    TextPage(
        title = "Release notes",
        text = "What changed on Android and on TV",
        rows = versions.map { version ->
            val changes = version.tvEntries.size
            OpenRow(
                key = version.name,
                title = version.name,
                detail = listOfNotNull(version.date?.toString(), if (changes == 1) "1 change" else "$changes changes").joinToString(", "),
                value = if (version.name == installed) "On this TV" else null,
            ) { navActions.navigate(Screen.ReleaseNotesDetail(version.name)) }
        },
    )
}

/** What changed in the version with this [name]. */
@Composable
fun ReleaseNotesDetailScreen(name: String, viewModel: ReleaseNotesViewModel = koinViewModel()) {
    val notes by koinInject<ReleaseNotesRepository>().state.collectAsState()
    val state by viewModel.state.collectAsState()
    val version = notes.versions?.find { it.name == name }
    if (version == null) {
        if (state.isFirstLoad) GoBackMessage(LOADING) else NoNotes(isMissing = notes.versions != null, viewModel::refresh)
        return
    }
    TextPage(
        title = name,
        text = version.date?.toString(),
        rows = remember(version) {
            version.tvEntries.flatMapIndexed { index, entry ->
                val parts = entry.body.text.withoutMarkup().inParts()
                parts.mapIndexed { part, text -> InfoRow("$index:$part", text, detail = entry.kind.label.takeIf { part == parts.lastIndex }) } +
                    entry.body.nested.flatMap { it.withoutMarkup().inParts() }.mapIndexed { part, text -> InfoRow("$index:nested:$part", "– $text") }
            }.ifEmpty { listOf(InfoRow("none", "Nothing changed on TV")) }
        },
    )
}

/** @param isMissing the notes are there, but not of this version */
@Composable
private fun NoNotes(isMissing: Boolean, onRetry: () -> Unit) {
    val memory = rememberTvFocusMemory()
    Box(Modifier.fillMaxSize()) {
        TvPageMessage(
            title = if (isMissing) "No notes for this version yet" else "Couldn't load the release notes",
            text = if (isMissing) null else "The TV may be offline.",
        ) {
            TvButton("Try again", onRetry, Modifier.focusMemory(memory, "retry"), primary = true)
        }
        RestoreFocus(memory, listOf("retry"), "retry")
    }
}
