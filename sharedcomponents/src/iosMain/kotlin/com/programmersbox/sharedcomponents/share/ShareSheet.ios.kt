package com.programmersbox.sharedcomponents.share

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityTypeSaveToCameraRoll
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController

/** Opens the system share sheet with [png] as a file called [name].png. */
suspend fun sharePng(png: ByteArray, name: String) {
    val file = withContext(Dispatchers.IO) { writeSharedPng(png, name) }
    presentShareSheet(listOf(file))
}

/** Opens the system share sheet with [text]. */
suspend fun shareText(text: String) = presentShareSheet(listOf(text))

/** Writes to a folder of the caches directory that only holds the last shared file. */
@OptIn(ExperimentalForeignApi::class)
internal fun writeSharedPng(png: ByteArray, name: String): NSURL {
    val caches = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String
    val folder = "$caches/shared_images"
    val files = NSFileManager.defaultManager
    files.removeItemAtPath(folder, null)
    files.createDirectoryAtPath(folder, withIntermediateDirectories = true, attributes = null, error = null)
    val path = "$folder/${name.asFileName()}.png"
    check(png.toNSData().writeToFile(path, atomically = true)) { "Couldn't write the image to share" }
    return NSURL.fileURLWithPath(path)
}

/** A title can hold characters that split a path, or be longer than a file name may be. */
private fun String.asFileName(): String =
    map { if (it == '/' || it == ':' || it.isISOControl()) '-' else it }.joinToString("").trim().take(60).ifEmpty { "image" }

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData()
    else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

@OptIn(ExperimentalForeignApi::class)
private suspend fun presentShareSheet(items: List<Any>) = withContext(Dispatchers.Main) {
    val presenter = topViewController() ?: return@withContext
    val sheet = UIActivityViewController(activityItems = items, applicationActivities = null)
    // Saving to Photos ends the app unless its Info.plist explains why. Files and other apps can still take the image.
    sheet.excludedActivityTypes = listOf(UIActivityTypeSaveToCameraRoll)
    // An iPad shows the sheet as a popover and stops the app when it has no source.
    sheet.popoverPresentationController?.let { popover ->
        val view = presenter.view
        popover.sourceView = view
        popover.sourceRect = view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) }
        popover.permittedArrowDirections = 0uL
    }
    presenter.presentViewController(sheet, animated = true, completion = null)
}

/** The controller on top of everything else presented, which is the only one that can present. */
private fun topViewController(): UIViewController? {
    val windows = UIApplication.sharedApplication.connectedScenes
        .filterIsInstance<UIWindowScene>()
        .flatMap { it.windows.filterIsInstance<UIWindow>() }
    var top = (windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull())?.rootViewController
    while (true) top = top?.presentedViewController ?: return top
}
