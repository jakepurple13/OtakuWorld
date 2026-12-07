package com.programmersbox.kmpuiviews.testing

import com.programmersbox.kmpuiviews.repository.WorkInfoKmp
import com.programmersbox.kmpuiviews.repository.WorkRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeWorkRepository(private val retryAccepted: Boolean = true) : WorkRepository {
    val manualFlow = MutableStateFlow<List<WorkInfoKmp>>(emptyList())
    val periodicFlow = MutableStateFlow<List<WorkInfoKmp>>(emptyList())
    override val manualCheck: Flow<List<WorkInfoKmp>> = manualFlow
    override val allWorkCheck: Flow<List<WorkInfoKmp>> = periodicFlow
    override fun pruneWork() {}
    override fun checkManually() {}

    var retryCount = 0
        private set

    override fun retryFailedUpdates(): Boolean {
        retryCount++
        return retryAccepted
    }
}
