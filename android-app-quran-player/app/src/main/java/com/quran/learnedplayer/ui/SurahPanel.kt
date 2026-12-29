package com.quran.learnedplayer.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahRef
import com.quran.learnedplayer.data.AyahSections
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.Pin
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.ui.home.ChooseButton
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

enum class SurahPanelTab { LEARNED, ALL, PINNED }

const val TAG_SURAH_PANEL_SEARCH = "surah_panel_search"
const val TAG_SURAH_PANEL_LIST = "surah_panel_list"
const val TAG_SURAH_PANEL_AYAH = "surah_panel_ayah"
const val TAG_OPEN_SECTIONS = "open_sections"
const val TAG_MANAGE_AYAHS = "manage_ayahs"
const val TAG_PIN_NOW = "pin_now"
fun surahPanelTabTag(tab: SurahPanelTab) = "surah_panel_tab_${tab.name}"
fun surahPanelRowTag(surah: Int) = "surah_panel_row_$surah"
fun surahPanelUnfoldTag(surah: Int) = "surah_panel_unfold_$surah"
fun surahPanelAyahTag(globalId: Int) = "surah_panel_ayah_$globalId"
fun surahPanelBlockTag(from: Int) = "surah_panel_block_$from"
fun pinRowTag(globalId: Int) = "pin_$globalId"
fun pinEditTag(globalId: Int) = "pin_edit_$globalId"

/** Al-Baqarah's 286 numbers at once are a long way to scroll on a phone: past this many they come [AYAH_BLOCK] at a time. */
private const val LONG_SURAH = 60
private const val AYAH_BLOCK = 50

private val CELL = 44.dp
private val CELL_GAP = 6.dp

/** What the list shows, top to bottom. An unfolded surah's numbers are rows of their own, so only those on screen are drawn. */
sealed interface SurahPanelEntry {
    val surah: Int

    data class Head(override val surah: Int) : SurahPanelEntry
    /** The first ayah of each stretch of [AYAH_BLOCK]; [shown] is the one whose numbers follow. */
    data class Blocks(override val surah: Int, val starts: List<Int>, val shown: Int) : SurahPanelEntry
    data class Ayahs(override val surah: Int, val ayahs: List<Int>) : SurahPanelEntry
}

private fun blockStart(ayah: Int) = (ayah - 1) / AYAH_BLOCK * AYAH_BLOCK + 1

/**
 * @param ayahsOf the ayahs a surah has in this tab.
 * @param unfolded surah to the ayah whose stretch of numbers it shows.
 */
fun surahPanelEntries(
    surahs: List<Int>,
    ayahsOf: (Int) -> List<Int>,
    unfolded: Map<Int, Int>,
    columns: Int,
): List<SurahPanelEntry> = buildList {
    for (surah in surahs) {
        add(SurahPanelEntry.Head(surah))
        val at = unfolded[surah] ?: continue
        var ayahs = ayahsOf(surah)
        if (ayahs.size > LONG_SURAH) {
            val starts = ayahs.map(::blockStart).distinct()
            val shown = blockStart(at).takeIf { it in starts } ?: starts.first()
            add(SurahPanelEntry.Blocks(surah, starts, shown))
            ayahs = ayahs.filter { blockStart(it) == shown }
        }
        ayahs.chunked(columns.coerceAtLeast(1)).forEach { add(SurahPanelEntry.Ayahs(surah, it)) }
    }
}

/**
 * The player's one list: the ayahs you have learned, all 114 surahs, and your pins once there are any, a tab each.
 * Which tab an ayah is chosen from is also what plays on from it: the learned ayahs, or the full surah.
 *
 * Web port: `web-app/static/js/views/surahPanel.js`.
 */
@Composable
fun SurahPanel(
    learnedIds: Set<Int>,
    pins: List<Pin>,
    current: AyahTrack?,
    revising: Boolean,
    onGoToLearned: (globalId: Int) -> Unit,
    onGoTo: (surah: Int, ayah: Int) -> Unit,
    onGoToPin: (globalId: Int) -> Unit,
    onPinNow: () -> Unit,
    onEditPin: (Pin) -> Unit,
    onOpenSections: () -> Unit,
    onChoose: () -> Unit,
    onMark: () -> Unit,
    onDismiss: () -> Unit,
    openOnPins: Boolean = false,
) {
    var chosen by rememberSaveable { mutableStateOf(if (openOnPins) SurahPanelTab.PINNED else if (revising && learnedIds.isNotEmpty()) SurahPanelTab.LEARNED else SurahPanelTab.ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    // Once the last pin is gone, so is its tab.
    val tab = if (chosen == SurahPanelTab.PINNED && pins.isEmpty()) (if (learnedIds.isNotEmpty()) SurahPanelTab.LEARNED else SurahPanelTab.ALL) else chosen

    val name = tx("Surahs")
    Column(Modifier.fillMaxSize().semantics { paneTitle = name }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Tabs(tab, SurahPanelTab.entries.filter { it != SurahPanelTab.PINNED || pins.isNotEmpty() }, Modifier.weight(1f)) { chosen = it }
            IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted) }
        }
        HorizontalDivider(color = Border)
        Box(Modifier.weight(1f)) {
            when {
                tab == SurahPanelTab.PINNED -> Pinned(pins, current, onGoToPin, onPinNow, onEditPin)
                tab == SurahPanelTab.LEARNED && learnedIds.isEmpty() -> Column(
                    Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(tx("No ayahs marked yet."), color = TextPrimary, fontWeight = FontWeight.SemiBold)
                    Text(tx("Mark the ayahs you have memorised. Your revision plays exactly these."), color = TextMuted)
                    ChooseButton(onChoose, Modifier.fillMaxWidth())
                }
                else -> Surahs(
                    learnedOnly = tab == SurahPanelTab.LEARNED,
                    learnedIds = learnedIds,
                    current = current,
                    query = query,
                    onQuery = { query = it },
                    onSearchAll = { chosen = SurahPanelTab.ALL },
                    onOpenSections = onOpenSections,
                    onGoTo = { surah, ayah ->
                        if (tab == SurahPanelTab.LEARNED) onGoToLearned(AyahMapping.surahAyahToGlobal(surah, ayah)) else onGoTo(surah, ayah)
                    },
                )
            }
        }
        // The empty Learned tab has the button already.
        if (tab != SurahPanelTab.LEARNED || learnedIds.isNotEmpty()) {
            HorizontalDivider(color = Border)
            OutlinedButton(
                onClick = onMark,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag(TAG_MANAGE_AYAHS),
            ) {
                Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                Text(tx("Mark what you know"), textAlign = TextAlign.Center)
            }
        }
    }
}

/** As wide as their words, spread over the row; with large text they scroll rather than break a word. */
@Composable
private fun Tabs(selected: SurahPanelTab, shown: List<SurahPanelTab>, modifier: Modifier, onSelect: (SurahPanelTab) -> Unit) {
    // On the smallest phones they do not all fit in every language: the one chosen is shown whole.
    val scroll = rememberScrollState()
    LaunchedEffect(selected, scroll.maxValue) { scroll.animateScrollTo(if (selected == shown.last()) scroll.maxValue else 0) }
    BoxWithConstraints(modifier) {
        Row(
            Modifier.horizontalScroll(scroll).widthIn(min = maxWidth).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            shown.forEach { tab ->
                val on = tab == selected
                val line = AccentGreen
                Row(
                    Modifier
                        .selectable(selected = on, role = Role.Tab) { onSelect(tab) }
                        .testTag(surahPanelTabTag(tab))
                        .drawBehind { if (on) drawRect(line, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) }
                        .heightIn(min = 52.dp)
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (tab == SurahPanelTab.PINNED) {
                        Icon(Icons.Outlined.PushPin, contentDescription = null, tint = if (on) AccentGreen else TextMuted, modifier = Modifier.padding(end = 3.dp).size(15.dp))
                    }
                    Text(
                        text = when (tab) {
                            SurahPanelTab.LEARNED -> tx("Learned")
                            SurahPanelTab.ALL -> tx("All surahs")
                            SurahPanelTab.PINNED -> tx("Pinned")
                        },
                        color = if (on) AccentGreen else TextMuted,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Surahs(
    learnedOnly: Boolean,
    learnedIds: Set<Int>,
    current: AyahTrack?,
    query: String,
    onQuery: (String) -> Unit,
    onSearchAll: () -> Unit,
    onOpenSections: () -> Unit,
    onGoTo: (surah: Int, ayah: Int) -> Unit,
) {
    val learned = remember(learnedIds) {
        learnedIds.map { AyahMapping.globalToSurahAyah(it) }.groupBy({ it.first }, { it.second }).mapValues { it.value.sorted() }
    }
    // One section is the whole learned list in one stretch: there is nothing to pick between.
    val offerSections = remember(learnedOnly, learnedIds) { learnedOnly && AyahSections.of(learnedIds).size > 1 }
    val surahs = remember(learnedOnly, learned, query) {
        (1..114).filter { (!learnedOnly || it in learned) && SurahNames.matches(it, query) }
    }
    // "2:255" or "Baqarah 255" is one ayah; a surah's name alone is all of its ayahs, and has its row.
    val typed = remember(learnedOnly, learnedIds, query) {
        if (query.isBlank()) null else AyahRef.parse(query).ids.singleOrNull()?.takeIf { !learnedOnly || it in learnedIds }
    }
    fun ayahsOf(surah: Int) = if (learnedOnly) learned[surah].orEmpty() else (1..QuranConstants.VERSE_COUNTS[surah - 1]).toList()

    var unfolded by remember(learnedOnly) { mutableStateOf(current?.let { mapOf(it.surah to it.ayah) }.orEmpty()) }
    val list = rememberLazyListState()

    Column {
        // Above the list, which opens far down it.
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                modifier = Modifier.weight(1f).testTag(TAG_SURAH_PANEL_SEARCH),
                singleLine = true,
                placeholder = { Text(tx("Surah name or 2:255"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = tx("Search surah"), tint = TextMuted) },
            )
            if (offerSections) {
                val label = tx("Revise by Section")
                OutlinedButton(
                    onClick = onOpenSections,
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier.semantics { contentDescription = label }.testTag(TAG_OPEN_SECTIONS),
                ) { Text(tx("Sections"), maxLines = 1) }
            }
        }
        BoxWithConstraints(Modifier.weight(1f)) {
            val nameWidth = (maxWidth - 24.dp - 48.dp - 24.dp) * 0.7f
            // Three digits have to fit in a cell at the largest text sizes too.
            val cell = CELL * (LocalDensity.current.fontScale / 1.4f).coerceAtLeast(1f)
            val columns = ((maxWidth - 24.dp + CELL_GAP) / (cell + CELL_GAP)).toInt().coerceAtLeast(1)
            val entries = remember(surahs, unfolded, columns, learnedOnly, learned) { surahPanelEntries(surahs, ::ayahsOf, unfolded, columns) }
            val above = if (typed != null) 1 else 0
            LaunchedEffect(query) { if (query.isNotEmpty()) list.scrollToItem(0) }
            FollowCurrent(list, current, entries, above, learnedOnly) { unfolded = unfolded + (it.surah to it.ayah) }

            LazyColumn(state = list, modifier = Modifier.fillMaxSize().testTag(TAG_SURAH_PANEL_LIST), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                if (typed != null) {
                    item(key = "typed") {
                        val (surah, ayah) = AyahMapping.globalToSurahAyah(typed)
                        Text(
                            text = SurahNames.trackTitle(surah, ayah),
                            color = AccentGreen,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.fillMaxWidth().clickable { onGoTo(surah, ayah) }.padding(horizontal = 8.dp, vertical = 14.dp).testTag(TAG_SURAH_PANEL_AYAH),
                        )
                    }
                }
                if (surahs.isEmpty() && typed == null) {
                    item(key = "none") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(tx("No surah matches that search."), color = TextMuted)
                            // It may only be one that is not marked.
                            if (learnedOnly) OutlinedButton(onClick = onSearchAll) { Text(tx("Search all surahs")) }
                        }
                    }
                }
                entries.forEach { entry ->
                    val surah = entry.surah
                    when (entry) {
                        // Far down a long surah it still says which one it is.
                        is SurahPanelEntry.Head -> stickyHeader(key = "s$surah", contentType = "surah") {
                            SurahRow(
                                surah = surah,
                                learned = learned[surah]?.size ?: 0,
                                active = surah == current?.surah,
                                open = surah in unfolded,
                                nameWidth = nameWidth,
                                onClick = { onGoTo(surah, ayahsOf(surah).first()) },
                                onUnfold = {
                                    unfolded = if (surah in unfolded) {
                                        unfolded - surah
                                    } else {
                                        unfolded + (surah to (current?.takeIf { it.surah == surah }?.ayah ?: 1))
                                    }
                                },
                            )
                        }
                        is SurahPanelEntry.Blocks -> item(key = "b$surah", contentType = "blocks") {
                            BlockRow(entry) { unfolded = unfolded + (surah to it) }
                        }
                        is SurahPanelEntry.Ayahs -> item(key = "a$surah:${entry.ayahs.first()}", contentType = "ayahs") {
                            AyahCells(
                                entry = entry,
                                columns = columns,
                                currentId = current?.globalId,
                                learnedIds = learnedIds,
                                sayLearned = !learnedOnly,
                                onClick = { onGoTo(surah, it) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Opens the list at the ayah the player is on, and follows it while that ayah is on screen: someone who has
 * scrolled off to another surah is looking for something, and must not be pulled back.
 */
@Composable
private fun FollowCurrent(
    list: LazyListState,
    current: AyahTrack?,
    entries: List<SurahPanelEntry>,
    above: Int,
    tab: Any,
    unfold: (AyahTrack) -> Unit,
) {
    fun cellOf(track: AyahTrack) =
        entries.indexOfFirst { it is SurahPanelEntry.Ayahs && it.surah == track.surah && track.ayah in it.ayahs }
    fun indexOf(track: AyahTrack): Int {
        val cell = cellOf(track)
        val at = if (cell >= 0) cell else entries.indexOfFirst { it is SurahPanelEntry.Head && it.surah == track.surah }
        return if (at < 0) -1 else at + above
    }
    // The ayah itself: its surah's name stays on screen above any other stretch of the surah.
    fun onScreen(track: AyahTrack): Boolean {
        val cell = cellOf(track)
        return cell >= 0 && list.layoutInfo.visibleItemsInfo.any { it.index == cell + above }
    }

    var last by remember(tab) { mutableStateOf<AyahTrack?>(null) }
    var goTo by remember(tab) { mutableStateOf(current) }
    LaunchedEffect(tab, current?.globalId) {
        val was = last
        last = current
        if (current == null || was == null || was.globalId == current.globalId) return@LaunchedEffect
        if (!onScreen(was)) return@LaunchedEffect
        unfold(current)
        goTo = current
    }
    LaunchedEffect(goTo, entries) {
        val index = goTo?.let(::indexOf) ?: return@LaunchedEffect
        withFrameNanos { } // these entries are on screen from here
        goTo = null
        // Already in sight, and not half under an edge: left where it is.
        val seen = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
        if (index < 0 || (seen != null && seen.offset >= 0 && seen.offset + seen.size <= list.layoutInfo.viewportEndOffset)) return@LaunchedEffect
        list.scrollToItem(index, -list.layoutInfo.viewportSize.height / 3)
    }
}

@Composable
private fun SurahRow(surah: Int, learned: Int, active: Boolean, open: Boolean, nameWidth: Dp, onClick: () -> Unit, onUnfold: () -> Unit) {
    val total = QuranConstants.VERSE_COUNTS[surah - 1]
    Row(Modifier.background(Panel), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onClick)
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp, vertical = 8.dp)
                .testTag(surahPanelRowTag(surah)),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = SurahNames.label(surah),
                color = if (active) AccentGreen else TextPrimary,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.widthIn(max = nameWidth),
            )
            Text(
                // How much of the surah is marked, not a bare count: "5 of 286 learned".
                text = if (learned > 0) tx("{0} of {1} learned", learned, total) else tx("{0} ayahs", total),
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
        IconButton(
            onClick = onUnfold,
            modifier = Modifier
                .semantics { if (open) collapse { onUnfold(); true } else expand { onUnfold(); true } }
                .testTag(surahPanelUnfoldTag(surah)),
        ) {
            Icon(
                if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = tx("Ayahs of {0}", SurahNames.name(surah)),
                tint = TextMuted,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockRow(entry: SurahPanelEntry.Blocks, onPick: (Int) -> Unit) {
    val total = QuranConstants.VERSE_COUNTS[entry.surah - 1]
    FlowRow(
        Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(CELL_GAP),
        verticalArrangement = Arrangement.spacedBy(CELL_GAP),
    ) {
        entry.starts.forEach { from ->
            val to = minOf(from + AYAH_BLOCK - 1, total)
            val on = from == entry.shown
            val label = tx("Ayahs {0}–{1}", from, to)
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) AccentGreen else Panel)
                    .border(BorderStroke(1.dp, if (on) AccentGreen else Border), RoundedCornerShape(50))
                    .clickable { onPick(from) }
                    .semantics { contentDescription = label; selected = on }
                    .testTag(surahPanelBlockTag(from))
                    .defaultMinSize(minHeight = 40.dp)
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$from–$to",
                    color = if (on) OnAccentGreen else TextMuted,
                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Ltr),
                )
            }
        }
    }
}

@Composable
private fun AyahCells(entry: SurahPanelEntry.Ayahs, columns: Int, currentId: Int?, learnedIds: Set<Int>, sayLearned: Boolean, onClick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = CELL_GAP), horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
        entry.ayahs.forEach { ayah ->
            val id = AyahMapping.surahAyahToGlobal(entry.surah, ayah)
            val now = id == currentId
            val known = id in learnedIds
            val name = tx("Ayah {0}", ayah)
            val label = if (known && sayLearned) "$name, ${tx("Learned")}" else name
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (known) AccentGreen.copy(alpha = 0.16f) else Panel)
                    .border(BorderStroke(if (now) 3.dp else 1.dp, if (now) AccentGreen else Border), RoundedCornerShape(10.dp))
                    .clickable { onClick(ayah) }
                    .semantics { contentDescription = label; selected = now }
                    .testTag(surahPanelAyahTag(id))
                    .defaultMinSize(minHeight = CELL),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "$ayah",
                    color = if (known) AccentGreen else TextPrimary,
                    fontWeight = if (known || now) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
            }
        }
        // The last row's cells are as wide as the others'.
        repeat(columns - entry.ayahs.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
private fun Pinned(pins: List<Pin>, current: AyahTrack?, onGoTo: (Int) -> Unit, onPinNow: () -> Unit, onEdit: (Pin) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
        if (current != null && pins.none { it.ayah == current.globalId }) {
            item(key = "now") {
                OutlinedButton(onClick = onPinNow, modifier = Modifier.fillMaxWidth().testTag(TAG_PIN_NOW)) {
                    Icon(Icons.Outlined.PushPin, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                    Text(tx("Pin this ayah"), textAlign = TextAlign.Center)
                }
            }
        }
        items(pins, key = { it.id }) { pin ->
            val now = pin.ayah == current?.globalId
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onGoTo(pin.ayah) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .testTag(pinRowTag(pin.ayah)),
                    verticalArrangement = Arrangement.Center,
                ) {
                    val color = if (now) AccentGreen else TextPrimary
                    if (pin.name.isNotEmpty()) Text(pin.name, color = color, fontWeight = FontWeight.SemiBold)
                    Text(
                        pin.place,
                        color = if (pin.name.isEmpty()) color else TextMuted,
                        fontWeight = if (now && pin.name.isEmpty()) FontWeight.Bold else FontWeight.Normal,
                        style = if (pin.name.isEmpty()) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton(onClick = { onEdit(pin) }, modifier = Modifier.testTag(pinEditTag(pin.ayah))) {
                    Icon(Icons.Filled.Edit, contentDescription = tx("Edit {0}", pin.label), tint = TextMuted)
                }
            }
        }
    }
}
