package com.quran.learnedplayer

import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_NEXT
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.SurahPanelTab
import com.quran.learnedplayer.ui.TAG_OPEN_ACTIONS_MENU
import com.quran.learnedplayer.ui.TAG_PIN
import com.quran.learnedplayer.ui.TAG_PIN_AYAH_MENU
import com.quran.learnedplayer.ui.TAG_PIN_CARD
import com.quran.learnedplayer.ui.TAG_PIN_NAME
import com.quran.learnedplayer.ui.TAG_PIN_NAME_IT
import com.quran.learnedplayer.ui.TAG_PIN_SAVE
import com.quran.learnedplayer.ui.TAG_OPEN_SURAH_PANEL
import com.quran.learnedplayer.ui.pinMoveTag
import com.quran.learnedplayer.ui.pinRowTag
import com.quran.learnedplayer.ui.surahPanelAyahTag
import com.quran.learnedplayer.ui.surahPanelTabTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 4: the player is the default screen once onboarding is done, remembers the last ayah
 * across launches, the surah list goes to any ayah, and an ayah is pinned from the menu.
 */
@RunWith(AndroidJUnit4::class)
class PlayerDefaultScreenTest : BaseAppTest() {

    override fun seedLearnedAyahs(): Set<Int> =
        (1..4).map { AyahMapping.surahAyahToGlobal(112, it) }.toSet()

    @Test
    fun the_player_opens_directly_with_a_learned_list_and_seen_intro() {
        // No reachHome() here on purpose: this is the whole point of the change — with
        // onboarding done, launch lands straight on the reader, not the picker.
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
    }

    @Test
    fun the_last_played_ayah_is_remembered_across_a_restart() {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        composeRule.onNodeWithTag(TAG_FULLSCREEN_NEXT).performClick()
        composeRule.onNodeWithTag(TAG_FULLSCREEN_NEXT).performClick()
        val reached = runCatching {
            composeRule.waitUntil(20_000) {
                composeRule.onAllNodesWithText("Ayah 3", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        }.isSuccess
        if (!reached) {
            // Say where it ended up, so a failure on CI can be diagnosed from the log alone.
            val state = PlayerStateHolder.uiState.value
            fail(
                "never showed Ayah 3: index ${state.currentIndex} of ${state.tracks.size}, " +
                    "track ${state.currentTrack?.globalId}, service ready ${PlayerStateHolder.isServiceReady()}, " +
                    "lastGlobalId ${PlayerSettings.lastGlobalId}, mode ${state.mode}, playing ${state.isPlaying}",
            )
        }
        composeRule.waitForIdle()

        val expected = AyahMapping.surahAyahToGlobal(112, 3)
        // Re-read from disk the way a cold launch would (same idiom as
        // MarkLearnedTest.marked_ayahs_survive_an_activity_restart).
        PlayerSettings.init(InstrumentationRegistry.getInstrumentation().targetContext)
        assertEquals("last position must be persisted, not just in memory", expected, PlayerSettings.lastGlobalId)
    }

    @Test
    fun an_ayah_is_pinned_named_and_the_pin_moved_along() {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        val third = AyahMapping.surahAyahToGlobal(112, 3)
        openTab(SurahPanelTab.LEARNED)
        awaitTag(surahPanelAyahTag(third))
        composeRule.onNodeWithTag(surahPanelAyahTag(third)).performClick()
        composeRule.waitUntil(20_000) {
            composeRule.onAllNodesWithText("Ayah 3", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag(TAG_PIN).assertDoesNotExist()
        pinFromMenu()
        awaitTag(TAG_PIN_CARD)
        composeRule.onNodeWithTag(TAG_PIN).assertExists()
        composeRule.onNodeWithTag(TAG_PIN_NAME_IT).performClick()
        awaitTag(TAG_PIN_NAME)
        composeRule.onNodeWithTag(TAG_PIN_NAME).performTextInput("Morning")
        composeRule.onNodeWithTag(TAG_PIN_SAVE).performClick()
        composeRule.waitForIdle()
        val pin = PinsStore.pins.value.single()
        assertEquals(third to "Morning", pin.ayah to pin.name)

        composeRule.onNodeWithTag(TAG_FULLSCREEN_NEXT).performClick()
        composeRule.waitUntil(20_000) { PlayerStateHolder.uiState.value.currentTrack?.globalId == third + 1 }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_PIN).assertDoesNotExist()
        pinFromMenu()
        awaitTag(pinMoveTag(pin.id))
        composeRule.onNodeWithTag(pinMoveTag(pin.id)).performClick()
        composeRule.waitForIdle()
        assertEquals(listOf(pin.copy(ayah = third + 1)), PinsStore.pins.value)

        // On a pinned ayah the pin itself opens its form.
        composeRule.onNodeWithTag(TAG_PIN).performClick()
        awaitTag(TAG_PIN_SAVE)
        composeRule.onNodeWithTag(TAG_PIN_SAVE).performClick()

        openTab(SurahPanelTab.PINNED)
        awaitTag(pinRowTag(third + 1))
    }

    private fun pinFromMenu() {
        composeRule.onNodeWithTag(TAG_OPEN_ACTIONS_MENU).performClick()
        awaitTag(TAG_PIN_AYAH_MENU)
        composeRule.onNodeWithTag(TAG_PIN_AYAH_MENU).performClick()
        composeRule.waitForIdle()
    }

    private fun openTab(tab: SurahPanelTab) {
        composeRule.onNodeWithTag(TAG_OPEN_SURAH_PANEL).performClick()
        awaitTag(surahPanelTabTag(tab))
        composeRule.onNodeWithTag(surahPanelTabTag(tab)).performClick()
    }

    /**
     * Jumping to a pin must not rewrite the mode the user chose. One that is not learned is
     * the case that bites: it can only be reached by streaming its surah, and the jump used to
     * persist FULL_SURAH — so one tap silently and permanently moved the user off learned-ayahs
     * mode. The session may borrow full-surah to show it; the saved preference may not change.
     */
    @Test
    fun jumping_to_an_unlearned_pin_keeps_the_chosen_playback_mode() {
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)

        // 2:255 is deliberately outside the seeded learned list (surah 112).
        val unlearned = AyahMapping.surahAyahToGlobal(2, 255)
        PinsStore.add(unlearned)
        composeRule.waitForIdle()

        openTab(SurahPanelTab.PINNED)
        awaitTag(pinRowTag(unlearned))
        composeRule.onNodeWithTag(pinRowTag(unlearned)).performClick()
        composeRule.waitForIdle()

        assertEquals(
            "going to a pin must not overwrite the saved playback mode",
            PlaybackMode.REVISE,
            PlayerSettings.playbackMode,
        )
    }
}
