package com.programmersbox.kmpuiviews.tabs

import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import com.programmersbox.kmpuiviews.InitialSetup
import com.programmersbox.kmpuiviews.KmpGenericInfo
import com.programmersbox.kmpuiviews.notifier.InAppBannerHost
import com.programmersbox.kmpuiviews.presentation.AiNoticeEffect
import com.programmersbox.kmpuiviews.presentation.quickactions.QuickActionsOverlay
import com.programmersbox.kmpuiviews.utils.LocalNavHostPadding
import com.programmersbox.kmpuiviews.utils.LocalWindowSizeClass
import com.programmersbox.kmpuiviews.utils.composables.sharedelements.LocalSharedElementScope
import com.programmersbox.supabaseintegration.sync.SyncManager
import org.koin.compose.koinInject

/**
 * What `HomeNav` ran once, for the desktop tab shell: setup and sync. Composed at application scope, outside every
 * window, so it runs once per app however many windows are open. The app's dialogs need a window; see
 * [DesktopWindowEffects].
 */
@Composable
fun DesktopAppOnce() {
    InitialSetup()

    val supabaseSync = koinInject<SyncManager>()
    LaunchedEffect(Unit) { supabaseSync.start() }
}

/**
 * One window's share of what `HomeNav` provided: the window-size and shared-element locals, and, in the window that
 * [hostsOverlays] (the focused one), the quick-actions overlay and in-app banners, so they show once, where the user
 * is. The app's dialogs live in the window that [hostsDialogs] instead ([dialogHostWindow]): it changes only when that
 * window closes, so a focus change never tears down a dialog mid-load.
 *
 * The app theme comes from the window (`OtakuDecoratedWindow`). AMOLED and blur only styled
 * `HomeNav`'s bottom bar, which desktop never showed.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DesktopWindowEffects(
    windowSize: WindowSizeClass,
    hostsOverlays: Boolean,
    hostsDialogs: Boolean,
    genericInfo: KmpGenericInfo = koinInject(),
    content: @Composable SharedTransitionScope.() -> Unit,
) {
    CompositionLocalProvider(LocalWindowSizeClass provides windowSize) {
        SharedTransitionLayout {
            CompositionLocalProvider(LocalSharedElementScope provides this) {
                Box(Modifier.fillMaxSize()) {
                    content()

                    if (hostsOverlays) {
                        CompositionLocalProvider(LocalNavHostPadding provides PaddingValues()) {
                            QuickActionsOverlay()
                        }

                        InAppBannerHost()
                        AiNoticeEffect()
                    }

                    // The app's dialogs (AnimeWorld's episode loading), in one window only.
                    if (hostsDialogs) genericInfo.DialogSetups()
                }
            }
        }
    }
}
