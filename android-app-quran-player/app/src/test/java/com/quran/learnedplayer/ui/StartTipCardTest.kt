package com.quran.learnedplayer.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.quran.learnedplayer.ui.home.TAG_CHOOSE_KNOWN
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The card itself on a small phone. When it comes is StartTipTest's, on a device. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h640dp")
class StartTipCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun every_tip_can_be_read_acted_on_and_closed() {
        val tip = mutableStateOf(StartTip.LEARNED)
        val asked = mutableListOf<String>()
        compose.setContent {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                StartTipCard(tip.value, onChoose = { asked += "choose" }, onClose = { asked += "close" })
            }
        }
        for (each in StartTip.entries) {
            tip.value = each
            compose.waitForIdle()
            compose.onNodeWithText(each.text).assertIsDisplayed()
            compose.onNodeWithTag(TAG_CHOOSE_KNOWN).performScrollTo().performClick()
            compose.onNodeWithTag(TAG_TIP_CLOSE).performScrollTo().performClick()
        }
        assertEquals(StartTip.entries.flatMap { listOf("choose", "close") }, asked)
    }
}
