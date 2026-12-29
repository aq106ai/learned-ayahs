package com.quran.learnedplayer.ui.home

import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Juz
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The welcome guide's rules; the web's tests/unit/welcome.test.js has the same cases. */
class WelcomeRulesTest {
    private val none = emptySet<Int>()

    @Test
    fun three_steps_and_back_goes_one_step_back() {
        assertEquals(listOf(1, 2, 2, 3), GuidePage.entries.map { it.step })
        assertNull(GuidePage.WHAT.back)
        assertEquals(GuidePage.WHAT, GuidePage.KNOW.back)
        assertEquals(GuidePage.KNOW, GuidePage.MORE.back)
        assertEquals(GuidePage.KNOW, GuidePage.START.back)
    }

    @Test
    fun the_choices_are_what_they_are_called() {
        assertEquals((1..7).toList(), GuideChoice.FATIHA.ids)
        assertEquals(105 to 1, AyahMapping.globalToSurahAyah(GuideChoice.LAST_10.ids.first()))
        assertEquals(114 to 6, AyahMapping.globalToSurahAyah(GuideChoice.LAST_10.ids.last()))
        assertEquals(10, GuideChoice.LAST_10.ids.map { AyahMapping.globalToSurahAyah(it).first }.distinct().size)
        assertEquals(Juz.ids(30).toList(), GuideChoice.JUZ_30.ids)
        assertEquals(6236, GuideChoice.WHOLE.ids.size)
    }

    @Test
    fun a_second_tap_takes_away_only_what_the_first_one_added() {
        val juz30 = GuideChoice.JUZ_30.ids
        val ten = GuideChoice.LAST_10.ids.toSet()
        val first = tapChoice(juz30, learned = ten, had = none, mine = null)
        assertEquals(juz30.filter { it !in ten }, first.add)
        assertEquals(first.add, first.mine)
        val second = tapChoice(juz30, learned = juz30.toSet(), had = none, mine = first.mine)
        assertEquals(ChoiceTap(emptyList(), first.add, null), second)
    }

    @Test
    fun what_was_marked_before_the_guide_is_never_taken_away() {
        val fatiha = GuideChoice.FATIHA.ids
        assertEquals(ChoiceTap(emptyList(), emptyList(), null), tapChoice(fatiha, fatiha.toSet(), fatiha.toSet(), null))
        // Full because of another way of marking in the guide: cleared, but for the older marks.
        assertEquals(ChoiceTap(emptyList(), listOf(3, 4, 5, 6, 7), null), tapChoice(fatiha, fatiha.toSet(), setOf(1, 2), null))
        assertEquals(listOf(3, 4, 5, 6, 7), tapChoice(fatiha, setOf(1, 2), setOf(1, 2), null).add)
    }

    @Test
    fun skip_opens_the_surah_list_unless_there_is_something_to_revise() {
        assertEquals(GuideEnd.SURAHS, skipEnd(firstRun = true, learned = none))
        assertEquals(GuideEnd.PLAYER, skipEnd(firstRun = true, learned = setOf(1)))
        assertEquals(GuideEnd.STAY, skipEnd(firstRun = false, learned = none))
        assertEquals(GuideEnd.STAY, skipEnd(firstRun = false, learned = setOf(1)))
    }
}
