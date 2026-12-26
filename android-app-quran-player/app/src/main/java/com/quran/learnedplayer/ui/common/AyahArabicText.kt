package com.quran.learnedplayer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import com.quran.learnedplayer.data.AyahWord
import com.quran.learnedplayer.ui.theme.TextPrimary

/**
 * Renders an ayah's words as a single RTL string in the Qur'anic Naskh face.
 *
 * A single string (rather than one Text per word) is deliberate — Arabic shaping and
 * ligatures only resolve correctly when the run is laid out together.
 */
@Composable
fun AyahArabicText(
    words: List<AyahWord>,
    modifier: Modifier = Modifier,
    fontSize: Float,
    color: Color = TextPrimary,
    textAlign: TextAlign = TextAlign.End,
) {
    val text = remember(words) {
        words.joinToString("") { word -> if (word.isEnd) " ${word.text}" else "${word.text} " }
    }
    QuranText(text, fontSize, modifier, color, textAlign = textAlign)
}
