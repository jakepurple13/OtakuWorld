package com.programmersbox.anime.shared.cast

import com.programmersbox.kmpmodels.KmpSubtitle
import com.programmersbox.kmpuiviews.downloads.DownloadSidecar
import java.io.File

/**
 * [headers] are everything the proxy sends upstream (player defaults included); [sourceHeaders] are only the
 * source's own, and decide whether a non-HLS stream needs the proxy at all ([castSourceHeaders]).
 */
data class CastRequest(
    val showTitle: String,
    val episodeName: String,
    val posterUrl: String?,
    val url: String,
    val mimeType: String?,
    val headers: Map<String, String>,
    val sourceHeaders: Map<String, String>,
    val subtitles: List<KmpSubtitle>,
    val selectedSubtitle: Int?,
    val startPositionMs: Long,
    val localFile: File? = null,
    val subtitleOrigin: String = "source",
    val itemUrl: String? = null,
    val episodeUrl: String? = null,
    val source: String? = null,
) {
    /** Without links, headers and titles. */
    override fun toString() = "CastRequest(isLocal=${localFile != null}, subtitles=${subtitles.size})"
}

/** A downloaded episode only knows from its [sidecar] which one it is. */
fun CastRequest.about(sidecar: DownloadSidecar?) =
    copy(itemUrl = sidecar?.itemUrl, episodeUrl = sidecar?.chapterUrl, source = sidecar?.source)

sealed interface CastResult {
    data object Started : CastResult
    data object Unsupported : CastResult
    data object NoWifi : CastResult
    /** The user stopped it, and needs no message. */
    data object Cancelled : CastResult
    data class Failed(val message: String) : CastResult
}

/** Toast text for a result that did not start casting; null for one that did, or that the user stopped. */
fun CastResult.errorMessage(): String? = when (this) {
    CastResult.Started, CastResult.Cancelled -> null
    CastResult.Unsupported -> "This episode can't be cast"
    CastResult.NoWifi -> "Connect to the same Wi-Fi as your TV"
    is CastResult.Failed -> "Couldn't cast: $message"
}
