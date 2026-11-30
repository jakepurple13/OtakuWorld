package com.programmersbox.kmpuiviews.downloads

class WatchProgressTracker(
    private val threshold: Float = 0.9f,
    private val onReached: () -> Unit,
) {
    private var reached = false

    fun onProgress(positionMs: Long, durationMs: Long) {
        if (reached || durationMs <= 0 || positionMs < durationMs * threshold) return
        reached = true
        onReached()
    }
}
