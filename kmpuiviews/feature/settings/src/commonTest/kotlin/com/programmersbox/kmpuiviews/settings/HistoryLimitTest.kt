package com.programmersbox.kmpuiviews.settings

import com.programmersbox.kmpuiviews.presentation.settings.behavior.historyLabel
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryLimitTest {
    @Test
    fun noLimitShowsInfinity() = assertEquals("∞", historyLabel(-1))

    @Test
    fun zeroShowsZero() = assertEquals("0", historyLabel(0))

    @Test
    fun numberShowsNumber() = assertEquals("50", historyLabel(50))
}
