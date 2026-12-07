package com.programmersbox.kmpuiviews.presentation.updatecheck

import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportSharer

class NoOpUpdateCheckReportSharer : UpdateCheckReportSharer {
    override fun share(text: String, subject: String?): Boolean = false
}
