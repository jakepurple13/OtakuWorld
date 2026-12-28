package com.programmersbox.kmpuiviews.utils.composables

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class SaveableLayoutTest {

    private var wide by mutableStateOf(false)
    private lateinit var narrowList: LazyListState
    private lateinit var wideList: LazyListState

    @Composable
    private fun TwoLayouts() = SaveableLayout(wide) {
        if (wide) {
            wideList = rememberLazyListState()
            Rows(wideList)
        } else {
            narrowList = rememberLazyListState()
            Rows(narrowList)
        }
    }

    @Composable
    private fun Rows(state: LazyListState) = LazyColumn(state = state, modifier = Modifier.height(100.dp)) {
        items(50) { Text("Row $it", Modifier.height(50.dp)) }
    }

    @Test
    fun aLayoutKeepsItsScrollWhileTheOtherIsShown() = runComposeUiTest {
        setContent { TwoLayouts() }
        runOnIdle { runBlocking { narrowList.scrollToItem(20) } }

        runOnIdle { wide = true }
        runOnIdle { runBlocking { wideList.scrollToItem(5) } }
        runOnIdle { wide = false }
        assertEquals(20, runOnIdle { narrowList.firstVisibleItemIndex })

        runOnIdle { wide = true }
        assertEquals(5, runOnIdle { wideList.firstVisibleItemIndex })
    }
}
