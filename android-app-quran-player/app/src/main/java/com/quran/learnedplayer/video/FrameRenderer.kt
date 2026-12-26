package com.quran.learnedplayer.video

import com.quran.learnedplayer.data.ContentRepository
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.data.WordSync
import kotlin.math.min

/** What one clip shows: its words, their timings for this reciter, and its translation. */
class ClipText(
    val words: List<LayoutWord>,
    /**
     * Per-word timings for the chosen reciter; null means don't highlight. Never guessed for an
     * ayah; A'udhu and an untimed Bismillah carry [IntroWordTimings]' estimate in one-word-at-a-time
     * videos only.
     */
    val segments: List<LongRange>?,
    val translation: String?,
    /** "Al-Mulk · 67:3"; empty for A'udhu and Bismillah, which show no label. */
    val reference: String,
) {
    fun drawnWith(pen: QuranPen) = ClipText(words.map { it.copy(arabic = pen.draw(it.arabic)) }, segments, translation, reference)
}

/**
 * Draws one frame of the video: the background, then a translucent card holding the Arabic, with
 * the word being recited lit up, the word meanings under each word and the translation when they
 * are on, then the reference above and the attribution below.
 *
 * Long ayahs are split into pages ([AyahLayout]); a page turns as its first word is recited.
 */
class FrameRenderer(
    private val width: Int,
    private val height: Int,
    private val request: VideoRequest,
    private val timeline: VideoTimeline,
    private val slots: List<BackgroundSlot>,
    private val textFor: (TimelineClip) -> ClipText,
    private val pen: QuranPen,
    private val latinTypeface: Typeface = Typeface.DEFAULT,
    /** The background for a theme key and variant: drawn, or a nature photo. */
    private val sceneFor: (String, Int) -> SceneSpec = VideoThemes::variant,
    /** "Photo: …" for a photo background, null for a drawn one. */
    private val creditFor: (String, Int) -> String? = { _, _ -> null },
) {
    private val w = width.toFloat()
    private val h = height.toFloat()
    private val u = min(width, height) / 1080f
    private val landscape = width > height
    private val scenes = BackgroundScenes(width, height)

    private val arabicPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = pen.typeface
        textAlign = Paint.Align.CENTER
    }
    private val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = latinTypeface
        textAlign = Paint.Align.CENTER
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = latinTypeface }
    private val translationPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = latinTypeface; color = TRANSLATION }
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val measurer = object : TextMeasurer {
        override fun arabicWidth(text: String, sizePx: Float): Float {
            arabicPaint.textSize = pen.size(sizePx)
            return arabicPaint.measureText(text)
        }

        override fun glossWidth(text: String, sizePx: Float): Float {
            glossPaint.textSize = sizePx
            return glossPaint.measureText(text)
        }
    }

    // The card and the boxes inside it.
    // Without the credits underneath, the card takes most of that space.
    private val card: RectF = when {
        landscape -> RectF(w * 0.08f, h * 0.15f, w * 0.92f, h * (if (request.credits) 0.84f else 0.9f))
        height > width * 1.5f -> RectF(w * 0.06f, h * 0.17f, w * 0.94f, h * (if (request.credits) 0.83f else 0.87f))
        else -> RectF(w * 0.06f, h * 0.13f, w * 0.94f, h * (if (request.credits) 0.85f else 0.9f))
    }
    private val pad = 36f * u
    private val translationShare = if (request.fullTranslation) (if (landscape) 0.3f else 0.32f) else 0f
    private val arabicBox = RectF(card.left + pad, card.top + pad, card.right - pad, card.bottom - pad - card.height() * translationShare)
    private val translationBox = RectF(card.left + pad * 1.2f, arabicBox.bottom + 10f * u, card.right - pad * 1.2f, card.bottom - pad)
    private val arabicSize = when {
        landscape -> 64f * u
        height > width * 1.5f -> 82f * u
        else -> 72f * u
    }

    private val pagesCache = HashMap<TimelineClip, Pair<ClipText, AyahPages>>()
    private val translationCache = HashMap<Triple<TimelineClip, Int, Int>, StaticLayout>()
    // One code for each way to get the app: the Play Store listing and the web app.
    private val qrSize = (min(width, height) * 0.24f).toInt().coerceAtLeast(64)
    private val qr: Pair<Bitmap, Bitmap>? = if (timeline.endCardMs > 0) {
        qrBitmap(VideoRequest.PLAY_STORE_URL, qrSize) to qrBitmap(VideoRequest.WEB_APP_URL, qrSize)
    } else null

    fun draw(canvas: Canvas, ms: Long) {
        val (slot, previous, fade) = BackgroundPlan.at(slots, ms)
        canvas.drawColor(Color.BLACK) // the frame bitmap is reused; start each frame clean
        if (previous != null) scenes.draw(canvas, sceneFor(previous.themeKey, previous.variant), ms)
        scenes.draw(canvas, sceneFor(slot.themeKey, slot.variant), ms, (fade * 255).toInt())

        if (timeline.showsEndCard(ms)) {
            drawEndCard(canvas)
            return
        }

        val clip = timeline.clipAt(ms) ?: return
        val (text, pages) = pagesCache.getOrPut(clip) {
            // Here and nowhere else: everything below measures and draws the words as the font writes them.
            val t = textFor(clip).drawnWith(pen)
            t to AyahLayout.layout(t.words, measurer, arabicBox.width(), arabicBox.height(), arabicSize, request.wordByWord)
        }
        val position = (ms - clip.startMs).coerceIn(0, clip.durationMs)
        if (request.wordFocus && text.segments != null) {
            drawCard(canvas)
            drawFocusWord(canvas, clip, text, position)
            drawLabels(canvas, text, creditFor(slot.themeKey, slot.variant))
            return
        }
        val pageIndex = AyahLayout.pageAt(pages, position, text.segments, clip.durationMs)
        val page = pages.pages[pageIndex]
        val active = if (ms in clip.startMs until clip.endMs && text.segments != null) {
            WordSync.activeWordIndex(position, text.segments, text.words.count { it.contentIndex >= 0 })
        } else -1

        drawCard(canvas)
        drawArabic(canvas, pages, page, active)
        if (request.fullTranslation && text.translation != null) {
            drawTranslation(canvas, clip, text.translation, pageIndex, pages.pages.size)
        }
        drawLabels(canvas, text, creditFor(slot.themeKey, slot.variant))
    }

    fun release() {
        scenes.release()
        qr?.first?.recycle()
        qr?.second?.recycle()
    }

    /**
     * The closing page, the same as the web app's (video/renderer.js drawEndCard): what made the
     * video, what the app is for, a code for each way to get it (Android on the left, the web app
     * on the right), and where the words and recitations come from.
     */
    private fun drawEndCard(canvas: Canvas) {
        drawCard(canvas)
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.color = Color.WHITE
        labelPaint.setShadowLayer(8f * u, 0f, 2f * u, Color.argb(170, 0, 0, 0))
        labelPaint.textSize = 54f * u
        // Centred in the card: the lines above the codes, the codes and their captions, the two below.
        val block = if (qr != null) qrSize + 32f * u + 44f * u + 46f * u else 0f
        val height = (54f + 52f + 40f) * u + block + (46f + 40f) * u
        var y = card.top + maxOf(76f * u, (card.height() - height) / 2 + 54f * u)
        canvas.drawText("Made with Learned Ayahs", w / 2, y, labelPaint)
        labelPaint.color = Color.argb(230, 255, 255, 255)
        labelPaint.textSize = 30f * u
        y += 52f * u
        canvas.drawText("A free, open-source tool to revise", w / 2, y, labelPaint)
        y += 40f * u
        canvas.drawText("the ayahs you have memorised", w / 2, y, labelPaint)

        val codes = qr
        if (codes != null) {
            val gap = qrSize * 0.45f
            val top = y + 44f * u
            val androidX = w / 2 - gap / 2 - qrSize / 2f
            val webX = w / 2 + gap / 2 + qrSize / 2f
            val bottom = drawQr(canvas, codes.first, androidX, top)
            drawQr(canvas, codes.second, webX, top)
            y = bottom + 46f * u
            labelPaint.color = Color.WHITE
            labelPaint.textSize = 28f * u
            canvas.drawText("Android app", androidX, y, labelPaint)
            canvas.drawText("Web app", webX, y, labelPaint)
        }
        labelPaint.color = Color.argb(205, 255, 255, 255)
        y += 46f * u
        fitText(canvas, VideoRequest.WEB_APP_URL.removePrefix("https://").removeSuffix("/"), y, 24f * u)
        labelPaint.color = Color.argb(170, 255, 255, 255)
        y += 40f * u
        fitText(canvas, "The Qur'an text, meanings and recitations come from public sources.", y, 20f * u)
    }

    /** One code on its white mat, centred on [cx]. Returns the mat's bottom edge. */
    private fun drawQr(canvas: Canvas, code: Bitmap, cx: Float, top: Float): Float {
        val mat = 16f * u
        val left = cx - code.width / 2f
        val codeTop = top + mat
        cardPaint.style = Paint.Style.FILL
        cardPaint.color = Color.WHITE
        canvas.drawRoundRect(
            RectF(left - mat, codeTop - mat, left + code.width + mat, codeTop + code.height + mat),
            12f * u, 12f * u, cardPaint,
        )
        canvas.drawBitmap(code, left, codeTop, null)
        return codeTop + code.height + mat
    }

    /** Centred text, shrunk until it fits most of the width. */
    private fun fitText(canvas: Canvas, text: String, y: Float, px: Float) {
        var size = px
        labelPaint.textSize = size
        while (labelPaint.measureText(text) > w * 0.86f && size > 12f * u) {
            size *= 0.92f
            labelPaint.textSize = size
        }
        canvas.drawText(text, w / 2, y, labelPaint)
    }

    private fun qrBitmap(url: String, size: Int): Bitmap {
        val matrix = QRCodeWriter().encode(url, BarcodeFormat.QR_CODE, size, size)
        return Bitmap.createBitmap(matrix.width, matrix.height, Bitmap.Config.ARGB_8888).also { bitmap ->
            for (x in 0 until matrix.width) {
                for (y in 0 until matrix.height) {
                    bitmap.setPixel(x, y, if (matrix.get(x, y)) Color.BLACK else Color.WHITE)
                }
            }
        }
    }

    private fun drawCard(canvas: Canvas) {
        cardPaint.color = Color.argb(118, 4, 8, 10)
        canvas.drawRoundRect(card, 34f * u, 34f * u, cardPaint)
        cardPaint.style = Paint.Style.STROKE
        cardPaint.strokeWidth = 2f * u
        cardPaint.color = Color.argb(70, 255, 236, 190)
        canvas.drawRoundRect(card, 34f * u, 34f * u, cardPaint)
        cardPaint.style = Paint.Style.FILL
    }

    private fun drawArabic(canvas: Canvas, pages: AyahPages, page: TextPage, active: Int) {
        val used = page.lines * pages.lineHeight
        val top = arabicBox.top + (arabicBox.height() - used) / 2f
        arabicPaint.textSize = pen.size(pages.arabicSize)
        glossPaint.textSize = pages.glossSize
        for (placed in page.words) {
            val lineTop = top + placed.line * pages.lineHeight
            val baseline = lineTop + pages.arabicSize * 1.2f
            val centre = arabicBox.left + placed.x + placed.width / 2f
            val isActive = placed.word.contentIndex >= 0 && placed.word.contentIndex == active
            val isEnd = placed.word.contentIndex < 0
            arabicPaint.color = when {
                isActive -> HIGHLIGHT
                isEnd -> END_GLYPH
                else -> Color.WHITE
            }
            arabicPaint.setShadowLayer(8f * u, 0f, 2f * u, Color.argb(160, 0, 0, 0))
            canvas.drawText(placed.word.arabic, centre, baseline, arabicPaint)
            if (pages.showGloss && placed.word.gloss != null) {
                glossPaint.color = if (isActive) HIGHLIGHT else GLOSS
                canvas.drawText(placed.word.gloss, centre, baseline + pages.arabicSize * 0.48f + pages.glossSize, glossPaint)
            }
        }
    }

    /**
     * One word filling the card, as the player's word-by-word reader shows it: the word being
     * recited (before the first, the first; in a pause, the one just said), its meaning under it,
     * where it falls in the ayah, and the translation beneath when that is on.
     */
    private fun drawFocusWord(canvas: Canvas, clip: TimelineClip, text: ClipText, position: Long) {
        val words = text.words.filter { it.contentIndex >= 0 }
        if (words.isEmpty()) return
        val segments = text.segments ?: return
        val index = WordSync.activeWordIndex(position, segments, words.size).coerceIn(0, words.size - 1)
        val word = words[index]

        val box = arabicBox
        val maxWidth = box.width() * 0.9f
        arabicPaint.color = Color.WHITE
        arabicPaint.setShadowLayer(12f * u, 0f, 3f * u, Color.argb(170, 0, 0, 0))
        var arabicPx = arabicSize * 2.6f
        arabicPaint.textSize = pen.size(arabicPx)
        while (arabicPaint.measureText(word.arabic) > maxWidth && arabicPx > arabicSize) {
            arabicPx *= 0.92f
            arabicPaint.textSize = pen.size(arabicPx)
        }
        val gloss = word.gloss?.takeIf { request.wordByWord }
        var glossPx = arabicSize * 0.75f
        glossPaint.textSize = glossPx
        if (gloss != null) {
            while (glossPaint.measureText(gloss) > maxWidth && glossPx > 22f * u) {
                glossPx *= 0.92f
                glossPaint.textSize = glossPx
            }
        }
        // The word and its meaning, centred together in the space above the translation.
        val blockHeight = arabicPx * 1.25f + (if (gloss != null) glossPx * 1.6f else 0f)
        val top = box.top + (box.height() - blockHeight) / 2f
        val baseline = top + arabicPx
        canvas.drawText(word.arabic, box.centerX(), baseline, arabicPaint)
        if (gloss != null) {
            glossPaint.color = HIGHLIGHT
            glossPaint.setShadowLayer(8f * u, 0f, 2f * u, Color.argb(160, 0, 0, 0))
            canvas.drawText(gloss, box.centerX(), baseline + arabicPx * 0.25f + glossPx * 1.3f, glossPaint)
        }
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.color = Color.argb(180, 255, 255, 255)
        labelPaint.textSize = 28f * u
        canvas.drawText("${index + 1} / ${words.size}", box.centerX(), box.bottom - 6f * u, labelPaint)

        if (request.fullTranslation && text.translation != null) {
            drawTranslation(canvas, clip, text.translation, 0, 1)
        }
    }

    private fun drawTranslation(canvas: Canvas, clip: TimelineClip, translation: String, pageIndex: Int, pageCount: Int) {
        val layout = translationCache.getOrPut(Triple(clip, pageIndex, pageCount)) {
            val part = AyahLayout.splitTranslation(translation, pageCount)[pageIndex]
            fitLayout(part, translationBox.width().toInt(), translationBox.height())
        }
        canvas.save()
        canvas.translate(translationBox.left, translationBox.top + (translationBox.height() - layout.height) / 2f)
        layout.draw(canvas)
        canvas.restore()
    }

    /** The translation at the largest size, down to a floor, that fits its box. */
    private fun fitLayout(text: String, boxWidth: Int, boxHeight: Float): StaticLayout {
        var size = (if (landscape) 34f else 38f) * u
        var layout: StaticLayout
        do {
            translationPaint.textSize = size
            layout = StaticLayout.Builder.obtain(text, 0, text.length, translationPaint, boxWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.18f)
                .build()
            size *= 0.92f
        } while (layout.height > boxHeight && size > 18f * u)
        return layout
    }

    private fun drawLabels(canvas: Canvas, text: ClipText, backgroundCredit: String?) {
        labelPaint.textAlign = Paint.Align.CENTER
        labelPaint.color = Color.WHITE
        labelPaint.textSize = 40f * u
        labelPaint.setShadowLayer(8f * u, 0f, 2f * u, Color.argb(170, 0, 0, 0))
        if (text.reference.isNotEmpty()) canvas.drawText(text.reference, w / 2, card.top - 42f * u, labelPaint)
        // Off by default: the picture stays clean, and the sources stay in the app.
        if (!request.credits) return

        labelPaint.textSize = 26f * u
        labelPaint.color = Color.argb(225, 255, 255, 255)
        val credits = buildList {
            add("Recitation: ${request.reciter.displayName} · everyayah.com")
            if (request.fullTranslation) add("Translation: ${ContentRepository.edition()?.credit ?: "Saheeh International · Tanzil.net"}")
            if (request.wordByWord) add("Word meanings: Quran.com")
            if (backgroundCredit != null) add(backgroundCredit)
        }
        // In landscape there is room below the card for a line or two, not four: pack the credits
        // side by side, as many as fit across.
        val lines = if (!landscape) credits else buildList {
            var line = ""
            for (credit in credits) {
                val joined = if (line.isEmpty()) credit else "$line   ·   $credit"
                if (line.isNotEmpty() && labelPaint.measureText(joined) > w * 0.92f) {
                    add(line)
                    line = credit
                } else {
                    line = joined
                }
            }
            if (line.isNotEmpty()) add(line)
        }
        var y = card.bottom + (if (landscape) 34f else 50f) * u
        for (line in lines) {
            canvas.drawText(line, w / 2, y, labelPaint)
            y += 34f * u
        }
        labelPaint.color = Color.argb(150, 255, 255, 255)
        labelPaint.textSize = 22f * u
        canvas.drawText("Made with Learned Ayahs", w / 2, h - 34f * u, labelPaint)
    }

    companion object {
        val HIGHLIGHT = Color.rgb(255, 214, 102)
        val GLOSS = Color.argb(215, 214, 232, 222)
        val END_GLYPH = Color.argb(200, 255, 236, 190)
        val TRANSLATION = Color.argb(240, 240, 244, 240)

        fun reference(clip: TimelineClip): String = when (clip.kind) {
            // The words say what they are; a name above them adds nothing.
            ClipKind.AUDHU, ClipKind.BISMILLAH -> ""
            ClipKind.AYAH -> "${SurahNames.name(clip.surah)} · ${clip.surah}:${clip.ayah}"
        }
    }
}
