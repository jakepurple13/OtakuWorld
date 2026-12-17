package com.programmersbox.kmpuiviews.presentation.notifications

import com.programmersbox.favoritesdatabase.NotificationItem
import com.programmersbox.kmpmodels.KmpItemModel

/**
 * Sources that resolve a bare URL (Mihon's getManga, for one) can return a model without a title or cover.
 * Fill them from the notification so Details, and searching other sources when Details fails, get the real
 * title instead of "NA".
 */
internal fun KmpItemModel.withNotificationFallbacks(item: NotificationItem): KmpItemModel {
    if (title.isNotBlank() && imageUrl.isNotBlank()) return this
    return copy(
        title = title.ifBlank { item.notiTitle },
        imageUrl = imageUrl.ifBlank { item.imageUrl.orEmpty() },
    ).also {
        it.extras.putAll(extras)
        it.otherExtras.putAll(otherExtras)
    }
}
