package com.quran.learnedplayer.ui.theme

import android.content.Context
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.quran.learnedplayer.player.PlayerSettings
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.quran.learnedplayer.R
import com.quran.learnedplayer.data.ContentRepository
import com.quran.learnedplayer.data.QuranCoding
import com.quran.learnedplayer.video.QuranPen

/** Default ayah font size (sp) in the inline panel; fullscreen scales this up. */
const val ARABIC_BASE_SIZE = 26f

/** Line-height multiplier applied to any Arabic font size. */
const val ARABIC_LINE_HEIGHT_RATIO = 1.9f

/**
 * Scheherazade New (SIL Open Font License) — a Naskh face in the South-Asian typographic
 * tradition: a mushaf style, and the font of all other Arabic. Verified to cover every
 * codepoint in the bundled Uthmani text, including the Qur'anic annotation marks
 * (U+0610..U+061A, U+06D6..U+06ED), so no glyph falls back to tofu.
 */
val QuranArabicFamily = FontFamily(
    Font(R.font.scheherazade_new, FontWeight.Normal),
)

/**
 * Base style for rendering ayah text. Naskh faces need generous line height — the marks sit
 * well above/below the baseline — hence the 1.9x ratio (the old system font used 1.8x).
 */
val QuranArabicStyle = TextStyle(
    fontFamily = QuranArabicFamily,
    fontSize = ARABIC_BASE_SIZE.sp,
    lineHeight = (ARABIC_BASE_SIZE * ARABIC_LINE_HEIGHT_RATIO).sp,
    textDirection = TextDirection.Rtl,
)

/** How a mushaf style draws words of the Qur'an: its font, and how that font writes them. */
class QuranFace(
    @FontRes val fontRes: Int,
    val family: FontFamily,
    private val coding: QuranCoding? = null,
    /** So that every style's letters are as large at the same size (the catalog's `scale`). */
    val scale: Float = 1f,
) {
    /** True for a font that would misdraw our text as it is. */
    val coded: Boolean get() = coding != null

    /** [text] as it has to be written for this font: for drawing with it, and nothing else. */
    fun draw(text: String): String = coding?.code(text) ?: text

    fun style(sizeSp: Float): TextStyle = QuranArabicStyle.copy(
        fontFamily = family,
        fontSize = (sizeSp * scale).sp,
        lineHeight = (sizeSp * ARABIC_LINE_HEIGHT_RATIO).sp,
    )

    /** The same for a canvas: shared images and videos. Another font than this one gets our text as it is. */
    fun pen(context: Context): QuranPen =
        ResourcesCompat.getFont(context, fontRes)?.let { QuranPen(it, coding, scale) } ?: QuranPen(Typeface.SERIF)
}

/**
 * The mushaf styles: one font per catalog id (`content_catalog.json` "mushafStyles"), the
 * Madinah mushaf's by default. Scheherazade New
 * and Amiri Quran are SIL OFL and draw quran_text.json as it is. The Madinah mushaf font (King Fahd
 * Complex, shipped unmodified as its licence asks) has a coding of its own, so it is only ever used
 * through [QuranFace], never as a family for just any Arabic. Faces that misdraw the Uthmani text —
 * Digital Khatt's Madina breaks صِرَٰطَ at the dagger alif — are not offered; see CLAUDE.md before
 * adding one.
 */
object QuranFonts {
    const val SCHEHERAZADE = "uthmani-scheherazade"
    const val AMIRI = "uthmani-amiri"
    const val MADINAH = "uthmani-madinah"

    private val scheherazade = QuranFace(R.font.scheherazade_new, QuranArabicFamily)
    private val amiri = QuranFace(R.font.amiri_quran, FontFamily(Font(R.font.amiri_quran, FontWeight.Normal)))
    private val madinahFamily = FontFamily(Font(R.font.kfgqpc_hafs, FontWeight.Normal))
    @Volatile private var madinah: QuranFace? = null

    /** [style]'s face, or the default for an id it does not know. */
    fun face(style: String): QuranFace = when (style) {
        AMIRI -> amiri
        SCHEHERAZADE -> scheherazade
        // Without its rules the font would draw wrong marks, so then Scheherazade New draws the text.
        else -> madinah ?: ContentRepository.catalog()?.let { catalog ->
            catalog.coding(MADINAH)?.let { QuranFace(R.font.kfgqpc_hafs, madinahFamily, it, catalog.mushafStyle(MADINAH)?.scale ?: 1f) }
        }?.also { madinah = it } ?: scheherazade
    }
}

/** The chosen mushaf style's face, for words of the Qur'an. Most places want `QuranText` instead. */
@Composable
fun quranFace(): QuranFace {
    val style by PlayerSettings.mushafStyleFlow.collectAsState()
    return QuranFonts.face(style)
}

/**
 * Style for Arabic that is **not** from the Qur'an's text (the welcome's hadith), at an explicit
 * [sizeSp]: the chosen face, or Scheherazade New where that one has a coding of its own.
 */
@Composable
fun arabicStyle(sizeSp: Float): TextStyle =
    (quranFace().takeUnless { it.coded } ?: QuranFonts.face(QuranFonts.SCHEHERAZADE)).style(sizeSp)
