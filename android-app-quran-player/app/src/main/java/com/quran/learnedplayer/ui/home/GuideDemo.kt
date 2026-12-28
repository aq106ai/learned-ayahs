package com.quran.learnedplayer.ui.home

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.ui.common.QuranText
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.currentPalette
import kotlinx.coroutines.delay

const val TAG_GUIDE_DEMO = "guide_demo"
const val TAG_GUIDE_DEMO_AGAIN = "guide_demo_again"

private val WORDS = listOf("قُلْ", "هُوَ", "ٱللَّهُ", "أَحَدٌ")

/** [open] words uncovered, the word [lit] and the word put right ([fixing]), or -1, and how long it [stay]s, in ms. */
private class Step(val open: Int, val lit: Int, val fixing: Int, val stay: Long, val listening: Boolean = false, val caption: () -> String)

private val LISTEN = { tx("Listen: each word lights up as it is recited.") }
private val RECITE = { tx("Recite: the words are covered, and each appears once it is heard.") }
private val WRONG = { tx("A word that sounded wrong is played for you. Recite on from it.") }
private val STEPS = listOf(
    Step(4, -1, -1, 900, listening = true, LISTEN),
    Step(4, 0, -1, 700, listening = true, LISTEN),
    Step(4, 1, -1, 700, listening = true, LISTEN),
    Step(4, 2, -1, 900, listening = true, LISTEN),
    Step(4, 3, -1, 1300, listening = true, LISTEN),
    Step(0, -1, -1, 2400, caption = RECITE),
    Step(1, -1, -1, 900, caption = RECITE),
    Step(2, -1, -1, 1500, caption = RECITE),
    Step(2, -1, 2, 3400, caption = WRONG),
    Step(3, -1, -1, 1100, caption = RECITE),
    Step(4, -1, -1, 0, caption = RECITE),
)

/**
 * The welcome's silent showing of what the app does (the web's views/guideDemo.js), with the words of
 * 112:1. First listening: each word lights up. Then reciting: the words are covered, appear as they are
 * "heard", and one is put right. It opens no microphone, plays nothing and downloads nothing. It runs once;
 * with animations off, only the end shows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuideDemo() {
    val context = LocalContext.current
    val still = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    var at by remember { mutableIntStateOf(if (still) STEPS.lastIndex else 0) }
    var run by remember { mutableIntStateOf(0) }
    LaunchedEffect(at, run) {
        val stay = STEPS[at].stay
        if (stay > 0) {
            delay(stay)
            at++
        }
    }
    val step = STEPS[at]
    // The captions change by themselves, so a screen reader is given them all at once instead.
    val told = STEPS.map { it.caption() }.distinct().joinToString(" ")
    val light = currentPalette.isLight
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Border, shape).padding(horizontal = 12.dp).padding(top = 12.dp).testTag(TAG_GUIDE_DEMO),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = told },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(if (step.listening) Icons.Filled.Headphones else Icons.Filled.Mic, contentDescription = null, tint = AccentGreen, modifier = Modifier.size(22.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FlowRow(horizontalArrangement = Arrangement.Center) {
                    WORDS.forEachIndexed { i, word ->
                        val covered = i >= step.open && i != step.fixing
                        val fill = when {
                            covered -> (if (light) TextMuted else Border).copy(alpha = if (light) 0.25f else 0.9f)
                            i == step.fixing -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                            i == step.lit -> AccentGreen.copy(alpha = 0.3f)
                            else -> Color.Transparent
                        }
                        Box(Modifier.padding(2.dp).clip(RoundedCornerShape(8.dp)).background(fill).padding(horizontal = 6.dp)) {
                            QuranText(word, 26f, Modifier.alpha(if (covered) 0f else 1f))
                        }
                    }
                }
            }
            // Room for the longest caption, so that nothing below moves as they change.
            Text(
                step.caption(),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                minLines = 2,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        // Its room is kept while the showing runs, for the same reason.
        val done = step.stay == 0L
        TextButton(
            onClick = { run++; at = 0 },
            enabled = done,
            modifier = Modifier.alpha(if (done) 1f else 0f).testTag(TAG_GUIDE_DEMO_AGAIN),
        ) { Text(tx("Show it again"), color = AccentGreen) }
    }
}
