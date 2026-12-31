package com.quran.learnedplayer.ui.settings

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import com.quran.learnedplayer.recite.ReciteModel
import com.quran.learnedplayer.ui.i18n.tx
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.quran.learnedplayer.BuildConfig
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AudioDownloader
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.data.WordAudioDownloader
import com.quran.learnedplayer.data.WordReciter
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.player.TapChoice
import com.quran.learnedplayer.ui.common.SourcesAndDisclaimerText
import com.quran.learnedplayer.ui.home.UnmarkAll
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Bg
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.arabicStyle
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.quran.learnedplayer.data.ContentRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val TAG_EXPORT = "export_learned"
const val TAG_SETTINGS_IMPORT = "settings_import_learned"
const val TAG_SHOW_INTRO = "settings_show_intro"
const val TAG_HADITH = "settings_hadith"
const val TAG_SETTINGS_SCREEN = "settings_screen"
const val TAG_WORD_TRANSLATIONS_TOGGLE = "word_translations_toggle"
const val TAG_SETTINGS_AYAH_TRANSLATION = "settings_ayah_translation_toggle"
const val TAG_SETTINGS_CLEAR_CONTENT = "settings_clear_content"
const val TAG_SWIPE_TO_NAVIGATE_TOGGLE = "swipe_to_navigate_toggle"
const val TAG_RECITE_TOGGLE = "recite_toggle"
const val TAG_RECITE_REMOVE = "recite_remove_model"
fun tapChoiceTag(choice: TapChoice) = "tap_choice_${choice.name}"
const val TAG_DOWNLOAD_OFFLINE = "download_offline"
const val TAG_REMOVE_RECITATIONS = "remove_saved_recitations"
const val TAG_REMOVE_RECITATIONS_CONFIRM = "remove_saved_recitations_confirm"
const val TAG_DOWNLOAD_WORD_CLIPS = "download_word_clips"
fun reciterTag(reciter: Reciter) = "reciter_${reciter.name}"
fun wordReciterTag(reciter: WordReciter) = "word_reciter_${reciter.name}"
const val TAG_SEEK_INSIDE_AYAH = "seek_inside_ayah_audio"
const val TAG_USE_WORD_CLIPS = "use_word_clips"
/** The Dark and Light chips, which live in the player's Background and theme sheet. */
fun appThemeTag(theme: AppTheme) = "app_theme_${theme.name}"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val state by viewModel.uiState.collectAsState()
    val reciter by viewModel.reciter.collectAsState()
    val swipeToNavigate by viewModel.swipeToNavigate.collectAsState()
    val tapToAdvance by PlayerSettings.tapToAdvanceFlow.collectAsState()
    val tapAsks by PlayerSettings.tapAsksFlow.collectAsState()
    val context = LocalContext.current
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    // Counting the saved audio lists its directories and stats every file, so it runs off the main thread,
    // and only once the download progress has settled for a moment (it ticks once per file).
    var wordClipsCached by remember { mutableStateOf(0) }
    var recitationBytes by remember { mutableStateOf(0L) }
    LaunchedEffect(state.downloadProgress, state.tracks) {
        delay(300)
        wordClipsCached = withContext(Dispatchers.IO) { WordAudioDownloader(context).cachedCount() }
        recitationBytes = withContext(Dispatchers.IO) { AudioDownloader(context).savedBytes() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .verticalScroll(rememberScrollState())
            .testTag(TAG_SETTINGS_SCREEN),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tx("Back"), tint = TextMuted)
            }
            Text(tx("Settings"), style = MaterialTheme.typography.titleLarge)
        }

        Section(tx("App language")) {
            Text(
                text = tx("The translation and word meanings follow it (Arabic shows none). You can choose others below."),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            UiLanguagePicker()
        }

        Section(tx("Translation and tafsir")) {
            Text(
                text = tx("Shown beside the Arabic in the player, the surah pages, shared text and videos. Saheeh International and the English word meanings come with the app; other editions download from Quran.com when chosen and are kept for offline use."),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            ContentChoices()
            var cleared by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()
            TextButton(
                onClick = {
                    scope.launch {
                        val bytes = withContext(Dispatchers.IO) { ContentRepository.downloadedBytes() }
                        if (bytes == 0L) {
                            cleared = tx("Nothing is downloaded. The bundled translation and meanings always stay.")
                        } else {
                            withContext(Dispatchers.IO) { ContentRepository.clearDownloaded() }
                            cleared = tx("Downloaded translations removed ({0} KB). They download again when shown.", bytes / 1024)
                        }
                    }
                },
                modifier = Modifier.testTag(TAG_SETTINGS_CLEAR_CONTENT),
            ) { Text(tx("Remove downloaded translations"), color = AccentGreen) }
            cleared?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted) }
        }

        Section(tx("Gestures")) {
            Text(
                text = tx("Swipe or tap on the player to move between ayahs."),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { viewModel.setSwipeToNavigate(!swipeToNavigate) }
                    .padding(top = 12.dp)
                    .testTag(TAG_SWIPE_TO_NAVIGATE_TOGGLE),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(tx("Swipe to navigate"), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = tx("Swipe left/right on the player to move between ayahs."),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
                Switch(
                    checked = swipeToNavigate,
                    onCheckedChange = { viewModel.setSwipeToNavigate(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Panel,
                        checkedTrackColor = AccentGreen,
                    ),
                )
            }
            // All three are always here: the way back to the options, and to a tap that does nothing.
            val tapChoice = TapChoice.of(tapToAdvance, tapAsks)
            Text(tx("When you tap the ayah"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp))
            FlowRow(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TapChoice.entries.forEach { choice ->
                    FilterChip(
                        selected = choice == tapChoice,
                        onClick = { PlayerSettings.tapChoice = choice },
                        label = { Text(choice.label) },
                        modifier = Modifier.testTag(tapChoiceTag(choice)),
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = Border,
                            labelColor = TextMuted,
                            selectedContainerColor = AccentGreen,
                            selectedLabelColor = Panel,
                        ),
                    )
                }
            }
            if (tapChoice != TapChoice.NOTHING) {
                Text(tx("In word by word, a tap goes to the next word."), style = MaterialTheme.typography.bodySmall, color = TextMuted)
            }
        }

        ReciteSettings()

        Section(tx("Word audio")) {
            Text(
                text = tx("Word-by-word playback uses one clip per word. Saving them lets it run without a connection."),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(top = 16.dp),
            )
            Button(
                onClick = viewModel::downloadRecitationWordClips,
                enabled = state.tracks.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentGreen,
                    contentColor = Panel,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp)
                    .testTag(TAG_DOWNLOAD_WORD_CLIPS),
            ) {
                Text(tx("Save word clips for offline playback"))
            }
            Text(
                text = if (wordClipsCached > 0) {
                    tx("{0} word clips saved for learned ayahs", wordClipsCached)
                } else {
                    tx("Not downloaded — word-by-word playback will stream")
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        Section(tx("Offline")) {
            // Reports on whatever queue is currently active (it can be a full-surah stream
            // rather than the whole learned list), same as when this lived on the player.
            val queueIsMaster = (state.mode == PlaybackMode.REVISE || state.mode == PlaybackMode.WORD_BY_WORD) &&
                state.repeatMode != RepeatMode.SURAH
            val cached = state.tracks.count { it.localPath != null }
            val total = state.tracks.size
            val introsCached = state.audhuCached && state.bismillahCached
            val allCached = total > 0 && cached == total && (!queueIsMaster || introsCached)
            val wordMode = state.wordPlayback && PlayerSettings.useWordClips
            val statusText = when {
                state.downloadProgress != null -> state.downloadProgress
                total == 0 -> null
                wordMode -> tx("Offline: word clips for your learned ayahs (stream otherwise)")
                queueIsMaster && introsCached -> tx("Offline: {0}/{1} · A'udhu + Bismillah", cached, total)
                queueIsMaster -> tx("Offline: {0}/{1} · intro clips stream online", cached, total)
                state.mode == PlaybackMode.FULL_SURAH -> tx("Offline: {0}/{1} (your learned ayahs only)", cached, total)
                else -> tx("Offline: {0}/{1}", cached, total)
            }

            Button(
                onClick = viewModel::downloadAllLearned,
                enabled = state.tracks.isNotEmpty() && (wordMode || !allCached),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentGreen,
                    contentColor = Panel,
                ),
                modifier = Modifier.testTag(TAG_DOWNLOAD_OFFLINE),
            ) {
                Text(
                    when {
                        wordMode -> tx("Save word audio for offline")
                        allCached -> tx("Saved offline")
                        else -> tx("Save learned ayahs for offline")
                    },
                )
            }
            statusText?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (allCached) AccentGreen else TextMuted,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (recitationBytes > 0) RemoveRecitations(recitationBytes, viewModel::removeSavedRecitations)
        }

        Section(tx("Your learned ayahs")) {
            val learned by viewModel.learnedIds.collectAsState()
            val pins by PinsStore.pins.collectAsState()
            Text(
                text = tx("Back up your list, or move it to another phone or the web app."),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                OutlinedButton(onClick = onExport, enabled = learned.isNotEmpty() || pins.isNotEmpty(), modifier = Modifier.testTag(TAG_EXPORT)) { Text(tx("Export")) }
                OutlinedButton(onClick = onImport, modifier = Modifier.testTag(TAG_SETTINGS_IMPORT)) { Text(tx("Import")) }
                UnmarkAll(learned, viewModel::removeLearned, onExport)
            }
        }

        Section(tx("About")) {
            Text(
                text = tx("Learned Ayahs Player v{0}", BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            Text(
                text = tx("Recitation: {0} (everyayah.com)\nArabic: KFGQPC Hafs (King Fahd Complex)", reciter.displayName),
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
            )
            TextButton(onClick = { PlayerSettings.guideOpen.value = true }, modifier = Modifier.testTag(TAG_SHOW_INTRO)) {
                Text(tx("See the welcome guide again"), color = AccentGreen)
            }
        }

        Section(tx("Why revise")) { Hadith() }

        Section(tx("Sources and disclaimer")) {
            SourcesAndDisclaimerText()
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Panel)
            .padding(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Column(modifier = Modifier.padding(top = 6.dp)) { content() }
    }
}

/** The saved ayahs of every reciter, asked about first. */
@Composable
private fun RemoveRecitations(bytes: Long, onRemove: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val mb = (bytes + BYTES_IN_MB - 1) / BYTES_IN_MB
    TextButton(onClick = { asking = true }, modifier = Modifier.testTag(TAG_REMOVE_RECITATIONS)) {
        Text(tx("Remove saved recitations ({0} MB)", mb), color = AccentGreen)
    }
    if (!asking) return
    AlertDialog(
        onDismissRequest = { asking = false },
        containerColor = Panel,
        title = { Text(tx("Remove saved recitations?"), color = TextPrimary) },
        text = {
            Text(
                tx("This removes the saved ayahs of every reciter from this phone. They play online until you save them again. Your learned list and word clips stay."),
                color = TextMuted,
            )
        },
        confirmButton = {
            TextButton(onClick = { asking = false; onRemove() }, modifier = Modifier.testTag(TAG_REMOVE_RECITATIONS_CONFIRM)) {
                Text(tx("Remove"), color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = { asking = false }) { Text(tx("Cancel"), color = TextMuted) } },
    )
}

private const val BYTES_IN_MB = 1024L * 1024L

@Composable
private fun Hadith() = Column(Modifier.testTag(TAG_HADITH), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(
        text = "تَعَاهَدُوا هَذَا الْقُرْآنَ، فَوَالَّذِي نَفْسُ مُحَمَّدٍ بِيَدِهِ " +
            "لَهُوَ أَشَدُّ تَفَلُّتًا مِنَ الْإِبِلِ فِي عُقُلِهَا",
        style = arabicStyle(22f),
        color = TextPrimary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        text = tx("\"Keep refreshing your knowledge of the Qur'an, for by Him in Whose Hand my soul is, it is more liable to escape than camels which are tied.\""),
        style = MaterialTheme.typography.bodyMedium,
        color = TextPrimary,
    )
    Text(tx("Sahih al-Bukhari 5033 · Sahih Muslim 791"), style = MaterialTheme.typography.bodySmall, color = TextMuted)
}

@Composable
private fun ReciteSettings() {
    val context = LocalContext.current
    val shown by PlayerSettings.reciteFlow.collectAsState()
    var removed by remember { mutableStateOf<String?>(null) }
    Section(tx("Recite & review")) {
        Text(
            text = tx("Recite from memory, ayah after ayah. It goes on to the next ayah by itself, and plays a word back when it hears a mistake."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = shown, role = Role.Switch, onValueChange = { PlayerSettings.recite = it })
                .padding(top = 12.dp)
                .testTag(TAG_RECITE_TOGGLE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(tx("Show the microphone button"), style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = tx("In the player. The first time, it asks before downloading a listening model. Your voice stays on this device."),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextMuted,
                )
            }
            Switch(
                checked = shown,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedThumbColor = Panel, checkedTrackColor = AccentGreen),
            )
        }
        Text(
            text = tx("This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 12.dp),
        )
        TextButton(
            onClick = {
                removed = if (ReciteModel.of(context).remove()) tx("The listening model was removed.") else tx("The listening model is not on this device.")
            },
            modifier = Modifier.testTag(TAG_RECITE_REMOVE),
        ) { Text(tx("Remove the listening model"), color = AccentGreen) }
        removed?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = TextMuted) }
    }
}

@Composable
private fun Choice(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        modifier = Modifier.testTag(tag),
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Border,
            labelColor = TextMuted,
            selectedContainerColor = AccentGreen,
            selectedLabelColor = Panel,
        ),
    )
}
