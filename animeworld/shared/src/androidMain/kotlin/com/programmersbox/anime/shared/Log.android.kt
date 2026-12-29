package com.programmersbox.anime.shared

import android.util.Log

internal fun logDebug(tag: String, message: String) {
    Log.d(tag, message)
}

internal fun logWarning(tag: String, message: String, error: Throwable? = null) {
    Log.w(tag, message, error)
}
