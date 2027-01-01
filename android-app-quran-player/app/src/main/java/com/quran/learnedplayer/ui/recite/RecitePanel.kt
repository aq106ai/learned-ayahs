package com.quran.learnedplayer.ui.recite

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Mark
import com.quran.learnedplayer.recite.ReciteController
import com.quran.learnedplayer.recite.ReciteModel
import com.quran.learnedplayer.recite.ReciteOptions
import com.quran.learnedplayer.recite.ReciteRepeat
import com.quran.learnedplayer.recite.ReciteUntil
import com.quran.learnedplayer.recite.ReciteWords
import com.quran.learnedplayer.recite.RecitePhase
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.ReciteUi
import com.quran.learnedplayer.recite.Tip
import com.quran.learnedplayer.recite.WordResult
import com.quran.learnedplayer.ui.common.QuranText
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.findActivity

const val TAG_RECITE_PANEL = "recite_panel"
const val TAG_RECITE_STATUS = "recite_status"
const val TAG_RECITE_NOTE = "recite_note"
const val TAG_RECITE_DOWNLOAD = "recite_download"
const val TAG_RECITE_CANCEL = "recite_cancel"
const val TAG_RECITE_START = "recite_start"
const val TAG_RECITE_STOP = "recite_stop"
const val TAG_RECITE_TIP = "recite_tip"
const val TAG_RECITE_CLOSE = "recite_close"
const val TAG_RECITE_RETRY = "recite_retry"
const val TAG_RECITE_APP_SETTINGS = "recite_app_settings"
const val TAG_RECITE_CARD = "recite_card"
const val TAG_RECITE_HEAR = "recite_hear"
const val TAG_RECITE_OWN = "recite_own"
const val TAG_RECITE_FROM = "recite_from"
const val TAG_RECITE_AGAIN = "recite_again"
const val TAG_RECITE_NEXT = "recite_next"
const val TAG_RECITE_MISTAKES = "recite_mistakes"
const val TAG_RECITE_OPTIONS = "recite_options"
const val TAG_RECITE_OPTIONS_DONE = "recite_options_done"
const val TAG_RECITE_TRIES = "recite_tries"
const val TAG_RECITE_ONWARD = "recite_onward"
fun reciteOptionTag(choice: Enum<*>) = "recite_option_${choice.javaClass.simpleName}_${choice.name}"

/**
 * Ties a recitation to the player's screen: it stops when the app is out of sight and is gone, with
 * its engine and the student's voice, when the player is left. A rotation is neither. Also asks for
 * the microphone, only when the controller says so.
 */
@Composable
fun ReciteLifecycle(controller: ReciteController) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val activity = context.findActivity()
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // After a first refusal Android offers to explain; after a second it no longer does, nor asks.
        // A question dismissed without an answer looks like the second, but had no refusal before it.
        val refused = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == true
        val forever = !granted && !refused && PlayerSettings.microphoneRefused
        if (granted || refused) PlayerSettings.microphoneRefused = refused
        controller.permissionAnswered(granted, forever)
    }
    LaunchedEffect(controller) {
        for (asked in controller.permissionAsks) ask.launch(Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(controller) {
        for (notice in controller.notices) Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
    }
    DisposableEffect(owner, controller) {
        val rotating = { activity?.isChangingConfigurations == true }
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) controller.shown()
            if (event == Lifecycle.Event.ON_STOP && !rotating()) controller.hidden()
        }
        owner.lifecycle.addObserver(watcher)
        onDispose {
            owner.lifecycle.removeObserver(watcher)
            if (!rotating()) controller.leave()
        }
    }
}

/**
 * What the student sees in place of the player's controls. The way on stays in sight; the rest
 * scrolls. The way out is the × in the corner, but not while reciting: Finish shows the marks first,
 * so that no mistake is lost.
 */
@Composable
fun RecitePanel(ui: ReciteUi, controller: ReciteController, mistakes: Int, checks: Int, onReview: () -> Unit, modifier: Modifier = Modifier) {
    val canLeave = ui.phase !in setOf(RecitePhase.CONSENT, RecitePhase.LOADING, RecitePhase.LISTENING, RecitePhase.CORRECTING)
    BoxWithConstraints(modifier.fillMaxWidth().testTag(TAG_RECITE_PANEL)) {
        val sideways = maxWidth >= 600.dp && maxHeight < 300.dp
        val inside = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
        val leave: @Composable (Modifier) -> Unit = { place ->
            IconButton(controller::close, place.semantics { traversalIndex = 1f }.testTag(TAG_RECITE_CLOSE)) {
                Icon(Icons.Filled.Close, contentDescription = tx("Close"), tint = TextPrimary)
            }
        }
        if (sideways) {
            Row(inside, horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Said(ui, controller, mistakes, checks, onReview, 0.dp, Modifier.weight(1f))
                Box(Modifier.width(300.dp)) { Actions(ui, controller) }
                if (canLeave) leave(Modifier)
            }
        } else {
            Column(inside, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Said(ui, controller, mistakes, checks, onReview, if (canLeave) 36.dp else 0.dp, Modifier.weight(1f, fill = false).widthIn(max = 640.dp))
                Box(Modifier.widthIn(max = 640.dp)) { Actions(ui, controller) }
            }
            if (canLeave) leave(Modifier.align(Alignment.TopEnd))
        }
    }
}

@Composable
private fun Said(ui: ReciteUi, controller: ReciteController, mistakes: Int, checks: Int, onReview: () -> Unit, clear: Dp, modifier: Modifier) {
    val style = MaterialTheme.typography.titleSmall
    // Room for two lines, so that a change of words does not move the ayah.
    val steady = ui.phase == RecitePhase.STARTING || ui.phase == RecitePhase.LISTENING
    val twoLines = with(LocalDensity.current) { (style.lineHeight * 2).toDp() }
    Column(
        modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Clear of the ×, and so is what scrolls below.
        Box(Modifier.padding(horizontal = clear).heightIn(min = if (steady) twoLines else 30.dp), contentAlignment = Alignment.Center) {
            // One node for as long as the panel is up, or screen readers would miss its changes.
            Text(
                if (ui.choosing) tx("Options") else ui.status,
                style = style,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = TextPrimary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(TAG_RECITE_STATUS),
            )
        }
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (ui.choosing) {
                Options(ui.options, controller::choose)
                return@Column
            }
            ui.tries?.let { Small(ReciteTexts.tries(ui.options, it), Modifier.testTag(TAG_RECITE_TRIES)) }
            ui.note?.let { Small(it, Modifier.testTag(TAG_RECITE_NOTE)) }
            when (ui.phase) {
                RecitePhase.CONSENT -> Consent()
                RecitePhase.LOADING -> Progress(controller)
                RecitePhase.LISTENING -> Listening(ui, controller)
                RecitePhase.CORRECTING -> WordCard(ui.words[ui.fixing], ui.card)
                RecitePhase.RESULTS -> Results(ui, controller, mistakes, checks, onReview)
                else -> Unit
            }
        }
    }
}

@Composable
private fun Small(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = TextMuted, textAlign = TextAlign.Center, modifier = modifier)

/** Asked once, before anything is downloaded. */
@Composable
private fun Consent() {
    Text(
        tx("To listen to you recite, the app needs a one-time download of up to {0} MB. It is then kept on this device and works offline.", ReciteModel.MEGABYTES),
        style = MaterialTheme.typography.bodyMedium, color = TextPrimary, textAlign = TextAlign.Center,
    )
    Text(
        tx("Your voice stays on this device and is never sent anywhere. Your recitation is kept only until you leave the player, so that you can hear a mistake again."),
        style = MaterialTheme.typography.bodyMedium, color = TextPrimary, textAlign = TextAlign.Center,
    )
    Small(tx("This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher."))
}

@Composable
private fun Progress(controller: ReciteController) {
    val progress by controller.progress.collectAsState()
    val now = progress
    if (now == null || now.total == 0L) {
        LinearProgressIndicator(color = AccentGreen, trackColor = Panel)
        return
    }
    LinearProgressIndicator(progress = { now.loaded.toFloat() / now.total }, color = AccentGreen, trackColor = Panel)
    Small(tx("{0} of {1} MB", Math.round(now.loaded / 1e6), Math.round(now.total / 1e6)))
}

@Composable
private fun Listening(ui: ReciteUi, controller: ReciteController) {
    val mic by controller.mic.collectAsState()
    Box(Modifier.width(140.dp).height(6.dp).clip(RoundedCornerShape(3.dp)).background(Panel).clearAndSetSemantics {}) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(mic.level).background(AccentGreen))
    }
    if (mic.muted) Small(tx("Not listening while audio plays."))
    if (ui.behind) Small(tx("This device is catching up with you…"))
    // The covered words themselves say it to a screen reader.
    if (ui.tip != Tip.NONE) {
        Small(
            tx("Stuck? Tap the covered words to see the next one."),
            Modifier.alpha(if (ui.tip == Tip.DONE) 0f else 1f).clearAndSetSemantics { if (ui.tip == Tip.SHOWN) testTag = TAG_RECITE_TIP },
        )
    }
}

/** In the panel and not over it, so that hidden and dimmed can be seen on the ayah while choosing. */
@Composable
private fun Options(now: ReciteOptions, choose: (ReciteOptions) -> Unit) {
    OptionRow(
        tx("Words"), now.words, listOf(ReciteWords.HIDDEN to tx("Hidden"), ReciteWords.DIMMED to tx("Dimmed")),
    ) { choose(now.copy(words = it)) }
    OptionRow(
        tx("Repeat"), now.repeat, listOf(ReciteRepeat.OFF to tx("Off"), ReciteRepeat.AYAH to tx("Ayah"), ReciteRepeat.SURAH to tx("Surah")),
    ) { choose(now.copy(repeat = it)) }
    if (now.repeat != ReciteRepeat.OFF) OptionRow(
        tx("Repeat until"), now.until, listOf(ReciteUntil.STOP to tx("I stop"), ReciteUntil.CLEAN to tx("No mistakes")),
    ) { choose(now.copy(until = it)) }
    Small(tx("Not listening while the options are open."))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Enum<T>> OptionRow(label: String, now: T, choices: List<Pair<T, String>>, choose: (T) -> Unit) {
    FlowRow(
        Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = TextPrimary, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 12.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { (choice, text) ->
                FilterChip(
                    selected = choice == now,
                    onClick = { choose(choice) },
                    label = { Text(text) },
                    modifier = Modifier.testTag(reciteOptionTag(choice)),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Border, labelColor = TextPrimary, selectedContainerColor = AccentGreen, selectedLabelColor = OnAccentGreen,
                    ),
                )
            }
        }
    }
}

/** A word, its mark and what was wrong. [buttons]: once there is time to listen back. */
@Composable
private fun WordCard(word: String, mark: Mark?, buttons: (@Composable () -> Unit)? = null) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Border, shape).padding(horizontal = 14.dp, vertical = 10.dp).testTag(TAG_RECITE_CARD),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            QuranText(word, 24f)
            mark?.let { Text(ReciteTexts.label(it.result), fontWeight = FontWeight.Bold, color = markColour(it.result)) }
        }
        mark?.let { Text(ReciteTexts.explain(if (buttons == null) it.copy(own = null) else it), style = MaterialTheme.typography.bodySmall, color = TextPrimary, textAlign = TextAlign.Center) }
        buttons?.invoke()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(ui: ReciteUi, controller: ReciteController, mistakes: Int, checks: Int, onReview: () -> Unit) {
    val marks = ui.marks.orEmpty()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
        WordResult.entries.filter { r -> marks.any { it?.result == r } }.forEach { r ->
            Text(
                ReciteTexts.label(r), style = MaterialTheme.typography.bodySmall, color = TextPrimary,
                modifier = Modifier.markLine(r, markColour(r)).padding(bottom = 8.dp),
            )
        }
    }
    val card = ui.card
    if (card == null) Small(tx("Choose a word to hear it."))
    else WordCard(ui.words[ui.selected], card) {
        val hear: @Composable (Modifier) -> Unit = { Plain(tx("Hear this word"), Icons.AutoMirrored.Filled.VolumeUp, TAG_RECITE_HEAR, it, tint = AccentGreen, onClick = controller::hearWord) }
        if (card.own == null) hear(Modifier.fillMaxWidth())
        else Two(hear, { Plain(tx("Hear yourself"), Icons.Filled.Headphones, TAG_RECITE_OWN, it, tint = AccentGreen, onClick = controller::hearYourself) }, least = 256.dp, split = 1f, gap = 8.dp)
        if (ui.selected > 0) {
            Plain(tx("Recite from this word"), Icons.Filled.Mic, TAG_RECITE_FROM, Modifier.fillMaxWidth(), tint = AccentGreen, onClick = controller::reciteFromSelected)
        }
    }
    if (mistakes > 0 || checks > 0) Quiet(ReciteTexts.review(mistakes, checks), TAG_RECITE_MISTAKES, onReview)
    Small(tx("A practice aid: it misses some mistakes and does not judge tajweed."))
}

@Composable
private fun Actions(ui: ReciteUi, controller: ReciteController) {
    val context = LocalContext.current
    // Buttons change under the finger: a second tap on one is not a choice of the next.
    val reciting = ui.phase == RecitePhase.LISTENING || ui.phase == RecitePhase.CORRECTING
    val since = remember(if (reciting) RecitePhase.LISTENING else ui.phase, ui.choosing) { SystemClock.uptimeMillis() }
    fun settled(go: () -> Unit): () -> Unit = { if (SystemClock.uptimeMillis() - since >= SETTLE_MS) go() }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        when (ui.phase) {
            RecitePhase.CONSENT -> Two(
                { Main(tx("Download"), null, TAG_RECITE_DOWNLOAD, it, controller::agree) },
                { Plain(tx("Not now"), null, TAG_RECITE_CLOSE, it, onClick = controller::close) },
            )
            RecitePhase.LOADING -> Plain(tx("Cancel"), null, TAG_RECITE_CANCEL, Alone, onClick = controller::close)
            RecitePhase.READY -> Main(tx("Start reciting"), Icons.Filled.Mic, TAG_RECITE_START, Alone, controller::beginNow)
            // One place throughout.
            RecitePhase.STARTING, RecitePhase.LISTENING, RecitePhase.CORRECTING, RecitePhase.CHECKING -> {
                if (ui.choosing) return@Box Main(tx("Done"), null, TAG_RECITE_OPTIONS_DONE, Alone, controller::closeOptions)
                val label = tx("Finish and see your marks")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(controller::openOptions, Modifier.size(48.dp).testTag(TAG_RECITE_OPTIONS), enabled = reciting) {
                        Icon(Icons.Filled.Tune, contentDescription = tx("Options"), tint = TextPrimary.copy(alpha = if (reciting) 1f else 0.45f))
                    }
                    val finish: @Composable (Modifier) -> Unit = {
                        Plain(
                            tx("Finish"), Icons.Filled.Stop, TAG_RECITE_STOP, it.semantics { contentDescription = label },
                            enabled = reciting, onClick = settled(controller::stop),
                        )
                    }
                    if (ui.tries == null) finish(Alone)
                    else Two(
                        finish,
                        { Plain(if (ui.options.repeat == ReciteRepeat.AYAH) tx("Next ayah") else tx("Next surah"), null, TAG_RECITE_ONWARD, it, onClick = settled(controller::leaveBehind)) },
                        least = 228.dp, split = 1f, gap = 8.dp,
                    )
                }
            }
            RecitePhase.RESULTS -> Two(
                { Main(tx("Try again"), Icons.Filled.Refresh, TAG_RECITE_AGAIN, it, settled(controller::tryAgain)) },
                { Plain(tx("Next ayah"), null, TAG_RECITE_NEXT, it, onClick = settled(controller::nextAyah)) },
            )
            RecitePhase.MESSAGE -> {
                val again: (@Composable (Modifier) -> Unit)? =
                    if (ui.canRetry) ({ Main(tx("Try again"), Icons.Filled.Refresh, TAG_RECITE_RETRY, it, settled(controller::beginNow)) }) else null
                val settings: (@Composable (Modifier) -> Unit)? = if (ui.problem == "blocked" || ui.problem == "denied") ({
                    Plain(tx("Open the app's settings"), null, TAG_RECITE_APP_SETTINGS, it) {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                    }
                }) else null
                if (again != null && settings != null) Two(again, settings) else (again ?: settings)?.invoke(Alone)
            }
        }
    }
}

internal const val SETTLE_MS = 600L

private val Alone = Modifier.widthIn(min = 180.dp)

/** The main way on and the other one: side by side, or one above the other when large text needs it. */
@Composable
private fun Two(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit, least: Dp = 268.dp, split: Float = 1.5f, gap: Dp = 12.dp) {
    val scale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < least * scale + gap) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                first(Modifier.fillMaxWidth())
                second(Modifier.fillMaxWidth())
            }
        } else {
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(gap)) {
                first(Modifier.weight(split).fillMaxHeight())
                second(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

private val ButtonShape = RoundedCornerShape(16.dp)
private val ButtonPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)

@Composable
private fun Label(label: String, icon: ImageVector?, tint: Color) {
    if (icon != null) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(label, textAlign = TextAlign.Center)
}

@Composable
private fun Main(label: String, icon: ImageVector?, tag: String, modifier: Modifier, onClick: () -> Unit) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
    shape = ButtonShape,
    contentPadding = ButtonPadding,
    modifier = modifier.heightIn(min = 56.dp).testTag(tag),
) { Label(label, icon, OnAccentGreen) }

@Composable
private fun Plain(label: String, icon: ImageVector?, tag: String, modifier: Modifier, enabled: Boolean = true, tint: Color? = null, onClick: () -> Unit) = OutlinedButton(
    onClick = onClick,
    enabled = enabled,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary, disabledContentColor = TextPrimary.copy(alpha = 0.45f)),
    border = BorderStroke(1.dp, TextMuted.copy(alpha = if (enabled) 0.75f else 0.35f)),
    shape = ButtonShape,
    contentPadding = ButtonPadding,
    modifier = modifier.heightIn(min = 48.dp).testTag(tag),
) { Label(label, icon, tint ?: LocalContentColor.current) }

@Composable
internal fun Quiet(label: String, tag: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label, color = AccentGreen) }
