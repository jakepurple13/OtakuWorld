package com.programmersbox.sharedcomponents.repository

import kotlinx.coroutines.flow.MutableStateFlow

class ChangingSettingsRepository {
    val showNavBar = MutableStateFlow(true)
    val showInsets = MutableStateFlow(true)

    /** The last screen that hid the navigation bar from the start of its transition. */
    internal var navBarHiddenBy: Any? = null
}