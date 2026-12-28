package com.programmersbox.kmpuiviews.presentation.settings.qrcode

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import ca.gosyer.appdirs.AppDirs
import com.programmersbox.favoritesdatabase.ItemDao
import com.programmersbox.kmpmodels.SourceRepository
import com.programmersbox.kmpuiviews.presentation.Screen
import com.programmersbox.kmpuiviews.presentation.components.QrCodeInfo
import com.programmersbox.kmpuiviews.presentation.navactions.ExtraQrCode
import com.programmersbox.kmpuiviews.presentation.navactions.Navigation3Actions
import com.programmersbox.kmpuiviews.presentation.navactions.NavigationActions
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import com.programmersbox.kmpuiviews.utils.LocalNavActions
import com.programmersbox.kmpuiviews.utils.LocalSourcesRepository
import com.programmersbox.sharedcomponents.notify.DesktopNotifier
import com.programmersbox.sharedcomponents.qrcode.QrCamera
import com.programmersbox.sharedcomponents.qrcode.QrCodeRepository
import com.programmersbox.sharedcomponents.qrcode.QrCodeViewModel
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem
import org.koin.compose.KoinIsolatedContext
import org.koin.dsl.koinApplication
import org.koin.dsl.module
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

private const val INVALID = "Not an OtakuWorld QR code. Scan one from a Details share."

@OptIn(ExperimentalTestApi::class, InternalResourceApi::class)
class ScanQrCodeTest {

    private val navigation = Navigation3Actions().apply { scanQrCode() }
    private val opened = mutableListOf<String>()
    private lateinit var scan: (String) -> Unit

    private val tvCode = object : ExtraQrCode {
        override val hint = "Point at a TV"
        override fun accepts(text: String) = text.startsWith("tv://")
        override fun open(text: String, navController: NavigationActions) {
            // The scanner is closed first
            assertEquals<Any>(Screen.RecentScreen, navigation.backStack.last())
            opened += text
        }
    }

    private inline fun <reified T : Any> nothing() =
        Proxy.newProxyInstance(javaClass.classLoader, arrayOf(T::class.java)) { _, _, _ -> null } as T

    private fun ComposeUiTest.show(extra: ExtraQrCode?) {
        val koin = koinApplication {
            modules(module {
                single { nothing<ItemDao>() }
                single { JvmAppLogo(DrawableResource("drawable:test_logo", setOf(ResourceItem(emptySet(), "test_logo.xml", -1, -1)))) }
                single { QrCodeViewModel(QrCodeRepository(AppDirs { appName = "test" }, nothing<DesktopNotifier>())) }
                if (extra != null) single<ExtraQrCode> { extra }
            })
        }
        val camera: QrCamera = { onScan, _, _, overlay, modifier ->
            scan = onScan
            Box(modifier) { overlay(false) }
        }
        // The line of the viewfinder never stops moving
        mainClock.autoAdvance = false
        setContent {
            KoinIsolatedContext(koin) {
                CompositionLocalProvider(
                    LocalNavActions provides navigation,
                    LocalSourcesRepository provides SourceRepository(),
                ) {
                    MaterialTheme { ScanQrCode(camera) }
                }
            }
        }
        mainClock.advanceTimeBy(1_000)
    }

    private fun ComposeUiTest.scanned(text: String) {
        runOnUiThread { scan(text) }
        mainClock.advanceTimeBy(1_000)
    }

    @Test
    fun extra_codes_go_to_the_app() = runComposeUiTest {
        show(tvCode)
        onNodeWithText("Point at a TV").assertExists()
        scanned("tv://living-room")
        // The camera reads it again and again
        scanned("tv://living-room")
        assertEquals(listOf("tv://living-room"), opened)
        assertEquals<Any>(Screen.RecentScreen, navigation.backStack.last())
        onAllNodesWithText(INVALID).assertCountEquals(0)
    }

    @Test
    fun other_codes_are_read_as_before() = runComposeUiTest {
        show(tvCode)
        scanned("something else")
        onNodeWithText(INVALID).assertExists()
        scanned(Json.encodeToString(QrCodeInfo("Harbor", "https://harbor", "", "hoshi")))
        onNodeWithText("Harbor").assertExists()
        onNodeWithText("Code read").assertExists()
        // Not while a title is waiting
        scanned("tv://living-room")
        assertEquals(emptyList(), opened)
    }

    @Test
    fun without_an_extra_code_the_scanner_says_what_it_says_today() = runComposeUiTest {
        show(null)
        onNodeWithText("Point at a shared QR code").assertExists()
        scanned("tv://living-room")
        onNodeWithText(INVALID).assertExists()
        assertEquals<Any>(Screen.ScanQrCodeScreen, navigation.backStack.last())
        scanned(Json.encodeToString(QrCodeInfo("Harbor", "https://harbor", "", "hoshi")))
        onNodeWithText("Save for later").assertExists()
    }
}
