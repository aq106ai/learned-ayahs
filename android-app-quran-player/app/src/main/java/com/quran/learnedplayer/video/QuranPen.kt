package com.quran.learnedplayer.video

import android.graphics.Typeface
import com.quran.learnedplayer.data.QuranCoding

/**
 * Draws words of the Qur'an on a canvas: a mushaf style's font, together with how that font writes
 * them (null: as they are), so that one can't be handed over without the other. `QuranFace.pen`
 * makes the chosen style's.
 */
class QuranPen(val typeface: Typeface, private val coding: QuranCoding? = null, private val scale: Float = 1f) {
    /** The text size to set for letters as large as any other style's at [sizePx]. */
    fun size(sizePx: Float): Float = sizePx * scale

    /** [text] as [typeface] has to be given it: to be drawn, never kept. */
    fun draw(text: String): String = coding?.code(text) ?: text
}
