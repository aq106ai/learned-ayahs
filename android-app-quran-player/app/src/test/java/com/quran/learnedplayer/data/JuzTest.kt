package com.quran.learnedplayer.data

import com.quran.learnedplayer.ui.home.toggleJuz
import org.junit.Assert.assertEquals
import org.junit.Test

/** The web's tests/unit/quran.test.js holds the same. */
class JuzTest {
    @Test
    fun the_thirty_juz_cover_every_ayah_once_and_in_order() {
        assertEquals((1..6236).toList(), Juz.all.flatMap { Juz.ids(it) })
        assertEquals(30, Juz.all.count())
    }

    @Test
    fun juz_begin_where_the_mushaf_begins_them() {
        assertEquals(AyahMapping.surahAyahToGlobal(2, 142), Juz.ids(2).first)
        assertEquals(AyahMapping.surahAyahToGlobal(36, 27), Juz.ids(22).last)
        assertEquals(
            listOf(148, 111, 126, 131, 124, 110, 149, 142, 159, 127, 151, 170, 154, 227, 185, 269, 190, 202, 339, 171, 178, 169, 357, 175, 246, 195, 399, 137, 431, 564),
            Juz.all.map { Juz.ids(it).count() },
        )
    }

    @Test
    fun a_partly_marked_juz_is_completed_and_a_full_one_cleared() {
        var learned = setOf(Juz.ids(30).first, 1)
        val tap = { toggleJuz(30, learned, { learned = learned + it }, { learned = learned - it.toSet() }) }
        tap()
        assertEquals(565, learned.size)
        tap()
        assertEquals(setOf(1), learned)
    }
}
