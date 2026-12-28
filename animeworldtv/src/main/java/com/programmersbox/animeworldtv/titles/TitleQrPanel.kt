package com.programmersbox.animeworldtv.titles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.programmersbox.animeworldtv.ui.QrChoice
import com.programmersbox.animeworldtv.ui.TvQrPanel
import com.programmersbox.animeworldtv.ui.fitsInQr
import com.programmersbox.kmpuiviews.presentation.components.QrCodeInfo
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URISyntaxException

/** The codes that open this title on a phone. Those that don't fit are left out, because a cut one opens nothing. */
internal fun TitleCard.qrChoices(): List<QrChoice> = listOfNotNull(
    // The same as the phone shares, for the scanner of the app
    QrChoice("In the app", "Scan with AnimeWorld", Json.encodeToString(QrCodeInfo(title, url, imageUrl, sourceName))),
    QrChoice("Website", "Scan with any camera", url).takeIf { url.isWebsite() },
).filter { fitsInQr(it.text) }

/** Some sources have a path or data of their own as the address. */
private fun String.isWebsite(): Boolean = try {
    val uri = URI(this)
    uri.scheme?.lowercase() in setOf("http", "https") && !uri.host.isNullOrEmpty()
} catch (_: URISyntaxException) {
    false
}

/** Opens [card] on a phone. Open while it isn't null. */
@Composable
internal fun TitleQrPanel(card: TitleCard?, onDismiss: () -> Unit) = TvQrPanel(
    visible = card != null,
    title = "Open on phone",
    choices = remember(card) { card?.qrChoices().orEmpty() },
    onDismiss = onDismiss,
)
