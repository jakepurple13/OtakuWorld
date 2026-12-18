package com.programmersbox.kmpuiviews

import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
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
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.navigation.NavHostController
import ca.gosyer.appdirs.AppDirs
import com.materialkolor.Contrast
import com.materialkolor.material3.dynamicColorScheme
import com.mikepenz.aboutlibraries.Libs
import com.programmersbox.kmpuiviews.about.desktopCredits
import com.programmersbox.datastore.DataStoreHandler
import com.programmersbox.favoritesdatabase.DatabaseBuilder
import com.programmersbox.kmpmodels.KmpSourceInformation
import com.programmersbox.kmpuiviews.domain.TranslationModel
import com.programmersbox.kmpuiviews.domain.TranslationModelHandler
import com.programmersbox.kmpuiviews.utils.JvmAppLogo
import dev.nucleusframework.systemcolor.isSystemInHighContrast
import dev.nucleusframework.systemcolor.systemAccentColor
import io.github.vinceglb.filekit.PlatformFile
import io.kamel.core.ExperimentalKamelApi
import io.kamel.core.config.KamelConfig
import io.kamel.core.config.takeFrom
import io.kamel.image.config.Default
import io.kamel.image.config.animatedImageDecoder
import io.kamel.image.config.resourcesFetcher
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.painterResource
import org.koin.compose.koinInject
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Locale


actual fun platform(): String = "Desktop"

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
actual fun createColorScheme(darkTheme: Boolean, isExpressive: Boolean): ColorScheme {
    /*
       Mapping the Integer Values (macOS 11+):
       nil/Error: Multicolor/Default
       -1: Graphite
       0: Red
       1: Orange
       2: Yellow
       3: Green
       4: Blue
       5: Purple
       6: Pink
    */
    val accentColor = systemAccentColor()
    val isSystemInHighContrast = isSystemInHighContrast()
    return remember(
        darkTheme,
        isExpressive,
        accentColor,
        isSystemInHighContrast
    ) {
        when {
            accentColor != null -> dynamicColorScheme(
                seedColor = accentColor,
                primary = accentColor,
                isDark = darkTheme,
                contrastLevel = if (isSystemInHighContrast) {
                    Contrast.High.value
                } else {
                    Contrast.Default.value
                }
            )

            darkTheme -> darkColorScheme(
                primary = Color(0xff90CAF9),
                secondary = Color(0xff90CAF9)
            )

            isExpressive -> expressiveLightColorScheme()

            else -> lightColorScheme()
        }
    }
}

actual class CustomUriHandler : UriHandler {
    actual override fun openUri(uri: String) {

    }
}

actual fun customUriHandler(navController: NavHostController): UriHandler = object : UriHandler {
    override fun openUri(uri: String) {
        error("No Jvm implementation")
    }
}

actual val databaseBuilder: Module = module {
    singleOf(::DatabaseBuilder)
}

@OptIn(ExperimentalKamelApi::class)
@Composable
actual fun customKamelConfig(): KamelConfig {
    return remember {
        KamelConfig {
            takeFrom(KamelConfig.Default)
            animatedImageDecoder()
            resourcesFetcher()
        }
    }
}

actual class IconLoader {
    actual fun load(packageName: String): Any {
        return ""
    }
}

actual class DateTimeFormatHandler {
    actual fun is24HourTime(): Boolean {
        val df = SimpleDateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault())
        return if (df is SimpleDateFormat) {
            val pattern = df.toPattern()
            !pattern.contains("a")
        } else {
            true
        }
    }

    @Composable
    actual fun is24Time(): Boolean {
        return remember { is24HourTime() }
    }
}

actual fun readPlatformFile(uri: String): PlatformFile = PlatformFile(uri)

@Composable
actual fun appVersion(): String = BuildKonfig.VERSION_NAME_KMP

actual fun currentAppVersion(): String = BuildKonfig.VERSION_NAME_KMP

actual fun selfUpdateSupported(): Boolean = false

@Composable
actual fun versionCode(): String = BuildKonfig.VERSION_CODE_KMP

@Composable
actual fun Modifier.zoomOverlay(): Modifier = this

@Composable
actual fun painterLogo(): Painter = painterResource(koinInject<JvmAppLogo>().logo)
actual class AboutLibraryBuilder {
    @Composable
    actual fun buildLibs(): State<Libs?> = mutableStateOf(Libs(libraries = desktopCredits, licenses = desktopCredits.flatMap { it.licenses }.toSet()))
}

@Composable
actual fun ScrollBar(lazyListState: LazyListState) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(lazyListState),
    )
}

@Composable
actual fun rememberCustomUriHandler(): CustomUriHandler {
    return remember { CustomUriHandler() }
}

@Composable
actual fun SourceIcon(iconLoader: IconLoader, sourceInfo: KmpSourceInformation) {
}

@Composable
actual fun InitialSetup() {
}

@Composable
actual fun HideScreen(shouldHide: Boolean) {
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

@Composable
actual fun ReportDrawnWhen(predicate: () -> Boolean) {
    // No-op on Desktop — TTFD tracking is Android-only
}

class TranslationModelHandlerImpl : TranslationModelHandler {
    override val isAvailable: Boolean = false
    override val models = MutableStateFlow<List<TranslationModel>>(emptyList())
    override suspend fun refresh() {}
    override fun download(code: String) {}
    override fun cancelDownload(code: String) {}
    override suspend fun delete(codes: Set<String>) {}
}

class MangaDesktopSettings(
    appDirs: AppDirs,
) {
    val extensionDirectory = DataStoreHandler(
        key = stringPreferencesKey("extensionDirectory"),
        defaultValue = File(appDirs.getUserDataDir(), "extensions").absolutePath
    )

    val useWebViewForReader = DataStoreHandler(
        key = booleanPreferencesKey("useWebViewForReader"),
        defaultValue = false
    )

    val downloadsDirectory = DataStoreHandler(
        key = stringPreferencesKey("downloadsDirectory"),
        defaultValue = File("${System.getProperty("user.home")}/Downloads/MangaWorld").absolutePath
    )

    val checkUpdatesOnLaunch = DataStoreHandler(
        key = booleanPreferencesKey("checkUpdatesOnLaunch"),
        defaultValue = true
    )

    val downloadUpdatesInBackground = DataStoreHandler(
        key = booleanPreferencesKey("downloadUpdatesInBackground"),
        defaultValue = false
    )

    val skippedUpdateVersion = DataStoreHandler(
        key = stringPreferencesKey("skippedUpdateVersion"),
        defaultValue = ""
    )

    val launchAnimation = DataStoreHandler(
        key = stringPreferencesKey("launchAnimation"),
        defaultValue = ""
    )

    val quitAnimation = DataStoreHandler(
        key = stringPreferencesKey("quitAnimation"),
        defaultValue = ""
    )
}
