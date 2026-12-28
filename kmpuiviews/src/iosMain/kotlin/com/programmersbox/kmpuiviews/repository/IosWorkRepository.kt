package com.programmersbox.kmpuiviews.repository

import com.programmersbox.sharedcomponents.notifier.InAppNotifier
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** iOS can't check for updates yet, so no work is ever listed or started. */
class IosWorkRepository(private val notifier: InAppNotifier) : WorkRepository {
    override val manualCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())
    override val allWorkCheck: Flow<List<WorkInfoKmp>> = flowOf(emptyList())

    override val canPruneWork: Boolean get() = false

    override fun pruneWork() = Unit

    override fun checkManually() {
        notifier.error("Checking for updates isn't available on iOS yet")
    }

    override fun retryFailedUpdates(): Boolean = false
}
