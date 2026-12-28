package com.programmersbox.kmpuiviews.presentation.settings

import com.programmersbox.kmpuiviews.PlatformFeatures
import com.programmersbox.kmpuiviews.platformFeatures
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.customSharedElement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSearchBarState
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import com.programmersbox.datastore.ChapterLanguageMode
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.appVersion
import com.programmersbox.kmpuiviews.currentAppVersion
import com.programmersbox.kmpuiviews.domain.AppUpdate
import com.programmersbox.kmpuiviews.domain.AppUpdateRepository
import com.programmersbox.kmpuiviews.selfUpdateSupported
import com.programmersbox.kmpuiviews.presentation.components.ai.rememberReducedMotion
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.kmpuiviews.domain.TranslationLanguages
import com.programmersbox.kmpuiviews.painterLogo
import com.programmersbox.kmpuiviews.platform
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.OtakuScaffold
import com.programmersbox.kmpuiviews.presentation.components.settings.CategoryGroupListItem
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.presentation.settings.search.SettingsScreenDisplayNames
import com.programmersbox.kmpuiviews.presentation.settings.search.SettingsSearchViewModel
import com.programmersbox.kmpuiviews.translation.TranslationHubOptions
import com.programmersbox.kmpuiviews.utils.ComposeSettingsDsl
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.composables.modifiers.staggerIn
import com.programmersbox.kmpuiviews.versionCode
import com.programmersbox.supabaseintegration.ui.SyncIconComposable
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.currentVersion
import otakuworld.kmpuiviews.generated.resources.goBack
import otakuworld.kmpuiviews.generated.resources.search
import otakuworld.kmpuiviews.generated.resources.settings
import otakuworld.kmpuiviews.generated.resources.settings_update_card_detail
import otakuworld.kmpuiviews.generated.resources.settings_update_card_title
import com.programmersbox.kmpuiviews.presentation.components.settings.settingsTitleKey

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingScreen(
    composeSettingsDsl: ComposeSettingsDsl,
    navigationActions: NavigationActions = LocalNavActions.current,
    accountSettings: @Composable () -> Unit = {},
    quickActionsBolt: @Composable () -> Unit = {},
    features: PlatformFeatures = platformFeatures,
) {
    val viewModelStoreOwner = rememberViewModelStoreOwner()
    val viewModel = koinViewModel<SettingsSearchViewModel>(
        viewModelStoreOwner = viewModelStoreOwner
    )
    val searchBarState = rememberSearchBarState()
    val scope = rememberCoroutineScope()

    val appVersion = appVersion()

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    val inputField: @Composable () -> Unit = {
        SearchBarDefaults.InputField(
            searchBarState = searchBarState,
            textFieldState = viewModel.textFieldState,
            onSearch = {},
            placeholder = { Text(stringResource(Res.string.settings)) },
            leadingIcon = {
                IconButton(onClick = { scope.launch { searchBarState.animateToCollapsed() } }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.goBack))
                }
            },
        )
    }

    Box {
        OtakuScaffold(
            topBar = {
                LargeTopAppBar(
                    title = { Text(stringResource(Res.string.settings)) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { searchBarState.animateToExpanded() } }) {
                            Icon(Icons.Default.Search, stringResource(Res.string.search))
                        }
                    },
                    actions = {
                        quickActionsBolt()
                        if (features.cloudSync) SyncIconComposable(modifier = Modifier.padding(horizontal = 16.dp))
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        ) { p ->
            Column(
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(p)
            ) {
                // Cascade the groups in on the first open; not again when coming back from a sub-screen
                val played = rememberSaveable { mutableStateOf(false) }

                // Update available (Android only)
                if (selfUpdateSupported()) {
                    val appUpdateRepository: AppUpdateRepository = koinInject()
                    val promptedUpdate by appUpdateRepository.promptedUpdate.collectAsStateWithLifecycle(null)
                    promptedUpdate?.let { update ->
                        val reducedMotion = rememberReducedMotion()
                        AnimatedVisibility(
                            visibleState = remember { MutableTransitionState(false).apply { targetState = true } },
                            enter = if (reducedMotion) EnterTransition.None else fadeIn() + expandVertically(),
                        ) {
                            val onCard = MaterialTheme.colorScheme.onPrimaryContainer
                            val cardColors = ListItemDefaults.colors(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = onCard,
                                leadingContentColor = onCard,
                                trailingContentColor = onCard,
                                supportingContentColor = onCard,
                            )
                            CategoryGroupListItem {
                                segmentedListItem(
                                    content = { Text(stringResource(Res.string.settings_update_card_title)) },
                                    supportingContent = {
                                        Text(
                                            stringResource(
                                                Res.string.settings_update_card_detail,
                                                AppUpdate.displayVersion(currentAppVersion()),
                                                update.updateRealVersion.orEmpty(),
                                            )
                                        )
                                    },
                                    leadingContent = { Icon(Icons.Default.SystemUpdate, null) },
                                    trailingContent = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null) },
                                    colors = cardColors,
                                    onClick = { navigationActions.appUpdate() },
                                )
                            }
                        }
                    }
                }

                // Quick Actions
                CategoryGroupListItem(Modifier.staggerIn(0, played)) {
                    if (features.qrScanning) {
                        segmentedListItem(
                            content = { Text("Scan QR Code") },
                            leadingContent = { Icon(Icons.Default.QrCodeScanner, null) },
                            onClick = navigationActions::scanQrCode,
                        )
                    }
                    segmentedListItem(
                        content = { Text("Favorites") },
                        leadingContent = { Icon(Icons.Default.Star, null) },
                        onClick = navigationActions::favorites,
                    )
                    segmentedListItem(
                        content = { Text("Saved Notifications") },
                        leadingContent = { Icon(Icons.Default.Notifications, null) },
                        onClick = navigationActions::notifications,
                    )
                    segmentedListItem(
                        content = { Text("Global Search") },
                        leadingContent = { Icon(Icons.Default.Search, null) },
                        onClick = { navigationActions.globalSearch() },
                    )
                    apply(composeSettingsDsl.quickActionsSettings)
                }

                // App-level viewSettings injection
                CategoryGroupListItem(Modifier.staggerIn(1, played)) {
                    apply(composeSettingsDsl.viewSettings)
                }

                // Main setting categories
                CategoryGroupListItem(Modifier.staggerIn(2, played)) {
                    segmentedListItem(
                        content = {
                            Text(
                                "Library",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Library, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Star, null) },
                        onClick = navigationActions::library,
                    )
                    segmentedListItem(
                        content = {
                            Text(
                                "Discover",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Discover, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Widgets, null) },
                        onClick = navigationActions::discover,
                    )
                    segmentedListItem(
                        content = {
                            Text(
                                "Sources & Extensions",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Sources, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Source, null) },
                        onClick = navigationActions::sources,
                    )
                    // The page only holds these two
                    if (features.cloudSync || features.aiModels) {
                        segmentedListItem(
                            content = {
                                Text(
                                    "Integrations",
                                    modifier = Modifier.customSharedElement(
                                        settingsTitleKey(Screen.Settings.Integrations, LocalWindowSizeClass.current.widthSizeClass)
                                    ),
                                )
                            },
                            leadingContent = { Icon(Icons.Default.DataObject, null) },
                            onClick = navigationActions::integrations,
                        )
                    }
                    if (features.translation) {
                        segmentedListItem(
                            content = { Text("Translation") },
                            leadingContent = { Icon(Icons.Default.Translate, null) },
                            supportingContent = {
                                val handling: NewSettingsHandling = koinInject()
                                val targetCode by handling.translationTargetLanguage.rememberPreference()
                                val mode by handling.chapterLanguageMode.rememberPreference()
                                val options = getKoin().getOrNull<TranslationHubOptions>() ?: TranslationHubOptions()
                                val target = TranslationLanguages.byCode(targetCode)?.englishName ?: "English"
                                Text(
                                    "Translate to $target" + when {
                                        !options.chapterLanguageMode -> ""
                                        mode == ChapterLanguageMode.AskEveryTime -> " · Ask every time"
                                        else -> " · Hold to pick"
                                    }
                                )
                            },
                            onClick = navigationActions::translationSettings,
                        )
                    }
                    segmentedListItem(
                        content = {
                            Text(
                                "Appearance",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Appearance, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Palette, null) },
                        onClick = navigationActions::appearance,
                    )
                    segmentedListItem(
                        content = {
                            Text(
                                "Behavior",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Behavior, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Settings, null) },
                        onClick = navigationActions::behaviorSettings,
                    )
                    segmentedListItem(
                        content = {
                            Text(
                                "Data Management",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.Data, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Storage, null) },
                        onClick = navigationActions::dataManagement,
                    )
                    segmentedListItem(
                        content = {
                            Text(
                                "About",
                                modifier = Modifier.customSharedElement(
                                    settingsTitleKey(Screen.Settings.About, LocalWindowSizeClass.current.widthSizeClass)
                                ),
                            )
                        },
                        leadingContent = { Icon(Icons.Default.Info, null) },
                        onClick = navigationActions::aboutSettings,
                    )

                    segmentedListItem(
                        leadingContent = {
                            Image(
                                painterLogo(),
                                null,
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                            )
                        },
                        overlineContent = { Text(platform()) },
                        content = { Text(stringResource(Res.string.currentVersion, appVersion)) },
                        supportingContent = { Text("Version code: ${versionCode()}") },
                        onClick = { navigationActions.navigate(Screen.Settings.AppInfo) },
                    )
                }

                accountSettings()
            }
        }

        ExpandedFullScreenSearchBar(
            state = searchBarState,
            inputField = inputField,
        ) {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(viewModel.searchResults) { item ->
                    val crumb = SettingsScreenDisplayNames.breadcrumbText(item.breadcrumb)
                    ListItem(
                        content = { Text(item.displayName) },
                        supportingContent = { Text(crumb) },
                        leadingContent = { Icon(Icons.Default.Search, null) },
                        onClick = {
                            scope.launch { searchBarState.animateToCollapsed() }
                            navigationActions.navigate(item.targetScreen)
                        },
                        modifier = Modifier.animateItem().fillMaxWidth()
                    )
                }
            }
        }
    }
}
