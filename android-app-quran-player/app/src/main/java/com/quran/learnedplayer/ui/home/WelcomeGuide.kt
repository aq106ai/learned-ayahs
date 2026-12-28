package com.quran.learnedplayer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.recite.ReciteModel
import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.ui.settings.UiLanguagePicker
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Bg
import com.quran.learnedplayer.ui.theme.OnAccentGreen
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary

const val TAG_GUIDE = "welcome_guide"
const val TAG_GUIDE_NEXT = "guide_next"
const val TAG_GUIDE_BACK = "guide_back"
const val TAG_GUIDE_SKIP = "guide_skip"
const val TAG_GUIDE_COUNT = "guide_count"
const val TAG_GUIDE_MORE = "guide_more"
const val TAG_GUIDE_LISTEN = "guide_listen"
const val TAG_GUIDE_RECITE = "guide_recite"
const val TAG_GUIDE_NOTICE = "guide_notice"
fun guidePageTag(page: GuidePage) = "guide_page_${page.name}"
fun guideChoiceTag(choice: GuideChoice) = "guide_choice_${choice.name}"

/** Below this the buttons scroll with the page: a phone held sideways has no room for both. */
private val SHORT = 420.dp

/**
 * The welcome (the web's views/intro.js): three full-screen steps. What the app does, shown ([GuideDemo]);
 * what do you know by heart, as four big choices with every other way of marking behind "Something else"
 * ([WaysToMark]); and revising it, by listening or by reciting. A tap outside does nothing, and the system's
 * Back goes one step back. On the first page of a first run Back leaves the app, and the guide is there the
 * next time; opened again, Back closes it on the page it was opened at ([from]). How the app looks and what
 * is read beside the Arabic are chosen in the player and in Settings, where the guide can be opened again.
 *
 * It is drawn over the app rather than being a dialog, so that nothing outside it can be touched. The page
 * is the caller's, because typing the ayahs ([onType]) is a screen of its own that comes back to this one.
 * [had] is what was marked when the guide was opened.
 */
@Composable
fun WelcomeGuide(
    page: GuidePage,
    onPage: (GuidePage) -> Unit,
    from: GuidePage,
    firstRun: Boolean,
    learned: Set<Int>,
    had: Set<Int>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    onEnd: (GuideEnd) -> Unit,
) {
    val previous = if (page == from) null else page.back
    BackHandler(enabled = previous != null || !firstRun) { if (previous != null) onPage(previous) else onEnd(GuideEnd.STAY) }
    val step = tx("Step {0} of {1}", page.step, GUIDE_STEPS)
    // What each choice has added, so that a second tap takes just that away.
    val taps = remember { mutableStateMapOf<GuideChoice, List<Int>>() }
    Surface(color = Bg, modifier = Modifier.fillMaxSize().testTag(TAG_GUIDE).semantics { paneTitle = step }) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            val short = maxHeight < SHORT
            val scroll = key(page) { rememberScrollState() } // each page starts at its top
            Column(Modifier.widthIn(max = 560.dp).fillMaxSize().padding(horizontal = 20.dp)) {
                Head(page.step, step, if (firstRun) tx("Skip") else tx("Close")) { onEnd(skipEnd(firstRun, learned)) }
                Column(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = 16.dp).testTag(guidePageTag(page)),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (page) {
                        GuidePage.WHAT -> WhatPage()
                        GuidePage.KNOW -> KnowPage(learned, had, taps, onMark, onUnmark) { onPage(GuidePage.MORE) }
                        GuidePage.MORE -> MorePage(learned, onMark, onUnmark, onType, onImport, scroll) { onEnd(GuideEnd.SURAHS) }
                        GuidePage.START -> StartPage(onEnd)
                    }
                    if (short) Foot(page, previous, learned.size, onPage)
                }
                if (!short) Foot(page, previous, learned.size, onPage)
            }
        }
    }
}

@Composable
private fun Head(step: Int, label: String, skip: String, onSkip: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(GUIDE_STEPS) { i ->
                Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp)).background(if (i < step) AccentGreen else TextMuted.copy(alpha = 0.3f)))
            }
        }
        TextButton(onClick = onSkip, modifier = Modifier.testTag(TAG_GUIDE_SKIP)) { Text(skip, color = TextMuted) }
    }
}

@Composable
private fun Foot(page: GuidePage, previous: GuidePage?, marked: Int, onPage: (GuidePage) -> Unit) {
    val marking = page == GuidePage.KNOW || page == GuidePage.MORE
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (marking) {
            Text(
                when (marked) {
                    0 -> tx("Choose at least one to go on.")
                    1 -> tx("1 ayah marked")
                    else -> tx("{0} ayahs marked", marked)
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag(TAG_GUIDE_COUNT),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (previous != null) {
                OutlinedButton(onClick = { onPage(previous) }, modifier = Modifier.heightIn(min = 52.dp).testTag(TAG_GUIDE_BACK)) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null, tint = TextPrimary)
                    Text(tx("Back"), color = TextPrimary)
                }
            }
            if (page != GuidePage.START) {
                Button(
                    onClick = { onPage(if (page == GuidePage.WHAT) GuidePage.KNOW else GuidePage.START) },
                    enabled = !marking || marked > 0,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = OnAccentGreen),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag(TAG_GUIDE_NEXT),
                ) { Text(tx("Next"), style = MaterialTheme.typography.titleSmall) }
            }
        }
    }
}

@Composable
private fun Heading(text: String) = Text(
    text,
    style = MaterialTheme.typography.headlineSmall,
    fontWeight = FontWeight.SemiBold,
    color = TextPrimary,
    modifier = Modifier.semantics { heading() },
)

/** Step 1. The languages come first: each is named in its own script, for whoever cannot read this one. */
@Composable
private fun WhatPage() {
    UiLanguagePicker(phone = false)
    Heading(tx("Mark what you've memorised, and this app will help you revise it."))
    GuideDemo()
    Does(Icons.Filled.Headphones, tx("Listen"), tx("Repeat an ayah, go word by word, or follow along."))
    Does(Icons.Filled.Mic, tx("Recite"), tx("Say it from memory while the app listens. It helps when you forget."))
}

@Composable
private fun Does(icon: ImageVector, name: String, text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(11.dp)).background(AccentGreen.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = AccentGreen)
        }
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            Text(text, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
        }
    }
}

/** Step 2. */
@Composable
private fun KnowPage(
    learned: Set<Int>,
    had: Set<Int>,
    taps: MutableMap<GuideChoice, List<Int>>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onMore: () -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val tap = { choice: GuideChoice ->
        val (add, remove, mine) = tapChoice(choice.ids, learned, had, taps[choice])
        if (mine == null) taps.remove(choice) else taps[choice] = mine
        if (add.isNotEmpty()) onMark(add)
        if (remove.isNotEmpty()) onUnmark(remove)
    }
    Heading(tx("What do you know by heart?"))
    Text(tx("Choose all that apply. You can add more as you learn."), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    GuideChoice.entries.forEach { choice ->
        val known = remember(learned, choice) { choice.ids.count { it in learned } }
        val all = known == choice.ids.size
        val (name, sub) = when (choice) {
            GuideChoice.FATIHA -> SurahNames.name(1) to tx("{0} ayahs", choice.ids.size)
            GuideChoice.LAST_10 -> tx("The last 10 surahs") to tx("{0} to {1}", SurahNames.name(105), SurahNames.name(114))
            GuideChoice.JUZ_30 -> tx("Juz {0}", 30) to tx("{0} to {1}", SurahNames.name(78), SurahNames.name(114))
            GuideChoice.WHOLE -> tx("The whole Qur'an") to tx("I'm a hafiz")
        }
        MarkRow(
            name, sub, icon = null,
            // A list from before the guide is asked about first, as in "Mark many ayahs at once".
            onClick = { if (choice == GuideChoice.WHOLE && !all && had.isNotEmpty()) asking = true else tap(choice) },
            modifier = Modifier.testTag(guideChoiceTag(choice)),
            accent = all,
            checked = all,
        ) { MarkCircle(all = all, some = known > 0) }
    }
    MarkRow(tx("Something else"), tx("By surah, by juz, a typed list or a file"), icon = null, onClick = onMore, modifier = Modifier.testTag(TAG_GUIDE_MORE))
    if (asking) MarkAllDialog(onDismiss = { asking = false }) { asking = false; tap(GuideChoice.WHOLE) }
}

/** Behind "Something else": the ways of "Mark many ayahs at once", and the surah list. */
@Composable
private fun MorePage(
    learned: Set<Int>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    scroll: ScrollState,
    onMyself: () -> Unit,
) {
    Heading(tx("Mark what you know"))
    Text(tx("One surah or many, mark what you know. You can add more as you learn."), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    WaysToMark(learned, onMark, onUnmark, onType = onType, onImport = onImport, scroll = scroll, onMyself = onMyself)
}

/** Step 3. The microphone and the download are named here, and still asked about by Recite & review. */
@Composable
private fun StartPage(onEnd: (GuideEnd) -> Unit) {
    Heading(tx("How would you like to revise?"))
    Text(tx("You can switch between the two at any time."), style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    Way(Icons.Filled.Headphones, tx("Listen"), tx("Your ayahs are recited in order. Repeat one as often as you like."), TAG_GUIDE_LISTEN) { onEnd(GuideEnd.LISTEN) }
    Way(Icons.Filled.Mic, tx("Recite"), tx("The ayah is covered while you say it from memory. If you get stuck, you hear the next word."), TAG_GUIDE_RECITE) { onEnd(GuideEnd.RECITE) }
    Text(
        tx("Reciting uses the microphone and needs a one-time download of up to {0} MB. The app asks you first. Your voice stays on this device.", ReciteModel.MEGABYTES),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        modifier = Modifier.testTag(TAG_GUIDE_NOTICE),
    )
    Text(
        tx("This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher."),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
    )
}

@Composable
private fun Way(icon: ImageVector, name: String, text: String, tag: String, onClick: () -> Unit) {
    MarkRow(name, text, icon, onClick, Modifier.testTag(tag), container = Panel, accent = true)
}
