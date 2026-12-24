package com.quran.learnedplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.home.TAG_INTRO_DIALOG
import com.quran.learnedplayer.ui.home.TAG_INTRO_NEXT
import com.quran.learnedplayer.ui.home.TAG_MARK_BY_JUZ
import com.quran.learnedplayer.ui.home.TAG_MARK_WHOLE_QURAN
import com.quran.learnedplayer.ui.home.TAG_MARK_WHOLE_QURAN_CONFIRM
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN
import com.quran.learnedplayer.ui.home.TAG_WHOLE_QURAN_UNDO
import com.quran.learnedplayer.ui.home.juzTag
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The whole Qur'an, or a juz, marked in one go: in the welcome and on "Learned Ayahs". */
@RunWith(AndroidJUnit4::class)
class MarkManyTest : BaseAppTest() {
    private val learned get() = LearnedAyahsStore.learnedIds.value

    @Test
    fun the_welcome_marks_the_whole_quran_and_undo_puts_back_what_was_there() {
        LearnedAyahsStore.addAll(listOf(1, 2, 3))
        PlayerSettings.seenIntro = false
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_INTRO_DIALOG)
        repeat(3) {
            composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag(TAG_WHOLE_QURAN).performScrollTo().performClick()
        composeRule.waitForIdle()
        // Undo goes with the page, so a list already in use is asked about first.
        assertEquals(setOf(1, 2, 3), learned)
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(6236, learned.size)
        composeRule.onNodeWithTag(TAG_WHOLE_QURAN_UNDO).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(1, 2, 3), learned)

        composeRule.onNodeWithTag(juzTag(30)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(setOf(1, 2, 3) + Juz.ids(30), learned)
        // The newest list is the one that plays, however quickly the taps came.
        composeRule.waitUntil(10_000) { PlaylistStore.latest?.tracks?.size == 567 }
    }

    @Test
    fun the_manager_asks_before_marking_everything_and_before_clearing_it() {
        reachHome()
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN).performClick()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertEquals(0, learned.size)

        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN).performClick()
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(6236, learned.size)
        composeRule.onNodeWithText("6236 ayahs marked").assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN).performClick()
        composeRule.onNodeWithTag(TAG_MARK_WHOLE_QURAN_CONFIRM).performClick()
        composeRule.waitForIdle()
        assertEquals(0, learned.size)
    }

    @Test
    fun the_manager_marks_by_juz() {
        reachHome()
        composeRule.onNodeWithTag(TAG_MARK_BY_JUZ).performClick()
        composeRule.onNodeWithTag(juzTag(1)).performClick()
        composeRule.waitForIdle()
        assertEquals(Juz.ids(1).toSet(), learned)
        composeRule.onNodeWithTag(juzTag(1)).performClick()
        composeRule.waitForIdle()
        assertEquals(emptySet<Int>(), learned)
    }

    /** All 6236 in one queue: the player must open on it, not freeze or fall over. */
    @Test
    fun the_player_opens_with_every_ayah_marked() {
        LearnedAyahsStore.addAll((1..6236).toList())
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 6236 }
    }

    /** The service keeps the queue it loaded: an ayah picked after marking more must still be that ayah. */
    @Test
    fun an_ayah_picked_after_the_list_grew_is_the_one_shown() {
        LearnedAyahsStore.addAll(Juz.ids(30).toList())
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        composeRule.runOnUiThread { viewModel.refreshPlaylist() }
        composeRule.waitUntil(20_000) { PlayerStateHolder.isServiceReady() && viewModel.uiState.value.tracks.size == 564 }
        composeRule.runOnUiThread { viewModel.addLearned((1..6236).toList()) }
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 6236 }
        composeRule.runOnUiThread { viewModel.selectTrack(PlaylistStore.latest!!.tracks[3]) }
        composeRule.waitUntil(20_000) { viewModel.uiState.value.let { it.tracks.size == 6236 && it.currentTrack?.globalId == 4 } }
    }

    /** With nothing marked the player can only do Full Surah; the first marks bring the learned list. */
    @Test
    fun the_first_marks_switch_to_the_learned_list_and_more_marks_reach_it() {
        lateinit var viewModel: PlayerViewModel
        composeRule.activityRule.scenario.onActivity { viewModel = ViewModelProvider(it)[PlayerViewModel::class.java] }
        composeRule.waitUntil(20_000) { PlaylistStore.latest != null && PlayerSettings.playbackMode == PlaybackMode.FULL_SURAH }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(30).toList()) }
        fun shows(count: Int) = viewModel.uiState.value.let { it.mode == PlaybackMode.REVISE && it.tracks.size == count }
        composeRule.waitUntil(20_000) { PlayerSettings.playbackMode == PlaybackMode.REVISE && shows(564) }
        // The service loads that list; the next juz must reach it as well.
        composeRule.runOnUiThread { viewModel.refreshPlaylist() }
        composeRule.waitUntil(20_000) { PlayerStateHolder.isServiceReady() }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(29).toList()) }
        composeRule.waitUntil(20_000) { shows(564 + 431) }
        // Full Surah chosen with ayahs marked is a choice: marking more keeps it.
        composeRule.runOnUiThread { viewModel.setMode(PlaybackMode.FULL_SURAH) }
        composeRule.runOnUiThread { viewModel.addLearned(Juz.ids(28).toList()) }
        composeRule.waitUntil(20_000) { PlaylistStore.latest?.tracks?.size == 564 + 431 + 137 }
        composeRule.waitForIdle()
        assertEquals(PlaybackMode.FULL_SURAH, PlayerSettings.playbackMode)
    }

    @Test
    fun settings_opens_the_guide_again_and_it_is_not_a_first_run() {
        composeRule.runOnUiThread { PlayerSettings.guideOpen.value = true }
        awaitTag(TAG_INTRO_DIALOG)
        assertEquals(true, PlayerSettings.seenIntro)
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
    }
}
