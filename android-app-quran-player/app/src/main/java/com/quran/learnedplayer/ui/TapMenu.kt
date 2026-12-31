package com.quran.learnedplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.TextMuted
import kotlin.math.roundToInt

const val TAG_TAP_NEXT = "tap_next"
const val TAG_TAP_REPEAT = "tap_repeat"
const val TAG_TAP_SURAH = "tap_surah"
const val TAG_TAP_RECITE = "tap_recite"
const val TAG_TAP_ALWAYS = "tap_always"

/**
 * What a tap on the ayah asks, until "always" is chosen: someone new does not know that it moves on to the next ayah.
 * It comes up where the tap was, [at] in the ayah's own area, which this fills. A tap outside closes it and does
 * nothing else. The web's is views/tapMenu.js, with the choices in views/player.js.
 */
@Composable
internal fun TapMenu(
    at: Offset,
    title: String,
    /** The words play one at a time, so the next thing is a word. */
    words: Boolean,
    repeating: Boolean,
    onNext: () -> Unit,
    onRepeat: (Boolean) -> Unit,
    onSurah: () -> Unit,
    onRecite: (() -> Unit)?,
    onAlways: () -> Unit,
    onDismiss: () -> Unit,
) = Box(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
    Box(Modifier.absoluteOffset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }.size(1.dp)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            fun then(act: () -> Unit): () -> Unit = { onDismiss(); act() }
            Text(title, color = TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            MenuAction(if (words) tx("Next word") else tx("Next ayah"), Icons.Filled.SkipNext, TAG_TAP_NEXT, onClick = then(onNext))
            MenuAction(
                if (repeating) tx("Stop repeating this ayah") else tx("Play this ayah on repeat"),
                Icons.Filled.Repeat, TAG_TAP_REPEAT, onClick = then { onRepeat(!repeating) },
            )
            MenuAction(tx("Play the surah from this ayah"), Icons.Filled.PlayArrow, TAG_TAP_SURAH, onClick = then(onSurah))
            if (onRecite != null) MenuAction(tx("Recite & review"), Icons.Filled.Mic, TAG_TAP_RECITE, onClick = then(onRecite))
            HorizontalDivider(color = Border)
            MenuAction(
                if (words) tx("Always go to the next word when I tap") else tx("Always go to the next ayah when I tap"),
                Icons.Filled.Check, TAG_TAP_ALWAYS, onClick = then(onAlways),
            )
        }
    }
}
