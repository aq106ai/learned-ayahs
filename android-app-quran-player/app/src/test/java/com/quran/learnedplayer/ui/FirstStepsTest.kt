package com.quran.learnedplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The first tips and the tap's menu by themselves, on a small phone. When they come is FirstStepsFlowTest's, on a device. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h568dp")
class FirstStepsTest {
    @get:Rule val compose = createComposeRule()

    private var tip by mutableStateOf<FirstTip?>(FirstTip.RECITE)
    private var swipe by mutableStateOf(false)

    /** Something of Android's own lies over the player while this is false. */
    private var inFront by mutableStateOf(true)

    private fun tips() = compose.setContent {
        val window = object : WindowInfo { override val isWindowFocused get() = inFront }
        CompositionLocalProvider(LocalWindowInfo provides window) {
            Box(Modifier.fillMaxSize()) {
                tip?.let { FirstTipCard(it, onGone = { tip = FirstTip.entries.getOrNull(it.ordinal + 1); swipe = tip == null }) }
                if (swipe) SwipeTipCard(onGone = { swipe = false })
            }
        }
    }

    @Test
    fun each_tip_can_be_read_and_closed() {
        tips()
        for (each in FirstTip.entries) {
            compose.onNodeWithText(each.text).assertIsDisplayed()
            compose.onNodeWithTag(TAG_FIRST_TIP_CLOSE).assertIsDisplayed().performClick()
        }
        compose.onNodeWithText("Swipe right for the next ayah, left for the one before.").assertIsDisplayed()
        compose.onNodeWithTag(TAG_FIRST_TIP_CLOSE).performClick()
        compose.onNodeWithTag(TAG_SWIPE_TIP).assertDoesNotExist()
    }

    @Test
    fun each_tip_leaves_by_itself_after_its_own_time() {
        compose.mainClock.autoAdvance = false
        tips()
        compose.mainClock.advanceTimeBy(7_000)
        compose.onNodeWithTag(firstTipTag(FirstTip.RECITE)).assertExists()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag(firstTipTag(FirstTip.MARK)).assertExists()
        compose.mainClock.advanceTimeBy(7_000)
        compose.onNodeWithTag(firstTipTag(FirstTip.MARK)).assertExists()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag(TAG_SWIPE_TIP).assertExists()
        compose.mainClock.advanceTimeBy(8_500)
        compose.onNodeWithTag(TAG_SWIPE_TIP).assertDoesNotExist()
    }

    @Test
    fun the_time_is_counted_from_when_the_player_has_the_screen() {
        compose.mainClock.autoAdvance = false
        inFront = false
        tips()
        compose.mainClock.advanceTimeBy(20_000)
        compose.onNodeWithTag(firstTipTag(FirstTip.RECITE)).assertExists()
        inFront = true
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(7_000)
        compose.onNodeWithTag(firstTipTag(FirstTip.RECITE)).assertExists()
        compose.mainClock.advanceTimeBy(1_500)
        compose.onNodeWithTag(firstTipTag(FirstTip.MARK)).assertExists()
    }

    @Test
    fun every_choice_of_the_taps_menu_does_its_own_thing_and_closes_it() {
        var open by mutableStateOf(true)
        var repeating by mutableStateOf(false)
        var words by mutableStateOf(false)
        var wordView by mutableStateOf(false)
        val chosen = mutableListOf<String>()
        compose.setContent {
            Box(Modifier.fillMaxSize()) {
                if (open) TapMenu(
                    at = Offset(300f, 500f).takeUnless { words },
                    title = "Al-Fatihah · Ayah 2",
                    words = words,
                    wordView = wordView,
                    repeating = repeating,
                    onNext = { chosen += "next" },
                    onRepeat = { chosen += "repeat $it" },
                    pinned = repeating,
                    onTafsir = { chosen += "tafsir" },
                    onWordView = { chosen += "words $it" },
                    onShare = { chosen += "share" },
                    onPin = { chosen += "pin" },
                    onAlways = { chosen += "always" },
                    onDismiss = { open = false },
                )
            }
        }
        compose.onNodeWithText("Al-Fatihah · Ayah 2").assertIsDisplayed()
        compose.onNodeWithText("Play & Repeat").assertIsDisplayed()
        for (tag in listOf(TAG_TAP_NEXT, TAG_TAP_REPEAT, TAG_TAP_TAFSIR, TAG_TAP_WORD_BY_WORD, TAG_TAP_SHARE, TAG_TAP_PIN, TAG_TAP_ALWAYS)) {
            open = true
            compose.waitForIdle()
            compose.onNodeWithTag(tag).assertIsDisplayed().performClick()
            compose.waitForIdle()
            assertEquals(tag, false, open)
        }
        assertEquals(listOf("next", "repeat true", "tafsir", "words true", "share", "pin", "always"), chosen)
        repeating = true
        words = true
        open = true
        compose.waitForIdle()
        compose.onNodeWithText("Next word").assertIsDisplayed()
        compose.onNodeWithText("Next word on every tap").assertIsDisplayed()
        compose.onNodeWithText("Edit pin").assertIsDisplayed()
        compose.onNodeWithText("Stop repeating").performClick()
        compose.waitForIdle()
        assertEquals("repeat false", chosen.last())
        wordView = true
        open = true
        compose.waitForIdle()
        compose.onNodeWithTag(TAG_TAP_WORD_BY_WORD).assertDoesNotExist()
        compose.onNodeWithText("View Full Ayah").performClick()
        compose.waitForIdle()
        assertEquals("words false", chosen.last())
    }
}
