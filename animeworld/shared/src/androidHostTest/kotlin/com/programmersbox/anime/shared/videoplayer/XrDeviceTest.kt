package com.programmersbox.anime.shared.videoplayer

import android.app.Application
import android.content.Context
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class XrDeviceTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test
    fun aPhoneIsNotAnXrDevice() {
        assertFalse(context.isXrDevice())
    }

    @Test
    fun aDeviceWithTheSpatialFeatureIsAnXrDevice() {
        shadowOf(context.packageManager).setSystemFeature("android.software.xr.api.spatial", true)

        assertTrue(context.isXrDevice())
    }
}
