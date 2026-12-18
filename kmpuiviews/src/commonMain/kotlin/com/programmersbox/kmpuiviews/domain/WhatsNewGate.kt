package com.programmersbox.kmpuiviews.domain

/** `lastSeenVersionCode` of -1 means nothing stored yet (fresh install), which never shows What's new. */
fun shouldShowWhatsNew(lastSeenVersionCode: Long, currentVersionCode: Long): Boolean =
    lastSeenVersionCode != -1L && lastSeenVersionCode < currentVersionCode
