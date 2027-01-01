package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Act
import com.quran.learnedplayer.recite.AppPlayer
import com.quran.learnedplayer.recite.FakeClips
import com.quran.learnedplayer.recite.FakeEngine
import com.quran.learnedplayer.recite.FakeMicrophone
import com.quran.learnedplayer.recite.MistakesStore
import com.quran.learnedplayer.recite.ReciteOptions
import com.quran.learnedplayer.recite.ReciteParts
import com.quran.learnedplayer.recite.ReciteRepeat
import com.quran.learnedplayer.recite.ReciteUntil
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.recite.ReciteWords
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.recite.TAG_MISTAKES
import com.quran.learnedplayer.ui.recite.TAG_RECITE_DOWNLOAD
import com.quran.learnedplayer.ui.recite.TAG_RECITE_MISTAKES
import com.quran.learnedplayer.ui.recite.TAG_RECITE_OPTIONS
import com.quran.learnedplayer.ui.recite.TAG_RECITE_OPTIONS_DONE
import com.quran.learnedplayer.ui.recite.TAG_RECITE_STOP
import com.quran.learnedplayer.ui.recite.reciteOptionTag
import org.junit.After
import org.junit.Test
import java.io.File

/**
 * Not a test: screenshots of Recite & review for a person to look at, with a stand-in engine.
 * Arguments: `name` (a prefix), `lang` (en, ur, ar), `light` (true), `scene` (a background).
 * They land in the app's external files, under recite-shots/.
 */
class ReciteShots : BaseAppTest() {
    private val engines = mutableListOf<FakeEngine>()
    private val clips = FakeClips()
    private val mic = FakeMicrophone()
    private var modelHere = false
    private val args = InstrumentationRegistry.getArguments()
    private val id = AyahMapping.surahAyahToGlobal(67, 1)

    override fun seedLearnedAyahs() = setOf(id, id + 1, id + 2)

    override fun beforeLaunch() {
        PlayerSettings.lastGlobalId = id
        PlayerSettings.reciteOptions = ReciteOptions()
        val lang = args.getString("lang") ?: "en"
        PlayerSettings.uiLanguage = lang
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, lang)
        if (args.getString("light") == "true") PlayerSettings.appTheme = AppTheme.entries.first { it.name == "LIGHT" }
        args.getString("scene")?.let { PlayerSettings.playerBackground = it }
        ReciteViewModel.partsForTest = { app ->
            ReciteParts(
                AppPlayer(app), MistakesStore.of(app), MistakesStore.checksOf(app), clips, mic,
                newEngine = { FakeEngine().also { engines += it } },
                supported = { true }, online = { true }, modelIsHere = { modelHere }, download = {},
            )
        }
    }

    @After fun forget() {
        ReciteViewModel.partsForTest = null
        PlayerSettings.uiLanguage = ""
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, "en")
    }

    private fun shot(name: String) {
        // The test holds the frame clock: move it along with real time, or the screen is an old one.
        repeat(8) {
            Thread.sleep(100)
            composeRule.runOnUiThread { if (mic.openNow > 0) mic.say() } // silent, it would be taken for lost
            composeRule.mainClock.advanceTimeBy(100)
        }
        composeRule.waitForIdle()
        Thread.sleep(300)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val dir = File(instrumentation.targetContext.getExternalFilesDir(null), "recite-shots").apply { mkdirs() }
        File(dir, "${args.getString("name") ?: "phone"}-$name.png").outputStream().use {
            instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun hears(what: FakeEngine.() -> Unit) = composeRule.runOnUiThread { engines.last().what() }

    @Test fun shots() {
        awaitTag(TAG_RECITE)
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        awaitTag(TAG_RECITE_DOWNLOAD)
        shot("1-consent")
        composeRule.runOnUiThread { modelHere = true }
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        awaitTag(TAG_RECITE_STOP)
        hears { update("CCCC" + ".".repeat(5)) }
        shot("2-listening")
        PlayerSettings.showWordTranslations = false
        for ((name, tags) in listOf(
            "2a-options" to listOf(reciteOptionTag(ReciteRepeat.AYAH)),
            "2b-options-dimmed" to listOf(reciteOptionTag(ReciteWords.DIMMED), reciteOptionTag(ReciteUntil.CLEAN)),
        )) {
            if (name == "2a-options") composeRule.onNodeWithTag(TAG_RECITE_OPTIONS).performClick()
            tags.forEach { composeRule.onNodeWithTag(it).performScrollTo().performClick() }
            shot(name)
        }
        PlayerSettings.showAyahTranslation = true
        PlayerSettings.showWordTranslations = true
        composeRule.onNodeWithTag(TAG_RECITE_OPTIONS_DONE).performClick()
        shot("2c-dimmed-with-translation")
        PlayerSettings.showAyahTranslation = false
        PlayerSettings.showWordTranslations = false
        composeRule.onNodeWithTag(TAG_RECITE_OPTIONS).performClick()
        for (tag in listOf(ReciteWords.HIDDEN, ReciteRepeat.AYAH, ReciteUntil.CLEAN)) composeRule.onNodeWithTag(reciteOptionTag(tag)).performScrollTo().performClick()
        composeRule.onNodeWithTag(TAG_RECITE_OPTIONS_DONE).performClick()
        repeat(3) {
            hears { update("CCCCMCCCC", Act("mistake", 4)) }
            composeRule.runOnUiThread { clips.end() }
            hears { update("----CCCCC", Act("next")) }
        }
        hears { update("CCCC.....") }
        shot("2d-three-tries")
        hears { update("CCCCMCC..", Act("mistake", 4)) }
        shot("3-correcting")
        composeRule.runOnUiThread { clips.end() }
        hears { update("----C?...") }
        composeRule.onNodeWithTag(TAG_RECITE_STOP).performClick()
        hears { done("----M?...") }
        shot("4-results")
        composeRule.onNodeWithTag(TAG_RECITE_MISTAKES).performScrollTo().performClick()
        awaitTag(TAG_MISTAKES)
        shot("5-mistakes")
    }
}
