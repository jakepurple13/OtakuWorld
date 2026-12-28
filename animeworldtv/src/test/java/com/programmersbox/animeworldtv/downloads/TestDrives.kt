package com.programmersbox.animeworldtv.downloads

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.os.Environment
import android.os.Process
import android.os.storage.StorageManager
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowEnvironment
import org.robolectric.shadows.ShadowStatFs
import org.robolectric.shadows.StorageVolumeBuilder
import java.io.File
import kotlin.io.path.createTempDirectory

/** A TV with its own storage, a slot without a drive, and a USB drive. */
class TestDrives {
    private val root = createTempDirectory("drives").toFile()
    val own = File(root, "own/files").apply { mkdirs() }
    val usb = File(root, "usb/files").apply { mkdirs() }

    /** Runs each time that somebody has asked for the drives. */
    var whenAsked: () -> Unit = {}

    val context: Context = object : FilesContext(ApplicationProvider.getApplicationContext<Application>()) {
        override fun getExternalFilesDirs(type: String?): Array<File?> = arrayOf(own, null, usb).also { whenAsked() }
        override fun getApplicationContext() = this
    }

    init {
        shadowOf(context.getSystemService(StorageManager::class.java)).addStorageVolume(
            StorageVolumeBuilder("usb", usb, "SanDisk USB drive", Process.myUserHandle(), Environment.MEDIA_MOUNTED)
                .setFsUuid(USB)
                .build()
        )
        listOf(own, usb).forEach {
            setState(it, Environment.MEDIA_MOUNTED)
            setSpace(it, freeBytes = 6_800_000_000)
        }
    }

    fun setState(drive: File, state: String) = ShadowEnvironment.setExternalStorageState(drive, state)

    fun setSpace(drive: File, freeBytes: Long) {
        fun blocks(bytes: Long) = (bytes / ShadowStatFs.BLOCK_SIZE).toInt()
        ShadowStatFs.registerStats(drive, blocks(8_000_000_000), blocks(freeBytes), blocks(freeBytes))
    }

    fun pullOutUsb() {
        setState(usb, Environment.MEDIA_REMOVED)
        usb.parentFile!!.deleteRecursively()
    }

    /** Writes a file next to the saved episodes of [drive]. */
    fun write(name: String, drive: File = own, text: String = "x") =
        File(drive, "Episodes/$name").apply { parentFile!!.mkdirs() }.apply { writeText(text) }

    fun names(drive: File = own) = File(drive, "Episodes").list().orEmpty().toSet()

    fun delete() = root.deleteRecursively()

    companion object {
        const val USB = "ABCD-1234"
    }
}

/**
 * A context for `EpisodeFiles`. That watches the drives on another thread, which may let go of its receiver only after the
 * test. Robolectric is being reset or has forgotten the receiver by then, and the exception would fail whichever test runs
 * next. So this leaves the receiver to that reset.
 */
open class FilesContext(base: Context) : ContextWrapper(base) {
    override fun unregisterReceiver(receiver: BroadcastReceiver) = Unit
}
