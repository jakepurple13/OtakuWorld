package com.programmersbox.manga.shared.translate

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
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
import com.programmersbox.manga.pagetranslate.chapter.ChapterPair
import com.programmersbox.manga.pagetranslate.chapter.ChapterProgress
import com.programmersbox.manga.pagetranslate.chapter.ChapterRequest
import com.programmersbox.manga.pagetranslate.chapter.ChapterTranslator
import com.programmersbox.manga.pagetranslate.model.LetterStyle
import com.programmersbox.manga.shared.downloads.DownloadChapterWorker
import com.programmersbox.manga.shared.downloads.MangaDownloadManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import java.util.Locale

/** One chapter translates at a time, app-wide; the rest wait here, before going foreground. */
private val chapterLock = Mutex()

/**
 * Translates one downloaded chapter into its store as a dataSync foreground worker with a
 * progress notification. Queued in the chapter's download queue after its download (if any).
 * On a metered network a missing language pack re-queues the chapter for Wi-Fi.
 */
class TranslateChapterWorker(
    context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams), KoinComponent {

    private val notificationManager by lazy { NotificationManagerCompat.from(applicationContext) }
    private val smallIcon by lazy { getKoin().getOrNull<NotificationLogo>()?.notificationId ?: applicationContext.applicationInfo.icon }

    private val chapterUrl get() = inputData.getString(KEY_CHAPTER_URL).orEmpty()
    private val chapterName get() = inputData.getString(KEY_CHAPTER_NAME).orEmpty()
    private val mangaTitle get() = inputData.getString(KEY_MANGA_TITLE).orEmpty()

    override suspend fun doWork(): Result {
        // Literal name: class names are renamed by R8 in release builds
        koinCrashReporter().setKey("last_worker", "TranslateChapterWorker")
        if (chapterUrl.isEmpty()) return Result.failure()
        val itemUrl = inputData.getString(KEY_ITEM_URL).orEmpty()
        val target = inputData.getString(KEY_TARGET) ?: return Result.failure()
        val style = inputData.getString(KEY_STYLE)
            ?.let { runCatching { Json.decodeFromString<LetterStyle>(it) }.getOrNull() }
            ?: LetterStyle()
        val pair = ChapterPair(inputData.getString(KEY_SOURCE), target, style)
        val translator = getKoin().getOrNull<ChapterTranslator>() ?: return failed("Page translation isn't available.", 0)
        val manager = get<MangaDownloadManager>()

        return chapterLock.withLock {
            // A "Waiting for Wi-Fi" or earlier result for this chapter is replaced by its progress.
            notificationManager.cancel(resultNotificationId(chapterUrl))
            val foreground = runCatching { setForeground(getForegroundInfo()) }.exceptionOrNull()
            if (foreground is CancellationException) throw foreground
            // Without it the chapter may be stopped after ~10 minutes; it resumes from its store when rescheduled.
            if (foreground != null) Log.w(TAG, "Could not start foreground translation", foreground)
            try {
                translate(translator, manager, itemUrl, pair)
            } finally {
                // Only needed when not foreground: then the progress notification is an ordinary one.
                if (foreground != null) notificationManager.cancel(notificationId(chapterUrl))
            }
        }
    }

    private suspend fun translate(translator: ChapterTranslator, manager: MangaDownloadManager, itemUrl: String, pair: ChapterPair): Result {
        val folder = withContext(Dispatchers.IO) { manager.downloadedChapterPath(chapterUrl, chapterName, mangaTitle) }
            ?: return failed("The chapter isn't downloaded.", 0)
        val pages = try {
            withContext(Dispatchers.IO) { chapterPageUrls(folder) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return failed("The chapter's pages couldn't be read.", 0)
        }
        val total = pages.size
        var done = 0
        report(done, total)
        val connectivity = applicationContext.getSystemService(ConnectivityManager::class.java)
        var result: Result? = null
        try {
            translator.translate(
                ChapterRequest(folder, pages, chapterUrl, itemUrl, pair.source),
                pair,
                canDownloadPacks = { connectivity?.isActiveNetworkMetered == false },
            ).collect { progress ->
                when (progress) {
                    is ChapterProgress.Pages -> {
                        done = progress.done
                        report(done, total)
                    }

                    is ChapterProgress.WaitingForWifi -> result = waitForWifi(progress.pack, done, total)
                    is ChapterProgress.Done -> {
                        notify(resultNotificationId(chapterUrl), finishedNotification(progress.target))
                        result = Result.success(
                            output(PHASE_DONE, done = total, total = total, KEY_TARGET to progress.target),
                        )
                    }

                    is ChapterProgress.Failed -> result = failed(progress.message, done, total)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return failed(e.message ?: CHAPTER_TRANSLATE_FAILED, done, total)
        }
        return result ?: failed(CHAPTER_TRANSLATE_FAILED, done, total)
    }

    /** Re-queues this chapter for Wi-Fi after this work ends; its finished pages stay in the store. */
    private fun waitForWifi(pack: String, done: Int, total: Int): Result {
        val next = buildRequest(
            input = inputData,
            requiresCharging = tags.contains(TAG_CHARGING),
            wifi = done to total,
            chapterTags = tags.filter { it.startsWith(PREFIX) },
        )
        WorkManager.getInstance(applicationContext)
            .beginUniqueWork("${DownloadChapterWorker.DOWNLOAD_QUEUE}$chapterUrl", ExistingWorkPolicy.APPEND_OR_REPLACE, next)
            .enqueue()
        notify(resultNotificationId(chapterUrl), waitingNotification(done, total, next))
        return Result.success(output(PHASE_WAITING, done, total, KEY_PACK to pack))
    }

    private suspend fun report(done: Int, total: Int) {
        setProgress(workDataOf(KEY_PHASE to PHASE_TRANSLATING, KEY_DONE to done, KEY_TOTAL to total))
        notify(notificationId(chapterUrl), progressNotification(done, total, moreQueued()))
    }

    private fun failed(message: String, done: Int, total: Int = 0): Result {
        notify(resultNotificationId(chapterUrl), resultNotification("Translation failed", "$chapterName: $message"))
        return Result.failure(output(PHASE_FAILED, done, total, KEY_ERROR to message))
    }

    private fun output(phase: String, done: Int, total: Int, vararg extra: Pair<String, Any?>): Data = workDataOf(
        KEY_PHASE to phase,
        KEY_DONE to done,
        KEY_TOTAL to total,
        KEY_CHAPTER_NAME to chapterName,
        KEY_MANGA_TITLE to mangaTitle,
        KEY_FINISHED_AT to System.currentTimeMillis(),
        *extra,
    )

    /** Other chapters still waiting to translate. */
    private suspend fun moreQueued(): Int = runCatching {
        WorkManager.getInstance(applicationContext)
            .getWorkInfosByTagFlow(TRANSLATE_WORK_TAG)
            .first()
            .count { it.id != id && !it.state.isFinished }
    }.getOrDefault(0)

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val notification = progressNotification(0, 0, moreQueued())
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId(chapterUrl), notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId(chapterUrl), notification)
        }
    }

    // "Translating · Chapter 25 · 7 / 20", a bar and Cancel.
    private fun progressNotification(done: Int, total: Int, more: Int): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle(if (total > 0) "Translating · $chapterName · $done / $total" else "Translating · $chapterName")
            .setContentText(mangaTitle)
            .apply { if (more > 0) setSubText("$more more queued") }
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_delete,
                "Cancel",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(id),
            )
            .build()

    private fun waitingNotification(done: Int, total: Int, next: OneTimeWorkRequest): Notification =
        NotificationCompat.Builder(applicationContext, NotificationChannels.Download.id)
            .setSmallIcon(smallIcon)
            .setContentTitle("Waiting for Wi-Fi · $chapterName · $done / $total kept")
            .setContentText(mangaTitle)
            .setProgress(total, done, false)
            .setOnlyAlertOnce(true)
            .addAction(
                android.R.drawable.ic_delete,
                "Cancel",
                WorkManager.getInstance(applicationContext).createCancelPendingIntent(next.id),
            )
            .build()

    // "Chapter 25 translated", "Starlight Witch · English".
    private fun finishedNotification(target: String): Notification =
        resultNotification("$chapterName translated", "$mangaTitle · ${Locale.forLanguageTag(target).displayLanguage.ifEmpty { target }}")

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
        private const val PREFIX = "translate-"

        /** On every chained work of a chapter translation: the translate work and the download before it. */
        const val TRANSLATE_TAG = "manga_chapter_translate"

        /** Only on translate work. */
        const val TRANSLATE_WORK_TAG = "manga_chapter_translate_work"
        const val TAG_CHARGING = "translate-charging"
        const val URL_TAG_PREFIX = "translate-url:"
        const val NAME_TAG_PREFIX = "translate-name:"
        const val TITLE_TAG_PREFIX = "translate-title:"

        /** On a chapter re-queued for Wi-Fi: "translate-wifi:<done>/<total>". */
        const val WIFI_TAG_PREFIX = "translate-wifi:"

        const val KEY_CHAPTER_URL = "chapterUrl"
        const val KEY_CHAPTER_NAME = "chapterName"
        const val KEY_MANGA_TITLE = "mangaTitle"
        const val KEY_ITEM_URL = "itemUrl"
        const val KEY_SOURCE = "source"
        const val KEY_TARGET = "target"
        const val KEY_STYLE = "style"
        const val KEY_PHASE = "phase"
        const val KEY_DONE = "done"
        const val KEY_TOTAL = "total"
        const val KEY_ERROR = "error"
        const val KEY_PACK = "pack"
        const val KEY_FINISHED_AT = "finishedAt"

        const val PHASE_TRANSLATING = "translating"
        const val PHASE_DONE = "done"
        const val PHASE_WAITING = "waiting"
        const val PHASE_FAILED = "failed"

        fun urlTag(chapterUrl: String) = "$URL_TAG_PREFIX$chapterUrl"

        /** The ongoing (foreground) notification; it goes when the work ends. */
        fun notificationId(chapterUrl: String) = 300_000 + (chapterUrl.hashCode() and Int.MAX_VALUE) % 100_000

        /** Waiting for Wi-Fi, translated or failed: one per chapter, outliving the work. */
        fun resultNotificationId(chapterUrl: String) = notificationId(chapterUrl) + 100_000

        fun input(chapterUrl: String, chapterName: String, mangaTitle: String, itemUrl: String, pair: ChapterPair): Data = workDataOf(
            KEY_CHAPTER_URL to chapterUrl,
            KEY_CHAPTER_NAME to chapterName,
            KEY_MANGA_TITLE to mangaTitle,
            KEY_ITEM_URL to itemUrl,
            KEY_SOURCE to pair.source,
            KEY_TARGET to pair.target,
            KEY_STYLE to Json.encodeToString(pair.style),
        )

        /** The tags naming a chapter's translation rows (url, name, manga title). */
        fun chapterTags(chapterUrl: String, chapterName: String, mangaTitle: String) = listOf(
            urlTag(chapterUrl),
            "$NAME_TAG_PREFIX$chapterName",
            "$TITLE_TAG_PREFIX$mangaTitle",
        )

        /**
         * Translate work: battery not low, charging only when downloads require it, and no
         * network, except [wifi] (pages kept, total) re-queues it on an unmetered one.
         */
        fun buildRequest(
            input: Data,
            requiresCharging: Boolean,
            chapterTags: List<String>,
            wifi: Pair<Int, Int>? = null,
        ): OneTimeWorkRequest = OneTimeWorkRequestBuilder<TranslateChapterWorker>()
            .setInputData(input)
            .addTag(TRANSLATE_TAG)
            .addTag(TRANSLATE_WORK_TAG)
            .apply {
                chapterTags.filterNot { it.startsWith(WIFI_TAG_PREFIX) || it == TAG_CHARGING }.forEach(::addTag)
                if (requiresCharging) addTag(TAG_CHARGING)
                wifi?.let { (done, total) -> addTag("$WIFI_TAG_PREFIX$done/$total") }
            }
            .setConstraints(
                Constraints.Builder()
                    .setRequiresBatteryNotLow(true)
                    .setRequiresCharging(requiresCharging)
                    .setRequiredNetworkType(if (wifi != null) NetworkType.UNMETERED else NetworkType.NOT_REQUIRED)
                    .build()
            )
            .build()
    }
}
