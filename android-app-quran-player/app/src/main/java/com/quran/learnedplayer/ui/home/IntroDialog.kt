package com.quran.learnedplayer.ui.home

import com.quran.learnedplayer.ui.i18n.tx
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.ui.settings.ContentChoices
import com.quran.learnedplayer.ui.settings.UiLanguagePicker
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.common.SourcesDialog
import com.quran.learnedplayer.ui.recite.ReciteDemo
import com.quran.learnedplayer.ui.theme.AccentGreen
import com.quran.learnedplayer.ui.theme.Border
import com.quran.learnedplayer.ui.theme.Panel
import com.quran.learnedplayer.ui.theme.TextMuted
import com.quran.learnedplayer.ui.theme.TextPrimary
import com.quran.learnedplayer.ui.theme.arabicStyle
import com.quran.learnedplayer.ui.video.ThemeThumbnails
import com.quran.learnedplayer.ui.video.ThemeTile
import com.quran.learnedplayer.ui.video.photoTileColor
import com.quran.learnedplayer.ui.video.tileColor
import com.quran.learnedplayer.video.VideoThemes
import com.quran.learnedplayer.video.NaturePhotos
import com.quran.learnedplayer.video.PlayerBackgrounds

const val TAG_INTRO_DIALOG = "intro_dialog"
const val TAG_INTRO_NEXT = "intro_next"
const val TAG_INTRO_DISMISS = "intro_dismiss"
const val TAG_INTRO_SOURCES = "intro_sources"

fun introThemeTag(theme: AppTheme) = "intro_theme_${theme.name}"
fun introBackgroundTag(choice: String) = "intro_background_$choice"

private const val PAGE_COUNT = 6
internal const val MARKING_PAGE = PAGE_COUNT - 1

/** Where the guide leads: [STAY] is where it was opened. */
enum class GuideEnd { PLAYER, SURAHS, STAY }

/**
 * To the player once something was marked in the guide, ready to revise it. Otherwise a first run goes on
 * to the surah list, to mark there, and a guide opened again from Settings stays where it was. [had] is
 * what was marked when the guide was opened; on a first run whatever is marked counts, since there is
 * something to revise. The web's core/welcome.js is the same.
 */
fun guideEnd(firstRun: Boolean, had: Set<Int>, learned: Set<Int>): GuideEnd = when {
    if (firstRun) learned.isNotEmpty() else learned.any { it !in had } -> GuideEnd.PLAYER
    firstRun -> GuideEnd.SURAHS
    else -> GuideEnd.STAY
}

const val TAG_INTRO_CONTENT = "intro_content"

/**
 * Shown once, on first launch: why revising what you have memorised matters, how the app should
 * look (theme and player background, applied as they are picked), what to read beside the Arabic
 * and who recites ([ContentChoices]; all of it also in Settings), then
 * revising, what Recite & review does ([ReciteDemo]), and last of all marking ([WaysToMark], every way of
 * "Mark many ayahs at once"), so that marking leads straight to the player. The revising page links to the sources and disclaimer, which are also
 * always in Settings; nobody is asked to agree to them first. Dismissing at any point (Skip,
 * tapping outside, or the last page's button) marks the intro seen: it only reappears
 * when asked for in Settings. [end] is where that leads ([guideEnd]). The page is the caller's, because
 * typing the ayahs ([onType]) is a screen of its own, and Back from it comes back to this page.
 */
@Composable
fun IntroDialog(
    learned: Set<Int>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onExport: () -> Unit,
    onDismiss: () -> Unit,
    page: Int,
    onPage: (Int) -> Unit,
    end: GuideEnd,
    onMyself: () -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    onReciter: (Reciter) -> Unit = { PlayerSettings.reciter = it },
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Panel,
        modifier = Modifier.testTag(TAG_INTRO_DIALOG),
        title = {
            Text(
                text = when (page) {
                    0 -> tx("Keep what you have learned")
                    1 -> tx("Make it yours")
                    2 -> tx("Read and listen")
                    3 -> tx("Revise and read")
                    4 -> tx("Recite & review")
                    else -> tx("Mark what you know")
                },
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
        },
        text = {
            // Each page starts at its top.
            val scroll = key(page) { rememberScrollState() }
            Column(Modifier.verticalScroll(scroll)) {
                when (page) {
                    0 -> HadithPage()
                    1 -> LookPage()
                    2 -> ContentPage(onReciter)
                    3 -> RevisingPage()
                    4 -> RecitePage()
                    else -> MarkingPage(learned, onMark, onUnmark, onExport, onType, onImport, scroll, onMyself)
                }
                Text(
                    text = "${page + 1} / $PAGE_COUNT",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
            }
        },
        confirmButton = {
            if (page < PAGE_COUNT - 1) {
                TextButton(onClick = { onPage(page + 1) }, modifier = Modifier.testTag(TAG_INTRO_NEXT)) {
                    Text(tx("Next"), color = AccentGreen)
                }
            } else {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag(TAG_INTRO_DISMISS)) {
                    Text(
                        when (end) {
                            GuideEnd.PLAYER -> tx("Start revising")
                            GuideEnd.SURAHS -> tx("Begin")
                            GuideEnd.STAY -> tx("Close")
                        },
                        color = AccentGreen,
                    )
                }
            }
        },
        dismissButton = {
            if (page < PAGE_COUNT - 1) {
                TextButton(onClick = onDismiss) {
                    Text(tx("Skip"), color = TextMuted)
                }
            }
        },
    )
}

@Composable
private fun HadithPage() {
    Column {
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
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            text = tx("Sahih al-Bukhari 5033 · Sahih Muslim 791"),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = tx("Mark the ayahs you have memorised, and this app will help you revise them."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

/** Theme and player background, applied as they are picked: the app changes behind the dialog. */
@Composable
private fun LookPage() {
    val context = LocalContext.current
    val theme by PlayerSettings.appThemeFlow.collectAsState()
    val background by PlayerSettings.playerBackgroundFlow.collectAsState()
    val drawnThumbs by ThemeThumbnails.drawn.collectAsState()
    val photoThumbs by ThemeThumbnails.photos.collectAsState()
    val firstSubject = remember { NaturePhotos(context).subjects.firstOrNull() }
    LaunchedEffect(Unit) {
        ThemeThumbnails.loadDrawn()
        if (firstSubject != null) ThemeThumbnails.loadPhotos(context)
    }
    fun pick(next: String) {
        // As in the player's background sheet: a background brings the ayah's translation with it.
        if (background == PlayerBackgrounds.PLAIN && next != PlayerBackgrounds.PLAIN) PlayerSettings.showAyahTranslation = true
        PlayerSettings.playerBackground = next
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            tx("You can change these any time: the language in Settings, the theme and background from the three dots in the player."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        Text(tx("App language"), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        UiLanguagePicker()
        Text(tx("Theme"), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppTheme.entries.forEach { option ->
                FilterChip(
                    selected = theme == option,
                    onClick = { PlayerSettings.appTheme = option },
                    label = { Text(tx(option.label)) },
                    modifier = Modifier.testTag(introThemeTag(option)),
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = Border,
                        labelColor = TextMuted,
                        selectedContainerColor = AccentGreen,
                        selectedLabelColor = Panel,
                    ),
                )
            }
        }
        Text(tx("Behind the ayah while it plays"), style = MaterialTheme.typography.labelMedium, color = TextMuted)
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ThemeTile(tx("Plain"), null, background == PlayerBackgrounds.PLAIN, null, true, Modifier.testTag(introBackgroundTag(PlayerBackgrounds.PLAIN))) {
                pick(PlayerBackgrounds.PLAIN)
            }
            ThemeTile(
                tx("Scenes"),
                null,
                background == PlayerBackgrounds.MATCHED,
                drawnThumbs["mercy"],
                true,
                Modifier.testTag(introBackgroundTag(PlayerBackgrounds.MATCHED)),
                tileColor(VideoThemes.theme("mercy")),
            ) { pick(PlayerBackgrounds.MATCHED) }
            if (firstSubject != null) {
                ThemeTile(
                    tx("Nature photos"),
                    null,
                    background == PlayerBackgrounds.PHOTOS,
                    photoThumbs[firstSubject.key],
                    true,
                    Modifier.testTag(introBackgroundTag(PlayerBackgrounds.PHOTOS)),
                    photoTileColor,
                ) { pick(PlayerBackgrounds.PHOTOS) }
            }
        }
        Text(
            tx("Scenes and photos follow what each ayah is about, with its translation underneath."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

/** Translation, style, word-meaning language, tafsir and reciter, applied as they are picked. */
@Composable
private fun ContentPage(onReciter: (Reciter) -> Unit) {
    Column(
        modifier = Modifier.testTag(TAG_INTRO_CONTENT),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            tx("What to read beside the Arabic, and who recites. All of it can be changed later in Settings."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
        ContentChoices(includeStyle = true, onReciter = onReciter)
    }
}

@Composable
internal fun MarkingPage(
    learned: Set<Int>,
    onMark: (Collection<Int>) -> Unit,
    onUnmark: (Collection<Int>) -> Unit,
    onExport: () -> Unit,
    onType: () -> Unit,
    onImport: () -> Unit,
    scroll: ScrollState,
    onMyself: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tx("One surah or many, mark what you know. You can add more as you learn."), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        WaysToMark(learned, onMark, onUnmark, onExport, onType, onImport, scroll, onMyself)
    }
}

/** What Recite & review does, shown rather than only told. */
@Composable
private fun RecitePage() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tx("Recite from memory while the app listens. This is what you will see:"), style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
        ReciteDemo()
        TipList(
            tx("To begin, press the microphone at the top of the player."),
            tx("If you stop for a few seconds, the next word is played to help you. To see it sooner, tap the covered words."),
            tx("The first time, it asks before downloading a listening model. Your voice stays on this device."),
        )
        Text(
            tx("This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
        )
    }
}

@Composable
private fun RevisingPage() {
    var showSources by remember { mutableStateOf(false) }
    Column {
        TipList(
            tx("Press play and your learned ayahs recite in order — turn on “Repeat ayah” to have each one repeat so it settles in."),
            tx("The player reads along with you: each word lights up as it is recited. Swipe or tap to move between ayahs."),
            tx("Try “Word by word”, in the player’s three-dot menu: one word at a time with its meaning. Next and Previous, even on headphones, step word by word."),
        )
        Text(
            tx("The Qur'an text, meanings and recitations come from public sources."),
            style = MaterialTheme.typography.bodySmall,
            color = TextMuted,
            modifier = Modifier.padding(top = 14.dp),
        )
        TextButton(onClick = { showSources = true }, modifier = Modifier.testTag(TAG_INTRO_SOURCES)) {
            Text(tx("Sources and disclaimer"), color = AccentGreen)
        }
    }
    if (showSources) SourcesDialog(onDismiss = { showSources = false })
}

@Composable
private fun TipList(vararg tips: String) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        tips.forEach { tip ->
            Row {
                Text(
                    text = "•",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = AccentGreen,
                )
                Text(
                    text = tip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextPrimary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
