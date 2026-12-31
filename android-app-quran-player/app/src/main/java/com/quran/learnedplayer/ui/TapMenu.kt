package com.quran.learnedplayer.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.outlined.PushPin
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
const val TAG_TAP_TAFSIR = "tap_tafsir"
const val TAG_TAP_WORD_BY_WORD = "tap_word_by_word"
const val TAG_TAP_FULL_AYAH = "tap_full_ayah"
const val TAG_TAP_SHARE = "tap_share"
const val TAG_TAP_PIN = "tap_pin"
const val TAG_TAP_ALWAYS = "tap_always"

/**
 * The options of the ayah, at a tap on it until "on every tap" is chosen: someone new does not know that a tap moves on
 * to the next ayah. It comes up where the tap was, [at] in the ayah's own area, which this fills, or in the middle from
 * "Ayah options" in the three dots, for whoever does not tap. A tap outside closes it and does nothing else. Playing
 * and reciting have their buttons on screen. One word at a time on screen ([wordView]), the first two are about the word.
 * The web's is views/tapMenu.js, with the choices in views/player.js.
 */
@Composable
internal fun TapMenu(
    at: Offset?,
    title: String,
    /** One word at a time is on screen, or plays: the next thing is a word. */
    words: Boolean,
    wordView: Boolean,
    repeating: Boolean,
    onNext: () -> Unit,
    onRepeat: (Boolean) -> Unit,
    pinned: Boolean,
    onTafsir: () -> Unit,
    onWordView: (Boolean) -> Unit,
    onShare: () -> Unit,
    onPin: () -> Unit,
    onAlways: () -> Unit,
    onDismiss: () -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = AbsoluteAlignment.TopLeft) {
    val place = at ?: Offset(constraints.maxWidth / 4f, constraints.maxHeight / 4f)
    Box(Modifier.absoluteOffset { IntOffset(place.x.roundToInt(), place.y.roundToInt()) }.size(1.dp)) {
        DropdownMenu(expanded = true, onDismissRequest = onDismiss) {
            fun then(act: () -> Unit): () -> Unit = { onDismiss(); act() }
            Text(title, color = TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp))
            MenuAction(if (words) tx("Next word") else tx("Next ayah"), Icons.Filled.SkipNext, TAG_TAP_NEXT, onClick = then(onNext))
            MenuAction(
                if (repeating) tx("Stop repeating") else tx("Play & Repeat"),
                Icons.Filled.Repeat, TAG_TAP_REPEAT, onClick = then { onRepeat(!repeating) },
            )
            MenuAction(tx("Tafsir"), Icons.AutoMirrored.Filled.MenuBook, TAG_TAP_TAFSIR, onClick = then(onTafsir))
            MenuAction(
                if (wordView) tx("View Full Ayah") else tx("Word by Word"),
                Icons.Filled.TextFields, if (wordView) TAG_TAP_FULL_AYAH else TAG_TAP_WORD_BY_WORD, onClick = then { onWordView(!wordView) },
            )
            MenuAction(tx("Share"), Icons.Filled.Share, TAG_TAP_SHARE, onClick = then(onShare))
            MenuAction(if (pinned) tx("Edit pin") else tx("Pin this ayah"), Icons.Outlined.PushPin, TAG_TAP_PIN, onClick = then(onPin))
            HorizontalDivider(color = Border)
            MenuAction(
                if (words) tx("Next word on every tap") else tx("Next ayah on every tap"),
                Icons.Filled.Check, TAG_TAP_ALWAYS, onClick = then(onAlways),
            )
        }
    }
}
