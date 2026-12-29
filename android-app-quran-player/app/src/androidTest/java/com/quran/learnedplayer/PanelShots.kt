package com.quran.learnedplayer

import android.graphics.Bitmap
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.BookmarksStore
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.ui.SurahPanelTab
import com.quran.learnedplayer.ui.TAG_OPEN_SURAH_PANEL
import com.quran.learnedplayer.ui.i18n.UiStrings
import com.quran.learnedplayer.ui.surahPanelTabTag
import org.junit.Test
import java.io.File

/** Temporary, for pictures. Never merged. */
abstract class PanelPictures(private val language: String) : BaseAppTest() {
    protected val some = listOf(1 to 1..7, 2 to 255..257, 18 to 1..10, 36 to 1..12, 67 to 1..30, 112 to 1..4, 113 to 1..5, 114 to 1..6)
    protected val many = listOf(1 to 1..7, 2 to 1..190, 2 to 255..286, 3 to 1..60, 18 to 1..110, 36 to 1..83, 67 to 1..30, 112 to 1..4)
    private fun ids(list: List<Pair<Int, IntRange>>) = list.flatMap { (s, ayahs) -> ayahs.map { AyahMapping.surahAyahToGlobal(s, it) } }

    override fun beforeLaunch() {
        PlayerSettings.seenStartTip = true
        PlayerSettings.appTheme = AppTheme.LIGHT
        PlayerSettings.uiLanguage = language
        UiStrings.use(InstrumentationRegistry.getInstrumentation().targetContext, language)
    }

    protected fun shot(name: String) {
        composeRule.waitForIdle()
        Thread.sleep(900)
        val i = InstrumentationRegistry.getInstrumentation()
        val wide = i.targetContext.resources.displayMetrics.let { it.widthPixels / it.density }.toInt()
        val dir = File(i.targetContext.filesDir, "screenshots").apply { mkdirs() }
        File(dir, "${if (wide < 350) "small" else "phone"}-$name.png").outputStream().use { i.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    protected fun press(tag: String) { awaitTag(tag); composeRule.onNodeWithTag(tag).performClick(); composeRule.waitForIdle() }

    private fun model(act: (PlayerViewModel) -> Unit) =
        composeRule.activityRule.scenario.onActivity { act(ViewModelProvider(it)[PlayerViewModel::class.java]) }

    protected fun open(list: List<Pair<Int, IntRange>>, surah: Int, ayah: Int) {
        if (list.isEmpty()) model { it.playSurahFrom(surah, ayah, persistMode = false, startPlayback = false) } else {
            LearnedAyahsStore.addAll(ids(list))
            BookmarksStore.toggle(AyahMapping.surahAyahToGlobal(2, 255))
            BookmarksStore.toggle(AyahMapping.surahAyahToGlobal(36, 9))
            Thread.sleep(1500)
            model { it.setMode(PlaybackMode.REVISE) }
            model { it.goToLearned(AyahMapping.surahAyahToGlobal(surah, ayah)) }
        }
        Thread.sleep(2000)
        press(TAG_OPEN_SURAH_PANEL)
    }
}

class PanelShots : PanelPictures("en") {
    @Test fun nothing() {
        open(emptyList(), 1, 1)
        shot("nothing-all")
        press(surahPanelTabTag(SurahPanelTab.LEARNED))
        shot("nothing-learned")
    }

    @Test fun someMarked() {
        open(some, 67, 12)
        shot("some-learned")
        androidx.test.espresso.Espresso.pressBack()
        shot("some-closed")
        press(TAG_OPEN_SURAH_PANEL)
        press(surahPanelTabTag(SurahPanelTab.ALL))
        shot("some-all")
        press(surahPanelTabTag(SurahPanelTab.BOOKMARKS))
        shot("some-bookmarks")
    }

    @Test fun manyMarked() {
        open(many, 2, 142)
        shot("baqarah-learned")
        press(surahPanelTabTag(SurahPanelTab.ALL))
        shot("baqarah-all")
        PlayerSettings.appTheme = AppTheme.DARK
        shot("baqarah-dark")
        PlayerSettings.appTheme = AppTheme.LIGHT
    }
}

class PanelShotsUrdu : PanelPictures("ur") {
    @Test fun manyMarked() {
        open(many, 2, 142)
        shot("baqarah-ur")
        press(surahPanelTabTag(SurahPanelTab.BOOKMARKS))
        shot("bookmarks-ur")
        androidx.test.espresso.Espresso.pressBack()
        shot("closed-ur")
    }
}

class PanelShotsIndonesian : PanelPictures("id") {
    @Test fun someMarked() {
        open(some, 67, 12)
        shot("some-id")
    }
}
