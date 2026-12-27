package com.programmersbox.animeworldtv.about

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.programmersbox.anime.shared.downloads.EpisodeDownloadWorker
import com.programmersbox.animeworldtv.extensions.Question
import com.programmersbox.animeworldtv.extensions.QuestionPanel
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.settings.SettingsRow
import com.programmersbox.animeworldtv.settings.stored
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvPageOver
import com.programmersbox.animeworldtv.ui.TvPanel
import com.programmersbox.animeworldtv.ui.TvPanelItem
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.animeworldtv.ui.textForPhone
import com.programmersbox.animeworldtv.updates.cutLinesForQr
import com.programmersbox.favoritesdatabase.ExceptionDao
import com.programmersbox.jsextensionloader.JsExtensionUpdateWorker
import com.programmersbox.kmpuiviews.BuildKonfig
import com.programmersbox.kmpuiviews.domain.exceptions.ParsedException
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.ExceptionRow
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.ExceptionViewModel
import com.programmersbox.kmpuiviews.presentation.settings.exceptions.headlineText
import com.programmersbox.kmpuiviews.presentation.settings.workerinfo.WorkerInfoViewModel
import com.programmersbox.kmpuiviews.releasenotes.ReleaseNotesBuildInfo
import com.programmersbox.kmpuiviews.repository.WorkRunResult
import com.programmersbox.kmpuiviews.workers.AppCheckWorker
import com.programmersbox.kmpuiviews.workers.AppCleanupWorker
import com.programmersbox.kmpuiviews.workers.DailyOverviewWorker
import com.programmersbox.kmpuiviews.workers.DownloadAndInstallWorker
import com.programmersbox.kmpuiviews.workers.DownloadWorker
import com.programmersbox.kmpuiviews.workers.InstallWorker
import com.programmersbox.kmpuiviews.workers.ModelDownloadWorker
import com.programmersbox.kmpuiviews.workers.OrphanSidecarWorker
import com.programmersbox.kmpuiviews.workers.ReleaseNotesWorker
import com.programmersbox.kmpuiviews.workers.SourceUpdateChecker
import com.programmersbox.kmpuiviews.workers.UpdateFlowWorker
import com.programmersbox.kmpuiviews.workers.WorkerInfoModel
import com.programmersbox.kmpuiviews.workers.WorkerState
import com.programmersbox.supabaseintegration.backup.FullSyncWorker
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

private fun ago(millis: Long) =
    DateUtils.getRelativeTimeSpanString(millis, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

// region Errors

/** How many lines of a stack trace have focus together. */
private const val TRACE_LINES = 8

/** Enough to find the place, in a code that a camera reads from the sofa. */
private const val PHONE_FRAMES = 6

private val ClassName = Regex("[A-Za-z0-9_$]+")

/** The name of the class, or nothing for a text that only stands where one should be. */
private fun className(type: String) = type.substringAfterLast('.').takeIf(ClassName::matches)

/** A line of a stack trace, and not one of a message that looks like it. */
private val SafeFrame = Regex("""at ([\w$<>-]+\.)+[\w$<>-]+\(([\w$]+\.(kt|java)(:\d+)?|SourceFile(:\d+)?|r8-map-id-\w+(:\d+)?|Unknown Source(:\d+)?|Native Method)\)""")

/** The app's own code. A release has short names in place of the real ones. */
private val OwnCode = Regex("""at (com\.programmersbox\.|(\w{1,2}\.)+\w{1,3}\().*""")

/**
 * What a phone gets of an error: its type, where in the app's code it was, and the [version]. Never a message, because a
 * site, a project or a file can have written it, and nothing of an extension, which says what the user watches.
 */
internal fun errorForPhone(error: ParsedException, version: String): QrChoice {
    val causes = error.causes.mapNotNull { className(it.removePrefix("Caused by: ").substringBefore(": ")) }
    val text = buildList {
        add("AnimeWorldTV $version")
        add((listOf(className(error.type) ?: "Error") + causes.map { "caused by $it" }).joinToString(", "))
        addAll(error.frames.map { it.text }.filter { SafeFrame.matches(it) && OwnCode.matches(it) }.take(PHONE_FRAMES))
    }.joinToString("\n")
    return textForPhone("Error", text, cutLinesForQr(text))
}

/** What went wrong in the app, the newest first. */
@Composable
fun ErrorsScreen(viewModel: ExceptionViewModel = koinViewModel()) {
    val count = koinInject<ExceptionDao>().stored { getExceptionCount() }
    val version = "${koinInject<ReleaseNotesBuildInfo>().version} (${BuildKonfig.COMMIT_SHA.take(7)})"
    val errors by viewModel.rows.collectAsState()
    var opened by remember { mutableStateOf<ExceptionRow?>(null) }
    var onPhone by remember { mutableStateOf<QrChoice?>(null) }
    var question by remember { mutableStateOf<Question?>(null) }

    if (count == 0 && errors.isEmpty()) return GoBackMessage("No errors")
    Box(Modifier.fillMaxSize()) {
        TextPage(
            title = "Errors",
            text = "What went wrong in the app. It stays on this TV.",
            rows = if (errors.isEmpty()) emptyList() else errors.map { error ->
                OpenRow(
                    key = "${error.id}",
                    title = headlineText(error),
                    detail = "${error.parsed.shortType.withoutMarkup()}, ${ago(error.time)}",
                ) { opened = error }
            } + OpenRow("deleteAll", "Delete all errors", icon = Icons.Default.Delete) {
                question = Question("Delete all errors?", "This can't be undone.", "Delete", Icons.Default.Delete, viewModel::deleteAll)
            },
        )
        val shown = rememberWhile(opened != null, opened)
        TvPageOver(opened != null, title = "Error", onDismiss = { opened = null }) {
            if (shown != null) TextPage(
                title = headlineText(shown),
                text = ago(shown.time),
                rows = errorRows(
                    error = shown,
                    onSend = { onPhone = errorForPhone(shown.parsed, version) },
                    onDelete = {
                        question = Question("Delete this error?", "This can't be undone.", "Delete", Icons.Default.Delete) {
                            opened = null
                            // Only what is on its way out can be deleted for good
                            viewModel.delete(shown.id)
                            viewModel.commitDelete(shown.id)
                        }
                    },
                ),
            )
        }
        QuestionPanel(question, onDismiss = { question = null })
        TvQrPanel(onPhone != null, "Send to phone", listOfNotNull(onPhone), onDismiss = { onPhone = null })
    }
}

private fun errorRows(error: ExceptionRow, onSend: () -> Unit, onDelete: () -> Unit): List<SettingsRow> = buildList {
    add(OpenRow("send", "Send to phone", "The kind of error and where it is in the app's code, as a QR code", Icons.Default.QrCode, onClick = onSend))
    add(OpenRow("delete", "Delete", icon = Icons.Default.Delete, onClick = onDelete))
    error.sourceName?.let { add(InfoRow("source", it, listOfNotNull("Extension", error.extensionVersion).joinToString(" "))) }
    error.item.message.trim().lines().chunked(TRACE_LINES).flatMap { it.joinToString("\n").inParts() }
        .forEachIndexed { index, lines -> add(InfoRow("trace:$index", lines)) }
}

// endregion

// region Background tasks

/** @param canRun it does nothing that the user would have to take back */
private class Task(val title: String, val detail: String, val canRun: Boolean = false)

/** What this app does on a TV, in the words of a TV. Work that isn't here isn't shown. */
private val Tasks: Map<String, Task> = mapOf(
    UpdateFlowWorker::class.java.name to Task("New episodes", "Looks for new episodes of your favorites", canRun = true),
    DailyOverviewWorker::class.java.name to Task("Daily overview", "Sums up what you watched the day before", canRun = true),
    FullSyncWorker::class.java.name to Task("Sync", "Compares everything with your account", canRun = true),
    SourceUpdateChecker::class.java.name to Task("Extension updates", "Looks for new versions of your extensions", canRun = true),
    JsExtensionUpdateWorker::class.java.name to Task("Script extension updates", "Looks for new versions of extensions that are scripts", canRun = true),
    AppCheckWorker::class.java.name to Task("App update", "Looks for a new version of this app", canRun = true),
    ReleaseNotesWorker::class.java.name to Task("Release notes", "Loads what changed in the last versions", canRun = true),
    AppCleanupWorker::class.java.name to Task("Clean up", "Deletes install files that are left over", canRun = true),
    OrphanSidecarWorker::class.java.name to Task("Clean up downloads", "Deletes what belongs to downloads that are gone"),
    EpisodeDownloadWorker::class.java.name to Task("Download", "Saves an episode on this TV"),
    ModelDownloadWorker::class.java.name to Task("AI model", "Downloads a model for the AI features"),
    DownloadAndInstallWorker::class.java.name to Task("Install", "Downloads an app or an extension and installs it"),
    DownloadWorker::class.java.name to Task("Install download", "Downloads an app or an extension"),
    InstallWorker::class.java.name to Task("Install a download", "Installs what was downloaded"),
)

private fun WorkerInfoModel.stateText(): String = when (state) {
    WorkerState.Running -> "Running now"
    WorkerState.Scheduled -> nextRunAtMillis?.takeIf { it > System.currentTimeMillis() }?.let { "Next ${ago(it).replaceFirstChar(Char::lowercase)}" } ?: "Starts soon"
    WorkerState.Waiting -> "Waiting"
    WorkerState.Succeeded -> "Done"
    WorkerState.Failed -> "Failed"
    WorkerState.Cancelled -> "Stopped"
}

/** Null before it has ended once. */
private fun WorkerInfoModel.lastResult(): String? {
    val run = history.lastOrNull { it.endedAtMillis != null && it.result != null } ?: return null
    val result = when (run.result) {
        WorkRunResult.Failed -> "failed"
        WorkRunResult.Stopped -> "stopped early"
        else -> "went well"
    }
    return "Last run $result, ${ago(run.endedAtMillis!!)}"
}

/** What the app does by itself. */
@Composable
fun TasksScreen(viewModel: WorkerInfoViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsState()
    val work = (state.running + state.items).filter { it.workerKey in Tasks }
    var openedId by remember { mutableStateOf<String?>(null) }
    val opened = work.find { it.id == openedId }

    Box(Modifier.fillMaxSize()) {
        TextPage(
            title = "Background tasks",
            text = "What the app does by itself",
            rows = work.map { model ->
                val task = Tasks.getValue(model.workerKey)
                OpenRow(
                    key = model.id,
                    title = task.title,
                    detail = listOfNotNull(task.detail, model.lastResult()).joinToString("\n"),
                    value = model.stateText(),
                ) { openedId = model.id }
            },
        )
        val task = opened?.let { Tasks[it.workerKey] }
        TvPanel(
            visible = opened != null,
            title = task?.title.orEmpty(),
            subtitle = opened?.let { listOfNotNull(task?.detail, it.stateText(), it.lastResult()).joinToString("\n") },
            items = opened?.let {
                listOfNotNull(
                    TvPanelItem("run", "Run now", icon = Icons.Default.PlayArrow) { viewModel.runNow(it) }
                        .takeIf { _ -> task?.canRun == true && it.canRunNow && it.state != WorkerState.Running },
                    TvPanelItem("stop", "Stop", icon = Icons.Default.Stop) { viewModel.cancel(it.id) }
                        .takeIf { _ -> it.state == WorkerState.Running && !it.isPeriodic },
                    TvPanelItem("close", "Close", icon = Icons.Default.Close) {},
                )
            }.orEmpty(),
            onDismiss = { openedId = null },
        )
    }
}

// endregion
