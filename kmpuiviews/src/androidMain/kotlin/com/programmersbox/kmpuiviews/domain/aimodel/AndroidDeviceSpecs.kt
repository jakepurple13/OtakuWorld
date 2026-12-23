package com.programmersbox.kmpuiviews.domain.aimodel

import android.app.ActivityManager
import android.content.Context
import android.os.Process

fun androidDeviceSpecs(context: Context): DeviceSpecs {
    val memory = ActivityManager.MemoryInfo()
    context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
    return DeviceSpecs(totalMemoryBytes = memory.totalMem, runsLocalModels = Process.is64Bit())
}
