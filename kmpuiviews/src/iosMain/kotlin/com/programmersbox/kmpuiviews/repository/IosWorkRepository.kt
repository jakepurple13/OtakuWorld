package com.programmersbox.kmpuiviews.repository

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** iOS can't check for updates yet, so no work is ever listed or started. */
class IosWorkRepository : WorkRepository {
    override val manualCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())
    override val allWorkCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override val canPruneWork: Boolean get() = false

    override fun pruneWork() = Unit

    override fun checkManually() = Unit

    override fun retryFailedUpdates(): Boolean = false
}
