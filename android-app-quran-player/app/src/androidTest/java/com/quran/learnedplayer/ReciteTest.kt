package com.quran.learnedplayer

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.espresso.Espresso
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.recite.Act
import com.quran.learnedplayer.recite.AppPlayer
import com.quran.learnedplayer.recite.FakeClips
import com.quran.learnedplayer.recite.FakeEngine
import com.quran.learnedplayer.recite.FakeMicrophone
import com.quran.learnedplayer.recite.MistakesStore
import com.quran.learnedplayer.recite.Reason
import com.quran.learnedplayer.recite.ReciteOptions
import com.quran.learnedplayer.recite.ReciteParts
import com.quran.learnedplayer.recite.ReciteRepeat
import com.quran.learnedplayer.recite.ReciteUntil
import com.quran.learnedplayer.recite.ReciteViewModel
import com.quran.learnedplayer.recite.ReciteWords
import com.quran.learnedplayer.recite.trackOf
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_FULLSCREEN_NEXT
import com.quran.learnedplayer.ui.TAG_MISTAKES_MENU
import com.quran.learnedplayer.ui.TAG_OPEN_ACTIONS_MENU
import com.quran.learnedplayer.ui.TAG_RECITE
import com.quran.learnedplayer.ui.recite.TAG_CHECKS
import com.quran.learnedplayer.ui.recite.TAG_MISTAKES
import com.quran.learnedplayer.ui.recite.TAG_MISTAKES_CLEAR
import com.quran.learnedplayer.ui.recite.TAG_MISTAKE_DONE
import com.quran.learnedplayer.ui.recite.TAG_MISTAKE_RECITE
import com.quran.learnedplayer.ui.recite.checkTag
import com.quran.learnedplayer.ui.recite.mistakeTag
import com.quran.learnedplayer.ui.recite.TAG_RECITE_CARD
import com.quran.learnedplayer.ui.recite.TAG_REVIEW_LATER
import com.quran.learnedplayer.ui.recite.TAG_REVIEW_NOW
import com.quran.learnedplayer.ui.recite.TAG_REVIEW_POPUP
import com.quran.learnedplayer.ui.recite.TAG_RECITE_CLOSE
import com.quran.learnedplayer.ui.recite.TAG_RECITE_DOWNLOAD
import com.quran.learnedplayer.ui.recite.TAG_RECITE_FROM
import com.quran.learnedplayer.ui.recite.TAG_RECITE_HEAR
import com.quran.learnedplayer.ui.recite.TAG_RECITE_NEXT
import com.quran.learnedplayer.ui.recite.TAG_RECITE_ONWARD
import com.quran.learnedplayer.ui.recite.TAG_RECITE_OPTIONS
import com.quran.learnedplayer.ui.recite.TAG_RECITE_OPTIONS_DONE
import com.quran.learnedplayer.ui.recite.TAG_RECITE_PANEL
import com.quran.learnedplayer.ui.recite.TAG_RECITE_START
import com.quran.learnedplayer.ui.recite.TAG_RECITE_STATUS
import com.quran.learnedplayer.ui.recite.TAG_RECITE_AGAIN
import com.quran.learnedplayer.ui.recite.TAG_RECITE_STOP
import com.quran.learnedplayer.ui.recite.TAG_RECITE_TIP
import com.quran.learnedplayer.ui.recite.reciteCoveredTag
import com.quran.learnedplayer.ui.recite.reciteOptionTag
import com.quran.learnedplayer.ui.recite.reciteWordTag
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Recite & review on the player's screen, with a stand-in engine: no network, model or microphone. */
class ReciteTest : BaseAppTest() {
    private val engines = mutableListOf<FakeEngine>()
    private val engine get() = engines.last()
    private val mic = FakeMicrophone()
    private val clips = FakeClips()
    @Volatile private var modelHere = true
    private val mistakes get() = MistakesStore.of(InstrumentationRegistry.getInstrumentation().targetContext)

    private fun id(surah: Int, ayah: Int) = AyahMapping.surahAyahToGlobal(surah, ayah)
    private val learned = setOf(id(112, 1), id(112, 2), id(112, 3))
    override fun seedLearnedAyahs() = learned

    override fun beforeLaunch() {
        PlayerSettings.lastGlobalId = id(112, 1)
        PlayerSettings.reciteTips = 0
        PlayerSettings.reciteOptions = ReciteOptions()
        ReciteViewModel.partsForTest = { app ->
            ReciteParts(
                AppPlayer(app), MistakesStore.of(app), MistakesStore.checksOf(app), clips, mic,
                newEngine = { FakeEngine().also { engines += it } },
                supported = { true }, online = { true }, modelIsHere = { modelHere },
                download = { it(1, 1); modelHere = true },
            )
        }
    }

    @After fun forget() { ReciteViewModel.partsForTest = null }

    private fun exists(tag: String) = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    private fun tap(tag: String) {
        awaitTag(tag)
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }
    private fun tapInPanel(tag: String) {
        awaitTag(tag)
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }
    /** In the results' two buttons a tap counts only once they have been there a moment. */
    private fun choose(tag: String) {
        awaitTag(tag)
        Thread.sleep(700)
        tap(tag)
    }
    private fun hears(what: FakeEngine.() -> Unit) {
        composeRule.runOnUiThread { engine.what() }
        composeRule.waitForIdle()
    }
    /** Turns the phone, and waits until the app has been drawn that way: until then a tap reaches the page it replaces. */
    private fun turn(landscape: Boolean) {
        val scenario = composeRule.activityRule.scenario
        scenario.onActivity { it.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT }
        val wanted = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        composeRule.waitUntil(20_000) {
            var now = 0
            scenario.onActivity { now = it.resources.configuration.orientation }
            now == wanted
        }
        composeRule.waitForIdle()
    }
    private fun start() {
        tap(TAG_RECITE)
        awaitTag(TAG_RECITE_STOP)
        Thread.sleep(700) // as in choose()
    }
    private fun ayahOnScreen() = PlayerStateHolder.uiState.value.currentTrack?.let { it.surah to it.ayah }

    @Test fun covers_the_ayah_without_moving_it_and_uncovers_what_is_heard() {
        start()
        assertTrue("nothing to read, for a screen reader either", (0..3).all { exists(reciteCoveredTag(it)) })
        val said = (0..3).map { composeRule.onNodeWithTag(reciteCoveredTag(it)).fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)?.single() }
        assertEquals("one button for a screen reader", listOf("Show next word", null, null, null), said)
        val text = PlayerStateHolder.uiState.value.ayahWords.first().text
        assertTrue(composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty())
        assertFalse("the controls make way", exists(TAG_FULLSCREEN_NEXT))
        composeRule.onNodeWithTag(TAG_OPEN_ACTIONS_MENU).assertIsNotEnabled()
        val before = (0..3).map { composeRule.onNodeWithTag(reciteCoveredTag(it)).fetchSemanticsNode().boundsInRoot }
        hears { update("CC..") }
        assertEquals(before.take(2), (0..1).map { composeRule.onNodeWithTag(reciteWordTag(it)).fetchSemanticsNode().boundsInRoot })
        assertTrue(exists(reciteCoveredTag(2)))
        hears { update("CCMC", Act("mistake", 2)) }
        composeRule.runOnUiThread { clips.end() }
        tap(TAG_RECITE_STOP)
        hears { done("--..") }
        // The results need a taller panel, so the ayah sits higher, but every word is where it was in it.
        val after = (0..3).map { composeRule.onNodeWithTag(reciteWordTag(it)).fetchSemanticsNode().boundsInRoot }
        val up = after[0].top - before[0].top
        assertEquals(before.map { it.translate(0f, up) }, after)
        assertEquals(learned, LearnedAyahsStore.learnedIds.value)
    }

    @Test fun shows_each_words_mark_and_reason_and_says_them_to_a_screen_reader() {
        start()
        hears { update("CMCC", Act("mistake", 1)) }
        awaitTag(TAG_RECITE_CARD)
        tap(TAG_RECITE_STOP)
        composeRule.onNodeWithTag(reciteWordTag(1)).assertIsSelected()
        val said = composeRule.onNodeWithTag(reciteWordTag(1)).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
        assertTrue(said, said.endsWith(": Mistake"))
        tapInPanel(TAG_RECITE_HEAR)
        assertEquals("112:1:1", clips.played.last())
        composeRule.onNodeWithTag(reciteWordTag(3)).performClick()
        composeRule.onNodeWithTag(reciteWordTag(3)).assertIsSelected()
        tapInPanel(TAG_RECITE_FROM)
        assertEquals(3, engine.turn.from)
        assertFalse(exists(reciteCoveredTag(2)))
        assertTrue(exists(reciteCoveredTag(3)))
    }

    @Test fun goes_on_to_the_next_ayah_by_itself() {
        start()
        hears { update("CCCC", Act("next"), endFrame = 60) }
        assertEquals(112 to 2, ayahOnScreen())
        assertEquals(60, engine.turn.after)
        assertEquals(1, mic.opened)
        composeRule.onNodeWithTag(TAG_RECITE_STATUS).assertTextContains("Ayah 2", substring = true)
        assertTrue((0..1).all { exists(reciteCoveredTag(it)) })
        assertNull("nothing plays", PlayerStateHolder.uiState.value.introLabel)
        assertFalse(PlayerStateHolder.uiState.value.isPlaying)
    }

    @Test fun next_ayah_from_the_results() {
        start()
        tap(TAG_RECITE_STOP)
        hears { done("CCCC") }
        tap(TAG_RECITE_NEXT)
        assertEquals("a second tap on Finish chooses nothing", 112 to 1, ayahOnScreen())
        choose(TAG_RECITE_NEXT)
        awaitTag(TAG_RECITE_STOP)
        assertEquals(112 to 2, ayahOnScreen())
    }

    @Test fun asks_before_downloading() {
        modelHere = false
        tap(TAG_RECITE)
        awaitTag(TAG_RECITE_DOWNLOAD)
        assertTrue(composeRule.onAllNodes(hasText("25 MB", substring = true)).fetchSemanticsNodes().isNotEmpty())
        assertTrue(engines.isEmpty())
        tap(TAG_RECITE_DOWNLOAD)
        awaitTag(TAG_RECITE_START)
        assertEquals(0, mic.opened)
        tap(TAG_RECITE_START)
        awaitTag(TAG_RECITE_STOP)
        assertEquals(1, mic.openNow)
    }

    @Test fun back_closes_it_and_the_controls_return() {
        start()
        Espresso.pressBack()
        awaitTag(TAG_FULLSCREEN_NEXT)
        assertFalse(exists(TAG_RECITE_PANEL))
        assertEquals(0, mic.openNow)
    }

    @Test fun out_of_sight_the_microphone_is_let_go() {
        start()
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        assertEquals(0, mic.openNow)
        assertTrue(engine.turn.stopped)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        awaitTag(TAG_RECITE_PANEL)
        assertEquals("it does not start again by itself", 1, mic.opened)
    }

    @Test fun a_rotation_loses_nothing() {
        start()
        hears { update("CC..") }
        composeRule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        awaitTag(reciteWordTag(1))
        assertTrue(exists(reciteCoveredTag(2)))
        assertEquals(1, mic.openNow)
        assertEquals(1, engines.size)
        composeRule.onNodeWithTag(TAG_RECITE_STOP).assertIsDisplayed()
        hears { update("CCC.") }
        awaitTag(reciteWordTag(2))
        composeRule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    @Test fun the_next_word_can_be_looked_at_and_is_then_in_the_list() {
        start()
        hears { update("CC..") }
        assertTrue(exists(TAG_RECITE_TIP))
        val finish = composeRule.onNodeWithTag(TAG_RECITE_STOP).fetchSemanticsNode().boundsInRoot
        tap(reciteCoveredTag(3)) // any covered word: the next one is shown
        awaitTag(reciteWordTag(2))
        assertFalse("not said again once it is done", exists(TAG_RECITE_TIP))
        assertEquals("nothing moves", finish, composeRule.onNodeWithTag(TAG_RECITE_STOP).fetchSemanticsNode().boundsInRoot)
        assertFalse("only Finish, while reciting", exists(TAG_RECITE_CLOSE))
        assertTrue(exists(reciteCoveredTag(3)))
        assertTrue(mistakes.list.value.any { it.word == 2 && it.kind == Reason.PEEKED })
        // Back shows the marks first, then leaves.
        Espresso.pressBack()
        hears { done("CC..") }
        awaitTag(TAG_RECITE_AGAIN)
        awaitTag(TAG_REVIEW_POPUP)
        Espresso.pressBack()
        awaitTag(TAG_FULLSCREEN_NEXT)
    }

    /** A small card offers the list as a session ends, however it ends, but never an empty list. */
    @Test fun a_session_that_ends_with_mistakes_offers_to_review_them() {
        start()
        tap(TAG_RECITE)
        assertFalse("nothing to review", exists(TAG_REVIEW_POPUP))
        composeRule.runOnUiThread { mistakes.note(id(112, 2), 1, Reason.MISSED) }
        composeRule.waitForIdle()
        assertFalse("only as a session ends", exists(TAG_REVIEW_POPUP))
        start()
        assertFalse("not while reciting", exists(TAG_REVIEW_POPUP))
        tap(TAG_RECITE)
        awaitTag(TAG_REVIEW_POPUP)
        // It covers neither the microphone nor the panel, and a tap just as it comes is not an answer.
        fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        assertFalse(bounds(TAG_REVIEW_POPUP).overlaps(bounds(TAG_RECITE)))
        composeRule.onNodeWithTag(TAG_REVIEW_LATER).performClick()
        composeRule.waitForIdle()
        assertTrue(exists(TAG_REVIEW_POPUP))
        choose(TAG_REVIEW_LATER)
        assertFalse(exists(TAG_REVIEW_POPUP))
        // Left alone it goes by itself.
        start()
        tap(TAG_RECITE)
        awaitTag(TAG_REVIEW_POPUP)
        composeRule.waitUntil(20_000) { !exists(TAG_REVIEW_POPUP) }
        start()
        hears { update("CCCC") }
        tap(TAG_RECITE_STOP)
        hears { done("CC..") }
        awaitTag(TAG_REVIEW_POPUP)
        for (landscape in listOf(true, false)) {
            turn(landscape)
            awaitTag(TAG_REVIEW_POPUP)
            assertFalse(bounds(TAG_REVIEW_POPUP).overlaps(bounds(TAG_RECITE)))
            assertFalse(bounds(TAG_REVIEW_POPUP).overlaps(bounds(TAG_RECITE_AGAIN)))
        }
        choose(TAG_REVIEW_NOW)
        awaitTag(TAG_MISTAKES)
        turn(landscape = true)
        awaitTag(TAG_MISTAKES) // the list stays open, whichever way the phone is held
        turn(landscape = false)
        tap(TAG_MISTAKES_CLEAR)
        assertFalse(exists(TAG_REVIEW_POPUP))
        composeRule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }

    @Test fun the_list_of_mistakes_can_be_heard_done_and_cleared() {
        composeRule.runOnUiThread {
            mistakes.note(id(112, 2), 1, Reason.MISSED)
            mistakes.note(id(112, 1), 0, Reason.FORGOTTEN)
        }
        tapMenuItem(TAG_MISTAKES_MENU)
        awaitTag(TAG_MISTAKES)
        composeRule.onAllNodes(hasTestTag(TAG_MISTAKE_DONE))[0].performClick()
        composeRule.waitUntil(5_000) { mistakes.list.value.map { it.id } == listOf(id(112, 2)) }
        tap(TAG_MISTAKES_CLEAR)
        assertTrue(mistakes.list.value.isEmpty())
    }

    /** Never counted as mistakes, and no card for them; the menu still leads to them. */
    @Test fun words_to_check_are_listed_below_the_mistakes_or_alone() {
        val checks = MistakesStore.checksOf(InstrumentationRegistry.getInstrumentation().targetContext)
        start()
        hears { update("CC?C") }
        tap(TAG_RECITE_STOP)
        hears { done("CC?C") }
        awaitTag(TAG_RECITE_AGAIN)
        assertFalse(exists(TAG_REVIEW_POPUP))
        tap(TAG_RECITE_CLOSE)
        assertTrue(mistakes.list.value.isEmpty())
        tapMenuItem(TAG_MISTAKES_MENU)
        awaitTag(TAG_CHECKS)
        awaitTag(checkTag(id(112, 1), 2))
        assertEquals(1, composeRule.onAllNodes(hasText("Words to check")).fetchSemanticsNodes().size)
        tap(TAG_MISTAKE_RECITE)
        awaitTag(TAG_RECITE_STOP)
        assertEquals(2, engine.turn.from)
        tap(TAG_RECITE)
        composeRule.runOnUiThread { mistakes.note(id(112, 2), 1, Reason.MISSED) }
        tapMenuItem(TAG_MISTAKES_MENU)
        awaitTag(mistakeTag(id(112, 2), 1))
        awaitTag(TAG_CHECKS)
        tap(TAG_MISTAKES_CLEAR)
        assertEquals(1, checks.list.value.size)
        composeRule.onNodeWithTag(TAG_MISTAKE_DONE).performClick()
        composeRule.waitUntil(5_000) { checks.list.value.isEmpty() }
    }

    /** Not learned: read aloud, so nothing is covered, from a screen reader either. */
    @Test fun an_ayah_that_is_not_learned_stays_readable() {
        composeRule.runOnUiThread { LearnedAyahsStore.remove(id(112, 2)) }
        composeRule.runOnUiThread { PlayerStateHolder.moveTo(trackOf(112, 2)) }
        composeRule.waitUntil(5_000) { ayahOnScreen() == 112 to 2 }
        start()
        assertTrue((0..1).none { exists(reciteCoveredTag(it)) })
        val text = PlayerStateHolder.uiState.value.ayahWords.first().text
        composeRule.onNodeWithTag(reciteWordTag(0)).assertIsDisplayed()
        assertTrue("a screen reader finds the word", composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty())
        composeRule.onNodeWithTag(TAG_RECITE_STATUS).assertTextContains("Read this ayah aloud", substring = true)
        assertFalse(exists(TAG_RECITE_TIP))
        composeRule.onNodeWithTag(reciteWordTag(1)).performClick()
        composeRule.waitForIdle()
        assertTrue(mistakes.list.value.isEmpty())
        hears { update("CM", Act("mistake", 1)) }
        assertEquals("112:2:1", clips.played.last())
    }

    @Test fun settings_can_hide_the_button() {
        awaitTag(TAG_RECITE)
        composeRule.runOnUiThread { PlayerSettings.recite = false }
        composeRule.waitForIdle()
        assertFalse(exists(TAG_RECITE))
    }

    @Test fun a_word_can_be_chosen_without_touch() {
        start()
        tap(TAG_RECITE_STOP)
        hears { done("CC?C") }
        val node = composeRule.onNodeWithTag(reciteWordTag(0)).fetchSemanticsNode()
        assertTrue(SemanticsActions.OnClick in node.config)
        tap(TAG_RECITE_CLOSE)
        awaitTag(TAG_FULLSCREEN_NEXT)
    }

    @Test fun the_options_show_on_the_ayah_while_choosing_and_back_leaves_only_them() {
        tap(TAG_RECITE)
        awaitTag(reciteCoveredTag(0))
        tap(TAG_RECITE_OPTIONS)
        assertFalse(exists(TAG_RECITE_STOP))
        assertFalse(exists(reciteOptionTag(ReciteUntil.STOP)))
        tapInPanel(reciteOptionTag(ReciteWords.DIMMED))
        awaitTag(reciteWordTag(0))
        assertFalse(exists(reciteCoveredTag(0)))
        tapInPanel(reciteOptionTag(ReciteRepeat.AYAH))
        composeRule.onNodeWithTag(reciteOptionTag(ReciteUntil.STOP)).assertIsSelected()
        tapInPanel(reciteOptionTag(ReciteUntil.CLEAN))
        composeRule.runOnUiThread { mic.say() }
        assertEquals(0, engine.turn.samples)
        Espresso.pressBack()
        awaitTag(TAG_RECITE_STOP)
        assertEquals(ReciteOptions(ReciteWords.DIMMED, ReciteRepeat.AYAH, ReciteUntil.CLEAN), PlayerSettings.reciteOptions)
        composeRule.runOnUiThread { mic.say() }
        assertTrue(engine.turn.samples > 0)
    }

    @Test fun after_three_tries_with_a_mistake_there_is_a_button_to_go_on() {
        PlayerSettings.reciteOptions = ReciteOptions(repeat = ReciteRepeat.AYAH, until = ReciteUntil.CLEAN)
        tap(TAG_RECITE)
        awaitTag(reciteCoveredTag(0))
        repeat(3) {
            assertFalse(exists(TAG_RECITE_ONWARD))
            composeRule.runOnUiThread { engine.update("CCMC", Act("mistake", 2)) }
            composeRule.runOnUiThread { clips.end() }
            composeRule.runOnUiThread { engine.update("--CC", Act("next")) }
            composeRule.waitForIdle()
            assertEquals(1, PlayerStateHolder.uiState.value.currentTrack?.ayah)
        }
        choose(TAG_RECITE_ONWARD)
        assertEquals(2, PlayerStateHolder.uiState.value.currentTrack?.ayah)
        awaitTag(reciteCoveredTag(1))
        assertFalse(exists(TAG_RECITE_ONWARD))
    }
}
