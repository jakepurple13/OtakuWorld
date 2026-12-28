package com.programmersbox.animeworldtv.data

import com.programmersbox.anime.shared.downloads.QueuedDownload
import com.programmersbox.animeworldtv.downloads.EpisodeFiles
import com.programmersbox.animeworldtv.downloads.TestDrives
import com.programmersbox.animeworldtv.setup.SetupRestore
import com.programmersbox.animeworldtv.setup.TestDevice
import com.programmersbox.kmpmodels.KmpExternalCustomApiServicesCatalog
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpmodels.RepoCheck
import com.programmersbox.sharedtools.BackupProcessor
import com.programmersbox.sharedtools.ProcessorResult
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import okio.BufferedSink
import okio.BufferedSource
import java.io.File
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory

/** A TV with drives, real databases, and what makes and restores backups. */
class TestBackups {
    private val root = createTempDirectory("backups").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val drives = TestDrives()
    val queue = MutableStateFlow(emptyList<QueuedDownload>())
    val files = EpisodeFiles(drives.context) { queue }
    var isSignedIn = false

    /** The names in the sync. */
    val tablesRead
        get() = if (!isSignedIn) emptySet() else setOf(
            "favorite_items", "chapters_watched", "notes", "bookmarked_chapters", "history", "heatmap_items", "custom_list_items", "custom_list_info",
        )

    /** Runs in the middle of a backup. */
    var whileSaving: () -> Unit = {}
    var searches = "[]"

    private val moment = object : BackupProcessor() {
        override val fileName = "history.json"
        override suspend fun backup(sink: BufferedSink) = ProcessorResult(0).also {
            whileSaving()
            sink.writeUtf8(searches)
        }

        override suspend fun restore(json: String, bufferedSource: BufferedSource) = ProcessorResult(0)
    }

    /** As the phone's one for the AI key. */
    private val keys = object : BackupProcessor() {
        override val fileName = "encrypted_backupsettings.json"
        override suspend fun backup(sink: BufferedSink) = ProcessorResult(1).also { sink.writeUtf8("{}") }
        override suspend fun restore(json: String, bufferedSource: BufferedSource) = error("Never on a TV")
    }
    val tv: TestDevice = TestDevice(
        File(root, "tv").apply { mkdirs() },
        extra = { listOf(TvSettingsBackup(it.settings), moment, keys) },
        isSignedIn = { isSignedIn },
    )
    val cache = File(root, "cache")

    /** The repos that were asked for. All of them work, except those of "gone.example". */
    val askedRepos = CopyOnWriteArrayList<String>()
    private val catalog = object : KmpExternalCustomApiServicesCatalog {
        override val name = "Test"
        override val hasRemoteSources = true
        override suspend fun initialize() = Unit
        override fun getSources() = emptyList<KmpSourceInformation>()
        override suspend fun checkRepo(url: String): RepoCheck {
            askedRepos += url
            return if ("gone.example" in url) RepoCheck.NotThisFormat else RepoCheck.Found("", emptyList())
        }
    }
    val restore = SetupRestore(
        tv.items, tv.lists, tv.notes, tv.bookmarks, tv.history, tv.heatMap, tv.favorites, tv.backup, tv.settings,
    ) { listOf(catalog) }

    val phones = MutableStateFlow(emptyList<BackupPlace.Phone>())

    /** What the phone got, and what it answers. Null: it was saved. */
    val sent = mutableListOf<Pair<String, Set<String>>>()
    var phoneProblem: String? = null
    var whileSending: suspend (BackupPlace.Phone) -> Unit = {}
    var today: LocalDate = LocalDate.of(2026, 12, 26)
    val places = BackupPlaces(
        files, tv.backup, File(cache, "places"), scope, restore::rowsOnly, phones,
        sendToPhone = { file, name, phone ->
            whileSending(phone)
            phoneProblem?.let { throw BackupException(it) }
            sent += name to entries(file)
        },
        today = { today },
    )
    /** How often everything was sent and read again after a restore. */
    var synced = 0

    /** How many rows there were when the sync was allowed to send again. */
    var rowsWhenSending = 0

    /** While set, a restore waits for it as for a sync that runs. */
    var syncGate: CompletableDeferred<Unit>? = null
    private suspend fun withoutSending(onWait: () -> Unit, restore: suspend (Set<String>) -> Unit) {
        syncGate?.let {
            onWait()
            it.await()
        }
        restore(tablesRead)
        rowsWhenSending = tv.items.getAllFavoritesSync().size
    }
    val work = BackupWork(places, restore, File(cache, "work"), withoutSending = ::withoutSending, onRestored = { synced++ }, scope = scope)

    fun folder(drive: File = drives.own) = File(drive, "Backups")
    fun names(drive: File = drives.own) = folder(drive).list().orEmpty().toSet()
    fun entries(file: File) = ZipFile(file).use { zip -> zip.entries().asSequence().map { it.name }.toSet() }

    fun write(name: String, vararg entries: Pair<String, String>, drive: File = drives.own): File {
        val file = File(folder(drive).apply { mkdirs() }, name)
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (entry, text) ->
                zip.putNextEntry(ZipEntry(entry))
                zip.write(text.toByteArray())
            }
        }
        return file
    }

    /** Only its first part can be read, so a restore of everything has a lot to say. Returns its path, and what that is. */
    fun writeBroken(): Pair<String, String> {
        val parts = BackupParts.keys.map { it to "not a list" } - ("favorites.json" to "not a list") +
            ("favorites.json" to """[{"title":"T","description":"","url":"u","imageUrl":"","source":"s"}]""")
        return write("broken.zip", *parts.toTypedArray()).path to "Couldn't restore: ${(BackupParts.values - "Favorites").joinToString()}"
    }

    fun close() {
        try {
            runBlocking { scope.coroutineContext.job.cancelAndJoin() }
            tv.close()
        } finally {
            drives.delete()
            root.deleteRecursively()
        }
    }
}
