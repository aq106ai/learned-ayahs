package com.quran.learnedplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Act
import com.quran.learnedplayer.recite.AppPlayer
import com.quran.learnedplayer.recite.FakeClips
import com.quran.learnedplayer.recite.FakeEngine
import com.quran.learnedplayer.recite.FakeMicrophone
import com.quran.learnedplayer.recite.MistakesStore
import com.quran.learnedplayer.recite.ReciteParts
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.recite.TAG_RECITE_AGAIN
import com.quran.learnedplayer.ui.recite.TAG_RECITE_STOP
import com.quran.learnedplayer.ui.recite.reciteWordTag
import org.junit.After
import org.junit.Test

/** An ayah longer than the screen (2:282), which scrolls with the student. */
class ReciteLongAyahTest : BaseAppTest() {
    private lateinit var engine: FakeEngine
    private val clips = FakeClips()
    private val id = AyahMapping.surahAyahToGlobal(2, 282)

    override fun seedLearnedAyahs() = setOf(id)

    override fun beforeLaunch() {
        PlayerSettings.lastGlobalId = id
        ReciteViewModel.partsForTest = { app ->
            ReciteParts(
                AppPlayer(app), MistakesStore.of(app), MistakesStore.checksOf(app), clips, FakeMicrophone(),
                newEngine = { FakeEngine().also { engine = it } },
                supported = { true }, online = { true }, modelIsHere = { true }, download = {},
            )
        }
    }

    @After fun forget() { ReciteViewModel.partsForTest = null }

    private fun hears(what: FakeEngine.() -> Unit) = composeRule.runOnUiThread { engine.what() }

    /** Nothing waits for the scrolling to end: the room for the ayah changes in the middle of it, which once crashed. */
    @Test fun the_word_that_matters_stays_in_sight_as_the_panel_grows_and_shrinks() {
        awaitTag(TAG_RECITE)
        val words = 128
        fun marks(done: Int, wrong: Int = -1) = String(CharArray(words) { if (it == wrong) 'M' else if (it < done) 'C' else '.' })
        composeRule.onNodeWithTag(TAG_RECITE).performClick()
        repeat(3) {
            awaitTag(TAG_RECITE_STOP)
            for (n in listOf(30, 60, 90)) {
                hears { update(marks(n)) }
                Thread.sleep(60)
            }
            hears { update(marks(100, wrong = 20), Act("mistake", 20)) }
            Thread.sleep(80)
            composeRule.runOnUiThread { clips.end() }
            hears { update(marks(100)) }
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(reciteWordTag(99)).assertIsDisplayed()
            Thread.sleep(700)
            composeRule.onNodeWithTag(TAG_RECITE_STOP).performClick()
            hears { done(marks(110, wrong = 5)) }
            awaitTag(TAG_RECITE_AGAIN)
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(reciteWordTag(5)).assertIsDisplayed()
            Thread.sleep(700)
            composeRule.onNodeWithTag(TAG_RECITE_AGAIN).performClick()
        }
    }
}
