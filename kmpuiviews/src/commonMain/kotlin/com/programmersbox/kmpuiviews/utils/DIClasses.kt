package com.programmersbox.kmpuiviews.utils

import com.programmersbox.kmpuiviews.BuildType

class AppConfig(
    val appName: String,
    val buildType: BuildType,
    val isDebug: Boolean,
    val userName: String? = null,
    /** Which synced rows are this app's. Apps with the same ID share them. */
    val syncAppId: String = appName.lowercase(),
) {
    companion object {
        var forLaterUuid: String? = null
    }
}