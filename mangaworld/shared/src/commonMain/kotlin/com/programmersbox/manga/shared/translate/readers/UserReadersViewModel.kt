package com.programmersbox.manga.shared.translate.readers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.manga.pagetranslate.packLanguageName
import com.programmersbox.manga.pagetranslate.readers.CheckResult
import com.programmersbox.manga.pagetranslate.readers.InstallProgress
import com.programmersbox.manga.pagetranslate.readers.LinkLookup
import com.programmersbox.manga.pagetranslate.readers.ReaderSource
import com.programmersbox.manga.pagetranslate.readers.RemoteFile
import com.programmersbox.manga.pagetranslate.readers.StagedReader
import com.programmersbox.manga.pagetranslate.readers.UserReader
import com.programmersbox.manga.pagetranslate.readers.UserReaderInstaller
import com.programmersbox.manga.pagetranslate.readers.UserReaderStore
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One of the user's readers: [notUsedFor] are its languages a newer reader took over. */
data class ReaderRow(val reader: UserReader, val notUsedFor: List<String>, val inUse: Boolean)

/** A link reader whose model changed at its link; [model] is the new file. */
data class UpdateBanner(val readerId: String, val name: String, val model: RemoteFile)

/** A step of adding (or updating) a reader. */
sealed interface AddStep {
    /** The sheet: from a link or from files. */
    data object Choose : AddStep

    /**
     * A pasted link: [lookup] is what it holds once looked up. [model] and [dictionary] are the
     * picked pair; for a single-model link the dictionary comes from another link or a file.
     */
    data class Link(
        val url: String = "",
        val lookup: LinkLookup? = null,
        val loading: Boolean = false,
        val model: RemoteFile? = null,
        val dictionary: RemoteFile? = null,
        val error: String? = null,
    ) : AddStep

    /** Picked file names so far. */
    data class Files(val model: String? = null, val dictionary: String? = null) : AddStep

    /** [done] of [file]'s bytes downloaded or copied; [total] when known. */
    data class Progress(val file: String, val done: Long, val total: Long?) : AddStep

    /** The checks so far; [updating] when the files replace a saved reader's. */
    data class Checks(val results: List<CheckResult>, val running: Boolean, val updating: Boolean = false) : AddStep

    /** Name and languages before Save; [guessedFrom] is the file name the languages were guessed from. */
    data class Languages(val name: String, val languages: List<String>, val guessedFrom: String) : AddStep
}

data class UserReadersState(
    val readers: List<ReaderRow> = emptyList(),
    val flow: AddStep? = null,
    val banner: UpdateBanner? = null,
    /** A reader deleted moments ago; its files go when the Undo toast does. */
    val undo: UserReader? = null,
)

/** Checks 1 ("Model opens") and 2 ("Dictionary matches the model") passed: the files may be saved. */
internal fun List<CheckResult>.usable(): Boolean = size >= 2 && this[0].passed && this[1].passed

internal fun List<CheckResult>.allPassed(): Boolean = size == 3 && all { it.passed }

/** How long Undo is offered after a delete. */
internal const val UNDO_MILLIS = 5_000L

/** How long the ticked checks stay on screen before the Languages step. */
private const val CHECKS_SHOWN_MILLIS = 700L

/**
 * Settings › Manga page translation › Your readers: the list, the add flow (link or files ›
 * download › checks › languages › save), and each reader's menu. Nothing is saved before checks
 * 1 and 2 pass; a failed sample read needs Save anyway / Use anyway. An update or file replace
 * keeps the old files until the user confirms the new ones. Delete waits [UNDO_MILLIS] for Undo,
 * and is refused while [inUse] (a chapter is translating).
 */
class UserReadersViewModel(
    private val store: UserReaderStore,
    private val installer: UserReaderInstaller,
    inUse: Flow<Boolean>,
    private val notifier: InAppNotifier? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val ui = MutableStateFlow(UserReadersState())
    private val busy = inUse.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val state: StateFlow<UserReadersState> = combine(store.readers, busy, ui) { readers, running, s ->
        s.copy(readers = rows(readers.filter { it.id != s.undo?.id }, running))
    }.stateIn(viewModelScope, SharingStarted.Eagerly, UserReadersState())

    /** Files waiting for checks and Save. */
    private var staged: StagedReader? = null

    /** The reader the staged files will replace (update or Replace files). */
    private var replacing: UserReader? = null

    /** Where Back from Checks returns, the staged files discarded. */
    private var origin: AddStep? = null
    private var checks: AddStep.Checks? = null
    private var pickedModel: PlatformFile? = null
    private var work: Job? = null
    private var pendingDelete: Job? = null

    private fun setFlow(step: AddStep?) = ui.update { it.copy(flow = step) }

    // region add flow

    fun startLink() = setFlow(AddStep.Link())

    fun startFiles() = setFlow(AddStep.Files())

    /** Opens the sheet to choose how to add. */
    fun add() {
        if (ui.value.flow == null) setFlow(AddStep.Choose)
    }

    fun lookUp(url: String) {
        setFlow(AddStep.Link(url = url, loading = true))
        work?.cancel()
        work = viewModelScope.launch {
            val lookup = installer.lookUp(url)
            setFlow(
                when (lookup) {
                    is LinkLookup.Folder -> AddStep.Link(url, lookup, model = lookup.models.first(), dictionary = lookup.suggestedDictionary)
                    is LinkLookup.SingleModel -> AddStep.Link(url, lookup, model = lookup.model)
                    is LinkLookup.Failed -> AddStep.Link(url, lookup, error = lookup.message)
                }
            )
        }
    }

    /** Picks a folder's model and dictionary. */
    fun pick(model: RemoteFile, dictionary: RemoteFile?) = updateLink { it.copy(model = model, dictionary = dictionary) }

    /** A single-model link's dictionary from another link (.txt or .json). */
    fun dictionaryLink(url: String) {
        updateLink { it.copy(loading = true, error = null) }
        work?.cancel()
        work = viewModelScope.launch {
            val file = installer.remoteFile(url)
            updateLink {
                if (file == null) it.copy(loading = false, error = "Paste an https link to a .txt or .json dictionary.")
                else it.copy(loading = false, dictionary = file)
            }
        }
    }

    /** A single-model link's dictionary from a file: downloads the model and copies the file. */
    fun dictionaryFile(file: PlatformFile) {
        val link = ui.value.flow as? AddStep.Link ?: return
        val model = link.model ?: return
        install(link.copy(dictionary = null), installer.download(model, file))
    }

    /** Downloads the picked link pair. */
    fun download() {
        val link = ui.value.flow as? AddStep.Link ?: return
        install(link, installer.download(link.model ?: return, link.dictionary ?: return))
    }

    fun pickModelFile(file: PlatformFile) {
        pickedModel = file
        setFlow(AddStep.Files(model = file.name))
    }

    /** The dictionary after [pickModelFile]: copies both. */
    fun pickDictionaryFile(file: PlatformFile) {
        import(pickedModel ?: return, file)
    }

    fun import(model: PlatformFile, dictionary: PlatformFile) {
        pickedModel = model
        install(AddStep.Files(model = model.name), installer.import(model, dictionary))
    }

    /** Takes a sample-read failure: on add, on to Languages; on update, uses the new files. */
    fun saveAnyway() {
        val step = ui.value.flow as? AddStep.Checks ?: return
        if (step.running || !step.results.usable()) return
        if (replacing != null) save() else toLanguages()
    }

    fun setName(name: String) = updateLanguages { it.copy(name = name) }

    fun toggleLanguage(code: String) = updateLanguages {
        it.copy(languages = if (code in it.languages) it.languages - code else it.languages + code)
    }

    /**
     * Saves the staged reader: from Languages (needs a name and a language), or, on update, from
     * Checks once checks 1 and 2 passed (Use new file / Use anyway).
     */
    fun save() {
        val files = staged ?: return
        val old = replacing
        val (name, languages) = when (val step = ui.value.flow) {
            is AddStep.Languages if old == null && step.name.isNotBlank() && step.languages.isNotEmpty() -> step.name.trim() to step.languages
            is AddStep.Checks if old != null && !step.running && step.results.usable() -> old.name to old.languages
            else -> return
        }
        if (work?.isActive == true) return
        work = viewModelScope.launch {
            try {
                installer.commit(files, name, languages, replacing = old?.id)
                staged = null
                reset()
                notifier?.info(if (old == null) "$name added" else "$name updated")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifier?.error("Couldn't save $name", e.message ?: e::class.simpleName.orEmpty())
            }
        }
    }

    /** Closes the flow; staged files are deleted. */
    fun cancel() {
        work?.cancel()
        discardStaged()
        reset()
    }

    /** One step back; leaving Checks discards the staged files, leaving the first step closes the flow. */
    fun back() {
        when (val step = ui.value.flow) {
            is AddStep.Link if step.lookup != null && !step.loading -> setFlow(AddStep.Link(step.url))
            is AddStep.Languages -> setFlow(checks)
            is AddStep.Checks if replacing == null && origin != null -> {
                work?.cancel()
                discardStaged()
                setFlow(origin)
            }

            else -> cancel()
        }
    }

    // endregion

    // region reader menu

    fun rename(id: String, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch(io) { store.rename(id, name.trim()) }
    }

    fun setLanguages(id: String, languages: List<String>) {
        if (languages.isEmpty()) return
        viewModelScope.launch(io) { store.setLanguages(id, languages) }
    }

    fun checkForUpdate(id: String) {
        val reader = store.readers.value.firstOrNull { it.id == id } ?: return
        viewModelScope.launch {
            try {
                val model = installer.checkForUpdate(reader)
                if (model == null) notifier?.info("${reader.name} is up to date")
                else ui.update { it.copy(banner = UpdateBanner(reader.id, reader.name, model)) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifier?.error("Couldn't check ${reader.name}", e.message ?: e::class.simpleName.orEmpty())
            }
        }
    }

    fun dismissBanner() = ui.update { it.copy(banner = null) }

    /**
     * Downloads the banner's new model into staging and checks it. A reader saved with a picked
     * dictionary (no dictionary link) keeps its dictionary: the saved file is staged with the model.
     */
    fun useUpdate() {
        val banner = ui.value.banner ?: return
        val reader = store.readers.value.firstOrNull { it.id == banner.readerId } ?: return dismissBanner()
        val source = reader.source as? ReaderSource.Link ?: return dismissBanner()
        ui.update { it.copy(banner = null) }
        replacing = reader
        val progress = if (source.dictionaryUrl.isEmpty()) {
            installer.download(banner.model, PlatformFile("${store.readerDir(reader.id)}/${reader.dictionary.substringAfterLast('/')}"))
        } else {
            val name = source.dictionaryUrl.substringBefore('?').substringAfterLast('/')
            installer.download(banner.model, RemoteFile(name, source.dictionaryUrl, null))
        }
        install(null, progress)
    }

    /** Copies new files for [id] and checks them; they replace its files only once the user confirms. */
    fun replaceFiles(id: String, model: PlatformFile, dictionary: PlatformFile) {
        replacing = store.readers.value.firstOrNull { it.id == id } ?: return
        install(null, installer.import(model, dictionary))
    }

    /** Hides the reader and offers Undo; its files are deleted when Undo is gone. Refused while in use. */
    fun delete(id: String) {
        if (busy.value) return
        val reader = store.readers.value.firstOrNull { it.id == id && it.id != ui.value.undo?.id } ?: return
        // An earlier delete still offering Undo goes through now.
        ui.value.undo?.let { earlier ->
            pendingDelete?.cancel()
            viewModelScope.launch { finishDelete(earlier) }
        }
        ui.update { it.copy(undo = reader) }
        notifier?.info("${reader.name} deleted", action = "Undo", durationMillis = UNDO_MILLIS) { undoDelete() }
        pendingDelete = viewModelScope.launch {
            delay(UNDO_MILLIS)
            finishDelete(reader)
        }
    }

    fun undoDelete() {
        pendingDelete?.cancel()
        pendingDelete = null
        ui.update { it.copy(undo = null) }
    }

    private suspend fun finishDelete(reader: UserReader) {
        installer.delete(reader)
        ui.update { if (it.undo?.id == reader.id) it.copy(undo = null) else it }
    }

    // endregion

    /** Leaving the page doesn't cancel a delete waiting on Undo. */
    @OptIn(DelicateCoroutinesApi::class)
    override fun onCleared() {
        val reader = ui.value.undo ?: return
        GlobalScope.launch(io) { installer.delete(reader) }
    }

    private fun rows(readers: List<UserReader>, running: Boolean): List<ReaderRow> = readers.sortedBy { it.addedAt }.map { reader ->
        val notUsed = reader.languages.filter { lang ->
            lang == "ja" || readers.filter { lang in it.languages }.maxBy { it.addedAt }.id != reader.id
        }
        ReaderRow(reader, notUsed, running)
    }

    /** Streams [progress] into Progress, then runs the checks on the staged files. */
    private fun install(from: AddStep?, progress: Flow<InstallProgress>) {
        origin = from
        work?.cancel()
        discardStaged()
        setFlow(AddStep.Progress("", 0, null))
        work = viewModelScope.launch {
            progress.throttled().collect { event ->
                when (event) {
                    is InstallProgress.Bytes -> setFlow(AddStep.Progress(event.file, event.done, event.total))
                    is InstallProgress.Failed -> {
                        notifier?.error("Couldn't add the reader", event.message)
                        if (from == null) reset() else setFlow(from)
                    }

                    is InstallProgress.Staged -> {
                        staged = event.reader
                        runChecks(event.reader)
                    }
                }
            }
        }
    }

    private suspend fun runChecks(files: StagedReader) {
        val updating = replacing != null
        setFlow(AddStep.Checks(emptyList(), running = true, updating = updating))
        val results = try {
            installer.check(files)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            listOf(CheckResult("Model opens", false, e.message ?: e::class.simpleName.orEmpty()))
        }
        val done = AddStep.Checks(results, running = false, updating = updating)
        checks = done
        setFlow(done)
        if (!updating && results.allPassed()) {
            delay(CHECKS_SHOWN_MILLIS)
            // Unless Next already moved on.
            if (ui.value.flow == done) toLanguages()
        }
    }

    private fun toLanguages() {
        val files = staged ?: return
        val languages = files.guessedLanguages.filter { it != "ja" }
        val stem = files.model.substringBeforeLast('.')
        setFlow(
            AddStep.Languages(
                name = languages.firstOrNull()?.let { "${packLanguageName(it)} reader" } ?: stem,
                languages = languages,
                guessedFrom = if (languages.isEmpty()) "" else stem,
            )
        )
    }

    private fun discardStaged() {
        val files = staged ?: return
        staged = null
        viewModelScope.launch(io) { installer.discard(files) }
    }

    private fun reset() {
        staged = null
        replacing = null
        origin = null
        checks = null
        pickedModel = null
        setFlow(null)
    }

    private fun updateLink(change: (AddStep.Link) -> AddStep.Link) =
        ui.update { s -> (s.flow as? AddStep.Link)?.let { s.copy(flow = change(it)) } ?: s }

    private fun updateLanguages(change: (AddStep.Languages) -> AddStep.Languages) =
        ui.update { s -> (s.flow as? AddStep.Languages)?.let { s.copy(flow = change(it)) } ?: s }
}

/** Byte progress at most once per whole percent per file (each 1 MB when the size is unknown). */
private fun Flow<InstallProgress>.throttled(): Flow<InstallProgress> =
    distinctUntilChanged { old, new ->
        old is InstallProgress.Bytes && new is InstallProgress.Bytes && old.file == new.file &&
            step(old) == step(new)
    }.conflate()

private fun step(p: InstallProgress.Bytes): Long = p.total?.takeIf { it > 0 }?.let { p.done * 100 / it } ?: (p.done shr 20)
