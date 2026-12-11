package com.programmersbox.manga.shared.translate

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/** Cancel on a translation notification: goes through [ChapterTranslateQueue.cancel], which also dismisses it. */
class TranslateCancelReceiver : BroadcastReceiver(), KoinComponent {
    override fun onReceive(context: Context, intent: Intent) {
        val url = intent.getStringExtra(EXTRA_CHAPTER_URL) ?: return
        get<ChapterTranslateQueue>().cancel(url)
    }

    companion object {
        private const val EXTRA_CHAPTER_URL = "chapterUrl"

        fun pendingIntent(context: Context, chapterUrl: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            chapterUrl.hashCode(),
            Intent(context, TranslateCancelReceiver::class.java).putExtra(EXTRA_CHAPTER_URL, chapterUrl),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
