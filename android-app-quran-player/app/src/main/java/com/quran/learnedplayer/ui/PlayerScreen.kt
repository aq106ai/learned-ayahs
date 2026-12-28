@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.quran.learnedplayer.ui

import com.quran.learnedplayer.ui.i18n.tx
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import com.quran.learnedplayer.ui.player.TafsirSheet
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Height
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.foundation.shape.CircleShape
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.ui.settings.reciterTag
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.ui.zIndex
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.AyahSections
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.player.AyahOverflowMode
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerUiState
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.ui.common.SidePanel
import com.quran.learnedplayer.ui.common.SidePanelEdge
import com.quran.learnedplayer.ui.home.ChooseButton
import com.quran.learnedplayer.ui.player.BackgroundSheet
import com.quran.learnedplayer.ui.player.ShareDialog
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.ui.recite.MistakesPanel
import com.quran.learnedplayer.ui.recite.ReciteLifecycle
import com.quran.learnedplayer.ui.recite.RecitePanel
import com.quran.learnedplayer.ui.recite.ReviewOffer
import com.quran.learnedplayer.ui.recite.ReviewPopup
import com.quran.learnedplayer.ui.recite.ReciteReader
import androidx.activity.compose.BackHandler
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quran.learnedplayer.ui.player.TAG_AYAH_TRANSLATION_TOGGLE
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.video.PlayerBackgrounds
import com.quran.learnedplayer.ui.theme.Bg
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.currentPalette

const val TAG_EMPTY_BROWSE = "empty_browse_surahs"
const val TAG_TOGGLE_WORD_BY_WORD = "toggle_word_by_word"
const val TAG_VIEW_FULL_AYAH = "view_ayah"
const val TAG_OPEN_SECTIONS = "open_sections"
const val TAG_AYAH_OVERFLOW_MENU = "menu_ayah_overflow"

fun ayahOverflowModeTag(mode: AyahOverflowMode) = "ayah_overflow_mode_${mode.name}"
const val TAG_RECITE = "recite_from_player"
const val TAG_MISTAKES_MENU = "menu_mistakes"
const val TAG_OPEN_ACTIONS_MENU = "open_actions_menu"
const val TAG_PLAYBACK_ERROR = "playback_error"
const val TAG_PLAY_PAUSE = "play_pause"
const val TAG_PLAY_STARTING = "play_starting"
const val TAG_PLAYER_RECITER = "player_reciter"
const val TAG_FULLSCREEN_NEXT = "fullscreen_next"
const val TAG_FULLSCREEN_PREVIOUS = "fullscreen_previous"
const val TAG_PREVIOUS_AYAH = "previous_ayah"
const val TAG_NEXT_AYAH = "next_ayah"
const val TAG_OPEN_SURAH_PANEL = "open_surah_panel"
const val TAG_OPEN_PLAYLIST_PANEL = "open_playlist_panel"
const val TAG_SURAH_PANEL_SEARCH = "surah_panel_search"
const val TAG_SURAH_PANEL_LIST = "surah_panel_list"
const val TAG_MANAGE_AYAHS = "manage_ayahs"
const val TAG_OPEN_SETTINGS = "open_settings_from_player"
const val TAG_SHARE = "share_from_player"
const val TAG_OPEN_TAFSIR = "open_tafsir"
const val TAG_OPEN_BACKGROUND = "open_background_sheet"
const val TAG_WORD_MEANINGS_MENU = "menu_word_meanings"
const val TAG_REPEAT_WORD = "repeat_word_toggle"
const val TAG_READER_CARD = "reader_card"
const val TAG_EXPAND_PANEL = "expand_playback_panel"
fun surahPanelRowTag(surah: Int) = "surah_panel_row_$surah"
fun revisionDelayTag(seconds: Int) = "revision_delay_$seconds"
fun playbackModeTag(mode: PlaybackMode) = "playback_mode_${mode.name}"
fun repeatModeTag(repeat: RepeatMode) = "repeat_mode_${repeat.name}"

/**
 * The whole player: an immersive ayah reader fills the screen, with surah navigation and the
 * playlist as button-triggered side panels and playback controls in an expandable bottom panel.
 * There is no separate "Now Playing" screen distinct from the fullscreen reader any more — this
 * *is* both.
 */
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onPlayRequested: (() -> Unit) -> Unit,
    onBrowseSurahs: () -> Unit,
    /** Opens the welcome guide at "What do you know by heart?". */
    onChoose: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onMakeVideo: (surah: Int, ayah: Int) -> Unit = { _, _ -> },
    /** The welcome guide ended with Recite: begin as soon as the learned list is here, then say so. */
    reciteOnArrival: Boolean = false,
    onReciteStarted: () -> Unit = {},
    reciteViewModel: ReciteViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsState()
    val recite = reciteViewModel.controller
    val reciting by recite.ui.collectAsState()
    val mistakes by recite.mistakes.collectAsState()
    val checks by recite.checks.collectAsState()
    val showRecite by PlayerSettings.reciteFlow.collectAsState()
    var showMistakes by rememberSaveable { mutableStateOf(false) }
    ReciteLifecycle(recite)
    var offerReview by rememberSaveable { mutableStateOf(false) }
    ReviewOffer(reciting?.phase) { offerReview = it && !showMistakes && recite.mistakes.value.isNotEmpty() }
    BackHandler(enabled = reciting != null && !showMistakes) { recite.back() }
    val wordFileMode = state.wordPlayback
    val wordByWord by PlayerSettings.wordViewFlow.collectAsState()
    var panelExpanded by rememberSaveable { mutableStateOf(false) }
    var showSurahPanel by remember { mutableStateOf(false) }
    var showPlaylistPanel by remember { mutableStateOf(false) }
    var showBackgroundSheet by remember { mutableStateOf(false) }
    var showShare by remember { mutableStateOf(false) }
    var showTafsir by remember { mutableStateOf(false) }
    val background by PlayerSettings.playerBackgroundFlow.collectAsState()
    val withBackground = background != PlayerBackgrounds.PLAIN
    val showTranslation by PlayerSettings.showAyahTranslationFlow.collectAsState()
    val showWordMeanings by PlayerSettings.showWordTranslationsFlow.collectAsState()
    val overflowMode by PlayerSettings.ayahOverflowModeFlow.collectAsState()
    // With the whole Qur'an learned "Full Surah Mode" is the same list, so the menu leaves it out.
    val learnedIds by viewModel.learnedIds.collectAsState()
    val allLearned = learnedIds.size >= LearnedAyahsStore.TOTAL_AYAHS
    val nowOn = state.currentTrack
    LaunchedEffect(reciteOnArrival, state.mode, nowOn?.globalId) {
        // What was playing before the guide is still here until the learned list has taken its place.
        if (!reciteOnArrival || state.mode != PlaybackMode.REVISE || nowOn == null || nowOn.globalId !in learnedIds) return@LaunchedEffect
        val from = state.tracks.drop(state.currentIndex).firstOrNull(recite::offers) ?: state.tracks.firstOrNull(recite::offers)
        if (from != null && from.globalId != nowOn.globalId) {
            viewModel.selectTrack(from) // and this runs again once it is on
            return@LaunchedEffect
        }
        onReciteStarted()
        if (from != null && recite.ui.value == null) recite.start(from)
    }

    // Told once each, but for the answer to choosing a mode that has nothing to play.
    var tip by rememberSaveable { mutableStateOf<StartTip?>(null) }
    val welcomed by PlayerSettings.seenIntroFlow.collectAsState()
    LaunchedEffect(learnedIds.isEmpty(), state.tracks.isNotEmpty(), welcomed) {
        if (learnedIds.isNotEmpty()) {
            tip = null
        } else if (state.tracks.isNotEmpty() && welcomed && !PlayerSettings.seenStartTip) {
            PlayerSettings.seenStartTip = true
            tip = StartTip.START
        }
    }

    // Revise by section: a full screen of every run of consecutive learned ayahs. Only offered
    // while revising those ayahs — Full surah streams every ayah, marked or not, so there is
    // nothing to divide into sections.
    var showSections by remember { mutableStateOf(false) }

    // The scene palette is already the app's colours. The bars let the picture show through them;
    // a light palette lets less through, so dark text never lands on a dark part of the picture.
    val lightScene = withBackground && currentPalette.isLight
    val chrome = if (withBackground) Panel.copy(alpha = if (lightScene) 0.82f else 0.75f) else Border

    ImmersiveSystemBars()
    // Keep the screen on for as long as there's something to read, not only while playing —
    // this screen is now always the reader, so a paused reading session should not sleep either.
    KeepScreenOn(enabled = state.isPlaying || state.tracks.isNotEmpty())

    Box(modifier = Modifier.fillMaxSize().background(if (withBackground) Bg else Panel)) {
        if (withBackground) {
            PlayerBackground(
                choice = background,
                surah = state.currentTrack?.surah,
                ayah = state.currentTrack?.ayah,
                animating = state.isPlaying,
                modifier = Modifier.fillMaxSize(),
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val controlsMaxHeight = maxHeight * 0.5f
            val reciteMaxHeight = maxOf(maxHeight * 0.6f, 220.dp)
            val headerMaxHeight = maxHeight * 0.4f
            Column(modifier = Modifier.fillMaxSize()) {
                Column(Modifier.heightIn(max = headerMaxHeight).verticalScroll(rememberScrollState())) {
                    ReaderHeader(
                        state = state,
                        wordView = wordByWord,
                        overflowMode = overflowMode,
                        onOverflowModeChange = { PlayerSettings.ayahOverflowMode = it },
                        showTranslation = showTranslation,
                        showWordMeanings = showWordMeanings,
                        allLearned = allLearned,
                        onToggleWordMeanings = { viewModel.setShowWordTranslations(!showWordMeanings) },
                        // With nothing marked there is nothing to revise: say so, and let the surah go on.
                        onModeChange = { if (it == PlaybackMode.REVISE && learnedIds.isEmpty()) tip = StartTip.LEARNED else viewModel.setMode(it) },
                        onWordViewChange = { viewModel.setWordView(it) },

                        onToggleTranslation = { PlayerSettings.showAyahTranslation = !showTranslation },
                        onOpenSurahPanel = { showSurahPanel = true },
                        onOpenPlaylistPanel = { showPlaylistPanel = true },
                        onOpenSettings = onOpenSettings,
                        onOpenBackground = { showBackgroundSheet = true },
                        onShare = if (state.currentTrack != null) ({ showShare = true }) else null,
                        onTafsir = if (state.currentTrack != null) ({ showTafsir = true }) else null,
                        onRecite = state.currentTrack?.takeIf { showRecite && (reciting != null || recite.offers(it)) }?.let { track ->
                            {
                                if (recite.ui.value == null) {
                                    recite.start(track)
                                    if (learnedIds.isEmpty() && !PlayerSettings.seenReciteTip) {
                                        PlayerSettings.seenReciteTip = true
                                        tip = StartTip.RECITE
                                    }
                                } else {
                                    recite.back()
                                }
                            }
                        },
                        reciting = reciting != null,
                        // Its items show or play the ayah, which would give it away.
                        menuEnabled = reciting?.covering != true,
                        mistakes = mistakes.size,
                        checks = checks.size,
                        onMistakes = { offerReview = false; recite.reviewing(); showMistakes = true },
                        chrome = chrome,
                    )
                }

                tip?.let {
                    Box(Modifier.heightIn(max = headerMaxHeight).fillMaxWidth().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
                        StartTipCard(it, onChoose = { tip = null; recite.close(); onChoose() }, onClose = { tip = null })
                    }
                }

                // Takes no room of its own: it lies over the top of the ayah.
                if (offerReview && mistakes.isNotEmpty() && !showMistakes) {
                    Box(
                        Modifier.zIndex(1f).fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        ReviewPopup(
                            mistakes.size,
                            onLater = { offerReview = false },
                            onReview = { offerReview = false; recite.reviewing(); showMistakes = true },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clipToBounds()
                        .then(
                            // The translucent card a shared video puts behind its text.
                            if (withBackground) {
                                Modifier
                                    .padding(12.dp)
                                    .background(Panel.copy(alpha = if (lightScene) 0.5f else 0.45f), RoundedCornerShape(24.dp))
                                    .testTag(TAG_READER_CARD)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    when {
                        state.isLoading -> CenteredMessage { LoadingContent(state) }
                        // Only when there is nothing to read. An audio error keeps the ayah on
                        // screen and shows above the controls instead.
                        state.error != null && state.tracks.isEmpty() -> CenteredMessage { ErrorContent(state, onBrowseSurahs) }
                        state.tracks.isEmpty() -> CenteredMessage { EmptyContent(onChoose, onBrowseSurahs) }
                        reciting != null -> ReciteReader(reciting!!, onSelect = recite::select, onPeek = recite::peek, modifier = Modifier.fillMaxSize())
                        else -> AyahReaderContent(
                            state = state,
                            wordByWord = wordByWord,
                            // A swipe or tap on the whole ayah is Next/Previous: a word while the
                            // words play one at a time. The word pager's edge pages move by ayah.
                            onPrevious = {
                                if (wordFileMode && wordByWord) viewModel.skipAyah(false) else viewModel.previous()
                            },
                            onNext = {
                                if (wordFileMode && wordByWord) viewModel.skipAyah(true) else viewModel.next()
                            },
                            onPlayWord = { viewModel.playWord(it) },
                            wordFileMode = wordFileMode,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }

                // The recite panel takes the controls' place, so nothing below invites a tap that plays.
                reciting?.let { ui ->
                    RecitePanel(
                        ui = ui,
                        controller = recite,
                        mistakes = mistakes.size,
                        checks = checks.size,
                        onReview = { offerReview = false; recite.reviewing(); showMistakes = true },
                        modifier = Modifier.heightIn(max = reciteMaxHeight).background(chrome),
                    )
                }
                if (reciting == null) Column(Modifier.heightIn(max = controlsMaxHeight)) {
                    val playbackError = state.error?.takeIf { state.tracks.isNotEmpty() }
                    if (playbackError != null) {
                        Text(
                            text = playbackError,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(chrome)
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                                .testTag(TAG_PLAYBACK_ERROR),
                        )
                    }

                    BottomPlaybackPanel(
                        state = state,
                        viewModel = viewModel,
                        onPlayRequested = onPlayRequested,
                        expanded = panelExpanded,
                        onToggleExpanded = { panelExpanded = !panelExpanded },
                        chrome = chrome,
                    )
                }
            }

            SidePanel(
                visible = showSurahPanel,
                edge = SidePanelEdge.START,
                onDismiss = { showSurahPanel = false },
            ) {
                SurahNavPanel(
                    viewModel = viewModel,
                    currentSurah = state.currentTrack?.surah,
                    // Only while revising learned ayahs: Full surah streams every ayah of the
                    // surah, marked or not, so there is nothing to divide into sections.
                    onOpenSections = if (state.mode == PlaybackMode.REVISE) {
                        { showSurahPanel = false; showSections = true }
                    } else {
                        null
                    },
                    onDismiss = { showSurahPanel = false },
                    onBrowseSurahs = onBrowseSurahs,
                )
            }

            SidePanel(
                visible = showPlaylistPanel,
                edge = SidePanelEdge.END,
                onDismiss = { showPlaylistPanel = false },
            ) {
                if (state.tracks.isNotEmpty()) {
                    PlaylistScreen(
                        state = state,
                        viewModel = viewModel,
                        onDismiss = { showPlaylistPanel = false },
                        onPlayRequested = onPlayRequested,
                    )
                }
            }
        }
    }

    SidePanel(
        visible = showMistakes,
        edge = SidePanelEdge.END,
        onDismiss = { recite.stopClips(); showMistakes = false },
    ) {
        MistakesPanel(recite, onDismiss = { recite.stopClips(); showMistakes = false })
    }

    if (showBackgroundSheet) BackgroundSheet(onDismiss = { showBackgroundSheet = false })
    SectionsScreen(
        visible = showSections,
        learnedIds = learnedIds,
        currentGlobalId = state.currentTrack?.globalId,
        firstWordOf = { surah, ayah -> viewModel.firstWordOf(surah, ayah) },
        onGoTo = { globalId ->
            showSections = false
            // The section's first ayah is marked, so it is already in the learned queue.
            state.tracks.firstOrNull { it.globalId == globalId }?.let { viewModel.selectTrack(it) }
        },
        onDismiss = { showSections = false },
    )
    val track = state.currentTrack
    if (showTafsir && track != null) TafsirSheet(track.surah, track.ayah, onDismiss = { showTafsir = false })
    if (showShare && track != null) {
        ShareDialog(
            surah = track.surah,
            ayah = track.ayah,
            // The word being recited, unless an intro is playing or the ayah hasn't started.
            // With Word clips on, the player holds one word's own file, so its position is into
            // that word, not the ayah: use where the word starts in the ayah instead.
            atMs = when {
                state.introLabel != null -> null
                state.wordPlayback && PlayerSettings.useWordClips ->
                    state.wordSegments.getOrNull(state.currentWordIndex)?.let { it.first + 1 }
                else -> state.positionMs.takeIf { it > 0L }
            },
            onShareVideo = {
                showShare = false
                onMakeVideo(track.surah, track.ayah)
            },
            onDismiss = { showShare = false },
        )
    }
}

/**
 * One row: the surah list, where you are, the playlist, and three dots holding everything that is
 * not transport. Mode and view are one menu item each, named for what choosing it does.
 */
@Composable
private fun ReaderHeader(
    state: PlayerUiState,
    wordView: Boolean,
    overflowMode: AyahOverflowMode,
    onOverflowModeChange: (AyahOverflowMode) -> Unit,
    showTranslation: Boolean,
    showWordMeanings: Boolean,
    allLearned: Boolean,
    onToggleWordMeanings: () -> Unit,
    onModeChange: (PlaybackMode) -> Unit,
    onWordViewChange: (Boolean) -> Unit,
    onToggleTranslation: () -> Unit,
    onOpenSurahPanel: () -> Unit,
    onOpenPlaylistPanel: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackground: () -> Unit,
    onShare: (() -> Unit)?,
    onTafsir: (() -> Unit)? = null,
    onRecite: (() -> Unit)? = null,
    reciting: Boolean = false,
    menuEnabled: Boolean = true,
    mistakes: Int = 0,
    checks: Int = 0,
    onMistakes: () -> Unit = {},
    chrome: Color,
) {
    // The row keeps its order in every language; the menu reads in the app's own direction.
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth().background(chrome).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onOpenSurahPanel, modifier = Modifier.testTag(TAG_OPEN_SURAH_PANEL)) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = tx("Browse surahs"), tint = TextMuted)
            }
            Text(
                text = state.fullscreenMeta,
                color = TextMuted,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (onRecite != null) {
                IconToggleButton(checked = reciting, onCheckedChange = { onRecite() }, modifier = Modifier.testTag(TAG_RECITE)) {
                    Icon(Icons.Filled.Mic, contentDescription = tx("Recite & review"), tint = if (reciting) AccentGreen else TextMuted)
                }
            }
            IconButton(onClick = onOpenPlaylistPanel, modifier = Modifier.testTag(TAG_OPEN_PLAYLIST_PANEL)) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = tx("Playlist"), tint = TextMuted)
            }
            var menuOpen by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = menuEnabled, modifier = Modifier.testTag(TAG_OPEN_ACTIONS_MENU)) {
                    Icon(Icons.Filled.MoreVert, contentDescription = tx("More options"), tint = TextMuted.copy(alpha = if (menuEnabled) 1f else 0.4f))
                }
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        val other = if (state.mode == PlaybackMode.FULL_SURAH) PlaybackMode.REVISE else PlaybackMode.FULL_SURAH
                        // Only with the whole Qur'an learned is it the same list either way. A surah learned in
                        // full is not enough: Full Surah is also the way to all the other surahs.
                        if (other == PlaybackMode.REVISE || !allLearned) MenuAction(
                            label = if (other == PlaybackMode.REVISE) tx("Revise Learned Ayahs") else tx("Full Surah Mode"),
                            icon = Icons.Filled.Repeat,
                            tag = playbackModeTag(other),
                        ) { menuOpen = false; onModeChange(other) }
                        MenuAction(
                            label = if (wordView) tx("View Full Ayah") else tx("Word by Word"),
                            icon = Icons.Filled.TextFields,
                            tag = if (wordView) TAG_VIEW_FULL_AYAH else TAG_TOGGLE_WORD_BY_WORD,
                        ) { menuOpen = false; onWordViewChange(!wordView) }
                        // Long ayahs is about what is on screen now, so it sits with the
                        // other view switches rather than in Settings. The word reader pages a
                        // word at a time and never overflows, so it is only offered here.
                        if (!wordView) MenuAction(
                            label = if (overflowMode == AyahOverflowMode.AUTO_SCROLL) tx("Fit to screen") else tx("Auto scroll"),
                            icon = Icons.Filled.Height,
                            tag = TAG_AYAH_OVERFLOW_MENU,
                        ) {
                            menuOpen = false
                            onOverflowModeChange(
                                if (overflowMode == AyahOverflowMode.AUTO_SCROLL) AyahOverflowMode.FIT_TO_SCREEN
                                else AyahOverflowMode.AUTO_SCROLL,
                            )
                        }
                        MenuAction(
                            label = if (showTranslation) tx("Hide Translation") else tx("Show Translation"),
                            icon = Icons.Filled.Translate,
                            tag = TAG_AYAH_TRANSLATION_TOGGLE,
                        ) { menuOpen = false; onToggleTranslation() }
                        MenuAction(
                            label = if (showWordMeanings) tx("Hide Word Meanings") else tx("Show Word Meanings"),
                            icon = Icons.Filled.Subtitles,
                            tag = TAG_WORD_MEANINGS_MENU,
                        ) { menuOpen = false; onToggleWordMeanings() }
                        androidx.compose.material3.HorizontalDivider(color = Border)
                        MenuAction(tx("Tafsir"), Icons.AutoMirrored.Filled.MenuBook, TAG_OPEN_TAFSIR, enabled = onTafsir != null) {
                            menuOpen = false; onTafsir?.invoke()
                        }
                        if (mistakes > 0 || checks > 0) MenuAction(ReciteTexts.review(mistakes, checks), Icons.AutoMirrored.Filled.PlaylistAddCheck, TAG_MISTAKES_MENU) {
                            menuOpen = false; onMistakes()
                        }
                        MenuAction(tx("Share"), Icons.Filled.Share, TAG_SHARE, enabled = onShare != null) {
                            menuOpen = false; onShare?.invoke()
                        }
                        MenuAction(tx("Theme"), Icons.Filled.Wallpaper, TAG_OPEN_BACKGROUND) {
                            menuOpen = false; onOpenBackground()
                        }
                        MenuAction(tx("Settings"), Icons.Filled.Settings, TAG_OPEN_SETTINGS) {
                            menuOpen = false; onOpenSettings()
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuAction(label: String, icon: ImageVector, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label, color = if (enabled) TextPrimary else TextMuted.copy(alpha = 0.5f)) },
        leadingIcon = { Icon(icon, contentDescription = null, tint = TextMuted.copy(alpha = if (enabled) 1f else 0.5f)) },
        enabled = enabled,
        onClick = onClick,
        modifier = Modifier.testTag(tag),
    )
}

@Composable
private fun CenteredMessage(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun LoadingContent(state: PlayerUiState) {
    CircularProgressIndicator()
    Text(state.loadingMessage, color = TextMuted)
}

@Composable
private fun EmptyContent(onChoose: () -> Unit, onBrowseSurahs: () -> Unit) {
    Text(
        text = tx("No ayahs marked yet."),
        color = TextPrimary,
        style = MaterialTheme.typography.titleMedium,
        textAlign = TextAlign.Center,
    )
    Text(
        text = tx("Mark the ayahs you have memorised. Your revision plays exactly these."),
        color = TextMuted,
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center,
    )
    ChooseButton(onChoose)
    OutlinedButton(
        onClick = onBrowseSurahs,
        modifier = Modifier.testTag(TAG_EMPTY_BROWSE),
    ) {
        Text(tx("Browse surahs"))
    }
}

@Composable
private fun ErrorContent(state: PlayerUiState, onBrowseSurahs: () -> Unit) {
    Text(
        state.error ?: tx("Something went wrong"),
        color = MaterialTheme.colorScheme.error,
        textAlign = TextAlign.Center,
    )
    OutlinedButton(onClick = onBrowseSurahs) {
        Text(tx("Browse surahs"))
    }
}

@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun BottomPlaybackPanel(
    state: PlayerUiState,
    viewModel: PlayerViewModel,
    onPlayRequested: (() -> Unit) -> Unit,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    chrome: Color,
) {
    Column(modifier = Modifier.fillMaxWidth().background(chrome)) {
        // Peek row — always visible; tap anywhere on it to expand/collapse the controls below.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .testTag(TAG_EXPAND_PANEL),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.introLabel ?: state.currentTrack?.let { "${it.index}. ${it.label}" }
                        ?: tx("Ready — press Play"),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        if (state.tracks.isNotEmpty()) {
                            append(tx("{0} of {1}", state.currentIndex + 1, state.tracks.size))
                        }
                        append(" · ${state.modeLabel}")
                    },
                    color = TextMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                contentDescription = if (expanded) tx("Collapse controls") else tx("Expand controls"),
                tint = TextMuted,
            )
        }

        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // While the words play one at a time, Previous and Next step words and the outer pair
            // move by ayah.
            val words = state.wordPlayback && state.currentTrack != null
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(if (words) 12.dp else 20.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (words) {
                    TransportButton(Icons.Filled.SkipPrevious, tx("Previous ayah"), TAG_PREVIOUS_AYAH, size = 42) { viewModel.skipAyah(false) }
                }
                if (words) {
                    TransportButton(Icons.AutoMirrored.Filled.KeyboardArrowLeft, tx("Previous word"), TAG_FULLSCREEN_PREVIOUS) { viewModel.stepWordOrAyah(false) }
                } else {
                    TransportButton(Icons.Filled.SkipPrevious, tx("Previous"), TAG_FULLSCREEN_PREVIOUS) { viewModel.previous() }
                }
                // The first sound can take a moment to arrive: it shows as going on from the press.
                val on = state.isPlaying || state.isStarting
                Surface(
                    onClick = {
                        if (on) viewModel.pause() else viewModel.playOrResume(onPlayRequested)
                    },
                    shape = CircleShape,
                    color = AccentGreen,
                    modifier = Modifier.size(60.dp).testTag(TAG_PLAY_PAUSE),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (on) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                            contentDescription = if (on) tx("Pause") else tx("Play"),
                            tint = OnAccentGreen,
                            modifier = Modifier.size(32.dp),
                        )
                        if (state.isStarting && !state.isPlaying) {
                            CircularProgressIndicator(Modifier.size(52.dp).testTag(TAG_PLAY_STARTING), color = OnAccentGreen, strokeWidth = 3.dp)
                        }
                    }
                }
                if (words) {
                    TransportButton(Icons.AutoMirrored.Filled.KeyboardArrowRight, tx("Next word"), TAG_FULLSCREEN_NEXT) { viewModel.stepWordOrAyah(true) }
                    TransportButton(Icons.Filled.SkipNext, tx("Next ayah"), TAG_NEXT_AYAH, size = 42) { viewModel.skipAyah(true) }
                } else {
                    TransportButton(Icons.Filled.SkipNext, tx("Next"), TAG_FULLSCREEN_NEXT) { viewModel.next() }
                }
            }
        }

        // Scrolls on its own rather than with the whole panel: with the repeat row, the delay
        // chips and the reciter open, scrolling the panel carried the collapse arrow off screen
        // and there was no way back.
        AnimatedVisibility(visible = expanded, modifier = Modifier.weight(1f, fill = false)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.durationMs > 0) {
                    SeekSlider(state, viewModel)
                }
                val repeatWord by PlayerSettings.repeatWordFlow.collectAsState()
                val useWordClips by viewModel.useWordClips.collectAsState()
                val learnedIds by viewModel.learnedIds.collectAsState()
                val surah = state.currentTrack?.surah
                // "Surah" repeats this surah's learned ayahs in the learned list; say so when
                // there is more than one of them to repeat.
                val severalLearnedHere = state.mode == PlaybackMode.REVISE && surah != null &&
                    remember(learnedIds, surah) { learnedIds.count { AyahMapping.globalToSurahAyah(it).first == surah } } > 1
                RepeatSelector(
                    active = state.repeatMode,
                    repeatWord = repeatWord,
                    surahLearnedAyahs = severalLearnedHere,
                    onSelect = { viewModel.setRepeatMode(it) },
                    onWord = { viewModel.setRepeatWord(!repeatWord) },
                )
                // Word clips repeat without a pause: each is a file of its own, looped by the player.
                if (state.repeatMode == RepeatMode.AYAH || (repeatWord && !useWordClips)) {
                    val revisionDelay by PlayerSettings.revisionDelay.collectAsState()
                    RevisionDelaySelector(revisionDelay) { viewModel.setRevisionDelay(it) }
                }
                WordClipsToggle(useWordClips) { viewModel.setUseWordClips(it) }
                // Word clips are Quran.com's own recording, so there is no reciter to choose.
                if (!useWordClips) {
                    val reciter by PlayerSettings.reciterFlow.collectAsState()
                    ReciterSelector(reciter) { viewModel.setReciter(it) }
                }
            }
        }
    }
}

/** Previous / Next: a quiet round button either side of Play, as on the web. */
@Composable
private fun TransportButton(icon: ImageVector, label: String, tag: String, size: Int = 48, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Panel,
        border = androidx.compose.foundation.BorderStroke(1.dp, Border),
        modifier = Modifier.size(size.dp).testTag(tag),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, tint = TextPrimary, modifier = Modifier.size((size * 0.54f).dp))
        }
    }
}

/** The ayah reciter, picked where it is heard. Changing it rebuilds the queue (setReciter). */
@Composable
private fun ReciterSelector(active: Reciter, onSelect: (Reciter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tx("Reciter"), color = TextMuted, style = MaterialTheme.typography.bodySmall)
        Box {
            Surface(
                onClick = { open = true },
                shape = RoundedCornerShape(12.dp),
                color = Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                modifier = Modifier.fillMaxWidth().testTag(TAG_PLAYER_RECITER),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(active.displayName, color = TextPrimary, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TextMuted)
                }
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Reciter.entries.forEach { option ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                option.displayName,
                                color = if (option == active) AccentGreen else TextPrimary,
                                fontWeight = if (option == active) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        },
                        onClick = { open = false; onSelect(option) },
                        modifier = Modifier.testTag(reciterTag(option)),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeekSlider(state: PlayerUiState, viewModel: PlayerViewModel) {
    // Seek once on release — seeking on every drag pixel makes playback stutter.
    var dragPositionMs by remember(state.currentTrack?.globalId, state.durationMs) { mutableStateOf<Float?>(null) }
    val shownPositionMs = dragPositionMs?.toLong() ?: state.positionMs.coerceIn(0L, state.durationMs)
    Column {
        Slider(
            value = shownPositionMs.toFloat(),
            onValueChange = { dragPositionMs = it },
            onValueChangeFinished = {
                dragPositionMs?.let { viewModel.seekTo(it.toLong()) }
                dragPositionMs = null
            },
            valueRange = 0f..state.durationMs.toFloat(),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatTime(shownPositionMs), color = TextMuted, style = MaterialTheme.typography.bodySmall)
            Text(formatTime(state.durationMs), color = TextMuted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}

@Composable
private fun RevisionDelaySelector(activeSeconds: Int, onSelect: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = tx("Pause before repeat — time to revise or press Next"),
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            PlayerSettings.REVISION_DELAY_CHOICES.forEach { seconds ->
                ModeChip(
                    label = if (seconds == 0) tx("Off") else "${seconds}s",
                    selected = seconds == activeSeconds,
                    modifier = Modifier.testTag(revisionDelayTag(seconds)),
                    onClick = { onSelect(seconds) },
                )
            }
        }
    }
}

@Composable
private fun RepeatSelector(
    active: RepeatMode,
    repeatWord: Boolean,
    surahLearnedAyahs: Boolean,
    onSelect: (RepeatMode) -> Unit,
    onWord: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = tx("Repeat"),
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // One choice of four. Word repeats the word being recited, in either view.
            ModeChip(
                label = tx("Ayah"),
                selected = !repeatWord && active == RepeatMode.AYAH,
                modifier = Modifier.testTag(repeatModeTag(RepeatMode.AYAH)),
                onClick = { onSelect(RepeatMode.AYAH) },
            )
            ModeChip(
                label = if (surahLearnedAyahs) tx("Surah learned ayahs") else tx("Surah"),
                selected = !repeatWord && active == RepeatMode.SURAH,
                modifier = Modifier.testTag(repeatModeTag(RepeatMode.SURAH)),
                onClick = { onSelect(RepeatMode.SURAH) },
            )
            ModeChip(
                label = tx("Word"),
                selected = repeatWord,
                modifier = Modifier.testTag(TAG_REPEAT_WORD),
                onClick = onWord,
            )
            ModeChip(
                label = tx("Off"),
                selected = !repeatWord && active == RepeatMode.OFF,
                modifier = Modifier.testTag(repeatModeTag(RepeatMode.OFF)),
                onClick = { onSelect(RepeatMode.OFF) },
            )
        }
    }
}

@Composable
private fun WordClipsToggle(enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!enabled) }
            .testTag(com.quran.learnedplayer.ui.settings.TAG_USE_WORD_CLIPS),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(tx("Word clips (Quran.com)"), color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = if (enabled) {
                    tx("Each word from Quran.com, one at a time, in place of your reciter.")
                } else {
                    tx("Off: your ayah reciter. On: each word from Quran.com, one at a time.")
                },
                color = TextMuted,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Panel,
                checkedTrackColor = AccentGreen,
            ),
        )
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    if (selected) {
        Button(
            onClick = onClick,
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
            colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Panel),
        ) {
            Text(
                label,
                maxLines = 2,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 14.sp,
            )
        }
    } else {
        OutlinedButton(
            onClick = onClick,
            modifier = modifier,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
        ) {
            Text(
                label,
                maxLines = 2,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                fontSize = 12.sp,
                lineHeight = 14.sp,
            )
        }
    }
}

/** All 114 surahs, searchable, opened from the header. Picking one jumps within the current
 *  queue if it has learned ayahs, otherwise switches to streaming it in full — the only way to
 *  actually hear a surah with nothing marked in it yet. */
@Composable
private fun SurahNavPanel(
    viewModel: PlayerViewModel,
    currentSurah: Int?,
    onOpenSections: (() -> Unit)?,
    onDismiss: () -> Unit,
    onBrowseSurahs: () -> Unit,
) {
    val learnedIds by viewModel.learnedIds.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val countsBySurah = remember(learnedIds) {
        learnedIds.groupingBy { AyahMapping.globalToSurahAyah(it).first }.eachCount()
    }
    val surahs = remember(query) { (1..114).filter { matchesSurahQuery(it, query) } }
    // One section is the whole learned list in one stretch — there is nothing to pick between.
    val sectionCount = remember(learnedIds) { AyahSections.of(learnedIds).size }

    fun selectSurah(surah: Int) {
        if (!viewModel.jumpToSurah(surah)) {
            viewModel.playSurahFrom(surah, 1, persistMode = true, startPlayback = false)
        }
        onDismiss()
    }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = tx("Surahs"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextMuted)
            }
        }
        if (onOpenSections != null && sectionCount > 1) {
            OutlinedButton(
                onClick = onOpenSections,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(TAG_OPEN_SECTIONS),
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.FormatListBulleted,
                    contentDescription = null,
                    modifier = Modifier.padding(end = 8.dp).size(18.dp),
                )
                Text(tx("Revise by Section"))
            }
        }
        OutlinedButton(
            onClick = onBrowseSurahs,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(TAG_MANAGE_AYAHS),
        ) {
            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
            Text(tx("Manage learned ayahs"))
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .testTag(TAG_SURAH_PANEL_SEARCH),
            singleLine = true,
            placeholder = { Text(tx("Search surah")) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = TextMuted) },
            keyboardOptions = KeyboardOptions.Default,
        )
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(TAG_SURAH_PANEL_LIST),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(surahs, key = { it }) { surah ->
                val active = surah == currentSurah
                val learned = countsBySurah[surah] ?: 0
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectSurah(surah) }
                        .background(if (active) Border else Panel, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 12.dp)
                        .testTag(surahPanelRowTag(surah)),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = SurahNames.label(surah),
                        color = if (active) AccentGreen else TextPrimary,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    Text(
                        // How much of the surah is marked, not a bare count: "5 of 286 learned".
                        text = if (learned > 0) {
                            tx("{0} of {1} learned", learned, QuranConstants.VERSE_COUNTS[surah - 1])
                        } else {
                            tx("{0} ayahs", QuranConstants.VERSE_COUNTS[surah - 1])
                        },
                        color = if (learned > 0) AccentGreen else TextMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

private fun matchesSurahQuery(surah: Int, query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim()
    return surah.toString() == q || SurahNames.name(surah).contains(q, ignoreCase = true) || SurahNames.latin(surah).contains(q, ignoreCase = true)
}
