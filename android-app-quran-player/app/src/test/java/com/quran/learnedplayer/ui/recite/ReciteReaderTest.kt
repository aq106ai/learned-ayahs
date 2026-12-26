package com.quran.learnedplayer.ui.recite

import com.quran.learnedplayer.ui.theme.DarkGreenPalette
import com.quran.learnedplayer.ui.theme.LightGreenPalette
import com.quran.learnedplayer.ui.theme.contrastRatio
import com.quran.learnedplayer.ui.theme.paletteFor
import com.quran.learnedplayer.video.VideoThemes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sums; on a device ReciteReaderTest checks the whole of it. */
class ReciteReaderTest {
    @Test fun a_word_has_a_line_around_it_or_is_in_the_middle() {
        assertNull("in sight already", scrollToSee(top = 300, height = 50, now = 200, view = 400))
        assertEquals("below", 50, scrollToSee(top = 350, height = 50, now = 0, view = 400))
        assertEquals("above", 250, scrollToSee(top = 300, height = 50, now = 280, view = 400))
        assertEquals("no room for the lines", 275, scrollToSee(top = 300, height = 50, now = 0, view = 100))
        assertNull(scrollToSee(top = 300, height = 50, now = 275, view = 100))
        assertEquals("taller than the room: from its top", 300, scrollToSee(top = 300, height = 50, now = 0, view = 40))
    }

    @Test fun covered_words_have_an_edge_that_shows_on_a_light_page() {
        for (scene in VideoThemes.all.flatMap { it.variants }) {
            val light = paletteFor(scene, light = true)
            assertTrue(scene.kind.name, contrastRatio(coveredLine(light)!!, light.panel) >= 3f)
            assertNull(coveredLine(paletteFor(scene)))
        }
    }

    /** On the page's own colour (Word), whatever picture is behind it. */
    @Test fun dimmed_words_can_be_read_on_every_page_and_are_plainly_dimmer() {
        val scenes = VideoThemes.all.flatMap { it.variants }
        for (palette in listOf(DarkGreenPalette, LightGreenPalette) + scenes.map { paletteFor(it) } + scenes.map { paletteFor(it, light = true) }) {
            val dim = contrastRatio(toReadColour(palette), palette.bg)
            assertTrue("$dim", dim >= 4.5f)
            assertTrue(contrastRatio(palette.textPrimary, palette.bg) > dim * 1.4f)
        }
    }
}
