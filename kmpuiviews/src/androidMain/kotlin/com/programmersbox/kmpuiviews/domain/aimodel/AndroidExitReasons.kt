package com.programmersbox.kmpuiviews.domain.aimodel

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.system.OsConstants
import androidx.annotation.RequiresApi

/** Asks Android why an earlier process ended. It only keeps that from Android 11 on. */
class AndroidExitReasons(private val context: Context) : ExitReasons {

    override fun kindOf(pid: Int, sinceMillis: Long): ExitKind {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ExitKind.Unknown
        return try {
            val exits = context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(null, pid, 0)
                .filter { it.pid == pid }
            // Pids are reused, and the process that wrote the marker ended first.
            val exit = exits.filter { it.timestamp >= sinceMillis }.minByOrNull { it.timestamp }
                // The clock was moved back, so its record looks older than the marker.
                ?: exits.maxByOrNull { it.timestamp }.takeIf { System.currentTimeMillis() < sinceMillis }
            exit?.let(::kindOf) ?: ExitKind.Unknown
        } catch (e: RuntimeException) {
            // This runs at every start, so it must not become a crash of its own.
            e.printStackTrace()
            ExitKind.Unknown
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun kindOf(info: ApplicationExitInfo): ExitKind = when (info.reason) {
        ApplicationExitInfo.REASON_CRASH_NATIVE -> ExitKind.Crash
        ApplicationExitInfo.REASON_LOW_MEMORY -> ExitKind.LowMemory
        // The status is the signal number.
        ApplicationExitInfo.REASON_SIGNALED -> when (info.status) {
            OsConstants.SIGSEGV, OsConstants.SIGABRT, OsConstants.SIGBUS, OsConstants.SIGILL -> ExitKind.Crash
            OsConstants.SIGKILL ->
                if (ActivityManager.isLowMemoryKillReportSupported()) ExitKind.Other else ExitKind.LowMemory
            else -> ExitKind.Other
        }
        else -> ExitKind.Other
    }
}
