package com.programmersbox.manga.shared.translate

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.isRunning
import com.programmersbox.kmpuiviews.presentation.components.settings.SectionLabel
import com.programmersbox.kmpuiviews.presentation.components.settings.groupShape
import com.programmersbox.manga.pagetranslate.cache.PageCache
import com.programmersbox.manga.pagetranslate.models.ModelDownload
import com.programmersbox.manga.pagetranslate.models.ModelGroup
import com.programmersbox.manga.pagetranslate.models.ModelStore
import com.programmersbox.manga.pagetranslate.stage.StageFactory
import com.programmersbox.manga.shared.reader.translate.Lemon
import com.programmersbox.manga.shared.reader.translate.OnLemon
import com.programmersbox.manga.shared.reader.translate.fileSize
import com.programmersbox.manga.shared.reader.translate.throttled
import com.programmersbox.manga.shared.translate.readers.UserReadersState
import com.programmersbox.manga.shared.translate.readers.UserReadersViewModel
import com.programmersbox.manga.shared.translate.readers.yourReadersSection
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.programmersbox.kmpuiviews.translation.TranslationHubLink
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel

/** One model row: [progress] 0..1 while it downloads, else null. */
data class GroupRow(
    val group: ModelGroup,
    val bytes: Long,
    val licences: List<String>,
    val installed: Boolean,
    val progress: Float?,
)

data class PageTranslationSettingsState(
    val groups: List<GroupRow> = emptyList(),
    val cacheBytes: Long = 0,
    val confirmingClear: Boolean = false,
    val chapterRunning: Boolean = false,
)

/**
 * Settings › Translation models › Page translation: the page models (Download / Delete) and the
 * translated-pages cache (Clear). Delete is refused while a chapter is queued or translating;
 * Clear empties the app's page cache only (pages used in the last few minutes stay), never a
 * chapter's own store.
 */
class PageTranslationSettingsViewModel(
    private val models: ModelStore,
    private val stages: StageFactory,
    private val cache: PageCache,
    queue: ChapterTranslateQueue?,
    private val notifier: InAppNotifier? = null,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {

    private val _state = MutableStateFlow(PageTranslationSettingsState())

    /** Groups being deleted, so a second tap doesn't delete (and announce) again. */
    private val deleting = mutableSetOf<String>()
    val state: StateFlow<PageTranslationSettingsState> = _state.asStateFlow()

    init {
        refresh()
        if (queue != null) viewModelScope.launch {
            chaptersRunning(queue).collect { running -> _state.update { it.copy(chapterRunning = running) } }
        }
    }

    /** Reads which models are installed and the cache size again (the page opened). */
    fun refresh() {
        viewModelScope.launch {
            val (rows, bytes) = withContext(io) {
                models.groups().map { GroupRow(it, it.bytes, it.licences, models.installed(it), null) } to cache.sizeBytes()
            }
            _state.update { s ->
                val downloading = s.groups.associate { it.group.id to it.progress }
                s.copy(groups = rows.map { it.copy(progress = downloading[it.group.id]) }, cacheBytes = bytes)
            }
        }
    }

    fun download(group: ModelGroup) {
        if (row(group)?.progress != null) return
        setRow(group) { it.copy(progress = 0f) }
        viewModelScope.launch {
            try {
                val fractions = mutableMapOf<String, Float>()
                models.download(group).throttled().flowOn(io).collect { event ->
                    when (event) {
                        is ModelDownload.Progress -> {
                            fractions[event.file] = event.fraction
                            setRow(group) { it.copy(progress = groupFraction(group, fractions)) }
                        }

                        is ModelDownload.Failed -> notifier?.error("Couldn't download ${group.label}", event.message)
                        ModelDownload.Done -> Unit
                    }
                }
                val installed = withContext(io) { models.installed(group) }
                setRow(group) { it.copy(installed = installed) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notifier?.error("Couldn't download ${group.label}", e.message ?: e::class.simpleName.orEmpty())
            } finally {
                setRow(group) { it.copy(progress = null) }
            }
        }
    }

    /** No confirm step; refused while a chapter is translating or the model downloads. */
    fun delete(group: ModelGroup) {
        val row = row(group) ?: return
        if (_state.value.chapterRunning || row.progress != null || !row.installed || !deleting.add(group.id)) return
        viewModelScope.launch {
            try {
                withContext(io) {
                    // Waits for any page still running on these models; none opens them again until they're gone.
                    stages.release(group.files) { models.delete(group) }
                }
                setRow(group) { it.copy(installed = false) }
                notifier?.info("${group.label} deleted")
            } finally {
                deleting.remove(group.id)
            }
        }
    }

    fun askClear() = _state.update { if (it.cacheBytes > 0) it.copy(confirmingClear = true) else it }

    fun cancelClear() = _state.update { it.copy(confirmingClear = false) }

    fun confirmClear() {
        _state.update { it.copy(confirmingClear = false) }
        viewModelScope.launch {
            val (before, left) = withContext(io) {
                val before = cache.sizeBytes()
                cache.clearUnused()
                before to cache.sizeBytes()
            }
            _state.update { it.copy(cacheBytes = left) }
            notifier?.info("Cleared ${cacheMb(before - left)} MB · translated chapters stay")
        }
    }

    private fun row(group: ModelGroup) = _state.value.groups.firstOrNull { it.group.id == group.id }

    private fun setRow(group: ModelGroup, change: (GroupRow) -> GroupRow) =
        _state.update { s -> s.copy(groups = s.groups.map { if (it.group.id == group.id) change(it) else it }) }
}

/** How much of [group] is downloaded, weighted by file size; [fractions] by file name. */
internal fun groupFraction(group: ModelGroup, fractions: Map<String, Float>): Float =
    (group.files.sumOf { (fractions[it.name] ?: 0f).toDouble() * it.bytes } / group.bytes).toFloat()

/** True while a chapter is queued or translating: the "In use" signal that blocks deleting models and readers. */
internal fun chaptersRunning(queue: ChapterTranslateQueue?): Flow<Boolean> =
    queue?.observe()?.map { rows -> rows.any { it.state.isRunning } }?.distinctUntilChanged() ?: flowOf(false)

/** Whole MB as the cap counts them (MiB), rounded. */
internal fun cacheMb(bytes: Long): Long = (bytes + (1L shl 19)) shr 20

private val CapMb = cacheMb(PageCache.CAP_BYTES)

/**
 * The page translation section: page models, Your readers, then the translated-pages cache, in one
 * list padded by [contentPadding]. [table] is the desktop layout (Model / Size / Licence columns,
 * and adding a reader in one dialog instead of the phone's sheet and pages).
 */
class PageTranslationSettingsSection(val table: Boolean) {
    @Composable
    fun Content(contentPadding: PaddingValues, readers: UserReadersState, readersVm: UserReadersViewModel) {
        val vm = koinViewModel<PageTranslationSettingsViewModel>()
        // The VM outlives the page (scoped to the screen), so read the disk again each time it shows.
        LaunchedEffect(Unit) { vm.refresh() }
        val state by vm.state.collectAsStateWithLifecycle()
        LazyColumn(contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
            item("pageModels") {
                PageTranslationSettings(
                    state = state,
                    table = table,
                    onDownload = vm::download,
                    onDelete = vm::delete,
                    onAskClear = vm::askClear,
                    onCancelClear = vm::cancelClear,
                    onConfirmClear = vm::confirmClear,
                    showCache = false,
                    modifier = Modifier.animateItem(),
                )
            }
            yourReadersSection(readers, readersVm)
            item("pageCache") {
                CacheCard(state, vm::askClear, vm::cancelClear, vm::confirmClear, Modifier.animateItem().padding(top = 20.dp))
            }
        }
    }
}

/** Binds the section and its view model; both apps call it next to [chapterTranslateRequests]. */
fun Module.pageTranslationSettings(table: Boolean) {
    viewModel { PageTranslationSettingsViewModel(get(), get(), get(), getOrNull(), getOrNull()) }
    viewModel { UserReadersViewModel(get(), get(), chaptersRunning(getOrNull()), getOrNull()) }
    single { PageTranslationSettingsSection(table) }
    single {
        TranslationHubOptions(
            chapterLanguageMode = true,
            links = listOf(
                TranslationHubLink(
                    "Manga page translation",
                    "Text finder, readers, cleaner, translated pages",
                    MangaPageTranslationRoute,
                )
            ),
        )
    }
}

internal const val CLEAR_PAGES_TAG = "clearTranslatedPages"
internal const val CONFIRM_CLEAR_TAG = "confirmClearTranslatedPages"
internal const val MODEL_ACTION_TAG = "modelAction:"

/** Lemon reads on dark surfaces only; light ones get the darker amber, as the Details ring. */
@Composable
private fun markColor(): Color = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Lemon else Color(0xFF8A6A00)

@Composable
internal fun PageTranslationSettings(
    state: PageTranslationSettingsState,
    table: Boolean,
    onDownload: (ModelGroup) -> Unit,
    onDelete: (ModelGroup) -> Unit,
    onAskClear: () -> Unit,
    onCancelClear: () -> Unit,
    onConfirmClear: () -> Unit,
    modifier: Modifier = Modifier,
    showCache: Boolean = true,
) {
    Column(modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        ) {
            Icon(Icons.Default.Translate, contentDescription = null, tint = markColor(), modifier = Modifier.width(18.dp))
            SectionLabel("Page translation")
        }
        if (table) TableHeader()
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            state.groups.forEachIndexed { i, row ->
                Surface(
                    shape = groupShape(i, state.groups.size),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .heightIn(min = 58.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (table) {
                            Column(Modifier.weight(1.4f)) {
                                RowTitle(row.group.label)
                                Muted(usedFor(row.group))
                            }
                            Muted(fileSize(row.bytes), Modifier.width(70.dp))
                            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                row.licences.forEach { Licence(it) }
                            }
                        } else {
                            Column(Modifier.weight(1f)) {
                                RowTitle(row.group.label)
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Muted("${fileSize(row.bytes)} ·")
                                    row.licences.forEach { Licence(it) }
                                }
                            }
                        }
                        ModelAction(row, state.chapterRunning, onDownload, onDelete, Modifier.width(if (table) 150.dp else 120.dp))
                    }
                }
            }
        }
        if (state.chapterRunning && state.groups.any { it.installed }) {
            Text(
                "A chapter is translating, so models can't be deleted right now.",
                style = MaterialTheme.typography.bodySmall,
                color = markColor(),
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
            )
        }
        if (showCache) CacheCard(state, onAskClear, onCancelClear, onConfirmClear, Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun TableHeader() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 4.dp),
    ) {
        val header: @Composable (String, Modifier) -> Unit = { text, m ->
            Text(
                text.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = m,
            )
        }
        header("Model", Modifier.weight(1.4f))
        header("Size", Modifier.width(70.dp))
        header("Licence", Modifier.weight(1f))
        header("", Modifier.width(150.dp))
    }
}

/** What the desktop table says each model is for. */
private fun usedFor(group: ModelGroup): String = when (group.id) {
    "japaneseReader" -> "Used for Japanese"
    "paddleReader" -> "Used for Chinese, English and 46 Latin-script languages"
    else -> "Used for every language"
}

@Composable
private fun RowTitle(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

@Composable
private fun Licence(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color.Transparent,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Text(text, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(horizontal = 5.dp))
    }
}

private enum class ActionKind { Downloading, Download, Delete }

@Composable
private fun ModelAction(
    row: GroupRow,
    chapterRunning: Boolean,
    onDownload: (ModelGroup) -> Unit,
    onDelete: (ModelGroup) -> Unit,
    modifier: Modifier,
) {
    val kind = when {
        row.progress != null -> ActionKind.Downloading
        !row.installed -> ActionKind.Download
        else -> ActionKind.Delete
    }
    AnimatedContent(
        targetState = kind,
        transitionSpec = { (fadeIn() + scaleIn(initialScale = 0.9f)) togetherWith fadeOut() },
        contentAlignment = Alignment.CenterEnd,
        label = "modelAction",
        modifier = modifier,
    ) { k ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            modifier = Modifier.fillMaxWidth(),
        ) {
            when (k) {
                ActionKind.Downloading -> {
                    val fraction = row.progress ?: 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        color = Lemon,
                        modifier = Modifier.width(84.dp),
                    )
                    Text(
                        "${(fraction * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ActionKind.Download -> Button(
                    onClick = { onDownload(row.group) },
                    colors = ButtonDefaults.buttonColors(containerColor = Lemon, contentColor = OnLemon),
                    modifier = Modifier.testTag(MODEL_ACTION_TAG + row.group.id),
                ) { Text("Download") }

                ActionKind.Delete -> {
                    if (chapterRunning) {
                        Text("In use", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = markColor())
                    }
                    OutlinedButton(
                        onClick = { onDelete(row.group) },
                        enabled = !chapterRunning,
                        modifier = Modifier.testTag(MODEL_ACTION_TAG + row.group.id),
                    ) { Text("Delete") }
                }
            }
        }
    }
}

@Composable
private fun CacheCard(
    state: PageTranslationSettingsState,
    onAskClear: () -> Unit,
    onCancelClear: () -> Unit,
    onConfirmClear: () -> Unit,
    modifier: Modifier,
) {
    // Counts down after a clear (to what stays); growth shows at once.
    val shown = remember { Animatable(state.cacheBytes.toFloat()) }
    LaunchedEffect(state.cacheBytes) {
        val target = state.cacheBytes.toFloat()
        if (target < shown.value) shown.animateTo(target, tween(800, easing = EaseOutCubic)) else shown.snapTo(target)
    }
    val shownBytes = shown.value.toLong()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("Translated pages", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("${cacheMb(shownBytes)} MB", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            LinearProgressIndicator(
                progress = { (shownBytes.toFloat() / PageCache.CAP_BYTES).coerceIn(0f, 1f) },
                color = Lemon,
                drawStopIndicator = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            )
            Muted("Up to $CapMb MB. Oldest pages go first.")
            Text(
                "Pages you translated while reading. Translated chapters stay with their downloads.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
            AnimatedContent(state.confirmingClear, label = "clearConfirm") { confirming ->
                if (confirming) {
                    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.errorContainer) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        ) {
                            Text(
                                "Clear ${cacheMb(state.cacheBytes)} MB?",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onCancelClear) { Text("Cancel") }
                            Button(
                                onClick = onConfirmClear,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                ),
                                modifier = Modifier.testTag(CONFIRM_CLEAR_TAG),
                            ) { Text("Clear") }
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = onAskClear,
                        enabled = state.cacheBytes > 0,
                        modifier = Modifier.testTag(CLEAR_PAGES_TAG),
                    ) { Text("Clear translated pages") }
                }
            }
        }
    }
}
