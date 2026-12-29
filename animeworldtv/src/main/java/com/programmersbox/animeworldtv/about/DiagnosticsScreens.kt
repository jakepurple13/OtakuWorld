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

/** What the code for a phone holds at most: more modules than this makes are too small for a camera on the sofa. */
private const val PHONE_BYTES = 300
private const val MAX_TYPE = 100
private const val MAX_CAUSES = 3

/** With a package, or the first word of a message could pass for one. */
private val ClassName = Regex("""([A-Za-z0-9_$]+\.)+[A-Za-z0-9_$]+""")

/** The name of the class, or nothing for a text that only stands where one should be. */
private fun className(type: String) = type.takeIf(ClassName::matches)?.substringAfterLast('.')

/** A line of a stack trace, and not one of a message that looks like it. */
private val SafeFrame = Regex("""at ([\w$<>-]+\.)+[\w$<>-]+\((([\w$]+\.(kt|java)|SourceFile|r8-map-id-\w+|Unknown Source)(:\d+)?|Native Method)\)""")

/** The id of a build, which R8 writes in place of the file. The first letters are enough to find it. */
private val MapId = Regex("""(r8-map-id-\w{7})\w+""")

private fun String.withShortIds() = replace(MapId, "$1")

/** What stands for the file in the frames of this app. In a release that is the same for all of them. */
private val OwnSource: String? = Throwable().stackTrace.firstOrNull()?.fileName

/** Code of this app: with its long name, or in a release with a short one from this very build, [ownSource]. */
private fun isOwn(frame: String, ownSource: String?) = frame.startsWith("at com.programmersbox.") ||
    ownSource?.startsWith("r8-map-id-") == true && frame.substringAfterLast('(').substringBefore(':').removeSuffix(")") == ownSource

/**
 * What a phone gets of an error: its type, where in the app's code it was, and the [version]. Never a message, because a
 * site, a project or a file can have written it, and nothing of an extension, which says what the user watches.
 */
internal fun errorForPhone(error: ParsedException, version: String, ownSource: String? = OwnSource): QrChoice {
    // The end of a long name says more than its beginning
    val type = (className(error.type) ?: "Error").takeLast(MAX_TYPE)
    val causes = error.causes.mapNotNull { className(it.removePrefix("Caused by: ").substringBefore(": ")) }.take(MAX_CAUSES)
    val frames = error.frames.map { it.text }.filter { SafeFrame.matches(it) && isOwn(it, ownSource) }.map { it.withShortIds() }
    val text = (listOf("AnimeWorldTV $version\n$type") + causes.map { ", caused by $it" } + frames.map { "\n$it" })
        .runningReduce { all, more -> all + more }
        .last { it.encodeToByteArray().size <= PHONE_BYTES }
    return QrChoice("Error", "Scan with any camera", text)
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
    error.item.message.trim().withShortIds().lines().chunked(TRACE_LINES).flatMap { it.joinToString("\n").inParts() }
        .forEachIndexed { index, lines -> add(InfoRow("trace:$index", lines)) }
}

// endregion

// region Background tasks

/** @param canRun it does nothing that the user would have to take back, such as deleting an update that waits for its install */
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
    AppCleanupWorker::class.java.name to Task("Clean up", "Deletes install files that are left over"),
    OrphanSidecarWorker::class.java.name to Task("Clean up downloads", "Deletes what belongs to downloads that are gone"),
    EpisodeDownloadWorker::class.java.name to Task("Download", "Saves an episode on this TV"),
    ModelDownloadWorker::class.java.name to Task("AI model", "Downloads a model for the AI features"),
    DownloadAndInstallWorker::class.java.name to Task("Install", "Downloads an app or an extension and installs it"),
    DownloadWorker::class.java.name to Task("Install download", "Downloads an app or an extension"),
    InstallWorker::class.java.name to Task("Install a download", "Installs what was downloaded"),
)

/** Started by hand, it can wait for the network first. */
private val WorkerInfoModel.isUnderWay: Boolean
    get() = state == WorkerState.Running || isRunNow && (state == WorkerState.Scheduled || state == WorkerState.Waiting)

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
                        .takeIf { _ -> task?.canRun == true && it.canRunNow && work.none { other -> other.workerKey == it.workerKey && other.isUnderWay } },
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
