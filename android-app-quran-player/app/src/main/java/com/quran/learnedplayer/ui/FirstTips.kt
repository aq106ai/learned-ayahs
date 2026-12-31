package com.quran.learnedplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Swipe
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

const val TAG_SWIPE_TIP = "tip_swipe"
const val TAG_FIRST_TIP_CLOSE = "first_tip_close"
internal fun firstTipTag(tip: FirstTip) = "first_tip_${tip.name}"

/** Long enough to read twice. */
private const val TIP_MS = 8_000L

/**
 * What someone new is told first in the player, one after the other, each under the button it is about. They leave by
 * themselves or at one tap and ask for nothing. The web's are views/firstTips.js; there, marking is in the side panel.
 */
internal enum class FirstTip {
    RECITE, MARK;

    val text: String
        get() = when (this) {
            RECITE -> tx("Recite aloud with this button, and the app helps you review your mistakes.")
            MARK -> tx("Open this list to mark the ayahs you have learned. Then you can revise and review only those.")
        }
}

/**
 * Calls [onGone] after a while, longer for someone who has asked Android for more time. It is counted from when the
 * player has the screen to itself: the first time, Android's own "Viewing full screen" card lies over it.
 */
@Composable
private fun LeaveLater(key: Any, onGone: () -> Unit) {
    val gone by rememberUpdatedState(onGone)
    val shownFor = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(TIP_MS, containsText = true, containsControls = true) ?: TIP_MS
    val window = LocalWindowInfo.current
    LaunchedEffect(key) {
        snapshotFlow { window.isWindowFocused }.first { it }
        delay(shownFor)
        gone()
    }
}

/** From the edge of the player's bar to the middle of the microphone, at its start, and of the surah list, near its end. */
private val FirstTip.arrow get() = if (this == FirstTip.RECITE) 28.dp else 76.dp

@Composable
internal fun FirstTipCard(tip: FirstTip, onGone: () -> Unit, modifier: Modifier = Modifier) {
    LeaveLater(tip, onGone)
    val atStart = tip == FirstTip.RECITE
    Column(modifier.widthIn(max = 340.dp), horizontalAlignment = if (atStart) Alignment.Start else Alignment.End) {
        Canvas(Modifier.offset(x = if (atStart) tip.arrow - 8.dp else 8.dp - tip.arrow).size(16.dp, 8.dp)) {
            drawPath(
                Path().apply {
                    moveTo(0f, size.height)
                    lineTo(size.width / 2, 0f)
                    lineTo(size.width, size.height)
                    close()
                },
                AccentGreen,
            )
        }
        Card(onGone, Modifier.padding(horizontal = 8.dp).testTag(firstTipTag(tip))) { Words(tip.text, Modifier.weight(1f, fill = false)) }
    }
}

/** That a swipe moves between ayahs, over the foot of an ayah that leaves room for it. */
@Composable
internal fun SwipeTipCard(onGone: () -> Unit, modifier: Modifier = Modifier) {
    LeaveLater(Unit, onGone)
    Card(onGone, modifier.padding(horizontal = 12.dp, vertical = 8.dp).widthIn(max = 480.dp).testTag(TAG_SWIPE_TIP)) {
        Icon(Icons.Filled.Swipe, contentDescription = null, tint = AccentGreen, modifier = Modifier.padding(end = 10.dp).size(26.dp))
        Words(tx("Swipe right for the next ayah, left for the one before."), Modifier.weight(1f, fill = false))
    }
}

@Composable
private fun Words(text: String, modifier: Modifier) = Text(
    text,
    color = TextPrimary,
    style = MaterialTheme.typography.bodyMedium,
    modifier = modifier.padding(vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun Card(onClose: () -> Unit, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) = Surface(
    shape = RoundedCornerShape(14.dp),
    color = Panel,
    border = BorderStroke(1.dp, AccentGreen),
    shadowElevation = 6.dp,
    modifier = modifier,
) {
    Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        content()
        IconButton(onClick = onClose, modifier = Modifier.testTag(TAG_FIRST_TIP_CLOSE)) {
            Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted)
        }
    }
}
