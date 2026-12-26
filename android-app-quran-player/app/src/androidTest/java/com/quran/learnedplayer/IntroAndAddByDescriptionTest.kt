package com.quran.learnedplayer

import com.quran.learnedplayer.ui.settings.TAG_CONTENT_LANGUAGE
import com.quran.learnedplayer.ui.settings.TAG_CONTENT_EDITION
import com.quran.learnedplayer.ui.settings.TAG_CONTENT_TAFSIR
import com.quran.learnedplayer.ui.settings.TAG_CHOICE_LIST
import com.quran.learnedplayer.ui.settings.choiceTag
import com.quran.learnedplayer.ui.settings.contentStyleTag
import com.quran.learnedplayer.ui.settings.contentReciterTag
import com.quran.learnedplayer.data.TranslationStyle
import com.quran.learnedplayer.data.Reciter
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.ui.common.TAG_SOURCES_DIALOG
import com.quran.learnedplayer.ui.home.TAG_ADD_BY_DESCRIPTION
import com.quran.learnedplayer.ui.home.TAG_INTRO_DIALOG
import com.quran.learnedplayer.ui.home.TAG_INTRO_DISMISS
import com.quran.learnedplayer.ui.home.TAG_INTRO_NEXT
import com.quran.learnedplayer.ui.home.TAG_INTRO_SOURCES
import com.quran.learnedplayer.ui.home.TAG_MARK_MANY
import com.quran.learnedplayer.ui.home.introBackgroundTag
import com.quran.learnedplayer.ui.home.introThemeTag
import com.quran.learnedplayer.ui.home.TAG_SURAH_LIST
import com.quran.learnedplayer.ui.home.surahRowTag
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_APPLY
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_FIELD
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_PREVIEW
import com.quran.learnedplayer.ui.surah.markLearnedTag
import com.quran.learnedplayer.video.PlayerBackgrounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IntroAndAddByDescriptionTest : BaseAppTest() {

    private fun openAddByDescription() {
        reachHome()
        composeRule.onNodeWithTag(TAG_MARK_MANY).performClick()
        awaitTag(TAG_ADD_BY_DESCRIPTION)
        composeRule.onNodeWithTag(TAG_ADD_BY_DESCRIPTION).performScrollTo().performClick()
        awaitTag(TAG_DESCRIPTION_FIELD)
    }

    @Test
    fun quick_add_marks_the_ayahs_it_previews() {
        openAddByDescription()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("112, 2:255")
        composeRule.waitForIdle()

        // 4 ayahs of Al-Ikhlas + Ayat al-Kursi.
        composeRule.onNodeWithTag(TAG_DESCRIPTION_PREVIEW)
            .assertTextContains("Will mark 5 ayahs", substring = true)

        composeRule.onNodeWithTag(TAG_DESCRIPTION_APPLY).performClick()
        composeRule.waitForIdle()

        assertEquals(5, LearnedAyahsStore.learnedIds.value.size)
        assertTrue(AyahMapping.surahAyahToGlobal(2, 255) in LearnedAyahsStore.learnedIds.value)
    }

    @Test
    fun added_ayahs_show_as_ticked_in_the_surah_list() {
        openAddByDescription()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("112")
        composeRule.onNodeWithTag(TAG_DESCRIPTION_APPLY).performClick()
        composeRule.waitForIdle()
        // Back to "Mark many ayahs at once", and from there to the surah list. Typing raised the soft
        // keyboard, which takes a Back for itself for as long as it is closing; and a page still fading
        // away ignores Back (AppNav's `back`), so it has to be gone before the next one.
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        val typing = { composeRule.onAllNodes(androidx.compose.ui.test.hasTestTag(TAG_DESCRIPTION_FIELD)).fetchSemanticsNodes().isNotEmpty() }
        for (press in 1..3) {
            if (!typing()) break
            androidx.test.espresso.Espresso.pressBack()
            runCatching { composeRule.waitUntil(5_000) { !typing() } }
        }
        awaitTag(TAG_ADD_BY_DESCRIPTION)
        androidx.test.espresso.Espresso.pressBack()

        awaitTag(TAG_SURAH_LIST)
        composeRule.onNodeWithTag(TAG_SURAH_LIST)
            .performScrollToNode(androidx.compose.ui.test.hasTestTag(surahRowTag(112)))
        // The keyboard raised by typing is still animating away when the list returns, and
        // until it has gone the row can be laid out but not yet on screen.
        val badge = androidx.compose.ui.test.hasTestTag(surahRowTag(112)) and
            androidx.compose.ui.test.hasText("4 learned", substring = true)
        composeRule.waitUntil(10_000) {
            runCatching { composeRule.onNode(badge).assertIsDisplayed() }.isSuccess
        }

        composeRule.onNodeWithTag(surahRowTag(112)).performClick()
        composeRule.waitForIdle()
        // Every ayah of Al-Ikhlas is now marked.
        composeRule.onNodeWithText("4 ayahs · 4 learned").assertIsDisplayed()
    }

    @Test
    fun unreadable_input_is_reported_rather_than_silently_ignored() {
        openAddByDescription()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("112, wibble")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_PREVIEW)
            .assertTextContains("Ignored", substring = true)
    }

    @Test
    fun llm_json_can_be_pasted_straight_in() {
        openAddByDescription()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD)
            .performTextInput("""{"format": "learned-ayahs", "ayahs": ["112", "2:255"]}""")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_DESCRIPTION_APPLY).performClick()
        composeRule.waitForIdle()
        assertEquals(5, LearnedAyahsStore.learnedIds.value.size)
    }

    @Test
    fun the_first_run_guide_walks_six_pages_and_then_never_shows_again() {
        // BaseAppTest pre-dismisses the intro for every other test; opt back in here.
        PlayerSettings.seenIntro = false
        composeRule.activityRule.scenario.recreate()

        // Nothing has to be agreed to first: the guide is the first thing shown.
        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithText("Sahih al-Bukhari 5033", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Make it yours").assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Read and listen").assertIsDisplayed()
        composeRule.onNodeWithText("Saheeh International", substring = true).assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Revise and read").assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Recite & review").assertIsDisplayed()
        composeRule.onNodeWithTag(com.quran.learnedplayer.ui.recite.TAG_RECITE_DEMO).assertIsDisplayed()

        // Marking comes last, so that it leads straight on. Nothing is marked here.
        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Mark what you know").assertIsDisplayed()
        composeRule.onNodeWithText("Begin").assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_DISMISS).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        assertTrue(PlayerSettings.seenIntro)
        // Left as they were.
        assertEquals(PlayerBackgrounds.PLAIN, PlayerSettings.playerBackground)

        // Nothing was marked, so it leads to the surah list; and it does not come back.
        awaitTag(TAG_SURAH_LIST)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_SURAH_LIST)
        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
    }

    @Test
    fun the_guide_sets_the_theme_and_background_and_links_the_sources() {
        PlayerSettings.seenIntro = false
        composeRule.activityRule.scenario.recreate()

        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(introThemeTag(AppTheme.LIGHT)).performClick()
        composeRule.onNodeWithTag(introBackgroundTag(PlayerBackgrounds.MATCHED)).performClick()
        composeRule.waitForIdle()
        // Applied as they are picked.
        assertEquals(AppTheme.LIGHT, PlayerSettings.appTheme)
        assertEquals(PlayerBackgrounds.MATCHED, PlayerSettings.playerBackground)
        assertTrue("a background brings the translation", PlayerSettings.showAyahTranslation)
        // And shown at once, behind the welcome, though no player is on screen yet.
        awaitTag(com.quran.learnedplayer.ui.TAG_PLAYER_BACKGROUND)

        // Read and listen: the translation language, edition, style, tafsir and reciter.
        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_CONTENT_LANGUAGE).performClick()
        composeRule.onNodeWithTag(TAG_CHOICE_LIST).performScrollToNode(hasTestTag(choiceTag("ur")))
        composeRule.onNodeWithTag(choiceTag("ur")).performClick()
        composeRule.waitForIdle()
        assertEquals("ur", PlayerSettings.wordMeaningLanguage)
        composeRule.onNodeWithTag(TAG_CONTENT_EDITION).performClick()
        composeRule.onNodeWithTag(TAG_CHOICE_LIST).performScrollToNode(hasTestTag(choiceTag("qc-54")))
        composeRule.onNodeWithTag(choiceTag("qc-54")).performClick()
        composeRule.waitForIdle()
        assertEquals("qc-54", PlayerSettings.translationEdition)
        // Word meanings and the whole-ayah translation are two switches now.
        if (!PlayerSettings.showWordTranslations) {
            composeRule.onNodeWithTag(com.quran.learnedplayer.ui.settings.TAG_WORD_TRANSLATIONS_TOGGLE).performScrollTo().performClick()
        }
        if (!PlayerSettings.showAyahTranslation) {
            composeRule.onNodeWithTag(com.quran.learnedplayer.ui.settings.TAG_SETTINGS_AYAH_TRANSLATION).performScrollTo().performClick()
        }
        composeRule.onNodeWithTag(TAG_CONTENT_TAFSIR).performScrollTo().performClick()
        composeRule.onNodeWithTag(TAG_CHOICE_LIST).performScrollToNode(hasTestTag(choiceTag("qc-tafsir-160")))
        composeRule.onNodeWithTag(choiceTag("qc-tafsir-160")).performClick()
        composeRule.waitForIdle()
        // The chips scroll sideways inside a page that scrolls down: bring the row up first, or
        // performScrollTo only moves the row and the tap lands below the visible page.
        composeRule.onNodeWithText("Every reciter here has checked word timings", substring = true).performScrollTo()
        composeRule.onNodeWithTag(contentReciterTag(Reciter.AS_SUDAIS)).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("qc-tafsir-160", PlayerSettings.tafsirEdition)
        assertEquals(Reciter.AS_SUDAIS, PlayerSettings.reciter)
        assertTrue(PlayerSettings.showWordTranslations && PlayerSettings.showAyahTranslation)

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_SOURCES).performClick()
        awaitTag(TAG_SOURCES_DIALOG)
        composeRule.onNodeWithText("everyayah.com", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("github.com/yazinsai/tilawa", substring = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Close").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_SOURCES_DIALOG).assertDoesNotExist()
        // Closing the sources leaves the guide where it was.
        composeRule.onNodeWithText("Revise and read").assertIsDisplayed()

        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_NEXT).performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TAG_INTRO_DISMISS).performClick()
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_SURAH_LIST)
        assertEquals(AppTheme.LIGHT, PlayerSettings.appTheme)
        assertEquals(PlayerBackgrounds.MATCHED, PlayerSettings.playerBackground)
    }

    @Test
    fun skipping_the_guide_on_the_first_page_also_marks_it_seen() {
        PlayerSettings.seenIntro = false
        composeRule.activityRule.scenario.recreate()

        awaitTag(TAG_INTRO_DIALOG)
        composeRule.onNodeWithText("Skip").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(TAG_INTRO_DIALOG).assertDoesNotExist()
        assertTrue(PlayerSettings.seenIntro)
    }
}
