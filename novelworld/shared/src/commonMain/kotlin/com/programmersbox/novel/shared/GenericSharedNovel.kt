package com.programmersbox.novel.shared

import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.favoritesdatabase.DbModel
import com.programmersbox.kmpmodels.KmpChapterModel
import com.programmersbox.kmpmodels.KmpInfoModel
import com.programmersbox.kmpmodels.KmpItemModel
import com.programmersbox.kmpuiviews.ChapterTranslationUiState
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.painterLogo
import com.programmersbox.kmpuiviews.presentation.ProfileTags
import com.programmersbox.kmpuiviews.presentation.components.M3CoverCard
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroup
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.sharedItemKey
import com.programmersbox.kmpuiviews.presentation.components.placeholder.M3PlaceHolderCoverCard
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.general.blur.BlurGroupHeader
import com.programmersbox.kmpuiviews.utils.ComponentState
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.adaptiveGridCell
import com.programmersbox.kmpuiviews.utils.GenreCard
import com.programmersbox.kmpuiviews.utils.OnboardingAppConfig
import com.programmersbox.novel.shared.onboarding.readingComfortStep
import com.programmersbox.novel.shared.reader.NovelReadView
import com.programmersbox.novel.shared.reader.ReadViewModel
import com.programmersbox.novel.shared.translate.NovelTitlePrefs
import com.programmersbox.novel.shared.translate.NovelTranslationAvailability
import com.programmersbox.novel.shared.translate.NovelTranslationStore
import com.programmersbox.novel.shared.translate.titleTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.component.KoinComponent
import org.koin.core.parameter.parametersOf
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.text_size_header

abstract class GenericSharedNovel(
    private val chapterHolder: ChapterHolder,
) : KmpGenericInfo, KoinComponent {

    override val sourceType: String get() = "novel"

    /** False where there is no translator: iOS doesn't bind it, noFirebase Android has none. */
    private fun canTranslate(): Boolean = getKoin().getOrNull<NovelTranslationAvailability>()?.isAvailable == true

    /** Details only shows which chapters are saved translated; [supportsChapterTranslation] stays false. */
    override val showsChapterTranslationStatus: Flow<Boolean>
        get() = flow { emit(canTranslate()) }.flowOn(Dispatchers.IO)

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeChapterTranslationStates(
        chapters: List<KmpChapterModel>,
        mangaTitle: String,
    ): Flow<Map<String, ChapterTranslationUiState>> = flow {
        // The reader saves under the chapters' source url, not the title
        val itemUrl = chapters.firstOrNull()?.sourceUrl
        if (itemUrl == null || !canTranslate()) return@flow emit(emptyMap())
        val prefs = getKoin().get<NovelTitlePrefs>()
        val defaultTarget = getKoin().get<NewSettingsHandling>().translationTargetLanguage.asFlow()
        emitAll(
            getKoin().get<NovelTranslationStore>().completeTargets(itemUrl).flatMapLatest { complete ->
                if (complete.isEmpty()) flowOf(emptyMap())
                else combine(prefs.observe(itemUrl), defaultTarget) { title, default ->
                    val target = titleTarget(title?.target, default)
                    chapters
                        .filter { target in complete[it.url].orEmpty() }
                        .associate { it.url to ChapterTranslationUiState.Translated(target) }
                }
            }
        )
    }.distinctUntilChanged().flowOn(Dispatchers.IO)

    override fun composeCustomPreferences(): ComposeSettingsDsl.() -> Unit = {
        novelPreferences()
    }

    /** Onboarding config and step, the text size setting, and tips; desktop adds these on top of its own preferences. */
    protected fun ComposeSettingsDsl.novelPreferences() {
        onboardingConfig = OnboardingAppConfig(
            genres = listOf(
                GenreCard("Fantasy", Icons.Default.AutoStories, 160f),
                GenreCard("Romance", Icons.Default.Favorite, 340f),
                GenreCard("Mystery", Icons.Default.Search, 260f),
                GenreCard("Isekai", Icons.Default.Public, 200f),
                GenreCard("Adventure", Icons.Default.Explore, 30f),
            ),
            startLabel = "Start reading",
            updateNoun = "chapter",
            appStepTab = "Reader",
        )
        onboardingSettings {
            readingComfortStep(novelTextSize)
        }
        generalSettings {
            BlurGroupHeader(stringResource(Res.string.text_size_header))
            CategoryGroup {
                item { NovelTextSizeSetting() }
            }
        }
        tips(novelTips)
    }

    override suspend fun chapterOnClick(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
        seedColor: Int?,
    ) {
        chapterHolder.chapterModel = model
        chapterHolder.chapters = allChapters
        ReadViewModel.navigateToNovelReader(
            navController,
            infoModel.title,
            model.url,
            model.sourceUrl,
            seedColor = seedColor
        )
    }

    override fun downloadChapter(
        model: KmpChapterModel,
        allChapters: List<KmpChapterModel>,
        infoModel: KmpInfoModel,
        navController: NavigationActions,
    ) {
    }

    @Composable
    override fun ComposeShimmerItem() {
        LazyVerticalGrid(
            columns = adaptiveGridCell(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) { items(10) { M3PlaceHolderCoverCard(placeHolder = painterLogo()) } }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    override fun ItemListView(
        list: List<KmpItemModel>,
        favorites: List<DbModel>,
        listState: LazyGridState,
        onLongPress: (KmpItemModel, ComponentState) -> Unit,
        modifier: Modifier,
        paddingValues: PaddingValues,
        onClick: (KmpItemModel) -> Unit,
    ) {

        LazyVerticalGrid(
            columns = adaptiveGridCell(),
            state = listState,
            contentPadding = paddingValues,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = modifier.fillMaxSize(),
        ) {
            itemsIndexed(
                list,
                key = { i, it -> "${it.url}$i" },
                contentType = { _, _ -> "item" }
            ) { _, it ->
                M3CoverCard(
                    onLongPress = { c -> onLongPress(it, c) },
                    imageUrl = it.imageUrl,
                    name = it.title,
                    sharedItemKey = it.sharedItemKey(),
                    headers = it.extras,
                    //placeHolder = { painterLogo() },
                    placeHolder = { rememberVectorPainter(Icons.Default.BrokenImage) },
                    favoriteIcon = {
                        if (favorites.any { f -> f.url == it.url }) {
                            Icon(
                                Icons.Default.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.align(Alignment.TopStart)
                            )
                            Icon(
                                Icons.Default.FavoriteBorder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.align(Alignment.TopStart)
                            )
                        }
                    },
                    modifier = Modifier.animateItem().testTag(ProfileTags.ItemCard)
                ) { onClick(it) }
            }
        }
    }

    @OptIn(ExperimentalAnimationApi::class, ExperimentalComposeUiApi::class, ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
    context(navGraph: EntryProviderScope<NavKey>)
    override fun globalNav3Setup() {
        navGraph.entry<ReadViewModel.NovelReader> {
            NovelReadView(
                viewModel = koinViewModel { parametersOf(it) }
            )
        }
    }
}
