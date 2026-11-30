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
}
