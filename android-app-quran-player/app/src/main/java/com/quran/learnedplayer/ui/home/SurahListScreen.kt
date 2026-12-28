package com.quran.learnedplayer.ui.home

import com.quran.learnedplayer.ui.i18n.tx
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Bg
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted

const val TAG_SURAH_LIST = "surah_list"
const val TAG_SEARCH_FIELD = "surah_search"
const val TAG_MARK_MANY = "mark_many"
const val TAG_CHOOSE_KNOWN = "choose_known"
const val TAG_SURAH_HINT = "surah_hint"
const val TAG_BACK_TO_MAIN = "home_back_to_main"
fun surahSelectAllTag(surah: Int) = "surah_select_all_$surah"
fun surahRowTag(surah: Int) = "surah_row_$surah"

/** "Manage learned ayahs": how much is marked, the way to mark a lot at once ([MarkManyScreen]), and
 *  every surah, to mark whole or to open. The web's views/surahs.js is the same.
 *  [isOnboarding] is true while the player hasn't been reached yet this session (a fresh
 *  install starts here with nothing to go "back" to): the header button reads "Proceed" and
 *  moves forward into the player, rather than "Back" popping to it. */
@Composable
fun SurahListScreen(
    viewModel: PlayerViewModel,
    onOpenSurah: (Int) -> Unit,
    onMarkMany: () -> Unit,
    /** Opens the welcome guide at "What do you know by heart?". */
    onChoose: () -> Unit,
    isOnboarding: Boolean,
    onBackToMain: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    val learnedIds by viewModel.learnedIds.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    // The welcome guide is AppNav's: it shows over the player and Settings too, not just here.

    // Learned counts per surah, recomputed only when the selection changes.
    val countsBySurah = remember(learnedIds) {
        learnedIds.groupingBy { AyahMapping.globalToSurahAyah(it).first }.eachCount()
    }

    Column(modifier = Modifier.fillMaxSize().background(Bg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (isOnboarding) Arrangement.End else Arrangement.Start,
        ) {
            TextButton(onClick = onBackToMain, modifier = Modifier.testTag(TAG_BACK_TO_MAIN)) {
                if (isOnboarding) {
                    Text(
                        text = tx("Proceed"),
                        color = AccentGreen,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = AccentGreen,
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = null,
                        tint = TextMuted,
                    )
                    Text(
                        text = tx("Back"),
                        color = TextMuted,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        SurahList(query, countsBySurah, onOpenSurah, viewModel::setSurahLearned) {
            // It scrolls away with the list, so a small or sideways screen keeps its room.
            item(key = "head") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tx("Manage learned ayahs"), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                    if (learnedIds.isEmpty()) {
                        Text(
                            tx("Mark the ayahs you have memorised. Your revision plays exactly these."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                        if (query.isBlank()) ChooseButton(onChoose, Modifier.fillMaxWidth().padding(top = 6.dp))
                    }
                    LearnedSummary(learnedIds, onRevise = onBackToMain)
                    state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                }
            }
            // A search has the page to itself, and with nothing marked there is one thing to do first.
            if (query.isBlank() && learnedIds.isNotEmpty()) {
                item(key = "mark_many") {
                    MarkRow(
                        tx("Mark many ayahs at once"), tx("The whole Qur'an, by juz, or a typed list"), Icons.Filled.DoneAll, onMarkMany,
                        Modifier.testTag(TAG_MARK_MANY), accent = true,
                    )
                }
            }
            item(key = "search") {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().testTag(TAG_SEARCH_FIELD),
                    singleLine = true,
                    placeholder = { Text(tx("Search surah by name or number")) },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextMuted) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
            }
            if (query.isBlank() && learnedIds.isEmpty()) {
                item(key = "hint") {
                    Text(
                        tx("Tap a circle to mark the whole surah. Open a surah to mark single ayahs."),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        modifier = Modifier.testTag(TAG_SURAH_HINT),
                    )
                }
            }
        }
    }
}

/** The one thing to do while nothing is marked, here and in the player. */
@Composable
internal fun ChooseButton(onClick: () -> Unit, modifier: Modifier = Modifier) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
    modifier = modifier.testTag(TAG_CHOOSE_KNOWN),
) { Text(tx("Choose what you know")) }

@Composable
private fun SurahList(
    query: String,
    countsBySurah: Map<Int, Int>,
    onOpenSurah: (Int) -> Unit,
    onSetSurahLearned: (Int, Boolean) -> Unit,
    head: LazyListScope.() -> Unit,
) {
    val surahs = remember(query) {
        (1..114).filter { matchesSurah(it, query) }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag(TAG_SURAH_LIST),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 16.dp, end = 16.dp, bottom = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        head()
        items(surahs, key = { it }) { surah ->
            SurahRow(
                surah = surah,
                learnedCount = countsBySurah[surah] ?: 0,
                onClick = { onOpenSurah(surah) },
                onSetLearned = { learned -> onSetSurahLearned(surah, learned) },
            )
        }
        if (surahs.isEmpty()) item(key = "none") { Text(tx("No surah matches that search."), color = TextMuted) }
    }
}

@Composable
private fun SurahRow(
    surah: Int,
    learnedCount: Int,
    onClick: () -> Unit,
    onSetLearned: (Boolean) -> Unit,
) {
    val total = QuranConstants.VERSE_COUNTS[surah - 1]
    val allLearned = learnedCount >= total
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Panel)
            .clickable(onClick = onClick)
            .padding(12.dp)
            .testTag(surahRowTag(surah)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier.size(36.dp).clip(CircleShape).background(Border),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = surah.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = AccentGreen,
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(SurahNames.name(surah), style = MaterialTheme.typography.titleMedium)
            Text(
                text = tx("{0} ayahs", total) + if (learnedCount > 0) " · " + tx("{0} learned", learnedCount) else "",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
        }
        // Marks the whole surah without opening it. A partly-marked surah completes on the first
        // tap rather than clearing, so this can never silently discard ayahs already marked —
        // clearing takes a second, deliberate tap on a fully marked surah.
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .toggleable(value = allLearned, role = Role.Checkbox) { onSetLearned(!allLearned) }
                .semantics {
                    contentDescription = if (allLearned) {
                        tx("Unmark all of {0}", SurahNames.name(surah))
                    } else {
                        tx("Mark all of {0} learned", SurahNames.name(surah))
                    }
                }
                .testTag(surahSelectAllTag(surah)),
            contentAlignment = Alignment.Center,
        ) { MarkCircle(all = allLearned, some = learnedCount > 0) }
    }
}

private fun matchesSurah(surah: Int, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim()
    return surah.toString() == q ||
        (SurahNames.name(surah).contains(q, ignoreCase = true) || SurahNames.latin(surah).contains(q, ignoreCase = true))
}
