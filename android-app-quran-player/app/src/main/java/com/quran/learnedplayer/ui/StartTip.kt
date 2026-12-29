package com.quran.learnedplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.ui.home.ChooseButton
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

const val TAG_TIP_CLOSE = "tip_close"
internal fun startTipTag(tip: StartTip) = "tip_${tip.name}"

/** What someone who has marked nothing yet is told in the player. The web's is views/tip.js; change both. */
internal enum class StartTip {
    /** The first time a surah is on: one opened from the surah list, say. */
    START,

    /** "Revise Learned Ayahs" with nothing to revise. */
    LEARNED,

    /** The first time in Recite & review, which covers only marked ayahs. */
    RECITE;

    val text: String
        get() = when (this) {
            START -> tx("Mark the ayahs you know by heart, and this app will help you revise them.")
            LEARNED -> tx("Revising plays only the ayahs you have marked, and none are marked yet.")
            RECITE -> tx("To hide the words and recite from memory, mark the ayahs you know. Until then the words stay in sight.")
        }
}

/**
 * One tip, gone at one tap. It stands between the player's bar and the ayah, which makes room for it, so it
 * never covers a word or a button.
 */
@Composable
internal fun StartTipCard(tip: StartTip, onChoose: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) = Surface(
    shape = RoundedCornerShape(16.dp),
    color = Panel,
    border = BorderStroke(1.dp, Border),
    shadowElevation = 4.dp,
    modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 560.dp).fillMaxWidth().testTag(startTipTag(tip)),
) {
    Column(Modifier.padding(start = 14.dp, bottom = 6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                tip.text,
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.weight(1f).padding(top = 12.dp, bottom = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
            IconButton(onClick = onClose, modifier = Modifier.testTag(TAG_TIP_CLOSE)) {
                Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted)
            }
        }
        ChooseButton(onChoose)
    }
}
