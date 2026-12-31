package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.ContentCatalog
import com.quran.learnedplayer.data.LanguageContent
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.TapChoice
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.*
import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.settings.TAG_CONTENT_LANGUAGE
import com.quran.learnedplayer.ui.settings.tapChoiceTag
import org.junit.Test
import java.io.File

/** Temporary, for pictures. Never merged. */
abstract class StepPictures(private val language: String, private val dark: Boolean = false) : BaseAppTest() {
    override fun beforeLaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        PlayerSettings.tapChoice = TapChoice.OPTIONS
        PlayerSettings.appTheme = if (dark) AppTheme.DARK else AppTheme.LIGHT
        PlayerSettings.uiLanguage = language
        PlayerSettings.showAyahTranslation = true
        UiStrings.use(context, language)
        LanguageContent.follow(ContentCatalog.get(context), language)
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(700)
        val i = InstrumentationRegistry.getInstrumentation()
        val wide = i.targetContext.resources.displayMetrics.let { it.widthPixels / it.density }.toInt()
        val dir = File(i.targetContext.filesDir, "screenshots").apply { mkdirs() }
        File(dir, "${if (wide < 350) "small" else "phone"}-$language-${if (dark) "dark-" else ""}$name.png").outputStream().use { i.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(tag: String) { awaitTag(tag); composeRule.onNodeWithTag(tag).performClick(); composeRule.waitForIdle() }
    private fun back() { androidx.test.espresso.Espresso.pressBack(); composeRule.waitForIdle() }
    private fun open(surah: Int, ayah: Int) {
        composeRule.activityRule.scenario.onActivity { ViewModelProvider(it)[PlayerViewModel::class.java].playSurahFrom(surah, ayah, persistMode = true, startPlayback = false) }
        composeRule.waitUntil(10_000) { PlayerStateHolder.uiState.value.let { it.currentTrack?.surah == surah && it.ayahWords.isNotEmpty() } }
        composeRule.waitForIdle()
    }

    @Test fun flow() {
        composeRule.waitUntil(20_000) { PlaylistStore.latest != null }
        open(112, 1)
        Thread.sleep(5000) // the translation, from Quran.com
        shot("0-ayah")
        press(TAG_FULLSCREEN_WHOLE_AYAH)
        awaitTag(TAG_TAP_NEXT)
        shot("1-tap")
        back()
        composeRule.onNodeWithTag(TAG_FULLSCREEN_WHOLE_AYAH).performTouchInput { longClick(durationMillis = 900) }
        shot("2-dots")
        press(TAG_AYAH_OPTIONS)
        shot("2b-from-dots")
        back()
        composeRule.runOnIdle { PlayerSettings.wordView = true }
        awaitTag(TAG_WORD_PAGER)
        press(TAG_FULLSCREEN_WHOLE_AYAH)
        press(TAG_TAP_NEXT)
        shot("8-word")
        press(TAG_FULLSCREEN_WHOLE_AYAH)
        shot("9-word-tap")
        back()
        composeRule.runOnIdle { PlayerSettings.wordView = false }
        composeRule.runOnIdle { PlayerSettings.tapChoice = TapChoice.NEXT }
        press(TAG_OPEN_ACTIONS_MENU)
        shot("3-dots-next")
        back()
        open(2, 255)
        composeRule.runOnIdle { PinsStore.add(262) }
        shot("4-long")
        press(TAG_FIT_AYAH)
        shot("5-long-fit")
        composeRule.runOnIdle { PlayerSettings.tapChoice = TapChoice.OPTIONS }
        press(TAG_OPEN_ACTIONS_MENU)
        press(TAG_OPEN_SETTINGS)
        awaitTag(TAG_CONTENT_LANGUAGE)
        shot("6-language")
        composeRule.onNodeWithTag(tapChoiceTag(TapChoice.NOTHING)).performScrollTo()
        shot("7-gestures")
    }
}

class StepShotsEnglish : StepPictures("en")
class StepShotsDark : StepPictures("en", dark = true)
class StepShotsUrdu : StepPictures("ur")
class StepShotsArabic : StepPictures("ar")
class StepShotsIndonesian : StepPictures("id")
