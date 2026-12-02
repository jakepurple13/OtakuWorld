package com.programmersbox.anime.shared.episodeload

import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

private const val PASS_THROUGH_FLAGS =
    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE

@Composable
internal actual fun PlainOverlayWindow(passThrough: Boolean) {
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.setDimAmount(0f)
        window?.setWindowAnimations(0)
        if (passThrough) window?.addFlags(PASS_THROUGH_FLAGS) else window?.clearFlags(PASS_THROUGH_FLAGS)
    }
}
