package com.quran.learnedplayer.ui

import com.quran.learnedplayer.ui.i18n.tx
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SurahJumpSheet(
    availableSurahs: List<Int>,
    tracks: List<AyahTrack>,
    currentSurah: Int?,
    onDismiss: () -> Unit,
    onSurahSelected: (Int) -> Unit,
    allowAnySurah: Boolean = false,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var numberText by remember(currentSurah) { mutableStateOf(currentSurah?.toString() ?: "") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    // Full surah can stream any surah, so there is nothing to refuse and nothing to leave out.
    val listed = remember(availableSurahs, allowAnySurah, query) {
        if (allowAnySurah) (1..114).filter { matchesJumpQuery(it, query) } else availableSurahs
    }

    fun tryGoToNumber() {
        val n = numberText.trim().toIntOrNull()
        when {
            n == null -> errorText = tx("Enter a surah number")
            n !in 1..114 -> errorText = tx("Use a number from 1 to 114")
            !allowAnySurah && n !in availableSurahs ->
                errorText = tx("Surah {0} is not in your learned playlist", n)
            else -> {
                onSurahSelected(n)
                onDismiss()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = tx("Go to surah"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
            )
            Text(
                text = if (allowAnySurah) {
                    tx("Search surah by name or number")
                } else {
                    tx("Type a surah number or pick from your learned surahs below.")
                },
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
            // Every surah is listed and the search takes a number too, so the number field —
            // which exists to reach a surah the list leaves out — would only be a second box.
            if (allowAnySurah) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(tx("Search surah")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = numberText,
                        onValueChange = {
                            numberText = it.filter { ch -> ch.isDigit() }.take(3)
                            errorText = null
                        },
                        label = { Text(tx("Surah #")) },
                        placeholder = { Text(tx("e.g. 114")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { tryGoToNumber() }) {
                        Text(tx("Go"))
                    }
                }
                errorText?.let {
                    Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
            Text(
                text = if (allowAnySurah) tx("All surahs") else tx("Learned surahs ({0})", availableSurahs.size),
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary,
            )
            if (listed.isEmpty() && allowAnySurah) {
                Text(
                    text = tx("No surah matches that search."),
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(listed, key = { it }) { surah ->
                    val active = surah == currentSurah
                    val learned = tracks.count { it.surah == surah }
                    // Among all 114, say what is marked; a surah with nothing marked is listed
                    // by its length rather than as "0 ayahs".
                    val countLabel = when {
                        !allowAnySurah -> if (learned == 1) tx("1 ayah") else tx("{0} ayahs", learned)
                        learned > 0 -> tx("{0} learned", learned)
                        else -> tx("{0} ayahs", QuranConstants.VERSE_COUNTS[surah - 1])
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSurahSelected(surah)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = SurahNames.label(surah),
                            color = if (active) AccentGreen else TextPrimary,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        )
                        Text(
                            text = countLabel,
                            color = if (allowAnySurah && learned > 0) AccentGreen else TextMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

/** The same test as the player's surah panel: the number, or part of either name. */
private fun matchesJumpQuery(surah: Int, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim()
    return surah.toString() == q ||
        SurahNames.name(surah).contains(q, ignoreCase = true) ||
        SurahNames.latin(surah).contains(q, ignoreCase = true)
}

@Composable
fun SurahJumpButton(
    currentSurah: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Text(
            text = currentSurah?.let { SurahNames.title(it) } ?: tx("Choose surah…"),
            maxLines = 1,
        )
    }
}
