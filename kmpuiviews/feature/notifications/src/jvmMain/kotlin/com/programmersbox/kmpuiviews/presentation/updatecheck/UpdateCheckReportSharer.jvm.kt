package com.programmersbox.kmpuiviews.presentation.updatecheck

import com.programmersbox.kmpuiviews.domain.updatecheck.UpdateCheckReportSharer
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection

/** Desktop has no share sheet, so the report goes to the system clipboard. */
class ClipboardUpdateCheckReportSharer : UpdateCheckReportSharer {
    override fun share(text: String, subject: String?): Boolean {
        val selection = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(selection, selection)
        return true
    }
}
