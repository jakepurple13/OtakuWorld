package com.programmersbox.kmpuiviews.presentation.updatecheck

import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportSharer
import android.content.Context
import android.content.Intent

class AndroidUpdateCheckReportSharer(
    private val context: Context,
) : UpdateCheckReportSharer {
    override fun share(text: String, subject: String?): Boolean {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (subject != null) putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        context.startActivity(
            Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        return false
    }
}
