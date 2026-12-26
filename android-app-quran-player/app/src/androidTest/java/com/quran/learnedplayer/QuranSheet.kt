package com.quran.learnedplayer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.ui.theme.QuranFonts

/** Ayahs in Scheherazade New and in the Madinah mushaf font, side by side, for a person to look at. */
object QuranSheet {
    /** Marks, pauses and signs that a font can get wrong, in a few pictures. */
    val AYAHS = listOf(
        listOf(1 to 1, 1 to 7, 2 to 5, 2 to 6, 2 to 25, 2 to 72),
        listOf(2 to 245, 7 to 206, 11 to 13, 11 to 41, 12 to 11),
        listOf(17 to 7, 18 to 1, 18 to 2, 30 to 54, 36 to 52),
        listOf(41 to 44, 52 to 37, 75 to 27, 76 to 4, 112 to 1, 112 to 2, 112 to 3, 112 to 4),
    )
    private const val COLUMN = 900
    private const val SIZE = 52f

    fun draw(context: Context, ayahs: List<Pair<Int, Int>>): Bitmap {
        val quran = QuranDataRepository(context)
        val rows = ayahs.map { (surah, ayah) ->
            listOf(QuranFonts.SCHEHERAZADE, QuranFonts.MADINAH).map { style ->
                val pen = QuranFonts.face(style).pen(context)
                val text = pen.draw(quran.wordsForSync(surah, ayah).joinToString(" ") { it.text })
                val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = pen.typeface; textSize = pen.size(SIZE); color = Color.BLACK }
                StaticLayout.Builder.obtain(text, 0, text.length, paint, COLUMN - 40)
                    .setTextDirection(android.text.TextDirectionHeuristics.RTL).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            }
        }
        val sheet = Bitmap.createBitmap(COLUMN * 2, rows.sumOf { row -> row.maxOf { it.height } + 20 }, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(sheet).apply { drawColor(Color.WHITE) }
        var top = 0f
        for (row in rows) {
            row.forEachIndexed { column, layout ->
                canvas.save()
                canvas.translate(COLUMN * column + 20f, top + 10f)
                layout.draw(canvas)
                canvas.restore()
            }
            top += row.maxOf { it.height } + 20
            canvas.drawLine(0f, top, COLUMN * 2f, top, Paint().apply { color = Color.LTGRAY })
        }
        return sheet
    }
}
