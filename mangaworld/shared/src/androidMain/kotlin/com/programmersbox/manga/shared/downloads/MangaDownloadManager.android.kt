package com.programmersbox.manga.shared.downloads

import android.content.Context
import com.programmersbox.telemetry.events.DownloadStarted
import com.programmersbox.kmpuiviews.telemetry.koinSourceName
import com.programmersbox.kmpuiviews.telemetry.koinAnalytics
import android.os.Environment
import android.os.FileObserver
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.programmersbox.datastore.MediaCheckerNetworkType
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import com.programmersbox.kmpuiviews.downloads.DownloadSidecars
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

actual class MangaDownloadManager(
    context: Context,
    private val settingsHandling: NewSettingsHandling,
) {

    private val workManager = WorkManager.getInstance(context)

    // Image lists can be larger than WorkManager's 10 KB input limit, so each request lives in a file
    private val requestDir = File(context.noBackupFilesDir, DownloadChapterWorker.REQUEST_DIR)
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val rootDir: File
        get() = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            "MangaWorld"
        )

    // Progress from workers — only Queued/Downloading entries
    private val _activeDownloads = MutableStateFlow<List<ChapterDownloadProgress>>(emptyList())

    // Signals filesystem mutations; replay=1 so new subscribers get the latest tick immediately
    private val _dirTick = MutableSharedFlow<Unit>(replay = 1)

    private var finishedWorkIds = emptySet<UUID>()

    init {
        // Forward FileObserver events into _dirTick so observeDownloads re-evaluates filesystem
        rootDirObserverFlow()
            .onEach { _dirTick.emit(Unit) }
            .launchIn(scope)

        workManager
            .getWorkInfosByTagFlow(DownloadChapterWorker.DOWNLOAD_TAG)
            .onEach { infos ->
                _activeDownloads.update {
                    infos
                        .filter {
                            it.state == WorkInfo.State.ENQUEUED ||
                                    it.state == WorkInfo.State.BLOCKED ||
                                    it.state == WorkInfo.State.RUNNING
                        }
                        .map { info ->
                            val chapterUrl = info.tags
                                .firstOrNull { it.startsWith(DownloadChapterWorker.CHAPTER_URL_TAG_PREFIX) }
                                ?.removePrefix(DownloadChapterWorker.CHAPTER_URL_TAG_PREFIX)
                                ?: ""
                            val chapterName = info.progress.getString(DownloadChapterWorker.KEY_CHAPTER_NAME) ?: ""
                            val mangaTitle = info.progress.getString(DownloadChapterWorker.KEY_MANGA_TITLE) ?: ""
                            ChapterDownloadProgress(
                                chapterUrl = chapterUrl,
                                chapterName = chapterName,
                                mangaTitle = mangaTitle,
                                state = when (info.state) {
                                    WorkInfo.State.ENQUEUED,
                                    WorkInfo.State.BLOCKED,
                                        -> DownloadState.Queued

                                    WorkInfo.State.RUNNING -> DownloadState.Downloading(
                                        imagesDownloaded = info.progress.getInt(DownloadChapterWorker.KEY_PROGRESS_DONE, 0),
                                        totalImages = info.progress.getInt(DownloadChapterWorker.KEY_PROGRESS_TOTAL, 0),
                                    )

                                    else -> DownloadState.Queued
                                },
                            )
                        }
                }
                // When a worker reaches a terminal state, tick so the filesystem check re-runs.
                // Finished work stays in this list, so only tick when a new one finishes.
                val finished = infos
                    .filter { it.state.isFinished }
                    .mapTo(mutableSetOf()) { it.id }
                if (finished != finishedWorkIds) {
                    (finished - finishedWorkIds).forEach { requestFile(it).delete() }
                    finishedWorkIds = finished
                    _dirTick.emit(Unit)
                }
            }
            .launchIn(scope)
    }

    // Watches rootDir for directory-level events (title dirs created or removed)
    @Suppress("DEPRECATION")
    private fun rootDirObserverFlow(): Flow<Unit> = callbackFlow {
        if (!rootDir.exists()) rootDir.mkdirs()
        val observer = object : FileObserver(
            rootDir.absolutePath,
            CREATE or DELETE or MOVED_TO or MOVED_FROM,
        ) {
            override fun onEvent(event: Int, path: String?) {
                trySend(Unit)
            }
        }
        observer.startWatching()
        awaitClose { observer.stopWatching() }
    }.onStart { emit(Unit) }

    actual fun downloadChapter(chapter: KmpChapterModel, mangaTitle: String, itemUrl: String) {
        scope.launch {
            val workRequest = downloadRequest(chapter, mangaTitle, itemUrl) ?: return@launch
            workManager
                .beginUniqueWork(uniqueQueue(chapter.url), ExistingWorkPolicy.APPEND_OR_REPLACE, workRequest)
                .enqueue()
        }
    }

    /** The download work for [chapter] with [tags] added, or null when its page list is empty. */
    internal suspend fun downloadRequest(
        chapter: KmpChapterModel,
        mangaTitle: String,
        itemUrl: String,
        tags: List<String> = emptyList(),
    ): OneTimeWorkRequest? {
        val storages = chapter.getChapterInfo().firstOrNull() ?: return null
        val urls = storages.mapNotNull { it.link }
        if (urls.isEmpty()) return null
        runCatching { koinAnalytics().log(DownloadStarted(koinSourceName(chapter.source.serviceName), "manga")) }
        val headers = storages
            .flatMap { it.headers.entries }
            .associate { it.key to it.value }

        val requestId = UUID.randomUUID()
        val requestFile = requestFile(requestId)
        requestDir.mkdirs()
        requestFile.writeText(Json.encodeToString(DownloadRequestFile(urls, headers)))

        val inputData = workDataOf(
            DownloadChapterWorker.KEY_MANGA_TITLE to mangaTitle,
            DownloadChapterWorker.KEY_CHAPTER_NAME to chapter.name,
            DownloadChapterWorker.KEY_CHAPTER_URL to chapter.url,
            DownloadChapterWorker.KEY_REQUEST_FILE to requestFile.absolutePath,
            DownloadChapterWorker.KEY_ITEM_URL to itemUrl,
            DownloadChapterWorker.KEY_SOURCE to chapter.source.serviceName,
        )

        val mediaCheckerSettings = settingsHandling
            .mediaCheckerSettings
            .get()

        return OneTimeWorkRequestBuilder<DownloadChapterWorker>()
            .setId(requestId)
            .setInputData(inputData)
            .addTag(DownloadChapterWorker.DOWNLOAD_TAG)
            .addTag(DownloadChapterWorker.chapterUrlTag(chapter.url))
            .apply { tags.forEach(::addTag) }
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        when (mediaCheckerSettings.networkType) {
                            MediaCheckerNetworkType.Connected -> NetworkType.CONNECTED
                            MediaCheckerNetworkType.Metered -> NetworkType.METERED
                            MediaCheckerNetworkType.Unmetered -> NetworkType.UNMETERED
                        }
                    )
                    .setRequiresCharging(mediaCheckerSettings.requiresCharging)
                    .setRequiresBatteryNotLow(mediaCheckerSettings.requiresBatteryNotLow)
                    .build()
            )
            .build()
    }

    /**
     * Queues [then] in [chapter]'s download queue. A chapter that isn't downloaded, and isn't
     * already downloading in that queue, downloads first (its work gets [downloadTags]); a
     * failed download fails [then].
     */
    internal suspend fun enqueueChain(
        chapter: KmpChapterModel,
        mangaTitle: String,
        itemUrl: String,
        then: OneTimeWorkRequest,
        downloadTags: List<String> = emptyList(),
    ) {
        val queue = uniqueQueue(chapter.url)
        val downloading = workManager.getWorkInfosForUniqueWorkFlow(queue).first()
            .any { DownloadChapterWorker.DOWNLOAD_TAG in it.tags && !it.state.isFinished }
        val download = if (downloading || getDownloadedChapterPath(chapter, mangaTitle) != null) {
            null
        } else {
            downloadRequest(chapter, mangaTitle, itemUrl, downloadTags)
        }
        val continuation = if (download != null) {
            workManager.beginUniqueWork(queue, ExistingWorkPolicy.APPEND_OR_REPLACE, download).then(then)
        } else {
            workManager.beginUniqueWork(queue, ExistingWorkPolicy.APPEND_OR_REPLACE, then)
        }
        continuation.enqueue()
    }

    private fun uniqueQueue(chapterUrl: String) = "${DownloadChapterWorker.DOWNLOAD_QUEUE}$chapterUrl"

    private fun requestFile(workId: UUID) = File(requestDir, "$workId.json")

    actual fun downloadChapters(chapters: List<KmpChapterModel>, mangaTitle: String, itemUrl: String) {
        chapters.forEach { downloadChapter(it, mangaTitle, itemUrl) }
    }

    actual fun cancelDownload(chapterUrl: String) {
        workManager.cancelAllWorkByTag(DownloadChapterWorker.chapterUrlTag(chapterUrl))
    }

    actual fun cancelAll() {
        workManager.cancelAllWorkByTag(DownloadChapterWorker.DOWNLOAD_TAG)
    }

    actual fun getDownloadedChapterPath(chapter: KmpChapterModel, mangaTitle: String): String? =
        downloadedChapterPath(chapter.url, chapter.name, mangaTitle)

    /** [getDownloadedChapterPath] for work that has only the chapter's url and name. */
    fun downloadedChapterPath(chapterUrl: String, chapterName: String, mangaTitle: String): String? =
        chapterFolders(mapOf(chapterUrl to chapterName), mangaTitle)[chapterUrl]

    actual fun downloadedChapterPaths(chapters: List<KmpChapterModel>, mangaTitle: String): Map<String, String> =
        chapterFolders(chapters.associate { it.url to it.name }, mangaTitle)

    private fun chapterFolders(namesByUrl: Map<String, String>, mangaTitle: String): Map<String, String> =
        DownloadSidecars
            .chapterFolders(
                root = rootDir,
                byName = namesByUrl.mapValues { (_, name) -> File(rootDir, "${mangaTitle.sanitize()}/${name.sanitize()}") },
                isComplete = { isCompleteChapter(it.list()) },
            )
            .mapValues { it.value.absolutePath }

    actual fun observeDownloads(): Flow<List<ChapterDownloadProgress>> =
        _activeDownloads.combine(
            // Scan only on filesystem ticks, not on every progress update
            _dirTick
                .onStart { emit(Unit) }
                .map { completedFromDisk() }
        ) { downloads, completedFromDisk ->
            val activeUrls = downloads.mapTo(mutableSetOf()) { it.chapterUrl }
            downloads + completedFromDisk.filter { it.chapterUrl !in activeUrls }
        }
            .distinctUntilChanged()
            .flowOn(Dispatchers.IO)

    // One entry per chapter directory, not per image file
    private fun completedFromDisk(): List<ChapterDownloadProgress> = rootDir
        .listFiles()
        ?.flatMap { titleDir ->
            titleDir
                .listFiles()
                ?.filter { it.isDirectory && isCompleteChapter(it.list()) }
                ?.map { chapterDir ->
                    ChapterDownloadProgress(
                        chapterUrl = chapterDir.absolutePath,
                        chapterName = chapterDir.name,
                        mangaTitle = titleDir.name,
                        state = DownloadState.Completed,
                    )
                }.orEmpty()
        }.orEmpty()

    actual fun deleteChapter(chapter: KmpChapterModel, mangaTitle: String) {
        getDownloadedChapterPath(chapter, mangaTitle)?.let { File(it).deleteRecursively() }
        scope.launch { _dirTick.emit(Unit) }
    }

    actual suspend fun readSidecar(chapterFolder: String): DownloadSidecar? =
        withContext(Dispatchers.IO) { DownloadSidecars.read(DownloadSidecars.chapterFile(File(chapterFolder))) }
}
