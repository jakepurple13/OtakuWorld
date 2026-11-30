package com.programmersbox.anime.shared.subtitlegen

import java.io.File
import java.security.MessageDigest

/** Where generated subtitles go when a video's own folder is read-only: one folder per video under [root]. */
class SubtitleFallbackDirs(private val root: File) {
    /** `root/<first 16 hex chars of the SHA-256 of the video's absolute path>`; not created here. */
    fun forVideo(video: File): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(video.absolutePath.toByteArray())
        return File(root, digest.joinToString("") { "%02x".format(it) }.take(16))
    }
}
