package com.quran.learnedplayer

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.ui.home.TAG_ADD_BY_DESCRIPTION
import com.quran.learnedplayer.ui.home.TAG_SURAH_LIST
import com.quran.learnedplayer.ui.home.surahRowTag
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_APPLY
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_FIELD
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_PREVIEW
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddByDescriptionTest : BaseAppTest() {

    private fun openAddByDescription() {
        openMarkMany()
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
}
