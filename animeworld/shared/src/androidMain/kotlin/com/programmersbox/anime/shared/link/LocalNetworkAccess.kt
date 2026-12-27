package com.programmersbox.anime.shared.link

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

/** Android 17 keeps apps off the local network until the user allows it. */
fun mayUseLocalNetwork(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN ||
    context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

/**
 * @param hint says what the next [ask] does, for when Android may not have shown its question
 * @param ask shows Android's question, or the app's settings once that isn't possible anymore
 */
class LocalNetworkAccess internal constructor(val isAllowed: Boolean, val hint: String?, val ask: () -> Unit)

/** Looks again on every resume. */
@Composable
fun rememberLocalNetworkAccess(): LocalNetworkAccess {
    val context = LocalContext.current
    val activity = LocalActivity.current
    var isAllowed by remember { mutableStateOf(mayUseLocalNetwork(context)) }
    LifecycleResumeEffect(Unit) {
        isAllowed = mayUseLocalNetwork(context)
        onPauseOrDispose {}
    }

    // Android may not ask anymore. It says the same when its first question was closed with Back, so the settings wait for
    // the next press.
    var askInSettings by rememberSaveable { mutableStateOf(false) }
    val question = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        isAllowed = allowed
        askInSettings = !allowed &&
            activity?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_LOCAL_NETWORK) == false
    }
    val hint = "Android didn't allow it. Press again to open the settings.".takeIf { askInSettings && !isAllowed }
    return LocalNetworkAccess(isAllowed, hint) {
        if (askInSettings) context.openAppSettings() else question.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
    }
}

private fun Context.openAppSettings() {
    try {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
    } catch (e: ActivityNotFoundException) {
        Log.w("LocalNetworkAccess", "No page for the app's settings", e)
    }
}
