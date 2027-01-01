package com.quran.learnedplayer.ui.recite

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.recite.RecitePhase
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.ReciteUi
import com.quran.learnedplayer.recite.WordResult
import com.quran.learnedplayer.ui.common.QuranText
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Palette
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.currentPalette

const val TAG_RECITE_READER = "recite_reader"
fun reciteWordTag(i: Int) = "recite_word_$i"
fun reciteCoveredTag(i: Int) = "recite_covered_$i"

/** The reader's own size (AyahTextSection.kt). */
private const val WORD_SIZE = 34f

/**
 * Where to scroll so that a word ([top], [height]) is in sight, or null if it is: with a line above and
 * below it, or, in a [view] too short for those, in the middle.
 */
internal fun scrollToSee(top: Int, height: Int, now: Int, view: Int): Int? = when {
    view < height * 3 -> top - ((view - height) / 2).coerceAtLeast(0)
    top - height < now -> top - height
    top + height * 2 > now + view -> top + height * 2 - view
    else -> now
}.takeIf { it != now }

/** On a light page a light fill hardly shows: the covered words have a line round them too. */
internal fun coveredLine(palette: Palette): Color? = if (palette.isLight) palette.textMuted else null

/**
 * Words of an ayah that is not in the learned list, until they are recited: dimmed, on the page's own
 * colour, because over a photo a dimmed word alone could be hard to read.
 */
internal fun toReadColour(palette: Palette): Color = lerp(palette.bg, palette.textPrimary, 0.72f)

/** Each result has its own line as well as its own colour. */
@Composable
internal fun markColour(result: WordResult): Color = when (result) {
    WordResult.CORRECT -> AccentGreen
    WordResult.MISTAKE -> MaterialTheme.colorScheme.error
    WordResult.NOT_SURE -> if (currentPalette.isLight) Color(0xFF8A5A00) else Color(0xFFF2C14E)
    WordResult.NOT_REACHED -> TextMuted
}

/** Drawn over the word's own space, so that marking the words moves none of them. */
internal fun Modifier.markLine(result: WordResult, colour: Color) = drawBehind {
    val width = 2.dp.toPx()
    fun line(y: Float, effect: PathEffect? = null, cap: StrokeCap = StrokeCap.Butt) =
        drawLine(colour, Offset(0f, y), Offset(size.width, y), width, cap, effect)
    when (result) {
        WordResult.CORRECT -> line(size.height - width)
        WordResult.MISTAKE -> { line(size.height - width); line(size.height - width * 3.2f) }
        WordResult.NOT_SURE -> line(size.height - width, PathEffect.dashPathEffect(floatArrayOf(width * 4, width * 2.5f)))
        WordResult.NOT_REACHED -> line(size.height - width, PathEffect.dashPathEffect(floatArrayOf(0.1f, width * 2.5f)), StrokeCap.Round)
    }
}

private fun arabicNumber(n: Int) = n.toString().map { '٠' + (it - '0') }.joinToString("")

/**
 * The ayah while it is recited from memory, or read aloud when it is not in the learned list. Covered words keep their exact place, and nothing of
 * them can be read, not even by a screen reader. The end-of-ayah mark stays. Tapping any of them
 * shows the next word; a screen reader finds one button for that, where the first of them is.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReciteReader(
    ui: ReciteUi,
    onSelect: (Int) -> Unit,
    onPeek: () -> Unit,
    modifier: Modifier = Modifier,
    /** Each word's meaning, and the ayah's, while the words are chosen to stay in sight: they would give a hidden one away. */
    meanings: List<String?>? = null,
    translation: (@Composable () -> Unit)? = null,
) {
    BoxWithConstraints(modifier.testTag(TAG_RECITE_READER)) {
        val least = maxHeight
        key(ui.track.globalId) {
            val scroll = rememberScrollState()
            val page = remember { arrayOfNulls<LayoutCoordinates>(1) }
            val places = remember { arrayOfNulls<LayoutCoordinates>(ui.words.size) }
            // A long ayah scrolls: keep the word that matters now in sight ([scrollToSee]). Not with
            // BringIntoViewRequester, which crashes ("uncancelled requests present") when the room for the
            // ayah changes while it scrolls, as it does when the results come up.
            LaunchedEffect(ui.focus, least) {
                withFrameNanos {} // laid out in the room there is now
                val content = page[0]?.takeIf { it.isAttached } ?: return@LaunchedEffect
                val word = places.getOrNull(ui.focus)?.takeIf { it.isAttached } ?: return@LaunchedEffect
                val to = scrollToSee(content.localPositionOf(word, Offset.Zero).y.toInt(), word.size.height, scroll.value, scroll.viewportSize)
                if (to != null) scroll.animateScrollTo(to.coerceIn(0, scroll.maxValue))
            }
            Box(
                Modifier.verticalScroll(scroll).onPlaced { page[0] = it }.fillMaxWidth().heightIn(min = least).padding(horizontal = 16.dp, vertical = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                            ui.words.forEachIndexed { i, word ->
                                Word(
                                    ui, i, word, meanings?.getOrNull(i), onSelect, onPeek,
                                    Modifier.onPlaced { places[i] = it },
                                )
                            }
                            QuranText(arabicNumber(ui.track.ayah), WORD_SIZE, Modifier.padding(horizontal = 5.dp))
                        }
                    }
                    translation?.invoke()
                }
            }
        }
    }
}

@Composable
private fun Word(ui: ReciteUi, i: Int, word: String, meaning: String?, onSelect: (Int) -> Unit, onPeek: () -> Unit, place: Modifier) {
    val covered = i in ui.covered
    val mark = if (ui.phase == RecitePhase.RESULTS) ui.marks?.getOrNull(i) else null
    val shape = RoundedCornerShape(8.dp)
    val peekLabel = if (covered && ui.canPeek && i == ui.covered.min()) tx("Show next word") else null
    val error = MaterialTheme.colorScheme.error
    val colour = mark?.let { markColour(it.result) }
    val label = mark?.let { "$word: ${ReciteTexts.label(it.result)}" }
    val fill = when {
        covered && i == ui.hint -> AccentGreen.copy(alpha = 0.4f)
        i in ui.toRead -> currentPalette.bg
        covered -> (if (currentPalette.isLight) TextMuted else Border).copy(alpha = if (currentPalette.isLight) 0.25f else 0.9f)
        i in ui.peeked -> AccentGreen.copy(alpha = 0.28f)
        i == ui.fixing -> (if (ui.reminder) AccentGreen else error).copy(alpha = 0.28f)
        mark?.result == WordResult.MISTAKE -> error.copy(alpha = 0.28f)
        else -> Color.Transparent
    }
    Box(
        place
            .padding(horizontal = 2.dp, vertical = 2.dp)
            .clip(shape)
            .background(fill)
            .then(if (covered) coveredLine(currentPalette)?.let { Modifier.border(1.dp, it, shape) } ?: Modifier else Modifier)
            .then(if (mark != null && i == ui.selected) Modifier.border(2.dp, colour!!, shape) else Modifier)
            .then(
                when {
                    covered ->
                        Modifier
                            .clearAndSetSemantics {
                                testTag = reciteCoveredTag(i)
                                if (peekLabel != null) {
                                    contentDescription = peekLabel
                                    role = Role.Button
                                    onClick { onPeek(); true }
                                }
                            }
                            .clickable(enabled = ui.canPeek, onClick = onPeek)
                    mark != null ->
                        Modifier
                            .selectable(selected = i == ui.selected, role = Role.Button) { onSelect(i) }
                            .semantics { contentDescription = label!! }
                            .testTag(reciteWordTag(i))
                    else -> Modifier.testTag(reciteWordTag(i))
                },
            )
            .then(
                when {
                    mark != null -> Modifier.markLine(mark.result, colour!!)
                    i in ui.unsure -> Modifier.markLine(WordResult.NOT_SURE, markColour(WordResult.NOT_SURE))
                    else -> Modifier
                },
            )
            .padding(horizontal = 3.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            QuranText(
                word,
                WORD_SIZE,
                Modifier
                    .alpha(if (covered) 0f else 1f)
                    .then(if (label != null) Modifier.clearAndSetSemantics {} else Modifier),
                color = when {
                    i in ui.toRead -> toReadColour(currentPalette)
                    mark?.result == WordResult.NOT_REACHED -> TextMuted
                    else -> TextPrimary
                },
            )
            if (meaning != null) Text(
                meaning, style = MaterialTheme.typography.labelSmall, color = TextMuted, textAlign = TextAlign.Center,
                modifier = Modifier.widthIn(max = 120.dp).then(if (label != null) Modifier.clearAndSetSemantics {} else Modifier),
            )
        }
    }
}
