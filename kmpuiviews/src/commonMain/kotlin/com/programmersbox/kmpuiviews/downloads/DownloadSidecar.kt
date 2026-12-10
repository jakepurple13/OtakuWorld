package com.programmersbox.kmpuiviews.downloads

import kotlinx.serialization.Serializable

/** Links a downloaded chapter/episode back to the chapter it came from. */
@Serializable
data class DownloadSidecar(
    val version: Int = 1,
    val chapterUrl: String,
    val chapterName: String,
    val itemUrl: String,
    val source: String,
)

/** Download root folders to sweep for orphaned sidecars. */
fun interface DownloadSidecarRoots {
    fun roots(): List<String>

    /**
     * Dot-directories this app writes into chapter folders beside the pages. The sweep removes a
     * pageless chapter folder only when every directory left in it is one of these.
     */
    fun companions(): List<DownloadCompanion> = emptyList()
}

/** A dot-directory named [dir] that the app owns, recognised by the [manifest] file inside it. */
data class DownloadCompanion(val dir: String, val manifest: String)
