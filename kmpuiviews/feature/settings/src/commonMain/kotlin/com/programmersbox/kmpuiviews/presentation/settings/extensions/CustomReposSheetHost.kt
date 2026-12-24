package com.programmersbox.kmpuiviews.presentation.settings.extensions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboard
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.programmersbox.datastore.NewSettingsHandling
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.repository.SourceInfoRepository
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import otakuworld.kmpuiviews.generated.resources.Res
import otakuworld.kmpuiviews.generated.resources.banner_link_copied

/**
 * The custom repos sheet with everything it needs. Compose it only while the sheet is shown: a new
 * [ExtensionListViewModel] starts loading the remote catalogs. The ViewModel is scoped to the surrounding screen, so it
 * stays after the sheet closes and is used again the next time.
 */
@Composable
fun CustomReposSheetHost(
    onDismissRequest: () -> Unit,
    viewModel: ExtensionListViewModel = koinViewModel(),
) {
    val settingsHandling = koinInject<NewSettingsHandling>()
    val notifier = koinInject<InAppNotifier>()
    val sourceInfoRepository = koinInject<SourceInfoRepository>()
    val navController = LocalNavActions.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    CustomReposSheet(
        urls = settingsHandling.customUrls.collectAsStateWithLifecycle(initialValue = emptyList()).value,
        statuses = viewModel.customRepos.statuses,
        catalogNames = viewModel.customCatalogs.map { it.name },
        installedPackages = viewModel.installedPackages,
        onAdd = viewModel::addCustomUrl,
        onRemove = viewModel::removeCustomUrl,
        onRecheck = viewModel.customRepos::recheck,
        onRecheckAll = viewModel.customRepos::recheckAll,
        onBrowse = {
            onDismissRequest()
            navController.navigate(Screen.ExtensionListScreen.Catalog(it))
        },
        onCopy = {
            scope.launch {
                sourceInfoRepository.copyUrl(clipboard, it)
                notifier.success(getString(Res.string.banner_link_copied))
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
