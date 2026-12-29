package com.programmersbox.kmpuiviews.repository

import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpuiviews.domain.NotificationScreenInterface

/** iOS can't post or schedule notifications yet, so both do nothing. */
class IosNotificationScreenRepository : NotificationScreenInterface {
    override suspend fun notifyItem(notificationItem: NotificationItem) = Unit

    override fun scheduleNotification(item: NotificationItem, time: Long) = Unit
}
