package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.*
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.ui.home.*
import com.quran.learnedplayer.ui.i18n.UiStrings
import org.junit.Test
import java.io.File

class GuideShots : BaseAppTest() {
    override fun beforeLaunch() { PlayerSettings.seenIntro = false }

    private fun shot(name: String, wait: Int = 8) {
        repeat(wait) { Thread.sleep(100); composeRule.mainClock.advanceTimeBy(100) }
        composeRule.waitForIdle()
        Thread.sleep(300)
        val i = InstrumentationRegistry.getInstrumentation()
        val dir = File(i.targetContext.filesDir, "screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { i.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun walk(name: String, lang: String, theme: AppTheme) {
        PlayerSettings.appTheme = theme
        PlayerSettings.uiLanguage = lang
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, lang)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_GUIDE)
        shot("$name-1a", 2)
        shot("$name-1b", 60)
        composeRule.onNodeWithTag(TAG_GUIDE_NEXT).performClick()
        awaitTag(guidePageTag(GuidePage.KNOW))
        listOf(GuideChoice.FATIHA, GuideChoice.LAST_10).forEach { composeRule.onNodeWithTag(guideChoiceTag(it)).performScrollTo().performClick() }
        shot("$name-2")
        composeRule.onNodeWithTag(TAG_GUIDE_MORE).performScrollTo().performClick()
        shot("$name-2more")
        composeRule.onNodeWithTag(TAG_GUIDE_BACK).performClick()
        composeRule.onNodeWithTag(TAG_GUIDE_NEXT).performClick()
        shot("$name-3")
    }

    private fun unused() { PlayerSettings.uiLanguage = ""; UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, "en") }

    private fun english() { }

    private fun tips(name: String, lang: String, theme: AppTheme) {
        PlayerSettings.appTheme = theme
        PlayerSettings.uiLanguage = lang
        PlayerSettings.seenStartTip = false
        PlayerSettings.seenReciteTip = false
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, lang)
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_GUIDE)
        shot("$name-1", 60)
        composeRule.onNodeWithTag(TAG_GUIDE_SKIP).performClick()
        awaitTag(startTipTag(StartTip.START))
        shot("$name-2skip", 40)
        composeRule.onNodeWithTag(TAG_TIP_CLOSE).performClick()
        shot("$name-3closed")
        tapMenuItem(playbackModeTag(PlaybackMode.REVISE))
        shot("$name-4learned")
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        shot("$name-5recite", 20)
        PlayerSettings.uiLanguage = ""
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, "en")
    }
    @Test fun light() = tips("light", "en", AppTheme.LIGHT)
    @Test fun dark() = tips("dark", "en", AppTheme.DARK)
    @Test fun urdu() = tips("urdu", "ur", AppTheme.LIGHT)
}
