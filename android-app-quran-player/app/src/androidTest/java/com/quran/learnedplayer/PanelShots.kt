package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.TAG_OPEN_PLAYLIST_PANEL
import com.quran.learnedplayer.ui.TAG_OPEN_SURAH_PANEL
import com.quran.learnedplayer.ui.home.TAG_GUIDE
import com.quran.learnedplayer.ui.home.TAG_GUIDE_SKIP
import com.quran.learnedplayer.ui.home.TAG_SURAH_LIST
import org.junit.Test
import java.io.File

/** Temporary, for pictures. Never merged. */
class PanelShots : BaseAppTest() {
    override fun beforeLaunch() {
        PlayerSettings.seenIntro = false
        PlayerSettings.appTheme = AppTheme.LIGHT
    }

    private fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(900)
        val i = InstrumentationRegistry.getInstrumentation()
        val dir = File(i.targetContext.filesDir, "screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { i.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun press(tag: String) { awaitTag(tag); composeRule.onNodeWithTag(tag).performClick(); composeRule.waitForIdle() }

    private fun model(act: (PlayerViewModel) -> Unit) =
        composeRule.activityRule.scenario.onActivity { act(ViewModelProvider(it)[PlayerViewModel::class.java]) }

    private fun panels(state: String) {
        press(TAG_OPEN_SURAH_PANEL)
        shot("left-$state")
        Espresso.pressBack()
        press(TAG_OPEN_PLAYLIST_PANEL)
        shot("right-$state")
    }

    @Test fun nothing() {
        awaitTag(TAG_GUIDE)
        press(TAG_GUIDE_SKIP)
        awaitTag(TAG_SURAH_LIST)
        shot("skip")
        press("home_back_to_main")
        shot("player-nothing")
        model { it.playSurahFrom(1, 1, persistMode = false, startPlayback = false) }
        panels("nothing")
    }

    @Test fun some() {
        val some = listOf(1 to 1..7, 2 to 255..257, 18 to 1..10, 36 to 1..12, 67 to 1..30, 112 to 1..4, 113 to 1..5, 114 to 1..6)
        LearnedAyahsStore.addAll(some.flatMap { (s, ayahs) -> ayahs.map { AyahMapping.surahAyahToGlobal(s, it) } })
        PlayerSettings.seenStartTip = true
        awaitTag(TAG_GUIDE)
        press(TAG_GUIDE_SKIP)
        model { it.setMode(PlaybackMode.REVISE); it.jumpToSurah(67) }
        Thread.sleep(1500)
        panels("some")
    }
}
