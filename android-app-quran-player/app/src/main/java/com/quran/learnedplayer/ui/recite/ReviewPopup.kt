package com.quran.learnedplayer.ui.recite

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.recite.RecitePhase
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import kotlinx.coroutines.delay

const val TAG_REVIEW_POPUP = "review_popup"
const val TAG_REVIEW_NOW = "review_now"
const val TAG_REVIEW_LATER = "review_later"

private const val REVIEW_POPUP_MS = 10_000L

private val HEARING = setOf(RecitePhase.LISTENING, RecitePhase.CORRECTING, RecitePhase.CHECKING)

/** Says false as the student begins to be heard, and true once when that is over, however it ends. */
@Composable
internal fun ReviewOffer(phase: RecitePhase?, offer: (Boolean) -> Unit) {
    var heard by remember { mutableStateOf(false) }
    LaunchedEffect(phase) {
        if (phase in HEARING) {
            heard = true
            offer(false)
        } else if (heard && (phase == null || phase == RecitePhase.RESULTS || phase == RecitePhase.MESSAGE)) {
            heard = false
            offer(true)
        }
    }
}

/**
 * A session is over and there are mistakes to review: over the top of the ayah, which keeps its room.
 * Not over the bar above it, whose microphone may be about to be pressed, nor the results. It goes by
 * itself, but not while it has the keyboard's focus; the list stays in the menu. It comes up as the
 * session ends, so a press just after that is not an answer to it.
 */
@Composable
internal fun ReviewPopup(count: Int, onLater: () -> Unit, onReview: () -> Unit, modifier: Modifier = Modifier) {
    val later by rememberUpdatedState(onLater)
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(REVIEW_POPUP_MS)
        while (focused) delay(1_000)
        later()
    }
    val since = remember { SystemClock.uptimeMillis() }
    fun settled(go: () -> Unit): () -> Unit = { if (SystemClock.uptimeMillis() - since >= SETTLE_MS) go() }
    val roomy = LocalConfiguration.current.let { it.screenHeightDp >= 600 && it.screenWidthDp >= 360 && it.fontScale < 1.3f }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Panel,
        border = BorderStroke(1.dp, Border),
        shadowElevation = 8.dp,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(max = 560.dp).fillMaxWidth()
            .onFocusChanged { focused = it.hasFocus }.testTag(TAG_REVIEW_POPUP),
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(tx("Mistakes to review ({0})", count), fontWeight = FontWeight.Bold, color = TextPrimary)
                if (roomy) {
                    Text(
                        tx("Hear each word again, and your own voice where it went wrong."),
                        style = MaterialTheme.typography.bodySmall, color = TextMuted,
                    )
                }
            }
            Button(
                onClick = settled(onReview),
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
                modifier = Modifier.padding(start = 8.dp).testTag(TAG_REVIEW_NOW),
            ) { Text(tx("Review")) }
            IconButton(onClick = settled(onLater), modifier = Modifier.testTag(TAG_REVIEW_LATER)) {
                Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted)
            }
        }
    }
}
