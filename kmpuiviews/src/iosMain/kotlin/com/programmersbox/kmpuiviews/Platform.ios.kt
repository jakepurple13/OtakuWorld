package com.programmersbox.kmpuiviews

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.UriHandler
import androidx.navigation.NavHostController
import com.mikepenz.aboutlibraries.Libs
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.utils.IosAppLogo
import io.github.vinceglb.filekit.PlatformFile
import io.kamel.core.ExperimentalKamelApi
import io.kamel.core.config.KamelConfig
import io.kamel.core.config.Core
import io.kamel.core.config.takeFrom
import io.kamel.image.config.animatedImageDecoder
import io.kamel.image.config.imageBitmapDecoder
import io.kamel.image.config.imageVectorDecoder
import io.kamel.image.config.svgDecoder
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.koinInject
import org.koin.core.module.Module
import org.koin.dsl.module
import platform.Foundation.NSBundle
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSURL
import platform.Foundation.currentLocale
import platform.UIKit.UIApplication
import platform.UIKit.UIDevice
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual fun platform() = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
actual fun createColorScheme(darkTheme: Boolean, isExpressive: Boolean): ColorScheme {
    return when {
        darkTheme -> darkColorScheme(
            primary = Color(0xff90CAF9),
            secondary = Color(0xff90CAF9)
        )

        isExpressive -> expressiveLightColorScheme()

        else -> lightColorScheme()
    }
}

actual class CustomUriHandler : UriHandler {
    /** Does nothing for text that isn't a URL, and for a scheme no installed app handles. */
    actual override fun openUri(uri: String) {
        val url = NSURL.URLWithString(uri) ?: return
        dispatch_async(dispatch_get_main_queue()) {
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
        }
    }
}

actual fun customUriHandler(navController: NavHostController): UriHandler = CustomUriHandler()

actual val databaseBuilder: Module = module {
    single { DatabaseBuilder() }
}

@OptIn(ExperimentalKamelApi::class)
@Composable
actual fun customKamelConfig(): KamelConfig {
    return remember {
        KamelConfig {
            // What KamelConfig.Default has. iOS can't use it: see kamel-image-default in the root build file.
            takeFrom(KamelConfig.Core)
            imageBitmapDecoder()
            imageVectorDecoder()
            svgDecoder()
            animatedImageDecoder()
        }
    }
}

actual class IconLoader {
    actual fun load(packageName: String): Any {
        return ""
    }
}

actual class DateTimeFormatHandler {
    /** "j" becomes the user's own hour format, which only holds an AM/PM marker ("a") on a 12-hour clock. */
    actual fun is24HourTime() =
        NSDateFormatter.dateFormatFromTemplate("j", options = 0u, locale = NSLocale.currentLocale)?.contains('a') != true

    @Composable
    actual fun is24Time(): Boolean = remember { is24HourTime() }
}

actual fun readPlatformFile(uri: String): PlatformFile = PlatformFile(uri)

@Composable
actual fun ReportDrawnWhen(predicate: () -> Boolean) {
    // No-op on iOS — TTFD tracking is Android-only
}

/*
fun provideBiometricAuthenticator(): BiometricAuthenticator {
    val osName = System.getProperty("os.name").toLowerCase()
    return when {
        osName.contains("windows") -> WindowsBiometricAuthenticator() // Assuming you'll create this
        osName.contains("mac os x") || osName.contains("darwin") -> MacOSBiometricAuthenticator()
        osName.contains("linux") -> LinuxBiometricAuthenticator() // Assuming you'll create this
        else -> object : BiometricAuthenticator {
            override val isBiometricAvailable: Boolean = false
            override suspend fun authenticate(reason: String): Boolean = false
        }
    }
}

 class MacOSBiometricAuthenticator {
    val isBiometricAvailable: Boolean
        get() {
            val context = LAContext()
            var error: NSError? = null
            val canEvaluate = context.canEvaluatePolicy(
                LAPolicyDeviceOwnerAuthenticationWithBiometrics,
                error = error.ptr
            )
            error?.let { println("Error checking biometric availability: $it") }
            return canEvaluate
        }

    suspend fun authenticate(reason: String): Boolean = suspendCoroutine { continuation ->
        val context = LAContext()
        val nsReason = NSString.create(string = reason)

        context.evaluatePolicy(
            policy = LAPolicyDeviceOwnerAuthenticationWithBiometrics,
            localizedReason = nsReason,
            reply = object : (Boolean, NSError?) -> Unit {
                override fun invoke(success: Boolean, error: NSError?) {
                    if (success) {
                        continuation.resume(true)
                    } else {
                        error?.let {
                            println("Biometric authentication failed: $it")
                            continuation.resume(false)
                        } ?: run {
                            println("Biometric authentication failed for an unknown reason.")
                            continuation.resume(false)
                        }
                    }
                }
            }
        )
    }
}*/
@Composable
actual fun rememberCustomUriHandler(): CustomUriHandler = remember { CustomUriHandler() }
@Composable
actual fun versionCode(): String = BuildKonfig.VERSION_CODE_KMP

@Composable
actual fun appVersion(): String = remember { fullVersionOf(NSBundle.mainBundle) }

actual fun currentAppVersion(): String = versionOf(NSBundle.mainBundle)

/** The version the app was packaged with. A unit test's bundle has none. */
internal fun versionOf(bundle: NSBundle): String =
    bundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String ?: BuildKonfig.VERSION_NAME_KMP

/** The version with the suffix of a nightly, which Apple's own key can't have. */
internal fun fullVersionOf(bundle: NSBundle): String =
    (bundle.objectForInfoDictionaryKey("OtakuFullVersion") as? String)?.ifBlank { null } ?: versionOf(bundle)

actual fun selfUpdateSupported(): Boolean = false

@Composable
actual fun painterLogo(): Painter = painterResource(koinInject<IosAppLogo>().drawable)
actual class AboutLibraryBuilder {
    @Composable
    actual fun buildLibs(): State<Libs?> = remember { mutableStateOf(null) }
}

@Composable
actual fun Modifier.zoomOverlay(): Modifier = this

@Composable
actual fun HideScreen(shouldHide: Boolean) {
}

@Composable
actual fun InitialSetup() {
}

@Composable
actual fun SourceIcon(iconLoader: IconLoader, sourceInfo: KmpSourceInformation) {
}

@Composable
actual fun ScrollBar(lazyListState: LazyListState) {
}

actual class SystemAlerter {
    actual fun alertFavoritesChange() {
    }

    actual fun alertChapterChange() {
    }

    actual fun alertListChange() {
    }

    actual fun alertListItemChange() {
    }

    actual fun alertIncognitoChange() {
    }
}
