package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.*
import com.quran.learnedplayer.ui.i18n.UiStrings
import org.junit.Test
import java.io.File

/** Temporary, for pictures. Never merged. */
abstract class PinPictures(private val language: String, private val first: String, private val second: String, private val dark: Boolean = false) : BaseAppTest() {
    private val some = listOf(1 to 1..7, 2 to 255..257, 18 to 1..10, 36 to 1..12, 67 to 1..30, 112 to 1..4)
    private fun g(s: Int, a: Int) = AyahMapping.surahAyahToGlobal(s, a)

    override fun beforeLaunch() {
        PlayerSettings.seenStartTip = true
        PlayerSettings.appTheme = if (dark) AppTheme.DARK else AppTheme.LIGHT
        PlayerSettings.uiLanguage = language
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, language)
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(900)
        val i = InstrumentationRegistry.getInstrumentation()
        val wide = i.targetContext.resources.displayMetrics.let { it.widthPixels / it.density }.toInt()
        val dir = File(i.targetContext.filesDir, "screenshots").apply { mkdirs() }
        File(dir, "${if (wide < 350) "small" else "phone"}-$language-${if (dark) "dark-" else ""}$name.png").outputStream().use { i.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(tag: String) { awaitTag(tag); composeRule.onNodeWithTag(tag).performClick(); composeRule.waitForIdle() }
    private fun model(act: (PlayerViewModel) -> Unit) = composeRule.activityRule.scenario.onActivity { act(ViewModelProvider(it)[PlayerViewModel::class.java]) }
    private fun at(s: Int, a: Int) { model { it.goToLearned(g(s, a)) }; Thread.sleep(1500) }

    @Test fun flow() {
        LearnedAyahsStore.addAll(some.flatMap { (s, ayahs) -> ayahs.map { g(s, it) } })
        Thread.sleep(1500)
        model { it.setMode(PlaybackMode.REVISE) }
        at(67, 12)
        shot("1-player")
        press(TAG_OPEN_ACTIONS_MENU)
        shot("1b-menu")
        press(TAG_PIN_AYAH_MENU)
        shot("2-pinned")
        press(TAG_PIN_NAME_IT)
        awaitTag(TAG_PIN_NAME)
        composeRule.onNodeWithTag(TAG_PIN_NAME).performTextInput(first)
        shot("3-name")
        press(TAG_PIN_SAVE)
        shot("3b-after")
        val id = PinsStore.pins.value.single().id
        at(67, 20)
        press(TAG_OPEN_ACTIONS_MENU)
        press(TAG_PIN_AYAH_MENU)
        shot("4-card-one")
        composeRule.onNodeWithTag(pinMoveTag(id)).performScrollTo().performClick()
        shot("5-moved")
        PinsStore.clear()
        PinsStore.add(g(36, 9)); PinsStore.add(g(2, 255), first); PinsStore.add(g(18, 10), second)
        at(67, 12)
        press(TAG_OPEN_ACTIONS_MENU)
        press(TAG_PIN_AYAH_MENU)
        shot("6-card-many")
        press(TAG_OPEN_SURAH_PANEL)
        press(surahPanelTabTag(SurahPanelTab.PINNED))
        shot("7-tab")
        press(pinEditTag(g(18, 10)))
        shot("8-edit")
        press(TAG_PIN_REMOVE)
        shot("9-removed")
    }
}

class PinShotsEnglish : PinPictures("en", "Morning", "Evening")
class PinShotsDark : PinPictures("en", "Morning", "Evening", dark = true)
class PinShotsUrdu : PinPictures("ur", "صبح کا سبق", "شام کا سبق")
class PinShotsArabic : PinPictures("ar", "ورد الصباح", "ورد المساء")
class PinShotsIndonesian : PinPictures("id", "Pagi", "Sore")
