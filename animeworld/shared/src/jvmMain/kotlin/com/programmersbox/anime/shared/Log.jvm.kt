package com.programmersbox.anime.shared

internal fun logDebug(tag: String, message: String) = println("[$tag] $message")

/** Only the kind of the [error]: its message can have the link or the file of what somebody watches. */
internal fun logWarning(tag: String, message: String, error: Throwable? = null) =
    System.err.println("[$tag] $message" + error?.let { ": ${it::class.simpleName}" }.orEmpty())
