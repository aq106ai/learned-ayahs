package com.quran.learnedplayer.ui.recite

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.recite.Mark
import com.quran.learnedplayer.recite.Mistake
import com.quran.learnedplayer.recite.ReciteController
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.WordResult
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.quranArabicStyle

const val TAG_MISTAKES = "mistakes_panel"
const val TAG_MISTAKES_CLEAR = "mistakes_clear"
const val TAG_CHECKS = "checks_section"
const val TAG_CHECKS_CLEAR = "checks_clear"
const val TAG_MISTAKE_HEAR = "mistake_hear"
const val TAG_MISTAKE_OWN = "mistake_own"
const val TAG_MISTAKE_RECITE = "mistake_recite"
const val TAG_MISTAKE_DONE = "mistake_done"
fun mistakeTag(id: Int, word: Int) = "mistake_${id}_$word"
fun checkTag(id: Int, word: Int) = "check_${id}_$word"

/**
 * Words that went wrong in Recite & review, to hear and recite again, and below them those that were not
 * clear, which are never called mistakes. The student clears both.
 */
@Composable
fun MistakesPanel(controller: ReciteController, onDismiss: () -> Unit) {
    val list by controller.mistakes.collectAsState()
    val checks by controller.checks.collectAsState()
    val onlyChecks = rememberSaveable { list.isEmpty() && checks.isNotEmpty() } // as it opens: its title stays
    val context = LocalContext.current
    val quran = remember { QuranDataRepository(context.applicationContext) }
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag(TAG_MISTAKES),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (onlyChecks) tx("Words to check") else tx("Mistakes to review"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.weight(1f).semantics { heading() })
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted) }
            }
            Text(
                tx("Words from Recite & review. The app can mishear, so listen before you trust it. The list stays on this device, and your own voice only until you leave the player."),
                style = MaterialTheme.typography.bodySmall, color = TextMuted,
            )
        }
        if (list.isEmpty() && !(onlyChecks && checks.isNotEmpty())) item { Text(tx("Nothing to review."), color = TextMuted) }
        fun rows(words: List<Mistake>, check: Boolean) = items(words, key = { "$check:${it.id}:${it.word}" }) { mistake ->
            val (surah, ayah) = AyahMapping.globalToSurahAyah(mistake.id)
            val word = remember(mistake.id, mistake.word) { quran.wordsForSync(surah, ayah).filter { !it.isEnd }.getOrNull(mistake.word)?.text.orEmpty() }
            MistakeRow(mistake, check, surah, ayah, word, controller, onDismiss)
        }
        rows(list, check = false)
        if (list.isNotEmpty()) item { Quiet(tx("Clear the list"), TAG_MISTAKES_CLEAR, controller::clearMistakes) }
        if (checks.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = if (onlyChecks) 0.dp else 12.dp).testTag(TAG_CHECKS)) {
                    if (!onlyChecks) Text(tx("Words to check"), style = MaterialTheme.typography.titleMedium, color = TextPrimary, modifier = Modifier.semantics { heading() })
                    Text(tx("The app was not sure it heard these. They may be fine."), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
            rows(checks, check = true)
            item { Quiet(tx("Clear the list"), TAG_CHECKS_CLEAR, controller::clearChecks) }
        }
    }
}

/** [check]: it was only not clear. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MistakeRow(mistake: Mistake, check: Boolean, surah: Int, ayah: Int, word: String, controller: ReciteController, onDismiss: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().border(1.dp, Border, RoundedCornerShape(14.dp)).padding(12.dp).testTag(if (check) checkTag(mistake.id, mistake.word) else mistakeTag(mistake.id, mistake.word)),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(word, style = quranArabicStyle(24f), color = TextPrimary)
            Text("${SurahNames.name(surah)} · ${tx("Ayah {0}", ayah)}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        val mark = Mark(if (check) WordResult.NOT_SURE else WordResult.MISTAKE, mistake.kind, controller.voiceOf(mistake))
        Text(ReciteTexts.explain(mark), style = MaterialTheme.typography.bodySmall, color = TextPrimary)
        if (mistake.times > 1) Text(tx("Noted {0} times", mistake.times), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        FlowRow {
            Quiet(tx("Hear this word"), TAG_MISTAKE_HEAR) { controller.hear(mistake, surah, ayah) }
            controller.voiceOf(mistake)?.let { own -> Quiet(tx("Hear yourself"), TAG_MISTAKE_OWN) { controller.hearVoice(own) } }
            Quiet(if (check && mistake.word > 0) tx("Recite from this word") else tx("Recite this ayah"), TAG_MISTAKE_RECITE) {
                onDismiss()
                controller.recite(
                    AyahTrack(
                        index = ayah, globalId = mistake.id, surah = surah, ayah = ayah,
                        filename = AyahMapping.ayahFilename(surah, ayah), remoteUrl = AyahMapping.remoteUrl(surah, ayah),
                    ),
                    from = if (check) mistake.word else 0,
                )
            }
            Quiet(tx("Done"), TAG_MISTAKE_DONE) { if (check) controller.checked(mistake) else controller.reviewed(mistake) }
        }
    }
}
