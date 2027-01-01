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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.MenuBook
import com.quran.learnedplayer.ui.player.TafsirSheet
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.FormatLineSpacing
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
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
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
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.Pin
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.player.AyahOverflowMode
import com.quran.learnedplayer.player.TapChoice
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerUiState
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.ui.common.SidePanel
import com.quran.learnedplayer.ui.common.SidePanelEdge
import com.quran.learnedplayer.ui.home.ChooseButton
import com.quran.learnedplayer.ui.player.BackgroundSheet
import com.quran.learnedplayer.ui.player.ShareDialog
import com.quran.learnedplayer.recite.ReciteController
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.ReciteUi
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.recite.ReciteWords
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
const val TAG_AYAH_OPTIONS = "menu_ayah_options"
const val TAG_FIT_AYAH = "fit_ayah"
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
const val TAG_OPEN_SETTINGS = "open_settings_from_player"
const val TAG_SHARE = "share_from_player"
const val TAG_OPEN_TAFSIR = "open_tafsir"
const val TAG_OPEN_BACKGROUND = "open_background_sheet"
const val TAG_WORD_MEANINGS_MENU = "menu_word_meanings"
const val TAG_REPEAT_WORD = "repeat_word_toggle"
const val TAG_READER_CARD = "reader_card"
const val TAG_EXPAND_PANEL = "expand_playback_panel"
fun revisionDelayTag(seconds: Int) = "revision_delay_$seconds"
fun playbackModeTag(mode: PlaybackMode) = "playback_mode_${mode.name}"
fun repeatModeTag(repeat: RepeatMode) = "repeat_mode_${repeat.name}"

/**
 * The whole player: an immersive ayah reader fills the screen, with the surah list as a
 * button-triggered side panel and playback controls in an expandable bottom panel.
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
    val pins by PinsStore.pins.collectAsState()
    var panelOnPins by remember { mutableStateOf(false) }
    var pinNotice by remember { mutableStateOf<PinNotice?>(null) }
    var editingPin by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(reciting != null) { if (reciting != null) pinNotice = null }
    var showBackgroundSheet by remember { mutableStateOf(false) }
    // Both are about the ayah they were asked for, though the player may go on.
    var sharing by remember { mutableStateOf<AyahTrack?>(null) }
    var tafsirOf by remember { mutableStateOf<AyahTrack?>(null) }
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
    LaunchedEffect(learnedIds.isEmpty()) { if (learnedIds.isNotEmpty()) tip = null }

    // The first tips, one after the other: at the microphone and at the surah list for someone who has marked nothing,
    // and then, or by itself for everybody else, the one about swiping.
    var firstTip by rememberSaveable { mutableStateOf<FirstTip?>(null) }
    var swipeTurn by rememberSaveable { mutableStateOf(false) }
    var swipeTip by remember { mutableStateOf(false) }
    val canRecite = showRecite && nowOn != null && recite.offers(nowOn)
    LaunchedEffect(learnedIds.isEmpty(), state.tracks.isNotEmpty(), welcomed) {
        when {
            !welcomed || state.tracks.isEmpty() -> firstTip = null
            learnedIds.isNotEmpty() || PlayerSettings.seenStartTip -> {
                if (learnedIds.isNotEmpty()) firstTip = null
                if (firstTip == null) swipeTurn = true
            }
            else -> {
                PlayerSettings.seenStartTip = true
                firstTip = if (canRecite) FirstTip.RECITE else FirstTip.MARK
            }
        }
    }
    LaunchedEffect(reciting != null) { if (reciting != null) { firstTip = null; swipeTip = false } }

    // The options of the ayah that was tapped, and where. What is about the ayah is there and not in the three dots,
    // unless a tap does something else.
    val tapToAdvance by PlayerSettings.tapToAdvanceFlow.collectAsState()
    val tapAsks by PlayerSettings.tapAsksFlow.collectAsState()
    val tapHasOptions = nowOn != null && TapChoice.of(tapToAdvance, tapAsks) == TapChoice.OPTIONS
    val wordOnScreen = remember { WordOnScreen() }
    var asked by remember { mutableStateOf<Asked?>(null) }
    val ask = { track: AyahTrack, at: Offset? -> asked = Asked(track, wordOnScreen.index.takeIf { wordByWord && reciting == null }, at) }
    // Longer than its place at its usual size, whichever way it is shown now.
    var ayahIsLong by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(menuOpen, showSurahPanel) { if (menuOpen || showSurahPanel) firstTip = null }

    var roomBelow by remember { mutableIntStateOf(0) }
    val swipes by PlayerSettings.swipeToNavigateFlow.collectAsState()
    val density = LocalDensity.current
    // Two lines of it, and more of them in larger text.
    val swipeTipFits = roomBelow >= with(density) { (76.dp * (density.fontScale * density.fontScale).coerceAtLeast(1f)).toPx() }
    val swipeTipDue = swipeTurn && swipes && swipeTipFits && !wordByWord && !wordFileMode && reciting == null &&
        state.introLabel == null && pinNotice == null
    LaunchedEffect(swipeTipDue) {
        if (swipeTipDue && !PlayerSettings.seenSwipeTip) {
            PlayerSettings.seenSwipeTip = true
            swipeTip = true
        } else if (!swipeTipDue) swipeTip = false
    }

    // Revise by section: a full screen of every run of consecutive learned ayahs. Only offered
    // while revising those ayahs — Full surah streams every ayah, marked or not, so there is
    // nothing to divide into sections.
    var showSections by remember { mutableStateOf(false) }

    val onReciteNow: () -> Unit = {
        nowOn?.let { track ->
            recite.startAt(track, PlayerStateHolder.uiState.value.currentTrack?.globalId)
            if (learnedIds.isEmpty() && !PlayerSettings.seenReciteTip) {
                PlayerSettings.seenReciteTip = true
                tip = StartTip.RECITE
            }
        }
    }

    fun isPinned(track: AyahTrack?) = track != null && pins.any { it.ayah == track.globalId }
    val pinnedHere = isPinned(state.currentTrack)
    fun pinOrEdit(track: AyahTrack) {
        val here = PinsStore.at(track.globalId)
        pinNotice = null
        when {
            here.isEmpty() -> pinNotice = pinAyah(track.globalId)
            here.size == 1 -> editingPin = here.first().id
            else -> { panelOnPins = true; showSurahPanel = true }
        }
    }
    val onPin: () -> Unit = { state.currentTrack?.let(::pinOrEdit) }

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
                        onAyahOptions = if (tapHasOptions) ({ nowOn?.let { ask(it, null) } }) else null,
                        showTranslation = showTranslation,
                        showWordMeanings = showWordMeanings,
                        allLearned = allLearned,
                        onToggleWordMeanings = { viewModel.setShowWordTranslations(!showWordMeanings) },
                        // With nothing marked there is nothing to revise: say so, and let the surah go on.
                        onModeChange = { if (it == PlaybackMode.REVISE && learnedIds.isEmpty()) tip = StartTip.LEARNED else viewModel.setMode(it) },
                        onWordViewChange = { viewModel.setWordView(it) },

                        onToggleTranslation = { PlayerSettings.showAyahTranslation = !showTranslation },
                        onOpenSurahPanel = { pinNotice = null; panelOnPins = false; showSurahPanel = true },
                        onOpenSettings = onOpenSettings,
                        onOpenBackground = { showBackgroundSheet = true },
                        onShare = state.currentTrack?.let { now -> { sharing = now } },
                        pinned = pinnedHere,
                        onPin = if (state.currentTrack != null) onPin else null,
                        onTafsir = state.currentTrack?.let { now -> { tafsirOf = now } },
                        menuOpen = menuOpen,
                        onMenu = { menuOpen = it },
                        onRecite = state.currentTrack?.takeIf { showRecite && (reciting != null || recite.offers(it)) }?.let {
                            { if (recite.ui.value == null) onReciteNow() else recite.back() }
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

                // Under its button, over the top of the ayah: it is gone in a while.
                firstTip?.let {
                    Box(
                        Modifier.zIndex(1f).fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true),
                        contentAlignment = if (it == FirstTip.RECITE) Alignment.TopStart else Alignment.TopEnd,
                    ) {
                        FirstTipCard(it, onGone = {
                            if (it == FirstTip.RECITE) firstTip = FirstTip.MARK else { firstTip = null; swipeTurn = true }
                        })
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
                        reciting != null -> Reciting(reciting!!, recite, state)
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
                            onAsk = nowOn?.takeIf { tapHasOptions }?.let { track -> { at -> ask(track, at) } },
                            wordOnScreen = wordOnScreen,
                            onHold = { menuOpen = true },
                            onRoomBelow = { roomBelow = it },
                            onLong = { ayahIsLong = it },
                            onSwiped = { swipeTip = false },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    asked?.let { (track, word, at) ->
                        val still = nowOn?.globalId == track.globalId
                        val onward = { if (still) wordOnScreen.step?.invoke(1) ?: viewModel.next() }
                        val repeatWord by PlayerSettings.repeatWordFlow.collectAsState()
                        TapMenu(
                            at = at,
                            title = Pin.placeOf(track.globalId) + word?.let { " · " + tx("word {n}").replace("{n}", "${it + 1}") }.orEmpty(),
                            words = wordFileMode || word != null,
                            wordView = wordByWord,
                            repeating = if (word != null) repeatWord else state.repeatMode == RepeatMode.AYAH && !repeatWord,
                            onNext = onward,
                            onRepeat = { on ->
                                when {
                                    on && word != null -> onPlayRequested { viewModel.repeatWordOf(track, word) }
                                    on -> onPlayRequested { viewModel.repeatAyah(track) }
                                    word != null -> viewModel.setRepeatWord(false)
                                    else -> viewModel.setRepeatMode(RepeatMode.OFF)
                                }
                            },
                            pinned = isPinned(track),
                            onTafsir = { tafsirOf = track },
                            onWordView = { viewModel.setWordView(it) },
                            onShare = { sharing = track },
                            onPin = { pinOrEdit(track) },
                            onAlways = { PlayerSettings.tapChoice = TapChoice.NEXT; onward() },
                            onDismiss = { asked = null },
                        )
                    }
                }

                if (swipeTip) {
                    Box(
                        Modifier.zIndex(1f).fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Bottom, unbounded = true),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        SwipeTipCard(onGone = { swipeTip = false })
                    }
                }

                // Takes no room of its own either: over the foot of the ayah.
                pinNotice?.takeIf { !showSurahPanel }?.let { notice ->
                    Box(
                        Modifier.zIndex(1f).fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Bottom, unbounded = true),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        PinCard(notice, pins, onNotice = { pinNotice = it }, onName = { editingPin = it.id })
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
                        pinned = pinnedHere,
                        onPin = onPin,
                        fitted = overflowMode == AyahOverflowMode.FIT_TO_SCREEN,
                        onFit = if (ayahIsLong && !wordByWord && nowOn != null) ({ PlayerSettings.ayahOverflowMode = it }) else null,
                        chrome = chrome,
                    )
                }
            }

            SidePanel(
                visible = showSurahPanel,
                edge = SidePanelEdge.END, // where its button is
                onDismiss = { showSurahPanel = false },
            ) {
                val close = { showSurahPanel = false }
                SurahPanel(
                    learnedIds = learnedIds,
                    pins = pins,
                    current = state.currentTrack,
                    revising = state.mode == PlaybackMode.REVISE,
                    onGoToLearned = { close(); viewModel.goToLearned(it) },
                    onGoTo = { surah, ayah -> close(); viewModel.playSurahFrom(surah, ayah, persistMode = true, startPlayback = false) },
                    onGoToPin = { close(); viewModel.goToPin(it) },
                    onPinNow = { state.currentTrack?.let { PinsStore.add(it.globalId) } },
                    onEditPin = { editingPin = it.id },
                    openOnPins = panelOnPins,
                    onOpenSections = { close(); showSections = true },
                    onChoose = { close(); onChoose() },
                    onMark = onBrowseSurahs,
                    onDismiss = close,
                )
            }
            // A pin removed in the list: its Undo lies over the list.
            pinNotice?.takeIf { showSurahPanel }?.let { notice ->
                PinCard(notice, pins, onNotice = { pinNotice = it }, onName = { editingPin = it.id }, modifier = Modifier.align(Alignment.BottomCenter))
            }
        }
    }

    editingPin?.let(PinsStore::find)?.let { pin ->
        EditPinDialog(pin, now = state.currentTrack?.globalId, onDismiss = { editingPin = null }, onRemoved = { pinNotice = it })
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
            viewModel.goToLearned(globalId)
        },
        onDismiss = { showSections = false },
    )
    tafsirOf?.let { track -> TafsirSheet(track.surah, track.ayah, onDismiss = { tafsirOf = null }) }
    sharing?.let { track ->
        ShareDialog(
            surah = track.surah,
            ayah = track.ayah,
            // The word being recited, unless an intro is playing or the ayah hasn't started.
            // With Word clips on, the player holds one word's own file, so its position is into
            // that word, not the ayah: use where the word starts in the ayah instead.
            atMs = when {
                state.introLabel != null || nowOn?.globalId != track.globalId -> null
                state.wordPlayback && PlayerSettings.useWordClips ->
                    state.wordSegments.getOrNull(state.currentWordIndex)?.let { it.first + 1 }
                else -> state.positionMs.takeIf { it > 0L }
            },
            onShareVideo = {
                sharing = null
                onMakeVideo(track.surah, track.ayah)
            },
            onDismiss = { sharing = null },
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
    /** Set while a tap on the ayah has its options, which are then not in here as well. */
    onAyahOptions: (() -> Unit)?,
    showTranslation: Boolean,
    showWordMeanings: Boolean,
    allLearned: Boolean,
    onToggleWordMeanings: () -> Unit,
    onModeChange: (PlaybackMode) -> Unit,
    onWordViewChange: (Boolean) -> Unit,
    onToggleTranslation: () -> Unit,
    onOpenSurahPanel: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackground: () -> Unit,
    onShare: (() -> Unit)?,
    pinned: Boolean = false,
    onPin: (() -> Unit)? = null,
    onTafsir: (() -> Unit)? = null,
    onRecite: (() -> Unit)? = null,
    reciting: Boolean = false,
    menuEnabled: Boolean = true,
    menuOpen: Boolean,
    onMenu: (Boolean) -> Unit,
    mistakes: Int = 0,
    checks: Int = 0,
    onMistakes: () -> Unit = {},
    chrome: Color,
) {
    // It mirrors in Urdu and Arabic, so the list opens on the side of its button there too.
    Row(
        modifier = Modifier.fillMaxWidth().background(chrome).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onRecite != null) {
            IconToggleButton(checked = reciting, onCheckedChange = { onRecite() }, modifier = Modifier.testTag(TAG_RECITE)) {
                Icon(Icons.Filled.Mic, contentDescription = tx("Recite & review"), tint = if (reciting) AccentGreen else TextMuted)
            }
        } else {
            Spacer(Modifier.size(48.dp)) // the title stays where it was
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
        IconButton(onClick = onOpenSurahPanel, modifier = Modifier.testTag(TAG_OPEN_SURAH_PANEL)) {
            Icon(Icons.AutoMirrored.Filled.List, contentDescription = tx("Surahs"), tint = TextMuted)
        }
        Box {
            IconButton(onClick = { onMenu(true) }, enabled = menuEnabled, modifier = Modifier.testTag(TAG_OPEN_ACTIONS_MENU)) {
                Icon(Icons.Filled.MoreVert, contentDescription = tx("More options"), tint = TextMuted.copy(alpha = if (menuEnabled) 1f else 0.4f))
            }
            DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { onMenu(false) },
            ) {
                // The way to them for a screen reader, and for whoever knew them here.
                if (onAyahOptions != null) MenuAction(tx("Ayah options"), Icons.Filled.TouchApp, TAG_AYAH_OPTIONS) {
                    onMenu(false); onAyahOptions()
                }
                val other = if (state.mode == PlaybackMode.FULL_SURAH) PlaybackMode.REVISE else PlaybackMode.FULL_SURAH
                // Only with the whole Qur'an learned is it the same list either way. A surah learned in
                // full is not enough: Full Surah is also the way to all the other surahs.
                if (other == PlaybackMode.REVISE || !allLearned) MenuAction(
                    label = if (other == PlaybackMode.REVISE) tx("Revise Learned Ayahs") else tx("Full Surah Mode"),
                    icon = Icons.Filled.Repeat,
                    tag = playbackModeTag(other),
                ) { onMenu(false); onModeChange(other) }
                if (onAyahOptions == null) MenuAction(
                    label = if (wordView) tx("View Full Ayah") else tx("Word by Word"),
                    icon = Icons.Filled.TextFields,
                    tag = if (wordView) TAG_VIEW_FULL_AYAH else TAG_TOGGLE_WORD_BY_WORD,
                ) { onMenu(false); onWordViewChange(!wordView) }
                MenuAction(
                    label = if (showTranslation) tx("Hide Translation") else tx("Show Translation"),
                    icon = Icons.Filled.Translate,
                    tag = TAG_AYAH_TRANSLATION_TOGGLE,
                ) { onMenu(false); onToggleTranslation() }
                MenuAction(
                    label = if (showWordMeanings) tx("Hide Word Meanings") else tx("Show Word Meanings"),
                    icon = Icons.Filled.Subtitles,
                    tag = TAG_WORD_MEANINGS_MENU,
                ) { onMenu(false); onToggleWordMeanings() }
                androidx.compose.material3.HorizontalDivider(color = Border)
                if (onAyahOptions == null) {
                    MenuAction(if (pinned) tx("Edit pin") else tx("Pin this ayah"), Icons.Outlined.PushPin, TAG_PIN_AYAH_MENU, enabled = onPin != null) {
                        onMenu(false); onPin?.invoke()
                    }
                    MenuAction(tx("Tafsir"), Icons.AutoMirrored.Filled.MenuBook, TAG_OPEN_TAFSIR, enabled = onTafsir != null) {
                        onMenu(false); onTafsir?.invoke()
                    }
                }
                if (mistakes > 0 || checks > 0) MenuAction(ReciteTexts.review(mistakes, checks), Icons.AutoMirrored.Filled.PlaylistAddCheck, TAG_MISTAKES_MENU) {
                    onMenu(false); onMistakes()
                }
                if (onAyahOptions == null) MenuAction(tx("Share"), Icons.Filled.Share, TAG_SHARE, enabled = onShare != null) {
                    onMenu(false); onShare?.invoke()
                }
                MenuAction(tx("Theme"), Icons.Filled.Wallpaper, TAG_OPEN_BACKGROUND) {
                    onMenu(false); onOpenBackground()
                }
                MenuAction(tx("Settings"), Icons.Filled.Settings, TAG_OPEN_SETTINGS) {
                    onMenu(false); onOpenSettings()
                }
            }
        }
    }
}

@Composable
internal fun MenuAction(label: String, icon: ImageVector, tag: String, enabled: Boolean = true, onClick: () -> Unit) {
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
    pinned: Boolean,
    onPin: () -> Unit,
    fitted: Boolean,
    /** Set for an ayah that is too long for its place: to have it fit, or scroll along. */
    onFit: ((AyahOverflowMode) -> Unit)?,
    chrome: Color,
) {
    Column(modifier = Modifier.fillMaxWidth().background(chrome)) {
        // Peek row — always visible; tap anywhere on it to expand/collapse the controls below.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .heightIn(min = 56.dp)
                .padding(horizontal = 16.dp, vertical = 4.dp)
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
            if (onFit != null) {
                IconButton(
                    onClick = { onFit(if (fitted) AyahOverflowMode.AUTO_SCROLL else AyahOverflowMode.FIT_TO_SCREEN) },
                    modifier = Modifier.testTag(TAG_FIT_AYAH),
                ) {
                    Icon(
                        if (fitted) Icons.Filled.FormatLineSpacing else Icons.Filled.CloseFullscreen,
                        contentDescription = if (fitted) tx("Auto scroll") else tx("Fit to screen"),
                        tint = TextMuted,
                    )
                }
            }
            if (pinned) PinButton(onPin)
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
                // Word clips are a recording of their own (Quran.com's), so while they are on the reciter is not heard.
                val reciter by PlayerSettings.reciterFlow.collectAsState()
                ReciterSelector(reciter, enabled = !useWordClips) { viewModel.setReciter(it) }
                WordClipsToggle(useWordClips) { viewModel.setUseWordClips(it) }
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
private fun ReciterSelector(active: Reciter, enabled: Boolean, onSelect: (Reciter) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(tx("Reciter"), color = TextMuted, style = MaterialTheme.typography.bodySmall)
        Box {
            Surface(
                onClick = { open = true },
                enabled = enabled,
                shape = RoundedCornerShape(12.dp),
                color = Panel,
                border = androidx.compose.foundation.BorderStroke(1.dp, Border),
                modifier = Modifier.fillMaxWidth().testTag(TAG_PLAYER_RECITER),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(active.displayName, color = if (enabled) TextPrimary else TextMuted.copy(alpha = 0.6f), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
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
            Text(tx("Recite individual words"), color = TextPrimary, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = tx("Turns off the reciter chosen above and plays only the words, one at a time."),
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

/** The ayah being recited, with the translations the player shows when its words are chosen to stay in sight. */
@Composable
private fun Reciting(ui: ReciteUi, recite: ReciteController, state: PlayerUiState) {
    val inSight = ui.options.words == ReciteWords.DIMMED && state.currentTrack?.globalId == ui.track.globalId
    val withMeanings by PlayerSettings.showWordTranslationsFlow.collectAsState()
    val translation = if (inSight) rememberAyahTranslation(state) else null
    val meanings = state.ayahWords.filter { !it.isEnd }.map { it.translation }
    ReciteReader(
        ui, onSelect = recite::select, onPeek = recite::peek, modifier = Modifier.fillMaxSize(),
        meanings = meanings.takeIf { inSight && withMeanings && it.size == ui.words.size },
        translation = translation?.let { { AyahTranslation(it) } },
    )
}
