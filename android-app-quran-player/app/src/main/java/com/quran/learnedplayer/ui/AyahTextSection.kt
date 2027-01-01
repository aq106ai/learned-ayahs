package com.quran.learnedplayer.ui

import com.quran.learnedplayer.ui.common.saysQuran
import com.quran.learnedplayer.ui.i18n.tx
import android.os.SystemClock
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.quran.learnedplayer.data.WordSync
import com.quran.learnedplayer.player.AyahOverflowMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerUiState
import com.quran.learnedplayer.ui.common.WordByWordFlow
import com.quran.learnedplayer.ui.common.advanceOnTap
import com.quran.learnedplayer.ui.common.onHold
import com.quran.learnedplayer.ui.common.swipeToAdvance
import com.quran.learnedplayer.ui.theme.ARABIC_BASE_SIZE
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.findActivity
import com.quran.learnedplayer.ui.theme.quranFace
import com.quran.learnedplayer.video.VideoTexts
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** UI-side tick between service progress updates, for smooth word tracking. */
private const val SMOOTH_TICK_MS = 100L
private const val LONG_SETTLE_MS = 150L

/** Ayah font size (sp) in the immersive reader. */
private const val ARABIC_FULLSCREEN_SIZE = 34f

/** Fit-to-screen never shrinks past this fraction of [ARABIC_FULLSCREEN_SIZE]. */
private const val MIN_FIT_SCALE = 0.4f
private const val FIT_SCALE_STEP = 0.05f

const val TAG_FULLSCREEN_WHOLE_AYAH = "fullscreen_whole_ayah"
const val TAG_AYAH_TRANSLATION = "ayah_translation"

/** The whole-ayah translation's size (sp), before fit-to-screen shrinks it with the Arabic. */
private const val TRANSLATION_SIZE = 17f

/**
 * The player's central reading area: the word-by-word pager or the whole-ayah view, with
 * swipe/tap-to-advance wired in. [wordByWord] is owned by the caller (the toggle lives in
 * the screen header now that this is the only reader — there's no separate inline/fullscreen
 * split anymore).
 */
@Composable
fun AyahReaderContent(
    state: PlayerUiState,
    wordByWord: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onPlayWord: (Int) -> Unit = {},
    wordFileMode: Boolean = false,
    /** Set while a tap on the ayah asks what to do, instead of moving on: where the tap was. */
    onAsk: ((Offset) -> Unit)? = null,
    /** Told which word is on screen, one at a time. */
    wordOnScreen: WordOnScreen = remember { WordOnScreen() },
    onHold: () -> Unit = {},
    onSwiped: () -> Unit = {},
    /** The height left free below the whole ayah, which stands in the middle. */
    onRoomBelow: (Int) -> Unit = {},
    /** Whether the whole ayah is longer than its place at its usual size, whichever way it is shown. */
    onLong: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val swipeToNavigate by PlayerSettings.swipeToNavigateFlow.collectAsState()
    val tapToAdvance by PlayerSettings.tapToAdvanceFlow.collectAsState()
    // Tap/swipe-to-advance would fight the word pager's own swipe/tap handling. A tap that asks is the same in both.
    val tapAdvances = tapToAdvance && (!wordByWord || onAsk != null)
    val swipeAdvances = swipeToNavigate && !wordByWord

    // The word reader pages horizontally and must fill this area exactly; the whole-ayah view
    // instead needs to handle a long ayah (2:282 is the extreme) outgrowing it — either by
    // scrolling or by shrinking, see WholeAyahReader.
    Box(
        modifier = modifier
            .testTag(TAG_FULLSCREEN_WHOLE_AYAH)
            .swipeToAdvance(
                enabled = swipeAdvances,
                onAdvance = { onSwiped(); onNext() },
                onGoBack = { onSwiped(); onPrevious() },
            )
            .advanceOnTap(
                enabled = tapAdvances,
                label = when {
                    onAsk != null -> tx("Choose what to do")
                    state.wordPlayback -> tx("Next word")
                    else -> tx("Next ayah")
                },
            ) { at -> if (onAsk != null) onAsk(at) else onNext() }
            .onHold(tx("More options"), onHold),
    ) {
        if (wordByWord) {
            WordByWordView(
                state = state,
                onNextAyah = onNext,
                onPreviousAyah = onPrevious,
                onPlayWord = onPlayWord,
                wordFileMode = wordFileMode,
                tapAsks = onAsk != null,
                onScreen = wordOnScreen,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            WholeAyahReader(
                state = state,
                onRoomBelow = onRoomBelow,
                onLong = onLong,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * The non-word-by-word reader. [PlayerSettings.ayahOverflowMode] picks how it handles an ayah
 * taller than one screen: [AyahOverflowMode.AUTO_SCROLL] scrolls to keep the word being recited
 * centred as it plays; [AyahOverflowMode.FIT_TO_SCREEN] shrinks the font instead so the whole
 * ayah is visible at once, no scrolling.
 */
@Composable
private fun WholeAyahReader(
    state: PlayerUiState,
    onRoomBelow: (Int) -> Unit,
    onLong: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val overflowMode by PlayerSettings.ayahOverflowModeFlow.collectAsState()
    val translation = rememberAyahTranslation(state)
    val density = LocalDensity.current
    // Measured from this slot, not from the window. A min-height taken from the full window
    // centers a short ayah below the fold, so the gap between the header and the controls
    // stays blank and the text never reaches the accessibility tree.
    var viewportPx by remember { mutableIntStateOf(0) }
    var ayahPx by remember { mutableIntStateOf(0) }
    val hasWords = state.ayahWords.isNotEmpty()
    // Not while the next ayah's words are on their way.
    LaunchedEffect(viewportPx, ayahPx, hasWords) { if (hasWords && ayahPx > 0) onRoomBelow((viewportPx - ayahPx) / 2) }
    // Its height at the usual size, also while it is made to fit.
    var usualPx by remember { mutableIntStateOf(0) }
    val roomPx = (viewportPx - with(density) { 48.dp.roundToPx() }).coerceAtLeast(0)
    val long = viewportPx > 0 && usualPx > roomPx
    LaunchedEffect(long, hasWords) {
        if (!hasWords) return@LaunchedEffect
        if (!long) delay(LONG_SETTLE_MS) // the next ayah is measured, and its translation read, a moment after its words
        onLong(long)
    }
    var containerCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned {
                viewportPx = it.size.height
                containerCoordinates = it
            },
    ) {
        when (overflowMode) {
            AyahOverflowMode.FIT_TO_SCREEN -> {
                val fitScroll = rememberScrollState()
                LaunchedEffect(state.currentTrack?.globalId) { fitScroll.scrollTo(0) }
                Box(Modifier.fillMaxSize().verticalScroll(fitScroll).testTag("ayah_reader_scroll")) {
                    Box(
                        modifier = Modifier.fillMaxWidth()
                            .heightIn(min = with(density) { viewportPx.toDp() })
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        ShrinkToFit(maxHeightPx = roomPx, onUsualHeight = { usualPx = it }, modifier = Modifier.fillMaxWidth().onSizeChanged { ayahPx = it.height }) { fontScale ->
                            Column(modifier = Modifier.fillMaxWidth()) {
                                AyahWordsContent(state = state, large = true, fontScale = fontScale, modifier = Modifier.fillMaxWidth())
                                translation?.let { AyahTranslation(it, fontScale) }
                            }
                        }
                    }
                }
            }
            AyahOverflowMode.AUTO_SCROLL -> {
                val scrollState = rememberScrollState()
                val ayahId = state.currentTrack?.globalId
                LaunchedEffect(ayahId) { scrollState.scrollTo(0) }
                val viewport = with(density) { viewportPx.toDp() }
                Box(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).testTag("ayah_reader_scroll")) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (viewportPx > 0) Modifier.heightIn(min = viewport) else Modifier)
                            .padding(horizontal = 16.dp, vertical = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Column(Modifier.fillMaxWidth().onSizeChanged { ayahPx = it.height; usualPx = it.height }) {
                            AyahWordsContent(
                                state = state,
                                large = true,
                                scrollState = scrollState,
                                containerCoordinates = { containerCoordinates },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            translation?.let { AyahTranslation(it) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The current ayah in the chosen translation edition (the one shared videos use) when
 * [PlayerSettings.showAyahTranslation] is on; null while it loads, or when it's off. Loaded off
 * the main thread: the first call reads the whole edition, or downloads it.
 */
@Composable
internal fun rememberAyahTranslation(state: PlayerUiState): String? {
    val show by PlayerSettings.showAyahTranslationFlow.collectAsState()
    val edition by PlayerSettings.translationEditionFlow.collectAsState()
    val track = state.currentTrack
    val context = LocalContext.current
    val key = if (show && track != null) Triple(track.surah, track.ayah, edition) else null
    // Clear the old translation as soon as the ayah changes. The keyed effect cancels an
    // obsolete load, so it cannot put the previous ayah's translation under new Arabic.
    var loaded by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key) {
        loaded = key?.let { (surah, ayah) ->
            withContext(Dispatchers.IO) { VideoTexts(context).translation(surah, ayah) }
        }
    }
    return loaded
}

@Composable
internal fun AyahTranslation(text: String, fontScale: Float = 1f) {
    Text(
        text = text,
        color = TextPrimary.copy(alpha = 0.92f),
        style = MaterialTheme.typography.bodyLarge,
        fontSize = (TRANSLATION_SIZE * fontScale).sp,
        lineHeight = (TRANSLATION_SIZE * 1.4f * fontScale).sp,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp, start = 4.dp, end = 4.dp)
            .testTag(TAG_AYAH_TRANSLATION),
    )
}

/**
 * Measures [content] at decreasing font scales (1.0 down to [MIN_FIT_SCALE]) until it fits
 * within [maxHeightPx], then commits to that scale. A real measurement pass at each candidate
 * scale — rather than an approximation — is what makes this work for both the plain-text and
 * word-by-word-with-translations layouts, whose heights aren't simply related to font size.
 */
@Composable
private fun ShrinkToFit(
    maxHeightPx: Int,
    /** Told its height at scale 1. */
    onUsualHeight: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (fontScale: Float) -> Unit,
) {
    SubcomposeLayout(modifier) { constraints ->
        val loose = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
        var scale = 1f
        var placeables = subcompose(scale) { Box(Modifier.clearAndSetSemantics {}) { content(scale) } }.map { it.measure(loose) }
        var height = placeables.maxOfOrNull { it.height } ?: 0
        onUsualHeight(height)
        while (height > maxHeightPx && scale > MIN_FIT_SCALE) {
            scale = (scale - FIT_SCALE_STEP).coerceAtLeast(MIN_FIT_SCALE)
            placeables = subcompose(scale) { Box(Modifier.clearAndSetSemantics {}) { content(scale) } }.map { it.measure(loose) }
            height = placeables.maxOfOrNull { it.height } ?: 0
        }
        // Measurement candidates must not leak duplicate text into accessibility.
        placeables = subcompose("visible") { content(scale) }.map { it.measure(loose) }
        height = placeables.maxOfOrNull { it.height } ?: 0
        val width = (placeables.maxOfOrNull { it.width } ?: 0).coerceAtMost(constraints.maxWidth)
        layout(width, height) {
            placeables.forEach { it.place(0, 0) }
        }
    }
}

/**
 * Hide status/nav bars for true fullscreen. Transient swipe-to-show bars
 * auto-hide again (sticky immersive) so the chrome does not stay visible.
 */
@Composable
fun ImmersiveSystemBars() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        val window = view.context.findActivity()?.window
            ?: return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController(window, view)
        val previousBehavior = controller.systemBarsBehavior
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            controller.systemBarsBehavior = previousBehavior
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }
}

/**
 * Position interpolated between the service's progress ticks so the word highlight
 * moves smoothly. Resyncs to the real position on every service update.
 */
@Composable
private fun rememberSmoothPositionMs(positionMs: Long, isPlaying: Boolean): Long {
    var smooth by remember { mutableLongStateOf(positionMs) }
    LaunchedEffect(positionMs, isPlaying) {
        smooth = positionMs
        if (!isPlaying) return@LaunchedEffect
        val startedAt = SystemClock.elapsedRealtime()
        while (true) {
            delay(SMOOTH_TICK_MS)
            smooth = positionMs + (SystemClock.elapsedRealtime() - startedAt)
        }
    }
    return smooth
}

/**
 * Scrolls [scrollState] so the point [pointInSource] (in [source]'s own coordinate space) ends
 * up vertically centred inside [container]. Used to keep the word being recited centred rather
 * than merely visible — computed as a relative delta from current on-screen positions, so it
 * keeps working correctly as scrolling itself moves those positions between calls.
 */
private suspend fun centerOn(
    scrollState: ScrollState,
    container: LayoutCoordinates,
    source: LayoutCoordinates,
    pointInSource: Offset,
) {
    if (!container.isAttached || !source.isAttached) return
    val pointInContainer = try {
        container.localPositionOf(source, pointInSource)
    } catch (_: IllegalStateException) {
        return
    }
    val delta = pointInContainer.y - container.size.height / 2f
    // A broken coordinate space (insets, a not-yet-placed child) used to fling the ayah
    // far past the viewport and leave the reader looking empty.
    if (!delta.isFinite() || abs(delta) > 100_000f) return
    scrollState.animateScrollBy(delta)
}

@Composable
private fun AyahWordsContent(
    state: PlayerUiState,
    modifier: Modifier = Modifier,
    large: Boolean = false,
    fontScale: Float = 1f,
    scrollState: ScrollState? = null,
    containerCoordinates: (() -> LayoutCoordinates?)? = null,
) {
    val words = state.ayahWords
    val fontSize = (if (large) ARABIC_FULLSCREEN_SIZE else ARABIC_BASE_SIZE) * fontScale
    val showTranslations by PlayerSettings.showWordTranslationsFlow.collectAsState()
    when {
        state.ayahTextLoading -> Text(
            text = tx("Loading text…"),
            color = TextMuted,
            modifier = modifier,
            textAlign = TextAlign.Center,
        )
        words.isEmpty() -> Text(
            text = "…",
            color = TextMuted,
            modifier = modifier,
            textAlign = TextAlign.Center,
        )
        else -> {
            // No highlight during the A'udhu/Bismillah intro (its position isn't the
            // ayah's) or before the ayah has started playing.
            val highlightEnabled = state.introLabel == null &&
                (state.isPlaying || state.positionMs > 0L)
            val smoothPosition = rememberSmoothPositionMs(state.positionMs, state.isPlaying)
            // Empty when this ayah has no validated timings; the words then simply don't
            // highlight, rather than being lit up from a guess.
            val segments = state.wordSegments
            val contentWordCount = remember(words) { words.count { !it.isEnd } }
            val activeIndex = if (state.wordPlayback) {
                // One word at a time (Word clips, or Repeat: Word): the position is into that
                // word, so the service's own word index is the one to light.
                state.currentWordIndex.coerceIn(-1, contentWordCount - 1)
            } else if (highlightEnabled) {
                WordSync.activeWordIndex(smoothPosition, segments, contentWordCount)
            } else {
                -1
            }

            if (showTranslations) {
                var activeWordCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
                if (scrollState != null && containerCoordinates != null) {
                    LaunchedEffect(activeIndex, state.isPlaying) {
                        if (!state.isPlaying || activeIndex < 0) return@LaunchedEffect
                        val container = containerCoordinates() ?: return@LaunchedEffect
                        val word = activeWordCoordinates ?: return@LaunchedEffect
                        centerOn(
                            scrollState = scrollState,
                            container = container,
                            source = word,
                            pointInSource = Offset(word.size.width / 2f, word.size.height / 2f),
                        )
                    }
                }
                WordByWordFlow(
                    words = words,
                    modifier = modifier.fillMaxWidth(),
                    fontSize = fontSize,
                    activeIndex = activeIndex,
                    onActiveWordPositioned = if (scrollState != null) {
                        { coordinates -> activeWordCoordinates = coordinates }
                    } else {
                        null
                    },
                )
                return
            }
            // Single RTL AnnotatedString keeps Arabic shaping correct — highlighting
            // whole words via spans doesn't break ligatures (unlike per-word layouts).
            // The colours are keys too: the spans bake them in, so a theme switch must
            // rebuild the string or a paused ayah keeps the old theme's highlight colours.
            // The words as the mushaf style's font writes them ([QuranText]); [plain] is our own text.
            val face = quranFace()
            val drawn = remember(words, face) { words.map { it.copy(text = face.draw(it.text)) } }
            val plain = remember(words) { words.joinToString("") { if (it.isEnd) " ${it.text}" else "${it.text} " } }
            val text = remember(drawn, activeIndex, AccentGreen, TextMuted) {
                buildAnnotatedString {
                    var wordIndex = 0
                    drawn.forEach { word ->
                        if (word.isEnd) {
                            append(" ${word.text}")
                        } else {
                            when {
                                activeIndex < 0 -> append(word.text)
                                wordIndex == activeIndex -> withStyle(
                                    SpanStyle(color = AccentGreen, fontWeight = FontWeight.Bold),
                                ) { append(word.text) }
                                wordIndex > activeIndex -> withStyle(
                                    SpanStyle(color = TextMuted),
                                ) { append(word.text) }
                                else -> append(word.text)
                            }
                            append(" ")
                            wordIndex++
                        }
                    }
                }
            }
            // Character offset of each content word's first glyph within [text], in the exact
            // append order used above — the lookup that turns "which word is active" into
            // "which line is it on" once the real layout is known.
            val wordStartOffsets = remember(drawn) {
                val offsets = IntArray(contentWordCount)
                var wordIndex = 0
                var charIndex = 0
                drawn.forEach { word ->
                    if (word.isEnd) {
                        charIndex += 1 + word.text.length
                    } else {
                        offsets[wordIndex] = charIndex
                        charIndex += word.text.length + 1
                        wordIndex++
                    }
                }
                offsets
            }
            var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
            var textCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
            if (scrollState != null && containerCoordinates != null) {
                LaunchedEffect(activeIndex, state.isPlaying) {
                    if (!state.isPlaying || activeIndex !in wordStartOffsets.indices) return@LaunchedEffect
                    val layout = textLayout ?: return@LaunchedEffect
                    val container = containerCoordinates() ?: return@LaunchedEffect
                    val textCoords = textCoordinates ?: return@LaunchedEffect
                    val line = layout.getLineForOffset(wordStartOffsets[activeIndex])
                    val lineMidY = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
                    centerOn(
                        scrollState = scrollState,
                        container = container,
                        source = textCoords,
                        pointInSource = Offset(0f, lineMidY),
                    )
                }
            }
            Text(
                text = text,
                color = TextPrimary,
                modifier = modifier
                    .fillMaxWidth()
                    .then(
                        if (scrollState != null) {
                            Modifier.onGloballyPositioned { textCoordinates = it }
                        } else {
                            Modifier
                        },
                    )
                    .saysQuran(plain, text.text),
                textAlign = TextAlign.Center,
                style = face.style(fontSize),
                onTextLayout = { textLayout = it },
            )
        }
    }
}
