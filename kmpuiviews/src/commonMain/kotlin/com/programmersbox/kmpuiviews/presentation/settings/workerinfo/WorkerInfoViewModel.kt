package com.programmersbox.kmpuiviews.presentation.settings.workerinfo

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.programmersbox.kmpuiviews.repository.BackgroundWorkHandler
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class WorkerInfoViewModel(
    private val backgroundWorkHandler: BackgroundWorkHandler,
) : ViewModel() {
    val workers = mutableStateListOf<WorkerInfoModel>()

    init {
        backgroundWorkHandler
            .workerInfoFlow()
            .onEach {
                workers.clear()
                workers.addAll(it)
            }
            .launchIn(viewModelScope)
    }

    fun cancelWorker(id: String) {
        backgroundWorkHandler.cancel(id)
    }
}
