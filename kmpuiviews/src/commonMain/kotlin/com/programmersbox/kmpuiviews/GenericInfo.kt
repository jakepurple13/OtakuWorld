package com.programmersbox.kmpuiviews

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateUnit
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

@Stable
sealed interface ChapterDownloadUiState {
    @Stable
    data object None : ChapterDownloadUiState

    @Stable
    data object Queued : ChapterDownloadUiState

    @Stable
    data class Downloading(val fraction: Float) : ChapterDownloadUiState

    @Stable
    data object Downloaded : ChapterDownloadUiState
}

/** A chapter's whole-chapter translation, as the Details row shows it. */
@Stable
sealed interface ChapterTranslationUiState {
    @Stable
    data object None : ChapterTranslationUiState

    /** Waiting its turn; [downloading] while the chapter downloads first. */
    @Stable
    data class Queued(val downloading: Boolean = false) : ChapterTranslationUiState

    /** Stopped until Wi-Fi; [done] of [total] pages are kept. */
    @Stable
    data class WaitingForWifi(val done: Int = 0, val total: Int = 0) : ChapterTranslationUiState

    @Stable
    data class Translating(val done: Int, val total: Int) : ChapterTranslationUiState

    /** [target] is the language the chapter was translated into, e.g. "en-US". */
    @Stable
    data class Translated(val target: String) : ChapterTranslationUiState

    @Stable
    data class Failed(val message: String) : ChapterTranslationUiState
}

/** True while the chapter is queued, waiting or translating, so Cancel applies. */
val ChapterTranslationUiState.isRunning: Boolean
    get() = this is ChapterTranslationUiState.Queued ||
        this is ChapterTranslationUiState.WaitingForWifi ||
        this is ChapterTranslationUiState.Translating

interface KmpGenericInfo {
    val scrollBuffer: Int get() = 2
    val sourceType: String get() = ""

    val apkString: AppUpdate.AppUpdates.() -> String?

    suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        // ARGB cover color from Details for theming the reader/player; null keeps the app theme
        seedColor: Int? = null,
    )

    fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit = {}

    fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    )

    val supportsBatchDownload: Boolean get() = false

    val updateUnit: UpdateUnit get() = UpdateUnit.Chapters

    fun batchDownloadChapters(
        chapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
    ) {
    }

    fun deleteDownloadedChapter(
        model: KmpChapterModel,
        infoModel: KmpInfoModel,
    ) = Unit

    fun observeChapterDownloadStates(
        chapters: List<KmpChapterModel>,
        mangaTitle: String,
    ): Flow<Map<String, ChapterDownloadUiState>> = flowOf(emptyMap())

    /** True when this app can translate whole chapters from Details. */
    val supportsChapterTranslation: Flow<Boolean> get() = flowOf(false)

    /** Translation state per chapter url; chapters missing from the map have none. */
    fun observeChapterTranslationStates(
        chapters: List<KmpChapterModel>,
        mangaTitle: String,
    ): Flow<Map<String, ChapterTranslationUiState>> = flowOf(emptyMap())

    /** [chapters] in the order to run. Shows the prompt when needed; [pick] always shows it. */
    fun translateChapters(
        chapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        pick: Boolean = false,
    ) = Unit

    fun cancelChapterTranslation(chapter: KmpChapterModel) = Unit

    @Composable
    fun DetailActions(infoModel: KmpInfoModel, tint: Color) = Unit

    @Composable
    fun ComposeShimmerItem()

    @ExperimentalFoundationApi
    @Composable
    fun ItemListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    )

    @ExperimentalFoundationApi
    @Composable
    fun AllListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) = ItemListView(list, favorites, listState, onLongPress, modifier, paddingValues, onClick)

    @ExperimentalFoundationApi
    @Composable
    fun SearchListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) = ItemListView(list, favorites, listState, onLongPress, modifier, paddingValues, onClick)

    fun debugMenuItem(): List<@Composable LazyItemScope.() -> Unit> = emptyList()

    context(navGraph: EntryProviderScope<NavKey>)
    fun globalNav3Setup() {
    }

    context(navGraph: EntryProviderScope<NavKey>)
    fun settingsNav3Setup() {
    }

    @Composable
    fun DialogSetups() = Unit

    @Composable
    fun AccountSettings() = Unit

    @Composable
    fun ProfileIcon(): String
}

expect interface PlatformGenericInfo : KmpGenericInfo