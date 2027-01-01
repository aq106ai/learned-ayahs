package com.quran.learnedplayer.recite

import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.LearnedAyahsStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The conversation, with an engine that hears what it is told. Mirrors web-app/tests/e2e/recite.test.js. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ReciteControllerTest {
    @get:Rule val folder = TemporaryFolder()

    private val scope = TestScope(StandardTestDispatcher())
    private val engines = mutableListOf<FakeEngine>()
    private val engine get() = engines.last()
    private var prepareEngine: FakeEngine.() -> Unit = {}
    private val mic = FakeMicrophone()
    private val clips = FakeClips()
    private var modelHere = true
    private var online = true
    private var supported = true
    private var download: suspend ((Long, Long) -> Unit) -> Unit = { modelHere = true }
    private lateinit var mistakes: MistakesStore
    private lateinit var checks: MistakesStore
    private lateinit var recite: ReciteController
    private var tipsSeen = 0
    private var options = ReciteOptions()
    private var learned: (Int) -> Boolean = { true }

    /** Three ayahs of four words each. */
    private val queue = (1..3).map { trackOf(83, it) }
    private var tracks = queue
    private val player = object : RecitePlayer {
        var at: AyahTrack = queue[0]
        var pauses = 0
        override var isPlaying = false
        override val following get() = tracks.getOrNull(tracks.indexOf(at) + 1)
        override fun around(track: AyahTrack) = Around(tracks.filter { it.surah == track.surah }, following, tracks.firstOrNull { it.globalId > track.globalId && it.surah != track.surah })
        override fun words(surah: Int, ayah: Int) = List(4) { "w$ayah.$it" }
        override fun moveTo(track: AyahTrack) {
            recite.playerChanged(at.globalId, isPlaying) // an opening clip cut short is told before the ayah changes
            at = track
            recite.playerChanged(track.globalId, isPlaying) // as PlayerStateHolder tells it
        }
        override fun pause() { pauses++; isPlaying = false }
    }

    private val ui get() = recite.ui.value!!
    private val phase get() = recite.ui.value?.phase
    private fun marks() = ui.marks!!.joinToString("") { when (it?.result) { WordResult.CORRECT -> "C"; WordResult.MISTAKE -> "M"; WordResult.NOT_SURE -> "?"; WordResult.NOT_REACHED -> "."; null -> "-" } }

    @Before fun setUp() {
        mistakes = MistakesStore(folder.root.resolve("mistakes.json"))
        checks = MistakesStore(folder.root.resolve("checks.json"))
        recite = ReciteController(
            ReciteParts(
                player, mistakes, checks, clips, mic,
                newEngine = { FakeEngine().also { engines += it; it.prepareEngine() } },
                supported = { supported }, online = { online }, modelIsHere = { modelHere }, download = { download(it) },
                tipsSeen = ::tipsSeen, isLearned = { learned(it) }, options = ::options,
            ),
            scope,
        )
    }

    @After fun tearDown() = recite.leave()

    private fun listening(ayah: Int = 1) {
        player.at = queue[ayah - 1]
        recite.start(player.at)
        assertEquals(RecitePhase.LISTENING, phase)
    }

    private fun mistake(i: Int) = Act("mistake", i)
    private fun paused(i: Int) = Act("paused", i)
    private val next = Act("next")

    // -- first use ------------------------------------------------------------------------------

    @Test fun nothing_is_fetched_opened_or_asked_for_until_it_is_pressed() {
        assertNull(phase)
        assertTrue(engines.isEmpty())
        assertEquals(0, mic.opened)
        assertTrue(recite.permissionAsks.tryReceive().isFailure)
    }

    @Test fun asks_before_the_download_then_for_the_microphone_only_to_recite() {
        modelHere = false
        mic.allowed = false
        val finish = CompletableDeferred<Unit>()
        download = { it(1, 100); finish.await(); modelHere = true }
        recite.start(queue[0])
        assertEquals(RecitePhase.CONSENT, phase)
        assertTrue(ui.covered.isEmpty())
        recite.agree()
        scope.runCurrent()
        assertEquals(RecitePhase.LOADING, phase)
        assertEquals(DownloadProgress(1, 100), recite.progress.value)
        assertTrue(recite.permissionAsks.tryReceive().isFailure)
        finish.complete(Unit)
        scope.runCurrent()
        assertEquals(RecitePhase.READY, phase)
        assertEquals(0, mic.opened)
        recite.beginNow()
        assertTrue(recite.permissionAsks.tryReceive().isSuccess)
        mic.allowed = true
        recite.permissionAnswered(granted = true, forever = false)
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(1, mic.openNow)
    }

    @Test fun the_ayah_that_was_tapped_is_recited_though_the_player_went_on() {
        player.at = queue[1]
        player.isPlaying = true
        recite.startAt(queue[0], player.at.globalId)
        assertEquals(queue[0], player.at)
        assertFalse(player.isPlaying)
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(List(4) { "w1.$it" }, ui.words)
    }

    @Test fun saying_no_to_the_download_closes_it() {
        modelHere = false
        recite.start(queue[0])
        recite.close()
        assertNull(recite.ui.value)
        assertTrue(engines.isEmpty())
    }

    @Test fun a_download_can_be_cancelled_and_a_failed_one_retried() {
        modelHere = false
        var cancelled = false
        download = { try { awaitCancellation() } finally { cancelled = true } }
        recite.start(queue[0])
        recite.agree()
        scope.runCurrent()
        recite.close()
        scope.runCurrent()
        assertTrue(cancelled)
        assertNull(recite.ui.value)

        download = { throw ReciteFailure("network") }
        recite.start(queue[0])
        recite.agree()
        scope.runCurrent()
        assertEquals("network", ui.problem)
        assertTrue(ui.canRetry)
        download = { modelHere = true }
        recite.beginNow()
        assertEquals(RecitePhase.CONSENT, phase)
        recite.agree()
        scope.runCurrent()
        assertEquals(RecitePhase.READY, phase)
    }

    @Test fun says_so_when_offline_before_the_model_is_here() {
        modelHere = false
        online = false
        recite.start(queue[0])
        assertEquals("offline", ui.problem)
    }

    @Test fun permission_denied_and_denied_for_good() {
        mic.allowed = false
        recite.start(queue[0])
        recite.permissionAnswered(granted = false, forever = false)
        assertEquals("denied", ui.problem)
        recite.beginNow()
        recite.permissionAnswered(granted = false, forever = true)
        assertEquals("blocked", ui.problem)
        mic.allowed = true // allowed in the system's settings
        recite.beginNow()
        assertEquals(RecitePhase.LISTENING, phase)
    }

    @Test fun a_webview_too_old_is_said_plainly_with_nothing_to_retry() {
        supported = false
        recite.start(queue[0])
        assertEquals("unsupported", ui.problem)
        assertFalse(ui.canRetry)
        assertTrue("Android System WebView" in ui.status)
    }

    @Test fun a_busy_microphone_and_an_engine_that_cannot_start_can_be_tried_again() {
        mic.failWith = "busy"
        recite.start(queue[0])
        assertEquals("busy", ui.problem)
        mic.failWith = null
        recite.leave()
        prepareEngine = { failWith = "engine" }
        recite.start(queue[0])
        assertEquals("engine", ui.problem)
        assertTrue(engine.closed)
        prepareEngine = {}
        recite.beginNow()
        assertEquals(RecitePhase.LISTENING, phase)
    }

    @Test fun not_offered_where_the_engine_divides_the_ayah_differently() {
        for ((s, a) in listOf(2 to 181, 8 to 6, 13 to 37, 37 to 130)) {
            recite.start(trackOf(s, a))
            assertNull(recite.ui.value)
        }
    }

    // -- covering and marking -------------------------------------------------------------------

    @Test fun covers_every_word_and_uncovers_only_what_the_judge_confirms() {
        player.isPlaying = true
        listening()
        assertEquals("starting pauses playback", 1, player.pauses.coerceAtMost(1))
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
        // The tracker's position is a hint, never a word uncovered.
        engine.turn.on.onUpdate(engine.heard("C?..", confirmed = listOf(0)).copy(hint = 2))
        assertEquals(setOf(1, 2, 3), ui.covered)
        assertEquals(2, ui.hint)
        assertNull("no marks while reciting", ui.marks)
    }

    @Test fun a_doubtful_word_is_never_shown_as_correct() {
        listening()
        engine.update("CC?.")
        recite.stop()
        engine.done("CC?.")
        assertEquals("CC?.", marks())
        assertEquals("No mistakes were found, but some words were not clear.", ui.status)
        assertTrue(mistakes.list.value.isEmpty())
    }

    @Test fun stopping_early_is_not_a_mistake() {
        listening()
        engine.update("CC..")
        recite.stop()
        assertEquals(RecitePhase.CHECKING, phase)
        assertTrue(engine.turn.stopped)
        assertEquals(0, mic.openNow)
        engine.done("CC..")
        assertEquals("No mistakes were found in what you recited. You stopped before the end.", ui.status)
        assertTrue(mistakes.list.value.isEmpty())
    }

    @Test fun it_never_touches_the_learned_list() {
        val marked = LearnedAyahsStore.learnedIds.value
        listening()
        engine.update("CCCC", next)
        engine.update("CCMC", mistake(2))
        clips.end()
        recite.stop()
        engine.done("--C.")
        assertEquals(marked, LearnedAyahsStore.learnedIds.value)
    }

    // -- going on -------------------------------------------------------------------------------

    @Test fun goes_on_in_the_same_session_with_the_microphone_open_until_the_end_of_the_list() {
        listening()
        engine.update("CCCC", next, endFrame = 77)
        assertEquals(2, engine.turn.ayah)
        assertEquals("from where the judge says the ayah ended", 77, engine.turn.after)
        assertTrue(engine.turn.underWay)
        assertFalse("the turn before is not dropped, or words said meanwhile are lost", engine.turns[0].dropped)
        assertEquals(1, mic.opened)
        assertEquals(1, mic.openNow)
        assertEquals(queue[1], player.at)
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
        assertEquals("Ayah 1: Every word was heard as expected.", ui.note)
        engine.update("CCCC", next, endFrame = 150)
        engine.update("CCCC", next, endFrame = 220)
        assertEquals("the last ayah of the list ends in its marks", RecitePhase.CHECKING, phase)
        engine.done("CCCC")
        assertEquals("CCCC", marks())
        assertEquals(1, engines.size)
        assertEquals(3, ui.track.ayah)
    }

    @Test fun goes_on_past_a_word_that_was_not_clear_and_says_so() {
        listening()
        engine.update("CC?C", next)
        assertEquals(2, ui.track.ayah)
        assertEquals("Ayah 1: No mistakes were found, but some words were not clear.", ui.note)
    }

    @Test fun does_not_go_on_into_an_ayah_it_cannot_judge() {
        tracks = listOf(trackOf(2, 180), trackOf(2, 181))
        player.at = tracks[0]
        recite.start(player.at)
        engine.update("CCCC", next)
        assertEquals(RecitePhase.CHECKING, phase)
    }

    @Test fun stopping_just_after_an_ayah_shows_the_marks_of_that_ayah() {
        listening()
        engine.update("CCCC", next)
        recite.stop()
        engine.done("....", heardAny = false)
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals(1, ui.track.ayah)
        assertEquals(queue[0], player.at)
        assertEquals("CCCC", marks())
    }

    // -- putting a word right -------------------------------------------------------------------

    @Test fun plays_a_wrong_word_then_listens_afresh_from_it() {
        listening()
        mic.say(200)
        engine.update("CMCC", mistake(1))
        assertEquals(RecitePhase.CORRECTING, phase)
        assertEquals(listOf("83:1:1"), clips.played)
        assertTrue(engine.turns[0].dropped)
        assertEquals("the word is shown, and only what follows is covered", setOf(2, 3), ui.covered)
        assertEquals(1, ui.fixing)
        assertEquals(WordResult.MISTAKE, ui.card?.result)
        assertEquals("deaf, not closed", 1, mic.openNow)
        clips.end()
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(1, engine.turn.from)
        assertNull("a session of its own after a word is played", engine.turn.after)
        assertTrue(engine.turn.underWay)
        assertEquals(listOf(Mistake(queue[0].globalId, 1, Reason.DIFFERENT)), mistakes.list.value)
        engine.update("-CCC", next)
        assertEquals("Ayah 1: Mistakes were found and corrected.", ui.note)
    }

    @Test fun mistakes_already_heard_are_kept_however_it_ends() {
        val ways = mapOf<String, () -> Unit>(
            "another ayah" to { recite.playerChanged(queue[2].globalId, false) },
            "something played" to { recite.playerChanged(player.at.globalId, true) },
            "the player left" to { recite.leave() },
            "the engine failed" to { engine.turn.on.onError() },
        )
        for ((way, end) in ways) {
            mistakes.clear()
            listening()
            mic.say(200)
            engine.update("CMC?") // not clear: no mistake
            end()
            assertEquals(way, listOf(Mistake(queue[0].globalId, 1, Reason.DIFFERENT)), mistakes.list.value)
            recite.close()
            assertEquals("$way, then closed", 1, mistakes.list.value.single().times)
        }
        // While a word is played, with another mistake beyond it.
        mistakes.clear()
        listening()
        engine.update("MCMC", mistake(0))
        recite.playerChanged(queue[2].globalId, false)
        assertEquals(setOf(0, 2), mistakes.list.value.map { it.word }.toSet())
        assertTrue(mistakes.list.value.all { it.times == 1 })
        // The last thing heard may have been cut short.
        mistakes.clear()
        listening()
        engine.update("CM..")
        recite.close()
        assertTrue(mistakes.list.value.isEmpty())
    }

    @Test fun a_last_word_that_had_to_be_given_is_noted_when_the_student_recites_on() {
        listening()
        engine.update("CCC.", paused(3))
        clips.end()
        engine.update("---C", next, confirmed = emptyList()) // straight on into the next ayah
        assertEquals(2, ui.track.ayah)
        assertEquals(listOf(Mistake(queue[0].globalId, 3, Reason.FORGOTTEN)), mistakes.list.value)
        recite.close()
        // The same at Finish; and not if it was not said, or not clearly.
        for ((last, noted) in listOf("---C" to 1, "---?" to 0, "...." to 0)) {
            mistakes.clear()
            listening()
            engine.update("CCC.", paused(3))
            clips.end()
            recite.stop()
            engine.done(last)
            assertEquals(last, noted, mistakes.list.value.size)
            recite.close()
        }
    }

    @Test fun the_judge_alone_decides_so_a_quick_self_correction_is_left_alone() {
        listening()
        engine.update("CM..", now = null)
        assertEquals(RecitePhase.LISTENING, phase)
        engine.update("CC..", now = null)
        assertTrue(clips.played.isEmpty())
        assertTrue(mistakes.list.value.isEmpty())
    }

    @Test fun a_word_that_stays_wrong_is_played_twice_then_the_marks_are_shown() {
        listening()
        engine.update("CMCC", mistake(1))
        clips.end()
        engine.update("-MCC", mistake(1))
        clips.end()
        engine.update("-MCC", mistake(1))
        assertEquals(2, clips.played.size)
        assertEquals(RecitePhase.CHECKING, phase)
        engine.done("-MCC")
        assertEquals("CMCC", marks())
        assertEquals(1, ui.selected)
        assertEquals("counted once for the attempt", 1, mistakes.list.value.single().times)
        assertEquals("Some words may need another look.", ui.status)
    }

    @Test fun an_earlier_mistake_stays_marked_when_the_student_stops_before_reaching_it_again() {
        listening()
        engine.update("CCMC", mistake(2))
        clips.end()
        engine.update("C...") // went back to the beginning
        recite.stop()
        engine.done("C...")
        assertEquals("CCM.", marks().take(3) + ".")
        assertEquals("Some words may need another look.", ui.status)
    }

    @Test fun a_mistake_further_on_is_kept_when_an_earlier_word_is_put_right() {
        listening()
        engine.update("MCMC", mistake(0))
        clips.end()
        engine.update("C...")
        recite.stop()
        engine.done("C...")
        assertEquals("CCMC".substring(0, 1) + "." + "M" + ".", marks())
        assertEquals("every mistake shown is in the list", setOf(0, 2), mistakes.list.value.map { it.word }.toSet())
    }

    @Test fun corrected_is_never_said_while_a_word_is_in_doubt() {
        listening()
        engine.update("CMCC", mistake(1))
        clips.end()
        engine.update("-?CC", next)
        assertEquals("Ayah 1: Some words may need another look.", ui.note)
    }

    @Test fun stopping_while_a_word_is_played_shows_the_marks_so_far_and_lets_go() {
        listening()
        engine.update("CMCC", mistake(1))
        recite.stop()
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals("CMCC", marks())
        assertFalse(clips.playing)
        assertEquals(0, mic.openNow)
    }

    // -- stuck ----------------------------------------------------------------------------------

    @Test fun stuck_the_next_word_is_played_and_noted_only_once_they_go_on() {
        listening()
        engine.update("CC..", paused(2))
        assertEquals(listOf("83:1:2"), clips.played)
        assertTrue(ui.reminder)
        assertNull("a word given is no mistake", ui.card)
        clips.end()
        assertTrue(mistakes.list.value.isEmpty())
        engine.update("--C.")
        assertEquals(listOf(Mistake(queue[0].globalId, 2, Reason.FORGOTTEN)), mistakes.list.value)
        engine.update("--CC", next)
        assertEquals("Ayah 1: No mistakes were found. You were reminded of a word.", ui.note)
    }

    @Test fun a_look_at_the_next_word_shows_it_notes_it_and_keeps_listening() {
        listening()
        engine.update("CC..")
        recite.peek()
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(setOf(3), ui.covered)
        assertEquals(setOf(2), ui.peeked)
        assertEquals(2, ui.focus)
        assertEquals(1, engine.turns.size)
        assertTrue(clips.played.isEmpty())
        assertEquals(listOf(Mistake(queue[0].globalId, 2, Reason.PEEKED)), mistakes.list.value)
        engine.update("CC..", paused(2))
        assertTrue("time to go on before it is also played", clips.played.isEmpty())
        mic.say(ReciteController.AFTER_PEEK_MS)
        engine.update("CC..", paused(2))
        assertEquals(listOf("83:1:2"), clips.played)
        clips.end()
        engine.update("--CC", next)
        assertEquals("Ayah 1: No mistakes were found. You were reminded of a word.", ui.note)
        assertEquals("counted once", 1, mistakes.list.value.single().times)
    }

    @Test fun looking_again_shows_one_more_word_and_never_past_the_end() {
        listening()
        repeat(6) {
            recite.peek()
            mic.say(ReciteController.DOUBLE_TAP_MS)
        }
        assertTrue(ui.covered.isEmpty())
        assertEquals(4, mistakes.list.value.size)
        recite.stop()
        recite.peek()
        assertEquals(RecitePhase.CHECKING, phase)
    }

    @Test fun a_double_tap_shows_one_word_and_a_tap_waits_while_a_word_is_played() {
        listening()
        recite.peek()
        mic.say(300)
        recite.peek()
        assertEquals(setOf(0), ui.peeked)
        mic.say(400)
        recite.peek()
        assertEquals(setOf(0, 1), ui.peeked)
        engine.update("CCM.", mistake(2))
        assertEquals(RecitePhase.CORRECTING, phase)
        assertFalse(ui.canPeek)
        recite.peek()
        assertEquals(setOf(3), ui.covered)
        clips.end()
        recite.peek()
        assertTrue(ui.covered.isEmpty())
    }

    @Test fun how_to_see_the_next_word_is_said_three_times_or_until_it_is_done() {
        listening()
        assertEquals(Tip.SHOWN, ui.tip)
        recite.close()
        listening()
        assertEquals("the same visit counts once", 1, tipsSeen)
        recite.leave()
        repeat(2) { listening(); assertEquals(Tip.SHOWN, ui.tip); recite.leave() }
        listening()
        assertEquals(Tip.NONE, ui.tip)
        recite.leave()

        tipsSeen = 0
        listening()
        recite.peek()
        assertEquals("its room is kept", Tip.DONE, ui.tip)
        recite.close()
        listening()
        assertEquals(Tip.NONE, ui.tip)
        recite.leave()
        listening()
        assertEquals(Tip.NONE, ui.tip)
    }

    @Test fun going_back_while_reciting_shows_the_marks_first() {
        listening()
        engine.update("CCM.") // wrong, and not yet acted on
        recite.back()
        assertEquals(RecitePhase.CHECKING, phase)
        engine.done("CCM.")
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals(listOf(2), mistakes.list.value.map { it.word })
        recite.back()
        assertNull(phase)

        mistakes.clear()
        listening()
        engine.update("CMCC")
        recite.back()
        recite.back() // before the marks have come
        assertNull(phase)
        assertEquals("kept all the same", listOf(1), mistakes.list.value.map { it.word })

        listening()
        engine.update("CCM.", mistake(2))
        recite.back()
        assertEquals("while a word is played too", RecitePhase.RESULTS, phase)
        recite.close()

        listening()
        engine.update("CCCC", next)
        recite.back()
        engine.done("....", heardAny = false)
        assertEquals("just after an ayah, the marks of that ayah", "CCCC", marks())
        recite.close()

        listening()
        recite.peek()
        recite.back()
        assertNull("nothing recited: out at once", phase)
        assertEquals(0, mic.openNow)
    }

    @Test fun a_look_after_going_back_to_the_beginning_shows_the_next_covered_word() {
        listening()
        engine.update("CCM.", Act("mistake", 2))
        clips.end()
        engine.update("C...", confirmed = listOf(0))
        recite.peek()
        assertEquals("1 was never covered, and 2 is the marked word", emptySet<Int>(), ui.covered)
        assertEquals(listOf(3, 2), mistakes.list.value.map { it.word })
    }

    @Test fun a_word_said_but_not_clear_is_not_the_next_word() {
        listening()
        engine.update("C?..")
        recite.peek()
        assertEquals(setOf(3), ui.covered)
        assertEquals(setOf(1), ui.unsure)
        assertEquals("and is not noted", listOf(2), mistakes.list.value.map { it.word })
    }

    @Test fun someone_who_has_just_looked_is_given_time() {
        listening()
        recite.peek()
        engine.update("....", Act("nothing"))
        assertEquals(RecitePhase.LISTENING, phase)
        engine.update("M...", Act("mistake", 0))
        assertTrue(clips.played.isEmpty())
        mic.say(ReciteController.AFTER_PEEK_MS)
        engine.update("M...", Act("mistake", 0))
        assertEquals(1, clips.played.size)
        val noted = mistakes.list.value.single()
        assertEquals("what was wrong takes the place of the look", Reason.DIFFERENT, noted.kind)
        assertEquals("and still counts once", 1, noted.times)
    }

    @Test fun a_look_waits_for_an_engine_that_is_behind() {
        listening()
        mic.say(6000)
        engine.update("C...", clockMs = 500.0)
        recite.peek()
        assertTrue(mistakes.list.value.isEmpty())
        engine.update("CC..", clockMs = 5900.0)
        assertEquals(listOf(2), mistakes.list.value.map { it.word })
    }

    @Test fun a_word_that_was_not_clear_still_looks_so_after_a_later_one_is_played() {
        listening()
        engine.update("?CCM", Act("mistake", 3))
        clips.end()
        assertEquals(setOf(0), ui.unsure)
    }

    @Test fun a_word_that_was_not_clear_does_not_hold_the_page_back() {
        listening()
        engine.update("?CC.", confirmed = listOf(1))
        assertEquals("one word on is too soon to show it", setOf(0, 2, 3), ui.covered)
        assertEquals(2, ui.focus)
        engine.update("?CCC", confirmed = listOf(1, 2))
        assertEquals(3, ui.focus)
        assertEquals(setOf(3), ui.covered)
        assertEquals("shown, but not as correct", setOf(0), ui.unsure)
    }

    @Test fun someone_who_simply_stopped_forgot_nothing() {
        listening()
        engine.update("CC..", paused(2))
        clips.end()
        engine.update("--..", paused(2))
        clips.end()
        engine.update("--..", paused(2))
        assertEquals("twice at most", 2, clips.played.size)
        assertEquals(RecitePhase.CHECKING, phase)
        engine.done("--..", heardAny = false)
        assertEquals("CC..", marks())
        assertTrue(mistakes.list.value.isEmpty())
    }

    @Test fun stuck_at_the_start_of_an_ayah_reached_by_reciting_then_gone() {
        listening()
        engine.update("CCCC", next)
        engine.update("....", paused(0))
        assertEquals(listOf("83:2:0"), clips.played)
        clips.end()
        engine.update("....", paused(0))
        clips.end()
        engine.update("....", paused(0))
        assertEquals("idle", ui.problem)
        assertEquals(0, mic.openNow)
        assertTrue(mistakes.list.value.isEmpty())
        assertNotNull("how the ayah before went is still said", ui.note)
    }

    @Test fun nothing_heard_is_said_plainly_and_not_marked() {
        listening()
        engine.update("....", Act("nothing"))
        engine.done("....", heardAny = false)
        assertEquals("nothing", ui.problem)
        assertNull(ui.marks)
    }

    @Test fun hearing_only_something_else_is_not_called_a_microphone_fault() {
        listening()
        recite.stop()
        engine.done("....", heardAny = true)
        assertEquals("other", ui.problem)
    }

    // -- the results ----------------------------------------------------------------------------

    @Test fun reciting_from_a_word_keeps_the_earlier_marks_and_does_not_note_them_again() {
        listening()
        engine.update("MCMC", mistake(0))
        recite.stop()
        assertEquals(setOf(0, 2), mistakes.list.value.map { it.word }.toSet())
        recite.reviewed(mistakes.list.value.first { it.word == 0 }) // Done
        recite.select(2)
        recite.reciteFromSelected()
        assertEquals(2, engine.turn.from)
        assertEquals(setOf(2, 3), ui.covered)
        recite.stop()
        engine.done("--C.")
        assertEquals("MCC", marks().take(3))
        assertEquals("the word marked Done stays done", listOf(2), mistakes.list.value.map { it.word })
    }

    @Test fun a_word_marked_done_comes_back_only_if_it_is_wrong_again() {
        listening()
        engine.update("CMMC", mistake(1))
        recite.stop()
        recite.clearMistakes() // Done, both
        recite.select(1)
        recite.reciteFromSelected()
        recite.stop()
        engine.done("-...", heardAny = false)
        assertEquals("CMMC", marks())
        assertTrue(mistakes.list.value.isEmpty())
        recite.reciteFromSelected()
        engine.update("-M..", mistake(1))
        recite.stop()
        assertEquals(listOf(1), mistakes.list.value.map { it.word })
    }

    @Test fun a_later_mistake_not_reached_again_is_not_counted_again() {
        listening()
        engine.update("CMMC", mistake(1))
        recite.stop()
        recite.select(1)
        recite.reciteFromSelected()
        recite.stop()
        engine.done("-C..")
        assertEquals("CCM", marks().take(3))
        assertEquals(1, mistakes.list.value.first { it.word == 2 }.times)
    }

    @Test fun playing_from_a_headset_closes_the_results_though_nothing_played_before() {
        listening()
        recite.stop()
        engine.done("CCCC")
        assertEquals(RecitePhase.RESULTS, phase)
        recite.playerChanged(player.at.globalId, true)
        assertNull(recite.ui.value)
    }

    @Test fun a_clip_from_the_list_stops_the_ayah_that_is_playing() {
        listening()
        mic.say(500)
        engine.update("MCCC", mistake(0))
        recite.stop()
        recite.close()
        val listed = mistakes.list.value.single()
        val voice = recite.voiceOf(listed)!!
        player.isPlaying = true
        recite.hear(listed, queue[0].surah, queue[0].ayah)
        assertFalse(player.isPlaying)
        player.isPlaying = true
        recite.hearVoice(voice)
        assertFalse(player.isPlaying)
    }

    @Test fun each_attempt_counts_a_mistake_once() {
        listening()
        engine.update("CMCC", mistake(1))
        recite.stop()
        recite.tryAgain()
        engine.update("CMCC", mistake(1))
        recite.stop()
        assertEquals(2, mistakes.list.value.single().times)
    }

    @Test fun next_ayah_goes_on_and_at_the_end_says_so() {
        listening()
        recite.stop()
        engine.done("CCCC")
        recite.nextAyah()
        assertEquals(2, ui.track.ayah)
        assertEquals(RecitePhase.LISTENING, phase)
        assertNull("chosen, not reached by reciting", engine.turn.after)
        recite.close()
        listening(3)
        recite.stop()
        engine.done("CCCC")
        recite.nextAyah()
        assertEquals("This is the last ayah here.", recite.notices.tryReceive().getOrNull())
        assertEquals(RecitePhase.RESULTS, phase)
    }

    @Test fun hear_yourself_is_there_for_a_mistake_and_gone_with_the_player() {
        listening()
        mic.say(500)
        engine.update("MCCC", mistake(0))
        recite.stop()
        assertNotNull(ui.card?.own)
        recite.hearYourself()
        assertEquals("own", clips.played.last())
        val listed = mistakes.list.value.single()
        assertNotNull(recite.voiceOf(listed))
        recite.leave()
        assertNull(recite.voiceOf(listed))
        assertEquals("nothing but the list was written", listOf("mistakes.json"), folder.root.list()!!.toList())
    }

    @Test fun words_that_were_not_clear_never_push_out_the_voice_of_a_mistake() {
        listening()
        mic.say(500)
        engine.update("CMCC", mistake(1))
        recite.stop()
        recite.close()
        for (ayah in 2..25) {
            recite.recite(trackOf(83, ayah), 0)
            mic.say(500)
            recite.stop()
            engine.done("??C?", reason = Reason.PARTLY)
            recite.close()
        }
        assertTrue("more than are kept", checks.list.value.size > 60)
        assertEquals("only so many are kept", 39, checks.list.value.count { recite.voiceOf(it) != null })
        assertNotNull(recite.voiceOf(mistakes.list.value.single()))
    }

    // -- words to check ---------------------------------------------------------------------------

    private fun MistakesStore.words() = list.value.map { it.word to it.kind }

    @Test fun a_word_that_was_not_clear_interrupts_nothing_and_is_listed_apart_from_the_mistakes() {
        listening()
        mic.say(400)
        engine.update("CC?C", next)
        assertEquals(queue[1], ui.track)
        assertTrue(clips.played.isEmpty() && mistakes.list.value.isEmpty())
        assertEquals(listOf(2 to Reason.UNCLEAR), checks.words())
        assertNotNull(recite.voiceOf(checks.list.value.single()))
        assertEquals("Words to check (1)", ReciteTexts.review(0, 1))
        assertEquals("Mistakes to review (2)", ReciteTexts.review(2, 1))

        // Recited from that word alone: the words before it were not asked for, and are in no doubt.
        recite.recite(queue[0], 2)
        assertEquals(2, engine.turn.from)
        assertEquals(setOf(2, 3), ui.covered)
        recite.stop()
        engine.done("--CC")
        assertEquals("--CC", marks())
        assertEquals("Every word was heard as expected.", ui.status)
        assertEquals("it stays until Done", 1, checks.list.value.size)
        val word = checks.list.value.single()
        recite.checked(word)
        assertTrue(checks.list.value.isEmpty())
        assertNull(recite.voiceOf(word))
    }

    @Test fun nothing_heard_from_the_chosen_word_can_be_tried_again_from_it() {
        recite.recite(queue[0], 2)
        recite.stop()
        engine.done("--..", heardAny = false)
        assertEquals(RecitePhase.MESSAGE, phase)
        recite.beginNow()
        assertEquals(2, engine.turn.from)
        recite.stop()
        engine.done("--CC")
        assertEquals("Every word was heard as expected.", ui.status)
    }

    @Test fun a_word_is_in_one_list_only_and_the_mistakes_win() {
        listening()
        mic.say(400)
        recite.stop()
        engine.done("CM?C")
        assertEquals(listOf(1 to Reason.DIFFERENT), mistakes.words())
        assertEquals(listOf(2 to Reason.UNCLEAR), checks.words())
        recite.clearMistakes()
        assertEquals(1, checks.list.value.size)
        assertNotNull("clearing one leaves the other's voice", recite.voiceOf(checks.list.value.single()))
        fun attempt(heard: String) {
            recite.tryAgain()
            mic.say(400)
            recite.stop()
            engine.done(heard)
        }
        attempt("CC?C")
        assertEquals(2, checks.list.value.single().times)
        attempt("CCMC")
        assertEquals(listOf(2 to Reason.DIFFERENT), mistakes.words())
        assertTrue(checks.list.value.isEmpty())
        attempt("CC?C")
        assertEquals(1, mistakes.list.value.size)
        assertTrue(checks.list.value.isEmpty())
    }

    @Test fun what_a_word_to_check_is_and_is_not() {
        fun listedFor(heard: String, reason: String): Boolean {
            checks.clear()
            listening()
            recite.stop()
            engine.done(heard, reason = reason)
            recite.close()
            return checks.list.value.isNotEmpty()
        }
        for (reason in listOf(Reason.PARTLY, Reason.UNCLEAR, Reason.MISSED)) assertTrue(reason, listedFor("C?CC", reason))
        assertFalse("said as listening began", listedFor("?CCC", Reason.OPENING))
        assertFalse("cut short by stopping", listedFor("CC?.", Reason.LAST))
        assertTrue("the end of the ayah", listedFor("CCC?", Reason.LAST))
        assertFalse("hardly in doubt", listedFor("CCC?", Reason.ENDING))
        assertTrue(mistakes.list.value.isEmpty())
        // Put right in the same attempt, it is not listed; left standing, however it ends, it is.
        checks.clear()
        listening()
        engine.update("C?MC", mistake(2))
        clips.end()
        assertTrue("not before it is over", checks.list.value.isEmpty())
        recite.close()
        assertEquals(listOf(1 to Reason.UNCLEAR), checks.words())
        checks.clear()
        listening()
        engine.update("C?..")
        recite.close()
        assertTrue("the last word heard may have been cut short", checks.list.value.isEmpty())
    }

    @Test fun a_word_marked_done_is_not_listed_again_by_reciting_from_a_later_one() {
        listening()
        recite.stop()
        engine.done("C?CM")
        recite.clearChecks()
        recite.select(3)
        recite.reciteFromSelected()
        recite.stop()
        engine.done("---C")
        assertEquals("C?CC", marks())
        assertTrue(checks.list.value.isEmpty())
    }


    // -- an ayah that is not learned --------------------------------------------------------------

    @Test fun an_ayah_that_is_not_learned_is_read_not_covered_and_checked_all_the_same() {
        learned = { it != queue[1].globalId }
        listening()
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
        assertEquals(Tip.SHOWN, ui.tip)
        engine.update("CCCC", next)
        assertEquals(queue[1], ui.track)
        assertTrue(ui.reading)
        assertTrue("nothing is covered, so nothing can be uncovered", ui.covered.isEmpty() && !ui.canPeek)
        assertEquals(setOf(0, 1, 2, 3), ui.toRead)
        assertEquals("Ayah 2 · Listening. Read this ayah aloud.", ui.status)
        assertEquals(Tip.NONE, ui.tip)
        mic.say(1000)
        recite.peek()
        assertTrue(ui.peeked.isEmpty() && mistakes.list.value.isEmpty())
        engine.update("C?CC", confirmed = listOf(0, 2, 3))
        assertEquals("bright once recited; not clear keeps its own look", emptySet<Int>(), ui.toRead)
        assertEquals(setOf(1), ui.unsure)

        // Stuck: the word is played, and nobody forgot it.
        engine.update("CC..", paused(2))
        assertEquals("83:2:2", clips.played.last())
        clips.end()
        assertEquals("Listening. Recite from the marked word.", ui.status.substringAfter("· "))
        assertEquals(setOf(3), ui.toRead)
        engine.update("--CC", next)
        assertTrue(mistakes.list.value.isEmpty())
        assertEquals("Ayah 2: Every word was heard as expected.", ui.note)

        // Learned: covered again.
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
        assertTrue(!ui.reading && ui.toRead.isEmpty())
    }

    @Test fun a_mistake_in_an_ayah_that_is_not_learned_is_played_and_listed() {
        learned = { false }
        listening()
        assertEquals("the tip is kept for a covered ayah", 0, tipsSeen)
        engine.update("CMCC", mistake(1))
        assertEquals("83:1:1", clips.played.last())
        assertEquals(listOf(1), mistakes.list.value.map { it.word })
        recite.stop()
        assertEquals("CMCC", marks())
        assertTrue(ui.toRead.isEmpty())
        recite.select(2)
        recite.reciteFromSelected()
        assertEquals("Listening. Read aloud from the first dimmed word, or from the beginning.", ui.status)
        assertEquals(setOf(2, 3), ui.toRead)
        recite.stop()
        engine.done("--CC")
        // Marked as learned meanwhile, it is covered the next time.
        learned = { true }
        recite.tryAgain()
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
    }


    // -- the microphone -------------------------------------------------------------------------

    /** The length of what is played: each attempt here has its own. */
    private fun voiceNow() = ui.card!!.own!!.wav.size
    private fun voiceInList() = recite.voiceOf(mistakes.list.value.single())!!.wav.size

    @Test fun hear_yourself_plays_the_recording_of_the_mistake_not_a_later_one() {
        listening()
        mic.say(300)
        engine.update("CMCC", mistake(1))
        // Wrong again, or misheard again, both times that the word has been played.
        for (ms in listOf(200, 250)) {
            clips.end()
            mic.say(ms)
            engine.turn.on.onUpdate(engine.heard("-MCC", mistake(1), reason = Reason.PARTLY))
        }
        engine.done("-MCC", reason = Reason.PARTLY)
        assertEquals(RecitePhase.RESULTS, phase)
        val first = voiceNow()
        assertEquals("300 ms", 44 + 300 * 32, first)
        assertEquals(first, voiceInList())
        assertEquals(Mistake(queue[0].globalId, 1, Reason.DIFFERENT, 1), mistakes.list.value.single())

        // Another attempt: its results play it, and the list keeps the first until it is Done.
        fun attempt(ms: Int) {
            recite.tryAgain()
            mic.say(ms)
            recite.stop()
            engine.done("CMCC", reason = Reason.PARTLY)
        }
        attempt(100)
        assertEquals(44 + 100 * 32, voiceNow())
        assertEquals(first, voiceInList())
        assertEquals("what it says goes with what it plays", Mistake(queue[0].globalId, 1, Reason.DIFFERENT, 2), mistakes.list.value.single())
        recite.reviewed(mistakes.list.value.single())
        attempt(120)
        assertEquals(44 + 120 * 32, voiceInList())
        assertEquals(Mistake(queue[0].globalId, 1, Reason.PARTLY, 1), mistakes.list.value.single())

        // Resumed from the word, this attempt's recording is the one in the results.
        recite.reciteFromSelected()
        mic.say(80)
        recite.stop()
        engine.done("-MCC")
        assertEquals(44 + 80 * 32, voiceNow())
        assertEquals(44 + 120 * 32, voiceInList())
    }

    @Test fun a_word_not_heard_gives_way_to_a_wrong_one_and_says_what_its_recording_holds() {
        listening()
        mic.say(300)
        engine.turn.on.onUpdate(engine.heard("CMCC", mistake(1), reason = Reason.MISSED))
        assertEquals(Reason.MISSED, mistakes.list.value.single().kind)
        assertTrue("words around it", ReciteTexts.explain(ui.card!!).contains("words around it"))
        clips.end()
        mic.say(200)
        engine.update("-MCC", mistake(1))
        assertEquals(Mistake(queue[0].globalId, 1, Reason.DIFFERENT, 1), mistakes.list.value.single())
        assertEquals(44 + 200 * 32, voiceInList())
        // Given or not heard later, it still says what the recording holds.
        recite.stop()
        recite.tryAgain()
        mic.say(100)
        engine.turn.on.onUpdate(engine.heard("CMCC", mistake(1), reason = Reason.MISSED))
        assertEquals(Mistake(queue[0].globalId, 1, Reason.DIFFERENT, 2), mistakes.list.value.single())
        assertEquals(44 + 200 * 32, voiceInList())
    }

    @Test fun tapping_twice_opens_one_microphone() {
        prepareEngine = { answersOpen = false }
        recite.start(queue[0])
        recite.start(queue[0])
        recite.beginNow()
        recite.beginNow()
        engine.ready()
        assertEquals(1, engines.size)
        assertEquals(1, mic.opened)
        recite.close()
        assertEquals(0, mic.openNow)
    }

    @Test fun does_not_listen_while_anything_from_the_app_plays_nor_just_after() {
        listening()
        mic.say(100)
        assertEquals(1600, engine.turn.samples)
        clips.word(83, 1, 0) // as from the results or the list
        mic.say(100)
        assertTrue(recite.mic.value.muted)
        clips.end()
        repeat(3) { mic.say(100) } // 0.3 s of the room's echo
        assertEquals(1600, engine.turn.samples)
        mic.say(100)
        assertEquals(3200, engine.turn.samples)
        assertFalse(recite.mic.value.muted)
    }

    @Test fun nothing_said_while_a_word_is_played_reaches_the_engine() {
        listening()
        engine.update("CMCC", mistake(1))
        mic.say(100)
        assertEquals(0, engine.turns.sumOf { it.samples })
        clips.end()
        repeat(4) { mic.say(100) }
        assertEquals(1600, engine.turn.samples)
    }

    @Test fun sound_taken_away_ends_the_turn_and_is_judged() {
        listening()
        engine.update("CC..")
        mic.lose()
        assertEquals(RecitePhase.CHECKING, phase)
        assertEquals(0, mic.openNow)
    }

    @Test fun a_call_before_a_word_was_said_is_not_called_a_microphone_fault() {
        listening()
        mic.lose()
        engine.done("....", heardAny = false)
        assertEquals("interrupted", ui.problem)
        assertEquals(0, mic.openNow)
        recite.beginNow()
        recite.stop()
        engine.done("....", heardAny = false)
        assertEquals("nothing", ui.problem)
    }

    @Test fun a_call_while_a_word_is_played_says_what_happened() {
        listening()
        engine.update("CMCC", mistake(1))
        mic.lose()
        assertEquals("interrupted", ui.problem)
        assertFalse(clips.playing)
        assertEquals(0, mic.openNow)
    }

    @Test fun the_watch_ends_a_turn_whose_sound_has_stopped_arriving() {
        listening()
        repeat(4) { scope.advanceTimeBy(2000); mic.say(100) }
        assertEquals(RecitePhase.LISTENING, phase)
        scope.advanceTimeBy(ReciteController.WATCH_MS * 3 + 1)
        assertEquals(RecitePhase.CHECKING, phase)
        assertEquals(0, mic.openNow)
    }

    @Test fun out_of_sight_it_stops_and_never_starts() {
        listening()
        recite.hidden()
        assertEquals(RecitePhase.CHECKING, phase)
        assertEquals(0, mic.openNow)
        engine.done("CC..")
        recite.tryAgain()
        assertEquals("waits for a tap", RecitePhase.READY, phase)
        assertEquals(1, mic.opened)
        recite.shown()
        recite.beginNow()
        assertEquals(RecitePhase.LISTENING, phase)
    }

    @Test fun out_of_sight_while_a_word_is_played() {
        listening()
        engine.update("CMCC", mistake(1))
        recite.hidden()
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals(0, mic.openNow)
        assertFalse(clips.playing)
    }

    @Test fun closing_leaving_changing_ayah_or_playing_lets_go_of_the_microphone() {
        listening()
        recite.close()
        assertEquals(0, mic.openNow)
        assertFalse("kept for next time", engine.closed)

        listening()
        recite.playerChanged(queue[2].globalId, false)
        assertNull(recite.ui.value)
        assertEquals(0, mic.openNow)

        player.isPlaying = true
        listening()
        recite.playerChanged(player.at.globalId, true) // the pause has not reached the player's state yet
        assertEquals(RecitePhase.LISTENING, phase)
        recite.playerChanged(player.at.globalId, false)
        recite.playerChanged(player.at.globalId, true)
        assertNull(recite.ui.value)
        assertEquals(0, mic.openNow)
        assertEquals(1, engines.size)

        listening()
        recite.leave()
        assertEquals(0, mic.openNow)
        assertTrue(engine.closed)
    }

    @Test fun a_failure_while_listening_lets_go_and_tries_again_with_a_fresh_engine() {
        listening()
        engine.turn.on.onError()
        assertEquals("stopped", ui.problem)
        assertEquals(0, mic.openNow)
        assertTrue(engines[0].closed)
        recite.beginNow()
        assertEquals(2, engines.size)
        assertEquals(RecitePhase.LISTENING, phase)
    }

    @Test fun an_engine_killed_while_a_word_is_played_is_said_and_can_be_tried_again() {
        listening()
        engine.update("CM..", mistake(1))
        engine.failed("engine")
        clips.end()
        assertEquals(RecitePhase.MESSAGE, phase)
        assertTrue(ui.canRetry)
        assertEquals(0, mic.openNow)
        recite.beginNow()
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(2, engines.size)
    }

    @Test fun an_engine_killed_while_idle_is_loaded_again_when_needed() {
        listening()
        recite.stop()
        engine.done("CCCC")
        engine.failed("engine")
        assertEquals("the marks stay", RecitePhase.RESULTS, phase)
        recite.tryAgain()
        assertEquals(2, engines.size)
        assertEquals(RecitePhase.LISTENING, phase)
    }

    @Test fun the_engines_memory_is_given_back_after_a_while_in_the_background() {
        listening()
        recite.close()
        recite.hidden()
        scope.advanceTimeBy(ReciteController.IDLE_MS / 2)
        recite.shown()
        scope.advanceTimeBy(ReciteController.IDLE_MS * 2)
        assertFalse(engine.closed)
        recite.hidden()
        scope.advanceTimeBy(ReciteController.IDLE_MS + 1)
        assertTrue(engine.closed)
    }

    @Test fun an_engine_that_is_ready_only_in_the_background_is_given_back_too() {
        prepareEngine = { answersOpen = false }
        recite.start(queue[0])
        recite.hidden()
        scope.advanceTimeBy(ReciteController.IDLE_MS * 2)
        engine.ready()
        assertEquals(RecitePhase.READY, phase)
        assertEquals(0, mic.opened)
        scope.advanceTimeBy(ReciteController.IDLE_MS + 1)
        assertTrue(engine.closed)
    }

    @Test fun says_so_when_the_phone_falls_behind() {
        listening()
        mic.say(5000)
        engine.update("C...", clockMs = 500.0)
        assertTrue(ui.behind)
        engine.update("CC..", clockMs = 4900.0)
        assertFalse(ui.behind)
    }

    // -- the list -------------------------------------------------------------------------------

    @Test fun opening_the_list_ends_a_recitation_it_would_give_away_but_not_its_results() {
        listening()
        recite.reviewing()
        assertNull(recite.ui.value)
        listening()
        recite.stop()
        engine.done("CCCC")
        recite.reviewing()
        assertEquals(RecitePhase.RESULTS, phase)
    }

    @Test fun a_listed_word_can_be_recited_again_and_the_list_cleared() {
        mistakes.note(queue[2].globalId, 1, Reason.MISSED)
        recite.recite(queue[2])
        assertEquals(queue[2], player.at)
        assertEquals(RecitePhase.LISTENING, phase)
        recite.clearMistakes()
        assertTrue(mistakes.list.value.isEmpty())
    }

    // -- options --------------------------------------------------------------------------------

    private fun repeat(repeat: ReciteRepeat, until: ReciteUntil = ReciteUntil.STOP) { options = ReciteOptions(repeat = repeat, until = until) }

    /** Three words right, the third wrong: played, recited again and right. */
    private fun correctedAyah() {
        engine.update("CCMC", mistake(2))
        clips.end()
        engine.update("--CC", next)
    }

    @Test fun while_the_options_are_open_nothing_is_listened_to_and_it_goes_on_from_the_same_word() {
        listening()
        engine.update("CC..")
        mic.say()
        val heard = engine.turn.samples
        recite.openOptions()
        assertTrue(ui.choosing)
        repeat(100) { mic.say() }
        assertEquals(heard, engine.turn.samples)
        // What was said just before is heard late, and only acted on afterwards.
        engine.update("CC..", paused(2))
        assertEquals(RecitePhase.LISTENING, phase)
        recite.peek()
        assertTrue(ui.peeked.isEmpty())
        recite.back()
        assertFalse(ui.choosing)
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(1, engine.turns.size)
        assertEquals(setOf(2, 3), ui.covered)
        mic.say()
        assertTrue(engine.turn.samples > heard)
        engine.update("CCCC", next)
        assertEquals(queue[1], ui.track)
    }

    @Test fun options_opened_while_a_word_plays_stay_open_and_the_end_of_the_sound_closes_them() {
        listening()
        engine.update("CCMC", mistake(2))
        recite.openOptions()
        clips.end()
        assertTrue(ui.choosing)
        assertEquals(RecitePhase.LISTENING, phase)
        mic.lose()
        assertFalse(ui.choosing)
        assertEquals(RecitePhase.CHECKING, phase)
        assertEquals(0, mic.openNow)
    }

    /** With the microphone still giving sound, as it does; else the watch for a lost one ends it. */
    private fun leave(ms: Long) = repeat((ms / 1000).toInt()) { scope.advanceTimeBy(1000); mic.say(10) }

    @Test fun options_left_open_do_not_keep_the_microphone() {
        listening()
        recite.openOptions()
        leave(ReciteController.OPTIONS_MS - 2000)
        assertTrue(ui.choosing)
        recite.closeOptions()
        leave(5000)
        assertEquals(RecitePhase.LISTENING, phase)
        recite.openOptions()
        leave(ReciteController.OPTIONS_MS + 1000)
        assertEquals(RecitePhase.MESSAGE, phase)
        assertEquals("idle", ui.problem)
        assertEquals(0, mic.openNow)
    }

    @Test fun options_left_open_show_the_marks_of_what_was_recited() {
        listening()
        engine.update("CC..")
        recite.openOptions()
        leave(ReciteController.OPTIONS_MS + 1000)
        assertEquals(RecitePhase.CHECKING, phase)
        assertFalse(ui.choosing)
        engine.done("CC..")
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals(0, mic.openNow)
    }

    @Test fun dimmed_words_stay_in_sight_and_mistakes_are_kept_all_the_same() {
        listening()
        recite.openOptions()
        recite.choose(options.copy(words = ReciteWords.DIMMED))
        recite.closeOptions()
        assertEquals(ReciteWords.DIMMED, options.words)
        assertTrue(ui.covered.isEmpty())
        assertEquals(setOf(0, 1, 2, 3), ui.toRead)
        engine.update("CMCC", mistake(1))
        assertEquals(listOf(1), mistakes.list.value.map { it.word })
        clips.end()
        recite.openOptions()
        recite.choose(options.copy(words = ReciteWords.HIDDEN))
        assertEquals(setOf(2, 3), ui.covered)
    }

    @Test fun an_ayah_repeats_in_the_same_session_until_stopped() {
        repeat(ReciteRepeat.AYAH)
        listening()
        repeat(5) { n ->
            engine.update("CCCC", next, endFrame = 50 + n)
            assertEquals(queue[0], ui.track)
            assertEquals(50 + n, engine.turn.after)
            assertEquals(setOf(0, 1, 2, 3), ui.covered)
            assertNull(ui.tries)
        }
        assertEquals(1, mic.opened)
        recite.stop()
        engine.done("....", heardAny = false)
        assertEquals(RecitePhase.RESULTS, phase)
        assertEquals("CCCC", marks())
        assertEquals(queue[0], player.at)
    }

    @Test fun no_mistakes_repeats_after_a_word_corrected_looked_at_or_given_but_not_after_an_unclear_one() {
        repeat(ReciteRepeat.AYAH, ReciteUntil.CLEAN)
        listening()
        correctedAyah()
        assertEquals(queue[0], ui.track)
        mic.say(800) // a tap right after the ayah before would not count
        recite.peek()
        engine.update("CCCC", next)
        assertEquals(1, mistakes.list.value.count { it.kind == Reason.PEEKED })
        assertEquals(queue[0], ui.track)
        engine.update("CC..", paused(2))
        clips.end()
        engine.update("--CC", next)
        assertEquals(queue[0], ui.track)
        engine.update("C?CC", next)
        assertEquals(queue[1], ui.track)
    }

    @Test fun after_three_tries_there_is_a_way_on() {
        repeat(ReciteRepeat.AYAH, ReciteUntil.CLEAN)
        listening()
        repeat(2) { correctedAyah() }
        assertNull(ui.tries)
        recite.leaveBehind()
        assertEquals(queue[0], ui.track)
        correctedAyah()
        assertEquals(3, ui.tries)
        engine.update("CM..")
        recite.leaveBehind()
        assertEquals(queue[1], ui.track)
        assertEquals(queue[1], player.at)
        assertEquals(RecitePhase.LISTENING, phase)
        assertNull(engine.turn.after)
        assertNull(ui.tries)
        assertEquals(1, mic.openNow)
    }

    @Test fun a_word_that_stays_wrong_is_passed_over_when_something_repeats() {
        repeat(ReciteRepeat.AYAH)
        listening()
        engine.update("CMCC", mistake(1))
        clips.end()
        repeat(2) { n ->
            engine.update("-MCC", mistake(1))
            assertEquals(if (n == 0) "83:1:1" else "83:1:2", clips.played.last())
            clips.end()
        }
        assertEquals(2, engine.turn.from)
        engine.update("--CC", next)
        assertEquals(RecitePhase.LISTENING, phase)
        assertEquals(queue[0], ui.track)
        // The last word of the ayah has none after it: round again.
        engine.update("CCCM", mistake(3))
        clips.end()
        repeat(2) { engine.update("---M", mistake(3)); if (phase == RecitePhase.CORRECTING) clips.end() }
        assertEquals(setOf(0, 1, 2, 3), ui.covered)
        assertEquals(setOf(1, 3), mistakes.list.value.map { it.word }.toSet())
    }

    /** The judge finds no end for a last word that was something else: what follows is heard afresh, not from there. */
    @Test fun nothing_is_heard_twice_after_a_last_word_was_passed_over() {
        for ((repeat, until, expected) in listOf(
            Triple(ReciteRepeat.AYAH, ReciteUntil.STOP, 0),
            Triple(ReciteRepeat.AYAH, ReciteUntil.CLEAN, 0), // a word passed over is a mistake: the same ayah again
            Triple(ReciteRepeat.SURAH, ReciteUntil.STOP, 1),
        )) {
            repeat(repeat, until)
            listening()
            engine.update("CCCM", mistake(3), endFrame = -1)
            clips.end()
            repeat(2) { engine.update("---M", mistake(3), endFrame = -1); if (phase == RecitePhase.CORRECTING) clips.end() }
            assertEquals(RecitePhase.LISTENING, phase)
            assertEquals(queue[expected], ui.track)
            assertEquals(0, engine.turn.from)
            assertEquals(null, engine.turn.after)
            assertEquals(setOf(3), mistakes.list.value.map { it.word }.toSet())
            recite.close()
        }
    }

    @Test fun a_surah_goes_round_until_one_whole_pass_is_clean_and_then_on() {
        tracks = queue + trackOf(84, 1)
        repeat(ReciteRepeat.SURAH, ReciteUntil.CLEAN)
        listening(2)
        fun pass(vararg expected: Int) = expected.forEach { engine.update("CCCC", next); assertEquals(it, ui.track.ayah) }
        pass(3, 1) // begun at the second: not a whole one
        correctedAyah()
        assertEquals(2, ui.track.ayah)
        pass(3, 1, 2, 3)
        assertEquals(83, ui.track.surah)
        engine.update("CCCC", next)
        assertEquals(trackOf(84, 1), ui.track)
        assertEquals(trackOf(84, 1), player.at)
    }

    @Test fun a_surah_on_repeat_gets_past_an_ayah_that_cannot_be_recited() {
        tracks = (5..7).map { trackOf(8, it) }
        repeat(ReciteRepeat.SURAH)
        player.at = tracks[0]
        recite.start(player.at)
        engine.update("CCCC", next)
        assertEquals(7, ui.track.ayah)
        engine.update("CCCC", next)
        assertEquals(5, ui.track.ayah)
        recite.stop()
        engine.done("....", heardAny = false)
        assertEquals(7, ui.track.ayah)
        assertEquals(tracks[2], player.at)
    }

    @Test fun reciting_from_a_later_word_is_not_the_whole_ayah() {
        repeat(ReciteRepeat.AYAH, ReciteUntil.CLEAN)
        recite.start(queue[0], from = 2)
        engine.update("--CC", next)
        assertEquals(queue[0], ui.track)
        engine.update("CCCC", next)
        assertEquals(queue[1], ui.track)
    }
}
