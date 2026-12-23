package com.programmersbox.kmpuiviews.presentation.dailyoverview.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewPrefs
import com.programmersbox.kmpuiviews.domain.dailyoverview.DailyOverviewSettings
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class DailyOverviewSettingsViewModel(
    private val settings: DailyOverviewSettings,
) : ViewModel() {
    /** Null until the prefs load, so the switches don't flash their defaults. */
    val prefs: StateFlow<DailyOverviewPrefs?> =
        settings.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setEnabled(v: Boolean) = save { settings.setEnabled(v) }
    fun setNotify(v: Boolean) = save { settings.setNotify(v) }
    fun setTime(minuteOfDay: Int) = save { settings.setMinuteOfDay(minuteOfDay) }
    fun setSkipQuiet(v: Boolean) = save { settings.setSkipQuiet(v) }

    private fun save(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
