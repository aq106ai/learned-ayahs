package com.quran.learnedplayer

import android.accessibilityservice.AccessibilityServiceInfo
import android.graphics.Bitmap
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Act
import com.quran.learnedplayer.recite.AppPlayer
import com.quran.learnedplayer.recite.FakeClips
import com.quran.learnedplayer.recite.FakeEngine
import com.quran.learnedplayer.recite.FakeMicrophone
import com.quran.learnedplayer.recite.MistakesStore
import com.quran.learnedplayer.recite.ReciteParts
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.SurahPanelTab
import com.quran.learnedplayer.ui.TAG_EXPAND_PANEL
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_WHOLE_AYAH
import com.quran.learnedplayer.ui.TAG_OPEN_SURAH_PANEL
import com.quran.learnedplayer.ui.TAG_PLAYER_RECITER
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.TAG_TOGGLE_WORD_BY_WORD
import com.quran.learnedplayer.ui.TAG_WORD_PAGER
import com.quran.learnedplayer.ui.home.TAG_ADD_BY_DESCRIPTION
import com.quran.learnedplayer.ui.home.TAG_MARK_MANY
import com.quran.learnedplayer.ui.recite.TAG_RECITE_STOP
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_FIELD
import com.quran.learnedplayer.ui.settings.TAG_DESCRIPTION_PREVIEW
import com.quran.learnedplayer.ui.settings.reciterTag
import com.quran.learnedplayer.ui.surahPanelTabTag
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Not a test: drives the app to the screens shown on its Play Store listing and saves a
 * screenshot of each, which `store/capture-screenshots.sh` pulls off the device. It is left out
 * of the instrumented test runs; the "Store screenshots" workflow runs it.
 *
 * Each shot is its own test, so one that cannot reach its screen does not cost the others. The
 * reader is shown paused part-way through an ayah — a playback position is set directly — which
 * highlights a word without streaming audio and keeps every run identical.
 */
@RunWith(AndroidJUnit4::class)
class PlayStoreScreenshots : BaseAppTest() {

    /** Someone who knows Al-Fatiha, Juz Amma, Ya-Sin and Al-Mulk, and has started on others. */
    override fun seedLearnedAyahs(): Set<Int> = buildSet {
        fun surah(s: Int, ayahs: IntRange = 1..QuranConstants.VERSE_COUNTS[s - 1]) =
            ayahs.forEach { add(AyahMapping.surahAyahToGlobal(s, it)) }
        surah(1)
        surah(2, 1..5)
        add(AyahMapping.surahAyahToGlobal(2, 255))
        surah(36)
        surah(55, 1..4)
        surah(67)
        (78..114).forEach { surah(it) }
    }

    private val engines = mutableListOf<FakeEngine>()

    /** How far into the ayah the player is shown, set again at each capture: the service reports 0 while it is paused. */
    private var shownAtMs = 0L

    override fun beforeLaunch() {
        PlayerSettings.lastGlobalId = AyahMapping.surahAyahToGlobal(67, 1)
        // Recite & review with a stand-in engine: no download and no microphone (as in ReciteShots).
        ReciteViewModel.partsForTest = { app ->
            ReciteParts(
                AppPlayer(app), MistakesStore.of(app), MistakesStore.checksOf(app), FakeClips(), FakeMicrophone(),
                newEngine = { FakeEngine().also { engines += it } },
                supported = { true }, online = { true }, modelIsHere = { true }, download = {},
            )
        }
    }

    @After
    fun forgetTheStandIn() {
        ReciteViewModel.partsForTest = null
    }

    @Test
    fun shot1_reader() {
        openReaderAt(ayah = 1, positionMs = 2_200) // "ٱلْمُلْكُ" — the Dominion
        capture("01_reader")
    }

    @Test
    fun shot2_word_by_word() {
        openReaderAt(ayah = 1, positionMs = 2_200)
        tapMenuItem(TAG_TOGGLE_WORD_BY_WORD)
        awaitTag(TAG_WORD_PAGER)
        // Step to the fourth word, the one the paused position highlights.
        repeat(3) {
            composeRule.onNodeWithTag(TAG_WORD_PAGER).performClick()
            composeRule.waitForIdle()
        }
        softWaitForText("(is) the Dominion")
        capture("02_word_by_word")
    }

    @Test
    fun shot3_playback_options() {
        openReaderAt(ayah = 1, positionMs = 2_200)
        composeRule.onNodeWithTag(TAG_EXPAND_PANEL).performClick()
        capture("03_playback_options")
    }

    @Test
    fun shot4_surah_list() {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        reachHome()
        softWaitForText("7 learned")
        capture("04_surah_list")
    }

    @Test
    fun shot5_recite() {
        openReaderAt(ayah = 1, positionMs = 0)
        awaitTag(TAG_RECITE)
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        awaitTag(TAG_RECITE_STOP)
        // Six of Al-Mulk 67:1's nine words heard, the fifth of them wrong.
        composeRule.runOnUiThread { engines.last().update("CCCCMC...", Act("mistake", 4)) }
        repeat(8) {
            Thread.sleep(100)
            composeRule.mainClock.advanceTimeBy(100)
        }
        capture("05_recite")
    }

    @Test
    fun shot6_add_by_description() {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        reachHome()
        composeRule.onNodeWithTag(TAG_MARK_MANY).performClick()
        awaitTag(TAG_ADD_BY_DESCRIPTION)
        composeRule.onNodeWithTag(TAG_ADD_BY_DESCRIPTION).performScrollTo().performClick()
        awaitTag(TAG_DESCRIPTION_FIELD)
        composeRule.onNodeWithTag(TAG_DESCRIPTION_FIELD).performTextInput("Al-Kahf, Al-Waqiah, 2:285-286")
        awaitTag(TAG_DESCRIPTION_PREVIEW)
        // Not Espresso.closeSoftKeyboard(): that waits for window focus, which a system dialog can hold.
        composeRule.runOnUiThread {
            val window = composeRule.activity.window
            WindowCompat.getInsetsController(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
        }
        capture("06_add_by_description")
    }

    @Test
    fun shot7_reciters() {
        openReaderAt(ayah = 1, positionMs = 2_200)
        composeRule.onNodeWithTag(TAG_EXPAND_PANEL).performClick()
        awaitTag(TAG_PLAYER_RECITER)
        composeRule.onNodeWithTag(TAG_PLAYER_RECITER).performScrollTo().performClick()
        awaitTag(reciterTag(Reciter.DEFAULT))
        capture("07_reciters")
    }

    @Test
    fun shot8_pins() {
        composeRule.runOnUiThread {
            PlayerSettings.appTheme = AppTheme.LIGHT
            PinsStore.add(AyahMapping.surahAyahToGlobal(2, 255), "Ayat al-Kursi")
            PinsStore.add(AyahMapping.surahAyahToGlobal(18, 10), "Friday: Al-Kahf")
            PinsStore.add(AyahMapping.surahAyahToGlobal(36, 40), "Revise before Fajr")
            PinsStore.add(AyahMapping.surahAyahToGlobal(67, 1))
        }
        openReaderAt(ayah = 1, positionMs = 0)
        composeRule.onNodeWithTag(TAG_OPEN_SURAH_PANEL).performClick()
        awaitTag(surahPanelTabTag(SurahPanelTab.PINNED))
        composeRule.onNodeWithTag(surahPanelTabTag(SurahPanelTab.PINNED)).performClick()
        softWaitForText("Friday: Al-Kahf")
        capture("08_pins")
    }

    /** The player on Al-Mulk [ayah], its words loaded, paused at [positionMs] into the ayah. */
    private fun openReaderAt(ayah: Int, positionMs: Long) {
        awaitTag(TAG_FULLSCREEN_WHOLE_AYAH)
        softWaitForText("Al-Mulk · Ayah $ayah")
        softWaitForText("in Whose Hand")
        shownAtMs = positionMs
    }

    /** Waits for [text] to appear, but carries on without it: a slightly different shot beats none. */
    private fun softWaitForText(text: String, timeoutMs: Long = 15_000) {
        runCatching {
            composeRule.waitUntil(timeoutMs) {
                composeRule.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
    }

    /**
     * Saves the whole screen, status bar included (the workflow puts the emulator in demo mode for
     * a tidy one), to the app's files dir. Waits out animations first — the panel sliding open,
     * the pager settling, the keyboard going away.
     */
    private fun capture(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(1_500)
        dismissSystemDialogs()
        if (shownAtMs > 0) composeRule.runOnUiThread { PlayerStateHolder.updateProgress(shownAtMs, 6_100) }
        composeRule.waitForIdle()
        Thread.sleep(300)
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap = (1..3).firstNotNullOfOrNull { automation.takeScreenshot() }
            ?: error("No screenshot for $name")
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "screenshots")
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * Clears what the system may have put over the app: an emulator straining at boot shows
     * "Pixel Launcher isn't responding", and the first immersive screen shows "Viewing full
     * screen". The capture script turns both off, but a dialog that appeared before it did stays
     * up, so this taps it away through accessibility, as a person would.
     */
    private fun dismissSystemDialogs() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.serviceInfo = automation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val app = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        var dismissed = false
        for (root in automation.windows.mapNotNull { it.root }.filter { it.packageName?.toString() != app }) {
            for (label in listOf("Wait", "Got it")) {
                var node: AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByText(label).firstOrNull()
                while (node != null && !node.isClickable) node = node.parent
                if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) dismissed = true
            }
        }
        if (dismissed) {
            Thread.sleep(1_000)
            composeRule.waitForIdle()
        }
    }
}
