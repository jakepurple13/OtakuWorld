package com.programmersbox.animeworldtv.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/** Opens the first of [pages] that this TV has. False if it has none. */
internal fun Context.openFirst(vararg pages: Intent): Boolean = pages.any {
    try {
        startActivity(it)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
