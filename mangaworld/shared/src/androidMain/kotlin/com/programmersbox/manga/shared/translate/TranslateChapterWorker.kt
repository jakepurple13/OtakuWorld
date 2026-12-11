package com.programmersbox.manga.shared.translate

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.programmersbox.kmpuiviews.telemetry.koinCrashReporter
import com.programmersbox.kmpuiviews.utils.NotificationChannels
import com.programmersbox.kmpuiviews.utils.NotificationLogo
import com.programmersbox.manga.pagetranslate.chapter.ChapterProgress
import com.programmersbox.manga.pagetranslate.chapter.ChapterRequest
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.Locale

/**
 * The translate runner: one unique dataSync foreground job that drains the [ChapterTranslateStore]
 * FIFO chapter after chapter, so one chapter translates at a time and only one progress
 * notification shows. It is started when the user taps Translate and waits in its foreground
 * service while requested chapters are still downloading. A chapter that needs a language pack on
 * a metered network is parked; when only parked chapters remain the runner ends and queues itself
 * for an unmetered network.
 */
class TranslateChapterWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), KoinComponent {

    private val notificationManager by lazy { NotificationManagerCompat.from(applicationContext) }
    private val smallIcon by lazy { getKoin().getOrNull<NotificationLogo>()?.notificationId ?: applicationContext.applicationInfo.icon }
    private val connectivity by lazy { applicationContext.getSystemService(ConnectivityManager::class.java) }
    private val startedUnmetered get() = inputData.getBoolean(KEY_UNMETERED, false)

    private fun packsAllowed() = canDownloadPacks(startedUnmetered, connectivity?.isActiveNetworkMetered)

    override suspend fun doWork(): Result {
        val store = get<ChapterTranslateStore>()
        // In memory, no I/O: another runner in this process is draining the FIFO already. Checked
        // again under the lock below.
        if (store.runnerActive) return Result.success()

        // First, before any disk or network I/O: the runner is started when the user taps
        // Translate, and a foreground service may only start while the app is in the foreground.
        val foreground = runCatching { setForeground(getForegroundInfo()) }.exceptionOrNull()
        if (foreground is CancellationException) throw foreground
        // Without it the runner may be stopped after ~10 minutes; it resumes from the FIFO and the stores.
        if (foreground != null) Log.w(TAG, "Could not start foreground translation", foreground)

        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "TranslateChapterWorker")
        if (!store.edit { if (runnerActive) false else true.also { runnerActive = true } }) return Result.success()

        val queue = get<ChapterTranslateQueue>() as? WorkManagerChapterTranslateQueue
        var released = false
        // The current wait's download activity, and the waiting notification shown (chapter, more queued).
        var activity: WaitActivity? = null
        var shown: Pair<String, Int>? = null
        try {
            while (true) {
                val packs = packsAllowed()
                queue?.awaitDownloadFacts()
                val now = SystemClock.elapsedRealtime()
                val pass = store.edit {
                    val facts = queue?.downloadFactsNow().orEmpty()
                    // Saved as the queue's collector does, so the failure outlives WorkManager's pruning.
                    entries = entries.withDownloadFailures(facts)
                    val waiting = activity.withWaitActivity(entries, facts, now)
                    val step = runnerStep(entries, facts, packs, waiting, now)
                    when (step) {
                        RunnerStep.Exit -> runnerActive = false
                        is RunnerStep.Run -> update(step.chapter.runId) { copy(phase = QueuePhase.Translating, error = null) }
                        is RunnerStep.Wait -> Unit
                    }
                    RunnerPass(step, entries.any { it.phase == QueuePhase.WaitingForWifi }, entries.prunedFinished(), facts, waiting)
                }
                when (val step = pass.step) {
                    RunnerStep.Exit -> {
                        released = true
                        if (pass.parked) enqueueRunner(applicationContext, unmetered = true, requiresCharging = tags.contains(TAG_CHARGING))
                        break
                    }

                    is RunnerStep.Run -> {
                        activity = null
                        shown = null
                        translateOne(store, step.chapter)
                    }

                    is RunnerStep.Wait -> {
                        activity = pass.activity
                        val more = moreQueued(store, step.chapter)
                        if (shown != step.chapter.runId to more) {
                            shown = step.chapter.runId to more
                            notify(RUNNER_NOTIFICATION_ID, downloadingNotification(step.chapter, more))
                        }
                        awaitChange(store, queue, pass)
                    }
                }
            }
        } finally {
            if (!released) withContext(NonCancellable) { store.edit { runnerActive = false } }
            // Only needed when not foreground: then the progress notification is an ordinary one.
            if (foreground != null) notificationManager.cancel(RUNNER_NOTIFICATION_ID)
        }
        return Result.success()
    }

    /** One pass of the runner loop: its step, and what the step was decided from. */
    private class RunnerPass(
        val step: RunnerStep,
        val parked: Boolean,
        val entries: List<QueuedChapter>,
        val facts: Map<String, DownloadFact>,
        val activity: WaitActivity,
    )

    /**
     * Waits, in the foreground service, until the FIFO or the download facts differ from what
     * [seen] was decided from (the same sources the step reads), or for a short poll that also
     * lets the idle limit pass.
     */
    private suspend fun awaitChange(store: ChapterTranslateStore, queue: WorkManagerChapterTranslateQueue?, seen: RunnerPass) {
        val changes = listOfNotNull(
            store.entries.filter { it != seen.entries },
            queue?.downloadFactsChanges?.filter { it != null && it != seen.facts },
        )
        withTimeoutOrNull(WAIT_POLL_MS) { changes.merge().first() }
    }

    /** Runs [entry] as a child job a cancel can stop; the runner then moves on. */
    private suspend fun translateOne(store: ChapterTranslateStore, entry: QueuedChapter) = coroutineScope {
        val job = launch { runChapter(store, entry) }
        val gone = store.edit {
            setCurrent(entry.chapterUrl, job)
            entries.none { it.runId == entry.runId }
        }
        if (gone) job.cancel()
        job.join()
        store.edit { setCurrent(null, null) }
    }

    private suspend fun runChapter(store: ChapterTranslateStore, entry: QueuedChapter) {
        var done = entry.done
        var total = entry.total
        suspend fun end(transform: QueuedChapter.() -> QueuedChapter) = store.edit { update(entry.runId, transform) }
        suspend fun fail(message: String) {
            end { copy(phase = QueuePhase.Failed, error = message) }
            notify(resultNotificationId(entry.chapterUrl), resultNotification("Translation failed", "${entry.chapterName}: $message"))
        }
        try {
            // A "Waiting for Wi-Fi" or earlier result for this chapter is replaced by its progress.
            notificationManager.cancel(resultNotificationId(entry.chapterUrl))
            val translator = getKoin().getOrNull<ChapterTranslator>() ?: return fail("Page translation isn't available.")
            val folder = withContext(Dispatchers.IO) {
                get<MangaDownloadManager>().downloadedChapterPath(entry.chapterUrl, entry.chapterName, entry.mangaTitle)
            } ?: return fail("The chapter isn't downloaded.")
            val pages = withContext(Dispatchers.IO) { chapterPageUrls(folder) }
            total = pages.size
            done = done.coerceAtMost(total)
            end { copy(done = done, total = total) }
            notify(RUNNER_NOTIFICATION_ID, progressNotification(entry, done, total, moreQueued(store, entry)))
            var ended = false
            translator.translate(
                ChapterRequest(folder, pages, entry.chapterUrl, entry.itemUrl, entry.source),
                entry.pair,
                canDownloadPacks = { packsAllowed() },
            ).collect { progress ->
                when (progress) {
                    is ChapterProgress.Pages -> {
                        // A resumed chapter counts its stored pages again; the count doesn't step back.
                        done = maxOf(done, progress.done)
                        end { copy(done = done, total = progress.total) }
                        notify(RUNNER_NOTIFICATION_ID, progressNotification(entry, done, total, moreQueued(store, entry)))
                    }

                    is ChapterProgress.WaitingForWifi -> {
                        ended = true
                        end { copy(phase = QueuePhase.WaitingForWifi) }
                        notify(resultNotificationId(entry.chapterUrl), waitingNotification(entry, done, total))
                    }

                    is ChapterProgress.Done -> {
                        ended = true
                        end { copy(phase = QueuePhase.Succeeded, done = total, translatedTarget = progress.target) }
                        notify(resultNotificationId(entry.chapterUrl), finishedNotification(entry, progress.target))
                    }

                    is ChapterProgress.Failed -> {
                        ended = true
                        fail(progress.message)
                    }
                }
            }
            if (!ended) fail(CHAPTER_TRANSLATE_FAILED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // One chapter's failure doesn't stop the runner.
            Log.w(TAG, "Chapter translation failed", e)
            fail(e.message ?: CHAPTER_TRANSLATE_FAILED)
        }
    }

    /** Other chapters still to translate, including ones downloading first. */
    private fun moreQueued(store: ChapterTranslateStore, current: QueuedChapter): Int =
        store.entries.value.count {
            it.runId != current.runId && it.phase in setOf(QueuePhase.Downloading, QueuePhase.Queued, QueuePhase.Translating)
        }

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle("Translating")
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(RUNNER_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(RUNNER_NOTIFICATION_ID, notification)
        }
    }

    // "Translating · Chapter 25 · 7 / 20", a bar and Cancel.
    private fun progressNotification(entry: QueuedChapter, done: Int, total: Int, more: Int): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle(if (total > 0) "Translating · ${entry.chapterName} · $done / $total" else "Translating · ${entry.chapterName}")
            .setContentText(entry.mangaTitle)
            .apply { if (more > 0) setSubText("$more more queued") }
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_delete, "Cancel", TranslateCancelReceiver.pendingIntent(applicationContext, entry.chapterUrl))
            .build()

    // "Translating · Chapter 40 · Downloading": the runner waits for the chapter's download.
    private fun downloadingNotification(entry: QueuedChapter, more: Int): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle("Translating · ${entry.chapterName} · Downloading")
            .setContentText(entry.mangaTitle)
            .apply { if (more > 0) setSubText("$more more queued") }
            .setProgress(0, 0, true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_delete, "Cancel", TranslateCancelReceiver.pendingIntent(applicationContext, entry.chapterUrl))
            .build()

    private fun waitingNotification(entry: QueuedChapter, done: Int, total: Int): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle("Waiting for Wi-Fi · ${entry.chapterName} · $done / $total kept")
            .setContentText(entry.mangaTitle)
            .setProgress(total, done, false)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_delete, "Cancel", TranslateCancelReceiver.pendingIntent(applicationContext, entry.chapterUrl))
            .build()

    // "Chapter 25 translated", "Starlight Witch · English".
    private fun finishedNotification(entry: QueuedChapter, target: String): Notification =
        resultNotification(
            "${entry.chapterName} translated",
            "${entry.mangaTitle} · ${Locale.forLanguageTag(target).displayLanguage.ifEmpty { target }}",
        )

    private fun resultNotification(title: String, text: String): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .build()

    @SuppressLint("MissingPermission")
    private fun notify(id: Int, notification: Notification) {
        if (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        ) {
            notificationManager.notify(id, notification)
        }
    }

    companion object {
        private const val TAG = "TranslateChapterWorker"
        private const val RUNNER = "manga_translate_runner"
        private const val RUNNER_WIFI = "manga_translate_runner_wifi"
        private const val KEY_UNMETERED = "unmetered"
        private const val TAG_CHARGING = "translate-charging"
        private const val RUNNER_NOTIFICATION_ID = 299_999
        private const val WAIT_POLL_MS = 5_000L

        /** On every work of a chapter translation request: its download and mark-ready work. */
        const val TRANSLATE_TAG = "manga_chapter_translate"

        /** Names one translation request's work, so a cancel stops only that request's download. */
        fun runTag(runId: String) = "translate-run:$runId"

        /** Waiting for Wi-Fi, translated or failed: one per chapter, outliving the runner. */
        fun resultNotificationId(chapterUrl: String) = 400_000 + (chapterUrl.hashCode() and Int.MAX_VALUE) % 100_000

        /**
         * Starts a runner. The normal one appends to a runner that is still finishing, so a
         * chapter made ready while it stops isn't missed. The [unmetered] one waits for Wi-Fi
         * under its own name, so it never holds back chapters that need no pack.
         */
        fun enqueueRunner(context: Context, unmetered: Boolean, requiresCharging: Boolean) {
            val request = runnerRequest(unmetered, requiresCharging)
            val workManager = WorkManager.getInstance(context)
            if (unmetered) {
                workManager.enqueueUniqueWork(RUNNER_WIFI, ExistingWorkPolicy.KEEP, request)
            } else {
                workManager.enqueueUniqueWork(RUNNER, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }
        }

        /** Battery not low; charging only when downloads require it; an unmetered network for parked chapters. */
        private fun runnerRequest(unmetered: Boolean, requiresCharging: Boolean): OneTimeWorkRequest =
            OneTimeWorkRequestBuilder<TranslateChapterWorker>()
                .setInputData(workDataOf(KEY_UNMETERED to unmetered))
                .apply { if (requiresCharging) addTag(TAG_CHARGING) }
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresBatteryNotLow(true)
                        .setRequiresCharging(requiresCharging)
                        .setRequiredNetworkType(if (unmetered) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED)
                        .build()
                )
                .build()
    }
}
