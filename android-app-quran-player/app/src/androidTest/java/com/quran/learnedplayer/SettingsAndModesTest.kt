package com.quran.learnedplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.ui.TAG_EXPAND_PANEL
import com.quran.learnedplayer.ui.TAG_OPEN_SETTINGS
import com.quran.learnedplayer.ui.repeatModeTag
import com.quran.learnedplayer.ui.revisionDelayTag
import com.quran.learnedplayer.ui.settings.TAG_SETTINGS_SCREEN
import com.quran.learnedplayer.ui.settings.TAG_SWIPE_TO_NAVIGATE_TOGGLE
import com.quran.learnedplayer.ui.settings.tapChoiceTag
import com.quran.learnedplayer.player.TapChoice
import com.quran.learnedplayer.ui.settings.appThemeTag
import com.quran.learnedplayer.ui.settings.reciterTag
import com.quran.learnedplayer.ui.theme.DarkGreenPalette
import com.quran.learnedplayer.ui.theme.LightGreenPalette
import com.quran.learnedplayer.ui.theme.currentPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsAndModesTest : BaseAppTest() {

    private fun openSettings() {
        awaitTag("open_actions_menu")
        composeRule.onNodeWithTag("open_actions_menu").performClick()
        composeRule.onNodeWithTag(TAG_OPEN_SETTINGS).performClick()
        awaitTag(TAG_SETTINGS_SCREEN)
    }

    @Test
    fun revision_delay_choice_persists() {
        // The pause control lives only on the player now; it only shows once repeat=Ayah
        // is selected, so the player is already the default screen here.
        awaitTag(TAG_EXPAND_PANEL)
        composeRule.onNodeWithTag(TAG_EXPAND_PANEL).performClick()
        composeRule.onNodeWithTag(repeatModeTag(RepeatMode.AYAH)).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(revisionDelayTag(5)).performClick()
        composeRule.waitForIdle()
        assertEquals(5, PlayerSettings.revisionDelaySeconds)
    }

    @Test
    fun default_reciter_is_maher_and_switching_persists() {
        // The reciter is picked in the player's own controls, not in Settings.
        assertEquals(Reciter.MAHER_AL_MUAIQLY, PlayerSettings.reciter)
        awaitTag(com.quran.learnedplayer.ui.TAG_EXPAND_PANEL)
        composeRule.onNodeWithTag(com.quran.learnedplayer.ui.TAG_EXPAND_PANEL).performClick()
        awaitTag(com.quran.learnedplayer.ui.TAG_PLAYER_RECITER)
        composeRule.onNodeWithTag(com.quran.learnedplayer.ui.TAG_PLAYER_RECITER).performScrollTo().performClick()
        awaitTag(reciterTag(Reciter.AL_HUSARY))
        composeRule.onNodeWithTag(reciterTag(Reciter.AL_HUSARY)).performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(Reciter.AL_HUSARY, PlayerSettings.reciter)
        // Audio URLs must follow the choice, or playback would still stream the old voice.
        assertTrue(AyahMapping.remoteUrl(1, 1).contains("Husary_128kbps"))
    }

    @Test
    fun switching_the_theme_from_dark_to_light_applies_and_persists() {
        // The theme is chosen with the background, from the three dots in the player. AppReset starts
        // in Dark; a new install's Light default is PlayerSettingsThemeTest's.
        assertEquals(AppTheme.DARK, PlayerSettings.appTheme)
        assertEquals(DarkGreenPalette, currentPalette)

        tapMenuItem(com.quran.learnedplayer.ui.TAG_OPEN_BACKGROUND)
        awaitTag(com.quran.learnedplayer.ui.player.TAG_BACKGROUND_SHEET)
        composeRule.onNodeWithTag(appThemeTag(AppTheme.LIGHT)).performClick()
        composeRule.waitForIdle()

        assertEquals(AppTheme.LIGHT, PlayerSettings.appTheme)
        // The palette is what every screen actually reads — it must follow the setting.
        assertEquals(LightGreenPalette, currentPalette)
    }

    @Test
    fun swipe_to_navigate_toggle_persists() {
        openSettings()
        assertTrue(PlayerSettings.swipeToNavigate)

        composeRule.onNodeWithTag(TAG_SWIPE_TO_NAVIGATE_TOGGLE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(false, PlayerSettings.swipeToNavigate)

        composeRule.onNodeWithTag(TAG_SWIPE_TO_NAVIGATE_TOGGLE).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(PlayerSettings.swipeToNavigate)
    }

    @Test
    fun every_answer_to_a_tap_can_be_had_from_any_other() {
        openSettings()
        assertEquals(TapChoice.NEXT, PlayerSettings.tapChoice)
        for (choice in listOf(TapChoice.NOTHING, TapChoice.OPTIONS, TapChoice.NEXT, TapChoice.NOTHING, TapChoice.NEXT)) {
            composeRule.onNodeWithTag(tapChoiceTag(choice)).performScrollTo().performClick()
            composeRule.waitForIdle()
            assertEquals(choice, PlayerSettings.tapChoice)
        }
    }

    @Test
    fun playback_mode_and_repeat_mode_are_independent_axes() {
        // Guards the core feature set against the UI rework: two orthogonal enums, not four
        // flat modes.
        assertEquals(3, PlaybackMode.entries.size)
        assertEquals(
            listOf("Learned ayahs", "Full surah", "Word by word"),
            PlaybackMode.entries.map { it.label },
        )
        assertEquals(3, RepeatMode.entries.size)
        assertEquals(
            listOf("Off", "Surah", "Ayah"),
            RepeatMode.entries.map { it.label },
        )
    }
}
