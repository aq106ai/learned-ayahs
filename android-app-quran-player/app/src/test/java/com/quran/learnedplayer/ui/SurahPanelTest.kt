package com.quran.learnedplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.Pin
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.ui.home.TAG_CHOOSE_KNOWN
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The surah list on a small phone, as wide as it is there. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w320dp-h568dp")
class SurahPanelTest {
    @get:Rule val compose = createComposeRule()

    private fun id(surah: Int, ayah: Int) = AyahMapping.surahAyahToGlobal(surah, ayah)
    private fun track(surah: Int, ayah: Int) =
        AyahTrack(0, id(surah, ayah), surah, ayah, AyahMapping.ayahFilename(surah, ayah), AyahMapping.remoteUrl(surah, ayah))

    private var current by mutableStateOf<AyahTrack?>(null)
    private var pins by mutableStateOf(emptyList<Pin>())
    private val asked = mutableListOf<String>()

    private fun open(learned: Set<Int>, at: AyahTrack?, revising: Boolean = true) {
        current = at
        compose.setContent {
            Box(Modifier.width(275.dp)) {
                SurahPanel(
                    learnedIds = learned,
                    pins = pins,
                    current = current,
                    revising = revising,
                    onGoToLearned = { asked += "learned $it" },
                    onGoTo = { surah, ayah -> asked += "all $surah:$ayah" },
                    onGoToPin = { asked += "pin $it" },
                    onPinNow = { pins = pins + Pin("p1", current!!.globalId) },
                    onEditPin = { asked += "edit ${it.label}" },
                    onOpenSections = { asked += "sections" },
                    onChoose = { asked += "choose" },
                    onMark = { asked += "mark" },
                    onDismiss = {},
                )
            }
        }
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performClick()

    @Test
    fun a_long_surah_comes_fifty_numbers_at_a_time() {
        val all = { _: Int -> (1..286).toList() }
        val entries = surahPanelEntries(listOf(1, 2), all, mapOf(2 to 255), columns = 5)
        assertEquals(listOf(SurahPanelEntry.Head(1), SurahPanelEntry.Head(2)), entries.take(2))
        assertEquals(SurahPanelEntry.Blocks(2, listOf(1, 51, 101, 151, 201, 251), shown = 251), entries[2])
        assertEquals((251..286).toList(), entries.drop(3).flatMap { (it as SurahPanelEntry.Ayahs).ayahs })
        assertEquals(8, entries.drop(3).size)
    }

    @Test
    fun a_short_list_of_a_long_surah_needs_no_stretches() {
        val some = listOf(1, 2, 255, 256)
        assertEquals(
            listOf(SurahPanelEntry.Head(2), SurahPanelEntry.Ayahs(2, some)),
            surahPanelEntries(listOf(2), { some }, mapOf(2 to 255), columns = 5),
        )
    }

    @Test
    fun it_opens_on_learned_at_the_ayah_the_player_is_on() {
        open((1..200).map { id(2, it) }.toSet() + id(2, 255) + id(112, 1), track(2, 180))
        compose.onNodeWithTag(surahPanelTabTag(SurahPanelTab.LEARNED)).assertIsSelected()
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 180))).assertIsDisplayed().assertIsSelected()
        // It moves on with the player, into the next stretch too.
        current = track(2, 255)
        compose.waitForIdle()
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 255))).assertIsDisplayed()
        tap(surahPanelAyahTag(id(2, 255)))
        assertEquals(listOf("learned ${id(2, 255)}"), asked)
    }

    @Test
    fun another_stretch_of_the_surah_being_played_stays_open_while_it_plays_on() {
        open((1..200).map { id(2, it) }.toSet(), track(2, 5))
        tap(surahPanelBlockTag(101))
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 101))).assertIsDisplayed()
        current = track(2, 6)
        compose.waitForIdle()
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 101))).assertIsDisplayed()
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 6))).assertDoesNotExist()
    }

    @Test
    fun a_surah_folded_away_stays_folded_while_it_plays_on() {
        open((1..20).map { id(2, it) }.toSet(), track(2, 5))
        tap(surahPanelUnfoldTag(2))
        current = track(2, 6)
        compose.waitForIdle()
        compose.onNodeWithTag(surahPanelAyahTag(id(2, 6))).assertDoesNotExist()
    }

    @Test
    fun an_ayah_can_be_typed_in_all_surahs() {
        open(setOf(id(112, 1)), track(112, 1))
        tap(surahPanelTabTag(SurahPanelTab.ALL))
        compose.onNodeWithTag(TAG_SURAH_PANEL_SEARCH).performTextInput("2:255")
        tap(TAG_SURAH_PANEL_AYAH)
        assertEquals(listOf("all 2:255"), asked)
    }

    @Test
    fun one_that_is_not_marked_is_found_from_learned_by_way_of_all_surahs() {
        open(setOf(id(112, 1)), track(112, 1))
        compose.onNodeWithTag(TAG_SURAH_PANEL_SEARCH).performTextInput("falaq")
        compose.onNodeWithText("Search all surahs").performClick()
        tap(surahPanelUnfoldTag(113))
        tap(surahPanelAyahTag(id(113, 2)))
        assertEquals(listOf("all 113:2"), asked)
    }

    @Test
    fun with_nothing_marked_it_opens_on_all_surahs_and_learned_says_how_to_begin() {
        open(emptySet(), track(1, 1), revising = false)
        compose.onNodeWithTag(surahPanelTabTag(SurahPanelTab.ALL)).assertIsSelected()
        compose.onNodeWithTag(TAG_MANAGE_AYAHS).assertIsDisplayed()
        tap(surahPanelTabTag(SurahPanelTab.LEARNED))
        compose.onNodeWithTag(TAG_MANAGE_AYAHS).assertDoesNotExist()
        tap(TAG_CHOOSE_KNOWN)
        assertEquals(listOf("choose"), asked)
    }

    @Test
    fun the_pins_have_a_tab_while_there_are_any() {
        open(setOf(id(112, 1)), track(112, 1))
        compose.onNodeWithTag(surahPanelTabTag(SurahPanelTab.PINNED)).assertDoesNotExist()
        pins = listOf(Pin("p9", id(2, 255), "Where I stopped with my class before Fajr"))
        tap(surahPanelTabTag(SurahPanelTab.PINNED))
        compose.onNodeWithText("Al-Baqarah · Ayah 255").assertIsDisplayed()
        tap(TAG_PIN_NOW)
        compose.onNodeWithTag(TAG_PIN_NOW).assertDoesNotExist()
        tap(pinRowTag(id(112, 1)))
        tap(pinEditTag(id(112, 1)))
        assertEquals(listOf("pin ${id(112, 1)}", "edit Al-Ikhlas · Ayah 1"), asked)
        pins = emptyList()
        compose.onNodeWithTag(surahPanelTabTag(SurahPanelTab.LEARNED)).assertIsSelected()
        compose.onNodeWithTag(surahPanelTabTag(SurahPanelTab.PINNED)).assertDoesNotExist()
    }

    @Test
    fun a_surah_is_found_by_number_or_by_either_name() {
        assertEquals(listOf(113), (1..114).filter { SurahNames.matches(it, "falaq") })
        assertEquals(listOf(113), (1..114).filter { SurahNames.matches(it, "الفلق") })
        assertEquals(listOf(2), (1..114).filter { SurahNames.matches(it, "البقرہ") })
        assertEquals(listOf(11), (1..114).filter { SurahNames.matches(it, "11") })
        assertTrue((1..114).all { SurahNames.matches(it, " ") })
        assertEquals(listOf(36), (1..114).filter { SurahNames.matches(it, "٣٦") })
        assertEquals(listOf(55), (1..114).filter { SurahNames.matches(it, "الرحمٰن") })
        // From its first letters on, with "the" in front.
        for (surah in 1..114) {
            val name = SurahNames.arabic(surah)
            for (n in 1..name.length) assertTrue("$surah: ${name.take(n)}", SurahNames.matches(surah, name.take(n)))
        }
    }
}
