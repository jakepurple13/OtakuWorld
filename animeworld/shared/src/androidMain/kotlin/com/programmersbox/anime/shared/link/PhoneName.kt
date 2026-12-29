package com.programmersbox.anime.shared.link

import android.content.Context
import android.os.Build
import android.provider.Settings

/** What the user called this phone, or its model. */
fun phoneName(context: Context): String =
    Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.trim().orEmpty().ifEmpty { Build.MODEL }
