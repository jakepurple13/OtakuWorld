package com.programmersbox.kmpuiviews.presentation.settings.lists

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.favoritesdatabase.CustomList
import com.programmersbox.favoritesdatabase.CustomListInfo
import com.programmersbox.favoritesdatabase.ListDao
import com.programmersbox.favoritesdatabase.resolvedCoverImageUrl
import com.programmersbox.kmpuiviews.domain.aitext.AiFeature
import com.programmersbox.kmpuiviews.domain.aitext.AiText
import com.programmersbox.kmpuiviews.domain.aitext.AiTask
import com.programmersbox.kmpuiviews.domain.aitext.AiTextState
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoodRepository
import com.programmersbox.kmpuiviews.domain.moodtags.ListMoods
import com.programmersbox.kmpuiviews.domain.moodtags.MoodRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.ListRepository
import com.programmersbox.kmpuiviews.utils.printLogs
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.writeString
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

class OtakuCustomListViewModel(
    private val screen: Screen.CustomListScreen.CustomListItem,
    private val listDao: ListDao,
    private val listRepository: ListRepository,
    private val aiText: AiText,
    private val listMoodRepository: ListMoodRepository,
    moodRepository: MoodRepository,
) : ViewModel() {
    var customList by mutableStateOf<CustomList?>(null)

    val filtered = mutableStateListOf<String>()

    /** Expanded By-source groups, kept here so they survive search, sort and list updates. */
    val expandedSources = mutableStateMapOf<String, Boolean>()

    var sort by mutableStateOf(ListSort.RecentlyAdded)
    var viewMode by mutableStateOf(ListViewMode.Grid)

    var searchQuery by mutableStateOf(TextFieldState())

    val items by derivedStateOf {
        customList?.let {
            when (viewMode) {
                ListViewMode.BySource -> OtakuListState.BySource(it, searchQuery.text.toString(), filtered, sort)
                ListViewMode.Grid -> OtakuListState.ByTitle(it, searchQuery.text.toString(), filtered, sort)
            }
        } ?: OtakuListState.Empty
    }

    val sources by derivedStateOf {
        customList
            ?.list
            .orEmpty()
            .groupingBy { it.source }
            .eachCount()
            .toList()
            .sortedByDescending { it.second }
    }

    val allSourcesShown by derivedStateOf { sources.all { it.first in filtered } }

    private val selectedIds = mutableStateListOf<String>()

    val selectedItems by derivedStateOf {
        customList?.list.orEmpty().filter { it.uniqueId in selectedIds }
    }

    val inSelectionMode by derivedStateOf { selectedIds.isNotEmpty() }

    val coverImageUrl by derivedStateOf { customList?.resolvedCoverImageUrl().orEmpty() }

    val searchItems by derivedStateOf {
        customList
            ?.list
            ?.filter { it.title.contains(searchQuery.text.toString(), ignoreCase = true) }
            ?.filter { filtered.contains(it.source) }
            .orEmpty()
    }

    init {
        listDao
            .getCustomListItemFlow(screen.uuid)
            .onEach { setList(it) }
            .launchIn(viewModelScope)
    }

    fun setList(customList: CustomList?) {
        // Keep a narrowed source filter across list updates (like removing items).
        val previous = if (allSourcesShown) emptyList() else filtered.toList()
        this.customList = customList
        val sources = customList
            ?.list
            ?.map { it.source }
            .orEmpty()
            .distinct()
        val kept = previous.filter { it in sources }
        filtered.clear()
        filtered.addAll(kept.ifEmpty { sources })
    }

    /**
     * With every source shown, picking one narrows to just that source.
     * After that, sources toggle, and deselecting the last one shows everything again.
     */
    fun selectSource(source: String) {
        when {
            allSourcesShown -> {
                filtered.clear()
                filtered.add(source)
            }

            source in filtered -> {
                filtered.remove(source)
                if (filtered.isEmpty()) clearFilter()
            }

            else -> filtered.add(source)
        }
    }

    fun toggleSource(source: String) {
        expandedSources[source] = expandedSources[source] != true
    }

    fun clearFilter() {
        filtered.clear()
        filtered.addAll(customList?.list?.map { it.source }.orEmpty())
    }

    suspend fun removeItems(items: List<CustomListInfo>): Result<Boolean> = runCatching {
        items.forEach { item -> listRepository.removeItem(item) }
        customList?.item?.let { listRepository.updateFullList(it) }
        true
    }

    fun updateDetails(name: String, description: String) {
        viewModelScope.launch {
            customList
                ?.item
                ?.copy(name = name, description = description)
                ?.let { listRepository.updateFullList(it) }
        }
    }

    /** True when an on-device engine is ready and the list has enough titles to say something about. */
    val suggestAvailable: StateFlow<Boolean> = combine(
        snapshotFlow { (customList?.list?.size ?: 0) >= MIN_SUGGEST_TITLES }.distinctUntilChanged(),
        // Follows the AI settings while the list is open
        aiText.availability(AiFeature.ListNames),
    ) { enoughTitles, engine -> enoughTitles && engine != null }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val nameTask = AiTask(aiText, viewModelScope)
    private val descriptionTask = AiTask(aiText, viewModelScope)
    private var nameJob: Job? = null
    private var descriptionJob: Job? = null

    /** Done.text is the parsed names, newline-joined. */
    val nameSuggestions: StateFlow<AiTextState> = nameTask.state
        // With no names there are no chips, so the tap would look ignored
        .map { if (it is AiTextState.Done && it.text.isBlank()) AiTextState.Error("Empty result") else it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AiTextState.Idle)

    val descriptionDraft: StateFlow<AiTextState> = descriptionTask.state

    fun suggestNames() {
        nameJob?.cancel()
        nameTask.reset()
        nameJob = suggest(nameTask, AiFeature.ListNames)
    }

    fun draftDescription() {
        descriptionJob?.cancel()
        descriptionTask.reset()
        descriptionJob = suggest(descriptionTask, AiFeature.ListDescription)
    }

    /** Drops any suggestions. Nothing here is saved; saving only goes through [updateDetails]. */
    fun clearDrafts() {
        nameJob?.cancel()
        descriptionJob?.cancel()
        nameJob = null
        descriptionJob = null
        nameTask.reset()
        descriptionTask.reset()
    }

    private fun suggest(task: AiTask, feature: AiFeature<List<String>>): Job {
        val titles = customList?.list
            .orEmpty()
            .map { "${it.title} (${it.source})" }
        // On Main, so a clearDrafts either cancels this before the run or resets after it.
        return viewModelScope.launch { task.start(feature, titles) }
    }

    /** Pinned moods plus the common ones from the titles. Null until the list is known. */
    val listMoods: StateFlow<ListMoods?> = listMoodRepository.moods(screen.uuid)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val customMoods: StateFlow<List<String>> = moodRepository.customMoods
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private var moodSuggestion: Job? = null
    private val _suggestingMoods = MutableStateFlow(false)
    val suggestingMoods: StateFlow<Boolean> = _suggestingMoods.asStateFlow()

    private val _moodSuggestFailed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val moodSuggestFailed: SharedFlow<Unit> = _moodSuggestFailed.asSharedFlow()

    /** The ✦ chip shows only with no pinned moods, an engine ready, and no run in flight. */
    val canSuggestMoods: StateFlow<Boolean> = combine(
        listMoods,
        aiText.availability(AiFeature.ListMoods),
        _suggestingMoods,
    ) { moods, engine, suggesting -> moods != null && moods.pinned.isEmpty() && !moods.locked && engine != null && !suggesting }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun pinMood(mood: String) {
        viewModelScope.launch { listMoodRepository.pin(screen.uuid, mood) }
    }

    fun removeMood(mood: String) {
        viewModelScope.launch { listMoodRepository.remove(screen.uuid, mood) }
    }

    fun toggleMood(mood: String) {
        viewModelScope.launch { listMoodRepository.toggle(screen.uuid, mood) }
    }

    fun createMood(raw: String) {
        viewModelScope.launch { listMoodRepository.create(screen.uuid, raw) }
    }

    fun suggestMoods() {
        if (!_suggestingMoods.compareAndSet(false, true)) return
        moodSuggestion = viewModelScope.launch {
            try {
                if (!listMoodRepository.suggest(screen.uuid)) _moodSuggestFailed.tryEmit(Unit)
            } finally {
                _suggestingMoods.value = false
            }
        }
    }

    /** Moods that are there already stay. */
    fun stopSuggestingMoods() {
        moodSuggestion?.cancel()
    }

    private fun visibleItems(): List<CustomListInfo> = when (val state = items) {
        is OtakuListState.ByTitle -> state.items
        is OtakuListState.BySource -> state.items.flatMap { it.value }
        OtakuListState.Empty -> emptyList()
    }

    fun toggleSelection(group: List<CustomListInfo>) {
        val ids = group.map { it.uniqueId }
        if (selectedIds.containsAll(ids)) selectedIds.removeAll(ids)
        else selectedIds.addAll(ids.filterNot { it in selectedIds })
    }

    fun isSelected(group: List<CustomListInfo>) = group.isNotEmpty() && group.all { it.uniqueId in selectedIds }

    fun selectAllVisible() {
        selectedIds.addAll(visibleItems().map { it.uniqueId }.filterNot { it in selectedIds })
    }

    fun clearSelection() = selectedIds.clear()

    suspend fun removeSelected(): Result<Boolean> = removeItems(selectedItems).onSuccess { clearSelection() }

    /** Copies the selected items into each of [targets]. Returns how many were new across them. */
    suspend fun addSelectedTo(targets: List<CustomList>): Result<Int> = runCatching {
        targets
            .sumOf { target ->
                selectedItems.count { item ->
                    listRepository.addToList(
                        uuid = target.item.uuid,
                        title = item.title,
                        description = item.description,
                        url = item.url,
                        imageUrl = item.imageUrl,
                        source = item.source,
                    )
                }
            }
            .also { clearSelection() }
    }

    /** A random item from what is currently visible. */
    fun randomPick(): List<CustomListInfo>? = when (val state = items) {
        is OtakuListState.ByTitle -> state.items.randomOrNull()?.let(::listOf)
        is OtakuListState.BySource -> state.items.flatMap { it.value }.randomOrNull()?.let(::listOf)
        OtakuListState.Empty -> null
    }

    fun updateCoverImage(coverImageUrl: String) {
        viewModelScope.launch { customList?.item?.uuid?.let { listRepository.updateCoverImage(it, coverImageUrl) } }
    }

    fun deleteAll() {
        viewModelScope.launch {
            customList?.let { item ->
                listRepository.removeList(item)
                listMoodRepository.delete(item.item.uuid)
            }
        }
    }

    fun setQuery(query: String) {
        searchQuery = TextFieldState(query)
    }

    fun writeToFile(document: PlatformFile) {
        runCatching {
            viewModelScope.launch {
                runCatching {
                    if (!document.exists()) document.createDirectories()
                    customList
                        ?.let { listOf(it) }
                        ?.let { Json.encodeToString(it) }
                        ?.let { document.writeString(it) }
                }.onFailure { it.printStackTrace() }
                /*try {
                    context.contentResolver.openFileDescriptor(document, "w")?.use {
                        FileOutputStream(it.fileDescriptor).use { f ->
                            customList
                                ?.let { listOf(it) }
                                ?.let { Json.encodeToString(it).toByteArray() }
                                ?.let { f.write(it) }
                        }
                    }
                } catch (e: FileNotFoundException) {
                    e.printStackTrace()
                } catch (e: IOException) {
                    e.printStackTrace()
                }*/
            }
        }
            .onSuccess { printLogs { "Written!" } }
            .onFailure { it.printStackTrace() }
    }
}

private const val MIN_SUGGEST_TITLES = 3

enum class ListSort { RecentlyAdded, Title, Source }

enum class ListViewMode { Grid, BySource }

/**
 * Items added before createdAt was recorded have 0, so they fall back to list order,
 * which is insertion order. Either way, newest comes first.
 */
private fun List<CustomListInfo>.sortedForList(
    sort: ListSort,
    order: Map<String, Int>,
): List<CustomListInfo> = when (sort) {
    ListSort.RecentlyAdded -> sortedWith(
        compareByDescending<CustomListInfo> { it.createdAt }
            .thenByDescending { order[it.uniqueId] ?: 0 }
    )

    ListSort.Title -> sortedBy { it.title.lowercase() }
    ListSort.Source -> sortedWith(
        compareBy<CustomListInfo> { it.source.lowercase() }
            .thenBy { it.title.lowercase() }
    )
}

private fun CustomList.insertionOrder() = list.withIndex().associate { it.value.uniqueId to it.index }

private fun CustomList.visible(searchQuery: String, filtered: List<String>) = list
    .filter { it.title.contains(searchQuery, ignoreCase = true) }
    .filter { filtered.contains(it.source) }

sealed class OtakuListState {
    data class ByTitle(val items: List<CustomListInfo>) : OtakuListState() {
        constructor(
            customList: CustomList,
            searchQuery: String,
            filtered: List<String>,
            sort: ListSort = ListSort.RecentlyAdded,
        ) : this(
            customList
                .visible(searchQuery, filtered)
                .sortedForList(sort, customList.insertionOrder())
        )
    }

    data class BySource(
        val items: List<Map.Entry<String, List<CustomListInfo>>>,
    ) : OtakuListState() {
        constructor(
            customList: CustomList,
            searchQuery: String,
            filtered: List<String>,
            sort: ListSort = ListSort.RecentlyAdded,
        ) : this(
            customList
                .visible(searchQuery, filtered)
                .groupBy { it.source }
                .mapValues { (_, sourceItems) ->
                    sourceItems.sortedForList(sort, customList.insertionOrder())
                }
                .entries
                .toList()
                .sortedByDescending { it.value.size }
        )
    }

    data object Empty : OtakuListState()
}
