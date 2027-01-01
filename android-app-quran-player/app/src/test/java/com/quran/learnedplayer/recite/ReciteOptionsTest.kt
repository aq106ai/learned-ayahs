package com.quran.learnedplayer.recite

import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.recite.ReciteRepeat.AYAH
import com.quran.learnedplayer.recite.ReciteRepeat.OFF
import com.quran.learnedplayer.recite.ReciteRepeat.SURAH
import com.quran.learnedplayer.recite.ReciteUntil.CLEAN
import com.quran.learnedplayer.recite.ReciteUntil.STOP
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The same cases as web-app/tests/unit/reciteOptions.test.js. */
@RunWith(RobolectricTestRunner::class)
class ReciteOptionsTest {
    private val surah = (4..7).map { trackOf(8, it) }
    private val beyond = trackOf(9, 1)
    private val offers = { t: AyahTrack -> ReciteModel.offers(t.surah, t.ayah) } // not 8:6

    private fun around(i: Int, following: AyahTrack? = surah.getOrNull(i + 1) ?: this.beyond, beyond: AyahTrack? = this.beyond) = Around(surah, following, beyond)
    private fun go(repeat: ReciteRepeat, until: ReciteUntil, i: Int, clean: Boolean = true, pass: Pass = Pass(true, clean), around: Around = around(i)) =
        afterAyah(ReciteOptions(repeat = repeat, until = until), surah[i], around, clean, pass, offers)?.ayah

    @Test fun no_repeat_goes_on_and_ends_at_an_ayah_that_is_not_offered() {
        assertEquals(ReciteOptions(ReciteWords.HIDDEN, OFF, STOP), ReciteOptions())
        assertEquals(5, go(OFF, STOP, 0))
        assertEquals(5, go(OFF, STOP, 0, clean = false))
        assertNull(go(OFF, STOP, 1))
        assertNull(go(OFF, STOP, 3, around = around(3, following = null)))
    }

    @Test fun an_ayah_again_until_stopped_or_until_it_had_no_mistake() {
        assertEquals(4, go(AYAH, STOP, 0))
        assertEquals(4, go(AYAH, CLEAN, 0, clean = false))
        assertEquals(5, go(AYAH, CLEAN, 0))
    }

    @Test fun a_surah_again_past_what_is_not_offered_until_a_whole_pass_is_clean() {
        assertEquals(7, go(SURAH, STOP, 1))
        assertEquals(4, go(SURAH, STOP, 3))
        assertEquals(5, go(SURAH, CLEAN, 0, clean = false))
        assertEquals(4, go(SURAH, CLEAN, 3, pass = Pass(whole = true, clean = false)))
        assertEquals(4, go(SURAH, CLEAN, 3, pass = Pass(whole = false, clean = true)))
        assertEquals(1, go(SURAH, CLEAN, 3))
        assertNull(go(SURAH, CLEAN, 3, around = around(3, beyond = null)))
    }

    @Test fun a_way_on_is_offered_after_three_tries_with_a_mistake() {
        fun on(repeat: ReciteRepeat, until: ReciteUntil, tries: Int, i: Int = 0, around: Around = around(i)) =
            wayOn(ReciteOptions(repeat = repeat, until = until), around, tries, offers)?.ayah
        assertNull(on(AYAH, CLEAN, 2))
        assertEquals(5, on(AYAH, CLEAN, 3))
        assertNull(on(AYAH, CLEAN, 3, i = 1))
        assertEquals(1, on(SURAH, CLEAN, 3))
        assertNull(on(SURAH, CLEAN, 3, around = around(0, beyond = null)))
        assertNull(on(AYAH, STOP, 9))
        assertNull(on(OFF, CLEAN, 9))
    }
}
