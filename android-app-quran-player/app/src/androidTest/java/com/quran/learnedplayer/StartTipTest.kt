package com.quran.learnedplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.StartTip
import com.quran.learnedplayer.ui.TAG_EMPTY_BROWSE
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.TAG_TIP_CLOSE
import com.quran.learnedplayer.ui.home.GuidePage
import com.quran.learnedplayer.ui.home.TAG_CHOOSE_KNOWN
import com.quran.learnedplayer.ui.home.guidePageTag
import com.quran.learnedplayer.ui.playbackModeTag
import com.quran.learnedplayer.ui.recite.TAG_RECITE_PANEL
import com.quran.learnedplayer.ui.startTipTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** What the player tells someone who has marked nothing: once each, and never over the ayah. */
@RunWith(AndroidJUnit4::class)
class StartTipTest : BaseAppTest() {
    override fun beforeLaunch() {
        PlayerSettings.seenStartTip = false
        PlayerSettings.seenReciteTip = false
    }

    /** A surah in the player, as one opened from the surah list. Before that the player's own page says what to do. */
    private fun surahOn() {
        awaitTag(TAG_EMPTY_BROWSE)
        gone()
        composeRule.waitUntil(20_000) { PlaylistStore.latest != null }
        composeRule.activityRule.scenario.onActivity { ViewModelProvider(it)[PlayerViewModel::class.java].playSurahFrom(1, 1, persistMode = false) }
        awaitTag(startTipTag(StartTip.START))
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
    }

    private fun press(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }
    private fun gone() = StartTip.entries.forEach { composeRule.onNodeWithTag(startTipTag(it)).assertDoesNotExist() }

    @Test
    fun the_first_tip_makes_room_for_the_ayah_and_does_not_come_back() {
        surahOn()
        val tip = composeRule.onNodeWithTag(startTipTag(StartTip.START)).fetchSemanticsNode().boundsInRoot
        val ayah = composeRule.onNodeWithTag(TAG_FULLSCREEN_WHOLE_AYAH).fetchSemanticsNode().boundsInRoot
        assertTrue("$tip over $ayah", tip.bottom <= ayah.top)
        press(TAG_TIP_CLOSE)
        gone()
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        gone()
    }

    @Test
    fun revising_with_nothing_marked_says_why_it_cannot_and_the_surah_stays() {
        surahOn()
        tapMenuItem(playbackModeTag(PlaybackMode.REVISE))
        composeRule.onNodeWithTag(startTipTag(StartTip.LEARNED)).assertIsDisplayed()
        assertEquals(PlaybackMode.FULL_SURAH, PlayerStateHolder.uiState.value.mode)
        composeRule.onNodeWithTag(TAG_FULLSCREEN_WHOLE_AYAH).assertIsDisplayed()
        press(TAG_CHOOSE_KNOWN)
        awaitTag(guidePageTag(GuidePage.KNOW))
    }

    @Test
    fun recite_and_review_says_once_how_to_have_the_words_hidden() {
        surahOn()
        press(TAG_RECITE)
        awaitTag(startTipTag(StartTip.RECITE))
        composeRule.onNodeWithTag(TAG_RECITE_PANEL).assertIsDisplayed()
        press(TAG_TIP_CLOSE)
        press(TAG_RECITE)
        composeRule.onNodeWithTag(TAG_RECITE_PANEL).assertDoesNotExist()
        press(TAG_RECITE)
        awaitTag(TAG_RECITE_PANEL)
        gone()
    }
}
