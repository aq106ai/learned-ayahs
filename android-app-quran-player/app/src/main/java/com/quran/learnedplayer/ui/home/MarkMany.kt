package com.quran.learnedplayer.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

const val TAG_WHOLE_QURAN = "whole_quran"
const val TAG_WHOLE_QURAN_UNDO = "whole_quran_undo"
const val TAG_MARK_WHOLE_QURAN = "mark_whole_quran"
const val TAG_MARK_WHOLE_QURAN_CONFIRM = "mark_whole_quran_confirm"
const val TAG_MARK_BY_JUZ = "mark_by_juz"
fun juzTag(juz: Int) = "juz_$juz"

private val EVERY_AYAH = (1..LearnedAyahsStore.TOTAL_AYAHS).toList()

/** What a tap on a juz does: a partly marked one is completed, as a surah is; a full one is cleared. */
fun toggleJuz(juz: Int, learned: Set<Int>, onMark: (Collection<Int>) -> Unit, onUnmark: (Collection<Int>) -> Unit) {
    val ids = Juz.ids(juz).toList()
    if (learned.containsAll(ids)) onUnmark(ids) else onMark(ids)
}

/** Thirty buttons, one a juz. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JuzPicker(learned: Set<Int>, onMark: (Collection<Int>) -> Unit, onUnmark: (Collection<Int>) -> Unit) {
    val counts = remember(learned) { Juz.all.map { juz -> Juz.ids(juz).count { it in learned } } }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Juz.all.forEach { juz ->
            val total = Juz.ids(juz).count()
            val count = counts[juz - 1]
            val full = count == total
            val label = tx("Juz {0}", juz) + if (count in 1 until total) ", " + tx("{0} of {1} learned", count, total) else ""
            val shape = RoundedCornerShape(20.dp)
            Surface(
                shape = shape,
                color = if (full) AccentGreen else Border,
                border = if (count in 1 until total) BorderStroke(2.dp, AccentGreen) else null,
                modifier = Modifier
                    .clip(shape)
                    .toggleable(value = full, role = Role.Checkbox) { toggleJuz(juz, learned, onMark, onUnmark) }
                    .testTag(juzTag(juz)),
            ) {
                Box(Modifier.widthIn(min = 46.dp).heightIn(min = 44.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(
                        juz.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (full) Panel else TextPrimary,
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                }
            }
        }
    }
    Text(
        tx("Juz are divided as in the Madinah mushaf; other mushafs can differ by a few ayahs."),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = Modifier.padding(top = 6.dp),
    )
}

/**
 * The welcome's marking page, for someone who knows a lot: the whole Qur'an in one tap, with Undo,
 * or juz by juz. Undo goes with the page, so a list that already holds something is asked about first.
 * Nothing is marked that was not asked for. The web's views/markMany.js is the same.
 */
@Composable
fun MarkMany(learned: Set<Int>, onMark: (Collection<Int>) -> Unit, onUnmark: (Collection<Int>) -> Unit) {
    // What was marked before "the whole Qur'an", for Undo.
    var before by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val markAll = {
        before = learned.toIntArray()
        onMark(EVERY_AYAH)
    }
    val all = learned.size == LearnedAyahsStore.TOTAL_AYAHS
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (all) {
            Text(
                tx("Every ayah is marked as learned."),
                style = MaterialTheme.typography.bodyMedium,
                color = TextPrimary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            before?.let { kept ->
                OutlinedButton(
                    onClick = {
                        onUnmark(EVERY_AYAH - kept.toSet())
                        before = null
                    },
                    modifier = Modifier.testTag(TAG_WHOLE_QURAN_UNDO),
                ) { Text(tx("Undo"), color = AccentGreen) }
            }
        } else {
            Button(
                onClick = { if (learned.isEmpty()) markAll() else asking = true },
                colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Panel),
                modifier = Modifier.fillMaxWidth().testTag(TAG_WHOLE_QURAN),
            ) { Text(tx("I know the whole Qur'an by heart")) }
        }
        Text(tx("Or tap each juz you know:"), style = MaterialTheme.typography.bodySmall, color = TextMuted)
        JuzPicker(learned, onMark, onUnmark = { before = null; onUnmark(it) })
    }
    if (asking) AskAboutEverything(all, learned.size, onDismiss = { asking = false }) { asking = false; markAll() }
}

/**
 * The same two on "Learned Ayahs", at the head of the surah list. There the list is already in use,
 * so marking everything asks first, and once everything is marked it offers to unmark it instead.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MarkManyButtons(learned: Set<Int>, onMark: (Collection<Int>) -> Unit, onUnmark: (Collection<Int>) -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val all = learned.size == LearnedAyahsStore.TOTAL_AYAHS
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { asking = true }, modifier = Modifier.testTag(TAG_MARK_WHOLE_QURAN)) {
            Text(if (all) tx("Unmark all") else tx("Mark the whole Qur'an"))
        }
        OutlinedButton(onClick = { picking = true }, modifier = Modifier.testTag(TAG_MARK_BY_JUZ)) {
            Text(tx("Mark by juz"))
        }
    }
    if (asking) {
        AskAboutEverything(all, learned.size, onDismiss = { asking = false }) {
            asking = false
            if (all) onUnmark(EVERY_AYAH) else onMark(EVERY_AYAH)
        }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            containerColor = Panel,
            title = { Text(tx("Mark by juz"), color = TextPrimary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(tx("Tap each juz you know. Tap it again to unmark it."), color = TextMuted)
                    JuzPicker(learned, onMark, onUnmark)
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text(tx("Done"), color = AccentGreen) } },
        )
    }
}

/** Before the whole Qur'an is marked, or ([all] marked already) cleared. */
@Composable
private fun AskAboutEverything(all: Boolean, count: Int, onDismiss: () -> Unit, onYes: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        title = { Text(if (all) tx("Unmark every ayah?") else tx("Mark the whole Qur'an as learned?"), color = TextPrimary) },
        text = {
            Text(
                if (all) {
                    tx("This clears all {0} learned ayahs on this phone. Export first if you might want them back.", count)
                } else {
                    tx("This marks all 6236 ayahs. If you know only part of the Qur'an, mark by juz or surah instead.")
                },
                color = TextMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = onYes, modifier = Modifier.testTag(TAG_MARK_WHOLE_QURAN_CONFIRM)) {
                Text(if (all) tx("Unmark all") else tx("Mark all learned"), color = if (all) MaterialTheme.colorScheme.error else AccentGreen)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tx("Cancel"), color = TextMuted) } },
    )
}
