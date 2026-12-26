package com.quran.learnedplayer.ui.theme

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.annotation.FontRes
import androidx.annotation.VisibleForTesting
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
 * The mushaf styles: one font per catalog id (`content_catalog.json` "mushafStyles"). Scheherazade New, the default,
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

    /**
     * Whether this phone's text shaping draws the Madinah font as it should. An old one (seen on Android 8)
     * hands the font an ayah's number backwards, so that 13 is drawn as 31, and puts the small sin of
     * 2:245 and 7:69 beside its letter. Both show in the widths: a number is one circle however many
     * digits it has, and a mark takes no room.
     */
    @VisibleForTesting
    internal var drawsMadinah: (Context) -> Boolean = { context ->
        val font = runCatching { ResourcesCompat.getFont(context, R.font.kfgqpc_hafs) }.getOrNull()
        font != null && Paint(Paint.LINEAR_TEXT_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = font; textSize = 1000f }.run {
            fun same(a: String, b: String) = kotlin.math.abs(measureText(a) - measureText(b)) < 20f
            same("\u0662\u0664\u0665", "\u0662") &&
                SMALL_SIN.all { same(it, it.replace("\u06DC", "")) }
        }
    }
    private val SMALL_SIN = listOf("\u0648\u064E\u064A\u064E\u0628\u06E1\u0635\u06DC\u064F\u0637\u064F", "\u0628\u064E\u0635\u06DC\u06E1\u0637\u064E\u0629\u0657")
    private var madinahDrawn: Boolean? = null

    /** Whether [style] can be offered on this phone. One that cannot is drawn in the default, chosen or not. */
    fun usable(style: String): Boolean = style != MADINAH ||
        madinahDrawn ?: ContentRepository.context()?.let(drawsMadinah)?.also { madinahDrawn = it } ?: false

    /** [style]'s face, or the default for an id it does not know. */
    fun face(style: String): QuranFace = when (style) {
        AMIRI -> amiri
        // Without its rules the font would draw wrong marks, so then Scheherazade New draws the text.
        MADINAH -> madinah ?: ContentRepository.catalog()?.takeIf { usable(MADINAH) }?.let { catalog ->
            catalog.coding(MADINAH)?.let { QuranFace(R.font.kfgqpc_hafs, madinahFamily, it, catalog.mushafStyle(MADINAH)?.scale ?: 1f) }
        }?.also { madinah = it } ?: scheherazade
        else -> scheherazade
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
