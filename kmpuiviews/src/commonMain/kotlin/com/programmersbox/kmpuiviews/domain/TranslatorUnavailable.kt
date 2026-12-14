package com.programmersbox.kmpuiviews.domain

/**
 * A translator failure whose [message] is written for the user and is shown as is.
 * [retryable] false means retrying won't help until something is changed (an engine, a setting).
 */
open class TranslatorUnavailable(message: String, val retryable: Boolean = false) : Exception(message)
