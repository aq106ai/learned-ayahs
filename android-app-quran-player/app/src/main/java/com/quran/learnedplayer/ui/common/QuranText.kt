package com.quran.learnedplayer.ui.common

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.quranFace

/**
 * Words of the Qur'an in the chosen mushaf style. **Every place that shows them uses this**, or
 * [quranFace] when it builds its own string: a style's font may write the marks its own way
 * (`data/QuranCoding.kt`), and this is where the words are put in that coding. A screen reader, and a
 * test, still get [text]. `QuranDrawingTest` looks for places that forgot; one that did is drawn in
 * the default font.
 */
@Composable
fun QuranText(
    text: String,
    fontSize: Float,
    modifier: Modifier = Modifier,
    color: Color = TextPrimary,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
) {
    val face = quranFace()
    val drawn = remember(text, face) { face.draw(text) }
    Text(
        text = drawn,
        modifier = modifier.saysQuran(text, drawn),
        color = color,
        fontWeight = fontWeight,
        textAlign = textAlign,
        style = face.style(fontSize),
    )
}

/** What a screen reader is given for [drawn]: our [text], not the font's coding of it. */
fun Modifier.saysQuran(text: String, drawn: String): Modifier =
    if (text == drawn) this else semantics { this.text = AnnotatedString(text) }
