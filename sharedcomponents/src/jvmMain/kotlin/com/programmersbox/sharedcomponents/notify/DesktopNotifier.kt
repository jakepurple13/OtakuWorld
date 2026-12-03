package com.programmersbox.sharedcomponents.notify

import dev.nucleusframework.notification.common.notification

enum class DesktopNotificationType { Info, Warning, Error }

interface DesktopNotifier {
    fun notify(title: String, message: String = "", type: DesktopNotificationType = DesktopNotificationType.Info)
}

/**
 * Nucleus has no notification type, so [DesktopNotificationType] is accepted for call-site
 * compatibility and dropped on send. A failed toast must never crash the caller.
 */
class NucleusDesktopNotifier(
    private val send: (title: String, message: String) -> Unit = { t, m -> notification(t, m).send() },
) : DesktopNotifier {
    override fun notify(title: String, message: String, type: DesktopNotificationType) {
        runCatching { send(title, message) }
    }
}
