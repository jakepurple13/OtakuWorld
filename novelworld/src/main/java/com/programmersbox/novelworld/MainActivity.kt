package com.programmersbox.novelworld

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import com.programmersbox.kmpuiviews.xr.ProvideSpatialLayout
import com.programmersbox.uiviews.BaseMainActivity

class MainActivity : BaseMainActivity() {
    override val showExamples: Boolean = BuildConfig.SHOW_EXAMPLES
    override val skipOnboarding: Boolean = BuildConfig.SKIP_ONBOARDING

    override fun onCreate() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    @Composable
    override fun SpatialHost(content: @Composable () -> Unit) = ProvideSpatialLayout(content)
}