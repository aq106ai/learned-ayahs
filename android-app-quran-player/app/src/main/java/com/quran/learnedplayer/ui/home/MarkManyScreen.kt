package com.quran.learnedplayer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.Bg
import com.quran.learnedplayer.ui.theme.TextMuted

const val TAG_MARK_MANY_SCREEN = "mark_many_screen"

/**
 * Every way to mark a lot: the whole Qur'an, juz by juz, a typed list, or a file. Reached from
 * "Manage learned ayahs"; [WaysToMark] is also the welcome's last page. Export is a backup, so
 * it is in Settings. The web's markManyView (views/markMany.js) is the same.
 */
@Composable
fun MarkManyScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onRevise: () -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    onExport: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val learned by viewModel.learnedIds.collectAsState()
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(scroll).testTag(TAG_MARK_MANY_SCREEN)) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tx("Back"), tint = TextMuted)
            }
            Text(tx("Mark many ayahs at once"), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LearnedSummary(learned, onRevise)
            WaysToMark(learned, viewModel::addLearned, viewModel::removeLearned, onExport, onType, onImport, scroll)
        }
    }
}
