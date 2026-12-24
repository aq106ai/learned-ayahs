package com.quran.learnedplayer.ui.recite

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Mark
import com.quran.learnedplayer.recite.ReciteController
import com.quran.learnedplayer.recite.ReciteModel
import com.quran.learnedplayer.recite.RecitePhase
import com.quran.learnedplayer.recite.ReciteTexts
import com.quran.learnedplayer.recite.ReciteUi
import com.quran.learnedplayer.recite.WordResult
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.findActivity
import com.quran.learnedplayer.ui.theme.quranArabicStyle

const val TAG_RECITE_PANEL = "recite_panel"
const val TAG_RECITE_STATUS = "recite_status"
const val TAG_RECITE_NOTE = "recite_note"
const val TAG_RECITE_DOWNLOAD = "recite_download"
const val TAG_RECITE_CANCEL = "recite_cancel"
const val TAG_RECITE_START = "recite_start"
const val TAG_RECITE_STOP = "recite_stop"
const val TAG_RECITE_PEEK = "recite_peek"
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

/** What the student sees in place of the player's controls. The way on stays in sight; the rest scrolls. */
@Composable
fun RecitePanel(ui: ReciteUi, controller: ReciteController, mistakes: Int, onReview: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).testTag(TAG_RECITE_PANEL),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(
            Modifier.weight(1f, fill = false).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // One node for as long as the panel is up, or screen readers would miss its changes.
            Text(
                ui.status,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = TextPrimary,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(TAG_RECITE_STATUS),
            )
            ui.note?.let { Small(it, Modifier.testTag(TAG_RECITE_NOTE)) }
            when (ui.phase) {
                RecitePhase.CONSENT -> Consent()
                RecitePhase.LOADING -> Progress(controller)
                RecitePhase.LISTENING -> Listening(ui, controller)
                RecitePhase.CORRECTING -> WordCard(ui.words[ui.fixing], ui.card)
                RecitePhase.RESULTS -> Results(ui, controller, mistakes, onReview)
                else -> Unit
            }
        }
        Actions(ui, controller)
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
}

/** A word, its mark and what was wrong. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordCard(word: String, mark: Mark?, buttons: (@Composable () -> Unit)? = null) {
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(Panel).border(1.dp, Border, shape).padding(horizontal = 14.dp, vertical = 10.dp).testTag(TAG_RECITE_CARD),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(word, style = quranArabicStyle(24f), color = TextPrimary)
            mark?.let { Text(ReciteTexts.label(it.result), fontWeight = FontWeight.Bold, color = markColour(it.result)) }
        }
        mark?.let { Text(ReciteTexts.explain(it), style = MaterialTheme.typography.bodySmall, color = TextPrimary, textAlign = TextAlign.Center) }
        buttons?.let { FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) { it() } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Results(ui: ReciteUi, controller: ReciteController, mistakes: Int, onReview: () -> Unit) {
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
        Quiet(tx("Hear this word"), TAG_RECITE_HEAR, controller::hearWord)
        if (card.own != null) Quiet(tx("Hear yourself"), TAG_RECITE_OWN, controller::hearYourself)
        if (ui.selected > 0) Quiet(tx("Recite from this word"), TAG_RECITE_FROM, controller::reciteFromSelected)
    }
    if (mistakes > 0) Quiet(tx("Mistakes to review ({0})", mistakes), TAG_RECITE_MISTAKES, onReview)
    Small(tx("A practice aid: it misses some mistakes and does not judge tajweed."))
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(ui: ReciteUi, controller: ReciteController) {
    val context = LocalContext.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        when (ui.phase) {
            RecitePhase.CONSENT -> {
                Quiet(tx("Not now"), TAG_RECITE_CLOSE, controller::close)
                Main(tx("Download"), TAG_RECITE_DOWNLOAD, controller::agree)
            }
            RecitePhase.LOADING -> OutlinedButton(controller::close, Modifier.testTag(TAG_RECITE_CANCEL)) { Text(tx("Cancel"), color = TextPrimary) }
            RecitePhase.READY -> {
                Main(tx("Start reciting"), TAG_RECITE_START, controller::beginNow)
                Close(controller)
            }
            RecitePhase.LISTENING, RecitePhase.CORRECTING -> {
                if (ui.phase == RecitePhase.LISTENING) {
                    OutlinedButton(controller::peek, Modifier.testTag(TAG_RECITE_PEEK)) { Text(tx("Show next word"), color = TextPrimary) }
                }
                Main(tx("Stop"), TAG_RECITE_STOP, controller::stop)
                Close(controller)
            }
            RecitePhase.STARTING, RecitePhase.CHECKING -> Close(controller)
            RecitePhase.RESULTS -> {
                Main(tx("Try again"), TAG_RECITE_AGAIN, controller::tryAgain)
                OutlinedButton(controller::nextAyah, Modifier.testTag(TAG_RECITE_NEXT)) { Text(tx("Next ayah"), color = TextPrimary) }
                Close(controller)
            }
            RecitePhase.MESSAGE -> {
                if (ui.canRetry) Main(tx("Try again"), TAG_RECITE_RETRY, controller::beginNow)
                if (ui.problem == "blocked" || ui.problem == "denied") {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                        },
                        modifier = Modifier.testTag(TAG_RECITE_APP_SETTINGS),
                    ) { Text(tx("Open the app's settings"), color = TextPrimary) }
                }
                Close(controller)
            }
        }
    }
}

@Composable
private fun Main(label: String, tag: String, onClick: () -> Unit) = Button(
    onClick = onClick,
    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
    modifier = Modifier.testTag(tag),
) { Text(label) }

@Composable
internal fun Quiet(label: String, tag: String, onClick: () -> Unit) =
    TextButton(onClick = onClick, modifier = Modifier.testTag(tag)) { Text(label, color = AccentGreen) }

@Composable
private fun Close(controller: ReciteController) = Quiet(tx("Close"), TAG_RECITE_CLOSE, controller::close)
