package com.quran.learnedplayer

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.player.TapChoice
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.FirstTip
import com.quran.learnedplayer.ui.TAG_FIRST_TIP_CLOSE
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.TAG_OPEN_BACKGROUND
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.TAG_SWIPE_TIP
import com.quran.learnedplayer.ui.TAG_TAP_ALWAYS
import com.quran.learnedplayer.ui.TAG_TAP_FULL_AYAH
import com.quran.learnedplayer.ui.TAG_TAP_NEXT
import com.quran.learnedplayer.ui.TAG_AYAH_OPTIONS
import com.quran.learnedplayer.ui.TAG_OPEN_ACTIONS_MENU
import com.quran.learnedplayer.ui.TAG_OPEN_TAFSIR
import com.quran.learnedplayer.ui.TAG_PIN_AYAH_MENU
import com.quran.learnedplayer.ui.TAG_SHARE
import com.quran.learnedplayer.ui.TAG_TAP_PIN
import com.quran.learnedplayer.ui.TAG_TAP_REPEAT
import com.quran.learnedplayer.ui.TAG_TAP_SHARE
import com.quran.learnedplayer.ui.TAG_TAP_WORD_BY_WORD
import com.quran.learnedplayer.ui.TAG_TOGGLE_WORD_BY_WORD
import com.quran.learnedplayer.ui.TAG_VIEW_FULL_AYAH
import com.quran.learnedplayer.ui.TAG_WORD_COUNTER
import com.quran.learnedplayer.ui.TAG_WORD_MEANINGS_MENU
import com.quran.learnedplayer.ui.TAG_WORD_PAGER
import com.quran.learnedplayer.ui.player.TAG_SHARE_DIALOG
import com.quran.learnedplayer.ui.firstTipTag
import com.quran.learnedplayer.ui.recite.TAG_RECITE_PANEL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What someone new meets in the player: the tips, what a tap on the ayah asks, and the menu by press and hold. */
@RunWith(AndroidJUnit4::class)
class FirstStepsFlowTest : BaseAppTest() {
    override fun beforeLaunch() {
        PlayerSettings.seenStartTip = false
        PlayerSettings.seenSwipeTip = false
        PlayerSettings.tapAsks = true
    }

    private val state get() = PlayerStateHolder.uiState.value
    private val ayah get() = state.currentTrack!!.ayah
    private val reader get() = composeRule.onNodeWithTag(TAG_FULLSCREEN_WHOLE_AYAH)

    /** Al-Fatihah in the player, silent. */
    private fun surahOn() {
        composeRule.waitUntil(20_000) { PlaylistStore.latest != null }
        composeRule.activityRule.scenario.onActivity {
            ViewModelProvider(it)[PlayerViewModel::class.java].playSurahFrom(1, 2, persistMode = true, startPlayback = false)
        }
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.waitUntil(10_000) { state.ayahWords.isNotEmpty() }
        composeRule.waitForIdle()
    }

    private fun press(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    /** A tap, and one of the answers. */
    private fun choose(tag: String) {
        reader.performClick()
        awaitTag(tag)
        press(tag)
    }

    private fun gone(tag: String) = composeRule.onNodeWithTag(tag).assertDoesNotExist()

    @Test
    fun the_tips_come_one_after_the_other_and_only_once() {
        surahOn()
        awaitTag(firstTipTag(FirstTip.RECITE))
        val mic = composeRule.onNodeWithTag(TAG_RECITE).fetchSemanticsNode().boundsInRoot
        val tip = composeRule.onNodeWithTag(firstTipTag(FirstTip.RECITE)).fetchSemanticsNode().boundsInRoot
        assertTrue("$tip under $mic", tip.top >= mic.bottom && tip.left <= mic.right)
        press(TAG_FIRST_TIP_CLOSE)
        awaitTag(firstTipTag(FirstTip.MARK))
        press(TAG_FIRST_TIP_CLOSE)
        awaitTag(TAG_SWIPE_TIP)
        press(TAG_FIRST_TIP_CLOSE)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.waitForIdle()
        FirstTip.entries.forEach { gone(firstTipTag(it)) }
        gone(TAG_SWIPE_TIP)
    }

    @Test
    fun reciting_ends_the_tips() {
        surahOn()
        awaitTag(firstTipTag(FirstTip.RECITE))
        press(TAG_RECITE)
        awaitTag(TAG_RECITE_PANEL)
        FirstTip.entries.forEach { gone(firstTipTag(it)) }
    }

    @Test
    fun a_tap_shows_the_options_until_always_is_chosen() {
        surahOn()
        reader.performClick()
        awaitTag(TAG_TAP_NEXT)
        assertEquals("nothing until it is chosen", 2, ayah)
        press(TAG_TAP_NEXT)
        composeRule.waitUntil(10_000) { ayah == 3 }
        assertTrue(PlayerSettings.tapAsks)
        choose(TAG_TAP_ALWAYS)
        composeRule.waitUntil(10_000) { ayah == 4 }
        assertFalse(PlayerSettings.tapAsks)
        reader.performClick()
        composeRule.waitUntil(10_000) { ayah == 5 }
        gone(TAG_TAP_NEXT)
    }

    @Test
    fun the_ayah_repeats_until_it_is_told_not_to() {
        surahOn()
        choose(TAG_TAP_REPEAT)
        composeRule.waitUntil(10_000) { state.repeatMode == RepeatMode.AYAH }
        assertEquals(2, ayah)
        choose(TAG_TAP_REPEAT)
        composeRule.waitUntil(10_000) { state.repeatMode == RepeatMode.OFF }
        composeRule.runOnIdle { PlayerStateHolder.pause() }
    }

    @Test
    fun what_is_about_the_ayah_is_in_its_options_and_in_the_three_dots_when_a_tap_does_something_else() {
        val aboutTheAyah = listOf(TAG_TOGGLE_WORD_BY_WORD, TAG_PIN_AYAH_MENU, TAG_OPEN_TAFSIR, TAG_SHARE)
        surahOn()
        press(TAG_OPEN_ACTIONS_MENU)
        awaitTag(TAG_AYAH_OPTIONS)
        aboutTheAyah.forEach(::gone)
        press(TAG_AYAH_OPTIONS)
        awaitTag(TAG_TAP_SHARE)
        gone(TAG_AYAH_OPTIONS)
        press(TAG_TAP_SHARE)
        awaitTag(TAG_SHARE_DIALOG)
        composeRule.onNodeWithText("Close").performClick()
        choose(TAG_TAP_PIN)
        composeRule.waitUntil(5_000) { PinsStore.at(state.currentTrack!!.globalId).size == 1 }
        for (choice in listOf(TapChoice.NEXT, TapChoice.NOTHING)) {
            composeRule.runOnIdle { PlayerSettings.tapChoice = choice }
            press(TAG_OPEN_ACTIONS_MENU)
            awaitTag(TAG_SHARE)
            aboutTheAyah.forEach { composeRule.onNodeWithTag(it).assertExists() }
            gone(TAG_AYAH_OPTIONS)
            press(TAG_WORD_MEANINGS_MENU)
        }
        reader.performClick()
        composeRule.waitForIdle()
        gone(TAG_TAP_NEXT)
        assertEquals("a tap does nothing", 2, ayah)
        composeRule.runOnIdle { PlayerSettings.tapChoice = TapChoice.OPTIONS }
        composeRule.waitForIdle()
        choose(TAG_TAP_NEXT)
        composeRule.waitUntil(10_000) { ayah == 3 }
    }

    private fun word(counter: String) = composeRule.waitUntil(10_000) {
        composeRule.onAllNodes(hasTestTag(TAG_WORD_COUNTER) and hasText(counter)).fetchSemanticsNodes().isNotEmpty()
    }

    @Test
    fun one_word_at_a_time_a_tap_shows_the_options_of_the_word() {
        surahOn()
        choose(TAG_TAP_WORD_BY_WORD)
        awaitTag(TAG_WORD_PAGER)
        word("1 / 4")
        reader.performClick()
        awaitTag(TAG_TAP_NEXT)
        word("1 / 4") // no step yet
        composeRule.onNodeWithText("Next word").assertExists()
        composeRule.onNodeWithText("word 1", substring = true).assertExists()
        composeRule.onNodeWithTag(TAG_TAP_FULL_AYAH).assertExists()
        press(TAG_TAP_NEXT)
        word("2 / 4")
        // What is in the options is not in the three dots, and they lead to them.
        press(TAG_OPEN_ACTIONS_MENU)
        awaitTag(TAG_AYAH_OPTIONS)
        listOf(TAG_VIEW_FULL_AYAH, TAG_PIN_AYAH_MENU, TAG_OPEN_TAFSIR, TAG_SHARE).forEach(::gone)
        press(TAG_AYAH_OPTIONS)
        awaitTag(TAG_TAP_ALWAYS)
        press(TAG_TAP_ALWAYS)
        word("3 / 4")
        reader.performClick()
        word("4 / 4")
        gone(TAG_TAP_NEXT)
        // And there is a way back from every place.
        press(TAG_OPEN_ACTIONS_MENU)
        press(TAG_VIEW_FULL_AYAH)
        gone(TAG_WORD_PAGER)
        composeRule.runOnIdle { PlayerSettings.tapChoice = TapChoice.OPTIONS }
        choose(TAG_TAP_WORD_BY_WORD)
        awaitTag(TAG_WORD_PAGER)
        choose(TAG_TAP_FULL_AYAH)
        gone(TAG_WORD_PAGER)
    }

    @Test
    fun the_word_that_was_tapped_repeats_and_not_another() {
        surahOn()
        choose(TAG_TAP_WORD_BY_WORD)
        awaitTag(TAG_WORD_PAGER)
        word("1 / 4")
        repeat(2) { choose(TAG_TAP_NEXT) }
        word("3 / 4")
        choose(TAG_TAP_REPEAT)
        composeRule.waitUntil(10_000) { PlayerSettings.repeatWord && state.wordPlayback && PlayerStateHolder.isServiceReady() }
        composeRule.waitUntil(10_000) { state.currentWordIndex == 2 }
        composeRule.waitForIdle()
        word("3 / 4")
        assertEquals(2, ayah)
        composeRule.runOnIdle { PlayerStateHolder.pause() }
        choose(TAG_TAP_REPEAT) // which stops it
        composeRule.waitUntil(10_000) { !PlayerSettings.repeatWord && !state.wordPlayback }
        word("3 / 4")
        assertEquals(RepeatMode.OFF, state.repeatMode)
    }

    @Test
    fun an_open_menu_stays_when_the_word_or_the_ayah_moves_on() {
        surahOn()
        for (words in listOf(false, true)) {
            composeRule.runOnIdle { PlayerSettings.wordView = words }
            composeRule.waitForIdle()
            val from = ayah
            reader.performClick()
            awaitTag(TAG_TAP_NEXT)
            if (words) composeRule.runOnIdle { PlayerStateHolder.stepWord(1) }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TAG_TAP_NEXT).assertExists()
            composeRule.activityRule.scenario.onActivity {
                val model = ViewModelProvider(it)[PlayerViewModel::class.java]
                PlayerStateHolder.skippingWordStep { model.skipAyah(true) } // as the sound does, and not a word's step
            }
            composeRule.waitUntil(10_000) { ayah != from }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TAG_TAP_NEXT).assertExists()
            press(TAG_TAP_NEXT)
            assertEquals("it is there already", from + 1, ayah)
        }
    }

    @Test
    fun a_swipe_asks_nothing_and_press_and_hold_opens_the_three_dots() {
        surahOn()
        reader.performTouchInput { swipeRight() }
        composeRule.waitUntil(10_000) { ayah == 3 }
        gone(TAG_TAP_NEXT)
        composeRule.waitForIdle()
        reader.performTouchInput { longClick(durationMillis = 900) }
        awaitTag(TAG_OPEN_BACKGROUND)
        gone(TAG_TAP_NEXT)
        assertEquals("letting go is not a tap", 3, ayah)
    }
}
