package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.*
import com.quran.learnedplayer.ui.home.TAG_GUIDE_SKIP
import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.settings.TAG_USE_WORD_CLIPS
import org.junit.Test
import java.io.File

/** Temporary, for pictures. Never merged. */
abstract class StepPictures(private val language: String, private val dark: Boolean = false) : BaseAppTest() {
    override fun beforeLaunch() {
        PlayerSettings.seenIntro = false
        PlayerSettings.seenStartTip = false
        PlayerSettings.seenSwipeTip = false
        PlayerSettings.tapAsks = true
        PlayerSettings.appTheme = if (dark) AppTheme.DARK else AppTheme.LIGHT
        PlayerSettings.uiLanguage = language
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, language)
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

    @Test fun flow() {
        press(TAG_GUIDE_SKIP)
        awaitTag(firstTipTag(FirstTip.RECITE))
        shot("1-recite")
        press(TAG_FIRST_TIP_CLOSE)
        shot("2-mark")
        press(TAG_FIRST_TIP_CLOSE)
        Thread.sleep(500)
        shot("3-swipe")
        if (runCatching { composeRule.onNodeWithTag(TAG_SWIPE_TIP).assertExists() }.isSuccess) press(TAG_FIRST_TIP_CLOSE)
        press(TAG_FULLSCREEN_WHOLE_AYAH)
        awaitTag(TAG_TAP_NEXT)
        shot("4-tap")
        press(TAG_TAP_NEXT)
        composeRule.onNodeWithTag(TAG_FULLSCREEN_WHOLE_AYAH).performTouchInput { longClick(durationMillis = 900) }
        shot("5-dots")
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher }
        androidx.test.espresso.Espresso.pressBack()
        press(TAG_EXPAND_PANEL)
        composeRule.onNodeWithTag(TAG_USE_WORD_CLIPS).performScrollTo()
        shot("6-words-off")
        composeRule.onNodeWithTag(TAG_USE_WORD_CLIPS).performClick()
        Thread.sleep(800)
        composeRule.onNodeWithTag(TAG_USE_WORD_CLIPS).performScrollTo()
        shot("7-words-on")
    }
}

class StepShotsEnglish : StepPictures("en")
class StepShotsDark : StepPictures("en", dark = true)
class StepShotsUrdu : StepPictures("ur")
class StepShotsArabic : StepPictures("ar")
class StepShotsIndonesian : StepPictures("id")
