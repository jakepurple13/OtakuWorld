package com.programmersbox.kmpuiviews.presentation.releasenotes.update

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.programmersbox.kmpuiviews.utils.NotificationChannels

@Composable
actual fun rememberInstallPermission(): InstallPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.packageManager.canRequestPackageInstalls()) }
    LifecycleResumeEffect(Unit) {
        granted = context.packageManager.canRequestPackageInstalls()
        onPauseOrDispose {}
    }
    return InstallPermission(granted) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Re-checked on every resume. Asks with the runtime prompt while Android still shows it. Once that
 * is denied for good, or only the update channel is off, opens the matching notification settings.
 */
@Composable
actual fun rememberAlertsPermission(): AlertsPermission {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var granted by remember { mutableStateOf(context.updateAlertsAllowed()) }
    LifecycleResumeEffect(Unit) {
        granted = context.updateAlertsAllowed()
        onPauseOrDispose {}
    }
    val openSettings = {
        val appOn = NotificationManagerCompat.from(context).areNotificationsEnabled()
        val intent = if (appOn) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, NotificationChannels.AppUpdate.id)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        context.startActivity(
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = context.updateAlertsAllowed()
        // No prompt was shown (denied for good), so the settings page is the only way left.
        if (!ok && activity?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == false) {
            openSettings()
        }
    }
    return AlertsPermission(granted) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !context.hasPostPermission()) {
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openSettings()
        }
    }
}

@Composable
actual fun rememberFreeDownloadBytes(): Long? {
    val context = LocalContext.current
    var free by remember { mutableStateOf(context.freeBytes()) }
    LifecycleResumeEffect(Unit) {
        free = context.freeBytes()
        onPauseOrDispose {}
    }
    return free
}

private fun Context.freeBytes() = runCatching { StatFs(cacheDir.path).availableBytes }.getOrNull()

private fun Context.hasPostPermission() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun Context.updateAlertsAllowed(): Boolean {
    val manager = NotificationManagerCompat.from(this)
    if (!manager.areNotificationsEnabled()) return false
    val channel = manager.getNotificationChannelCompat(NotificationChannels.AppUpdate.id)
    return channel == null || channel.importance != NotificationManagerCompat.IMPORTANCE_NONE
}
