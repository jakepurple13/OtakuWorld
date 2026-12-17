package com.programmersbox.kmpuiviews.presentation.details

import com.programmersbox.kmpmodels.KmpItemModel

enum class OtherSourceStatus { Searching, Found, NoMatch }

/** One searched source in the Details error's "Found on other sources" section. */
data class OtherSourceRow(
    val serviceName: String,
    val sourceName: String,
    val status: OtherSourceStatus,
    val items: List<KmpItemModel> = emptyList(),
)
