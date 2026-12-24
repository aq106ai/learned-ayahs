package com.quran.learnedplayer.ui.recite

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.currentPalette
import com.quran.learnedplayer.ui.theme.quranArabicStyle
import kotlinx.coroutines.delay

const val TAG_RECITE_DEMO = "recite_demo"
const val TAG_RECITE_DEMO_AGAIN = "recite_demo_again"

private val WORDS = listOf("قُلْ", "هُوَ", "ٱللَّهُ", "أَحَدٌ")

/** [open] words uncovered, [fixing] the word being put right (or -1), and how long it [stay]s, in ms. */
private class Step(val open: Int, val fixing: Int, val stay: Long, val caption: () -> String)

private val COVERED = { tx("The ayah is covered. You recite it from memory.") }
private val HEARD = { tx("Each word appears once it is heard.") }
private val STEPS = listOf(
    Step(0, -1, 2600, COVERED),
    Step(1, -1, 900, HEARD),
    Step(2, -1, 1700, HEARD),
    Step(2, 2, 3400) { tx("A word that sounded wrong is played for you. Recite on from it.") },
    Step(3, -1, 1100, HEARD),
    Step(4, -1, 0) { tx("The ayah is done, and it goes on to the next one by itself.") },
)

/**
 * A small silent showing of Recite & review for the welcome (the web's views/reciteDemo.js): the
 * words of 112:1 are covered, appear as they are "heard", one is put right, and it goes on. It opens
 * no microphone, plays nothing and downloads nothing. It runs once; with animations off, only the end shows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReciteDemo() {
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
    Column(Modifier.fillMaxWidth().testTag(TAG_RECITE_DEMO), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = told },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                FlowRow(horizontalArrangement = Arrangement.Center) {
                    WORDS.forEachIndexed { i, word ->
                        val covered = i >= step.open && i != step.fixing
                        val fill = when {
                            covered -> (if (light) TextMuted else Border).copy(alpha = if (light) 0.25f else 0.9f)
                            i == step.fixing -> MaterialTheme.colorScheme.error.copy(alpha = 0.28f)
                            else -> Color.Transparent
                        }
                        Box(Modifier.padding(2.dp).clip(RoundedCornerShape(8.dp)).background(fill).padding(horizontal = 6.dp)) {
                            Text(word, color = TextPrimary, style = quranArabicStyle(26f), modifier = Modifier.alpha(if (covered) 0f else 1f))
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
                minLines = 3,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        TextButton(onClick = { run++; at = 0 }, modifier = Modifier.testTag(TAG_RECITE_DEMO_AGAIN)) {
            Text(tx("Show it again"), color = AccentGreen)
        }
    }
}
