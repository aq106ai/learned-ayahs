package com.quran.learnedplayer.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

const val TAG_WHOLE_QURAN = "whole_quran"
const val TAG_WHOLE_QURAN_UNDO = "whole_quran_undo"
const val TAG_MARK_WHOLE_QURAN_CONFIRM = "mark_whole_quran_confirm"
const val TAG_UNMARK_ALL = "unmark_all"
const val TAG_UNMARK_EXPORT = "unmark_export"
const val TAG_LEARNED_COUNT = "learned_count"
const val TAG_REVISE = "revise"
const val TAG_MARK_MYSELF = "mark_myself"
const val TAG_MARK_BY_JUZ = "mark_by_juz"
const val TAG_ADD_BY_DESCRIPTION = "add_by_description"
const val TAG_IMPORT = "import_learned"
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
            val part = count in 1 until total
            val shape = RoundedCornerShape(12.dp)
            // A whole juz is filled and ticked; part of one has an outline and a bar as long as the part.
            Surface(
                shape = shape,
                color = if (full) AccentGreen else Border,
                border = if (part) BorderStroke(2.dp, AccentGreen) else null,
                modifier = Modifier
                    .clip(shape)
                    .toggleable(value = full, role = Role.Checkbox) { toggleJuz(juz, learned, onMark, onUnmark) }
                    .testTag(juzTag(juz)),
            ) {
                Box(Modifier.widthIn(min = 48.dp).heightIn(min = 48.dp).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (full) "✓ $juz" else juz.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (full) OnAccentGreen else TextPrimary,
                        modifier = Modifier.semantics { contentDescription = label },
                    )
                    if (part) {
                        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).size(24.dp, 3.dp).background(TextMuted.copy(alpha = 0.4f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(count.toFloat() / total).background(AccentGreen))
                        }
                    }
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

/** A choice as wide as the page: what it is, what it is for, and an arrow or a circle at its [end]. */
@Composable
internal fun MarkRow(
    title: String,
    sub: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Panel,
    accent: Boolean = false,
    checkbox: Boolean = false,
    end: @Composable () -> Unit = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = TextMuted) },
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .border(1.dp, if (accent) AccentGreen else Border, shape)
            .then(if (checkbox) Modifier.toggleable(value = false, role = Role.Checkbox) { onClick() } else Modifier.clickable(role = Role.Button, onClick = onClick))
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(AccentGreen.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = AccentGreen)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = TextMuted)
        }
        end()
    }
}

/** A surah's circle, or the whole Qur'an's: filled when all of it is marked, outlined when some is. */
@Composable
internal fun MarkCircle(all: Boolean, some: Boolean = false) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(if (all) AccentGreen else Color.Transparent)
            .border(2.dp, if (all || some) AccentGreen else TextMuted.copy(alpha = 0.5f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (all || some) Icon(Icons.Default.Check, contentDescription = null, tint = if (all) OnAccentGreen else AccentGreen, modifier = Modifier.size(20.dp))
    }
}

/** How much is marked, and the way to revise it; nothing at all until something is. */
@Composable
internal fun LearnedSummary(learned: Set<Int>, onRevise: () -> Unit, modifier: Modifier = Modifier) {
    if (learned.isEmpty()) return
    val surahs = remember(learned) { learned.mapTo(HashSet()) { AyahMapping.globalToSurahAyah(it).first }.size }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }.testTag(TAG_LEARNED_COUNT)) {
            Text(learned.size.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = AccentGreen)
            Text(
                if (learned.size == 1) tx("ayah marked learned") else if (surahs == 1) tx("ayahs marked learned, in 1 surah") else tx("ayahs marked learned, in {0} surahs", surahs),
                style = MaterialTheme.typography.bodySmall, color = TextMuted,
            )
        }
        Button(
            onClick = onRevise,
            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
            modifier = Modifier.testTag(TAG_REVISE),
        ) { Text(tx("Revise")) }
    }
}

/**
 * Every way to mark a lot: the whole Qur'an as one row with a circle, like a surah, the thirty juz, a
 * typed list and a file. It is [MarkManyScreen] below its heading, and the welcome's last page. With
 * nothing marked one tap marks everything, with Undo; a list that already holds something is asked about
 * first, because Undo goes with the page. Nothing is marked that was not asked for. The web's
 * waysToMark (views/markMany.js) is the same.
 *
 * In the welcome ([onMyself] given) the first row says "I'm a hafiz", and the next one leads to the
 * surah list; in its dialog the rows need another colour.
 */
@Composable
fun WaysToMark(
    learned: Set<Int>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onExport: () -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    /** The page's own, to bring the juz into sight when they open. */
    scroll: ScrollState,
    onMyself: (() -> Unit)? = null,
) {
    val welcome = onMyself != null
    // What was marked before "the whole Qur'an", for Undo.
    var before by rememberSaveable { mutableStateOf<IntArray?>(null) }
    var asking by rememberSaveable { mutableStateOf(false) }
    // Thirty buttons would push the other ways off a small screen, so they come up when asked for.
    var juzOpen by rememberSaveable { mutableStateOf(false) }
    var juzAsked by remember { mutableStateOf(false) }
    val juzPart = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val showJuz = { open: Boolean -> juzOpen = open; juzAsked = open }
    LaunchedEffect(juzAsked) {
        if (!juzAsked) return@LaunchedEffect
        withFrameNanos { } // once they have been laid out
        // As far as it takes to see them all, but never past "Mark by juz" itself. Not with
        // BringIntoViewRequester: ReciteReader says why.
        val part = juzPart[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val top = part.positionInRoot().y
        val seenTo = part.boundsInRoot().bottom
        val hidden = top + part.size.height - seenTo
        if (hidden > 0) scroll.animateScrollBy(minOf(hidden, top - (seenTo - scroll.viewportSize)))
    }
    val markAll = {
        before = learned.toIntArray()
        onMark(EVERY_AYAH)
    }
    val all = learned.size == LearnedAyahsStore.TOTAL_AYAHS
    val container = if (welcome) Border else Panel
    val shape = RoundedCornerShape(14.dp)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (all) {
            Row(
                Modifier.fillMaxWidth().clip(shape).background(container).heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MarkCircle(all = true)
                Text(
                    tx("Every ayah is marked as learned."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                val kept = before
                if (kept != null) {
                    OutlinedButton(
                        onClick = {
                            onUnmark(EVERY_AYAH - kept.toSet())
                            before = null
                        },
                        modifier = Modifier.testTag(TAG_WHOLE_QURAN_UNDO),
                    ) { Text(tx("Undo"), color = AccentGreen) }
                } else {
                    UnmarkAll(learned, onUnmark, onExport)
                }
            }
        } else {
            MarkRow(
                if (welcome) tx("I'm a hafiz") else tx("Mark the whole Qur'an"),
                if (welcome) tx("Mark the whole Qur'an") else tx("{0} ayahs", LearnedAyahsStore.TOTAL_AYAHS),
                Icons.AutoMirrored.Filled.MenuBook,
                onClick = { if (learned.isEmpty()) markAll() else asking = true },
                modifier = Modifier.testTag(TAG_WHOLE_QURAN),
                container = container,
                checkbox = true,
            ) { MarkCircle(all = false) }
        }
        if (onMyself != null) {
            MarkRow(
                tx("Mark surahs and ayahs myself"), tx("Choose them in the surah list"), Icons.AutoMirrored.Filled.FormatListBulleted, onMyself,
                Modifier.testTag(TAG_MARK_MYSELF), container,
            )
        }
        Column(Modifier.onPlaced { juzPart[0] = it }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MarkRow(
                tx("Mark by juz"), tx("Choose from the 30 juz"), Icons.Filled.GridView, { showJuz(!juzOpen) },
                Modifier.testTag(TAG_MARK_BY_JUZ).semantics {
                    if (juzOpen) collapse { showJuz(false); true } else expand { showJuz(true); true }
                },
                container,
            ) { Icon(if (juzOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, tint = TextMuted) }
            // A card on the page; in the dialog, which is one already, the juz need all of its width.
            if (juzOpen) Column(
                Modifier.fillMaxWidth().then(if (welcome) Modifier else Modifier.clip(shape).background(Panel).padding(14.dp)),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(tx("Tap each juz you know. Tap it again to unmark it."), style = MaterialTheme.typography.bodySmall, color = TextMuted)
                Column { JuzPicker(learned, onMark, onUnmark = { before = null; onUnmark(it) }) }
            }
        }
        MarkRow(
            tx("Type the ayahs you know"), tx("For example: 36, 2:255, 78-114"), Icons.Filled.Edit, onType,
            Modifier.testTag(TAG_ADD_BY_DESCRIPTION), container,
        )
        MarkRow(
            tx("Import learned ayahs"), tx("Importing adds to what you have already marked; nothing is removed."), Icons.Filled.FileUpload, onImport,
            Modifier.testTag(TAG_IMPORT), container,
        )
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            containerColor = Panel,
            title = { Text(tx("Mark the whole Qur'an as learned?"), color = TextPrimary) },
            text = { Text(tx("This marks all 6236 ayahs. If you know only part of the Qur'an, mark by juz or surah instead."), color = TextMuted) },
            confirmButton = {
                TextButton(onClick = { asking = false; markAll() }, modifier = Modifier.testTag(TAG_MARK_WHOLE_QURAN_CONFIRM)) {
                    Text(tx("Mark all learned"), color = AccentGreen)
                }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(tx("Cancel"), color = TextMuted) } },
        )
    }
}

/** Asks before clearing the list, and offers the export it speaks of. */
@Composable
internal fun UnmarkAll(learned: Set<Int>, onUnmark: (Collection<Int>) -> Unit, onExport: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { asking = true }, enabled = learned.isNotEmpty(), modifier = Modifier.testTag(TAG_UNMARK_ALL)) {
        Text(tx("Unmark all"), color = if (learned.isEmpty()) TextMuted else MaterialTheme.colorScheme.error)
    }
    if (!asking) return
    AlertDialog(
        onDismissRequest = { asking = false },
        containerColor = Panel,
        title = { Text(tx("Unmark every ayah?"), color = TextPrimary) },
        text = {
            Text(
                if (learned.size == 1) tx("This clears the 1 learned ayah on this phone. Export first if you might want it back.")
                else tx("This clears all {0} learned ayahs on this phone. Export first if you might want them back.", learned.size),
                color = TextMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = { asking = false; onUnmark(learned.toList()) }, modifier = Modifier.testTag(TAG_MARK_WHOLE_QURAN_CONFIRM)) {
                Text(tx("Unmark all"), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onExport, modifier = Modifier.testTag(TAG_UNMARK_EXPORT)) { Text(tx("Export"), color = AccentGreen) }
                TextButton(onClick = { asking = false }) { Text(tx("Cancel"), color = TextMuted) }
            }
        },
    )
}
