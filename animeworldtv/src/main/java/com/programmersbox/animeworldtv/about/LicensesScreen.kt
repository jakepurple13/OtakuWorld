package com.programmersbox.animeworldtv.about

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation3.runtime.NavKey
import com.mikepenz.aboutlibraries.entity.Library
import com.programmersbox.animeworldtv.settings.InfoRow
import com.programmersbox.animeworldtv.settings.OpenRow
import com.programmersbox.animeworldtv.shell.GoBackMessage
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvPageOver
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.rememberWhile
import com.programmersbox.kmpuiviews.AboutLibraryBuilder
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

/** The libraries in this app, and their licenses. */
@Serializable
data object LicensesKey : NavKey

private val Library.licenseNames get() = licenses.joinToString { it.name }.ifEmpty { "No license given" }

/** The same list as on the phone. */
@Composable
fun LicensesScreen() {
    val libraries = koinInject<AboutLibraryBuilder>().buildLibs().value?.libraries
    LicensesContent(libraries)
}

/** @param libraries null while they load */
@Composable
internal fun LicensesContent(libraries: List<Library>?) {
    if (libraries.isNullOrEmpty()) return GoBackMessage(if (libraries == null) "Loading the licenses" else "No licenses found")
    var opened by remember { mutableStateOf<Library?>(null) }
    var website by remember { mutableStateOf<QrChoice?>(null) }
    Box(Modifier.fillMaxSize()) {
        TextPage(
            title = "Licenses",
            text = "The libraries in this app",
            rows = libraries.map { OpenRow(it.uniqueId, it.name, "${it.artifactVersion.orEmpty()} ${it.licenseNames}".trim()) { opened = it } },
        )
        val shown = rememberWhile(opened != null, opened)
        TvPageOver(opened != null, title = "License", onDismiss = { opened = null }) {
            if (shown != null) TextPage(
                title = shown.name,
                text = shown.licenseNames,
                rows = buildList {
                    val link = shown.website ?: shown.scm?.url ?: shown.licenses.firstNotNullOfOrNull { it.url }
                    if (link?.startsWith("http") == true) {
                        add(OpenRow("website", "Website", link) { website = QrChoice("Website", "Scan with any camera", link, address = link) })
                    }
                    shown.licenses.forEach { license ->
                        license.licenseContent.orEmpty().inParts()
                            .forEachIndexed { index, part -> add(InfoRow("${license.hash}:$index", part)) }
                    }
                    if (isEmpty()) add(InfoRow("none", shown.licenseNames))
                },
            )
        }
        TvQrPanel(website != null, "Website", listOfNotNull(website), onDismiss = { website = null })
    }
}
