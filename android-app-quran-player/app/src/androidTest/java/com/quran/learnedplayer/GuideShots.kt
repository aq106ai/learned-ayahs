package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.TAG_PLAYER_CHOOSE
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

    private fun english() { PlayerSettings.uiLanguage = ""; UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, "en") }

    @Test fun light() { walk("light", "en", AppTheme.LIGHT); composeRule.onNodeWithTag(TAG_GUIDE_LISTEN).performClick(); shot("light-4listen", 60); english() }
    @Test fun dark() { walk("dark", "en", AppTheme.DARK); composeRule.onNodeWithTag(TAG_GUIDE_RECITE).performClick(); shot("dark-4recite", 40); english() }
    @Test fun urdu() { walk("urdu", "ur", AppTheme.LIGHT); english() }
    @Test fun skip() {
        PlayerSettings.appTheme = AppTheme.LIGHT
        composeRule.activityRule.scenario.recreate()
        awaitTag(TAG_GUIDE)
        composeRule.onNodeWithTag(TAG_GUIDE_SKIP).performClick()
        awaitTag(TAG_PLAYER_CHOOSE)
        shot("light-5skip-a", 2)
        shot("light-5skip-b", 60)
        reachHome()
        shot("light-6home")
    }
}
