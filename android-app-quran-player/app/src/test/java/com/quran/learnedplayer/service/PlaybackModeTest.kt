package com.quran.learnedplayer.service

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.LibraryRepository
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.RepeatMode
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import java.time.Duration

/**
 * Which mode plays, and which is saved as the user's choice: the real service and view model, with no
 * sound (nothing here waits for a clip to end).
 */
@RunWith(RobolectricTestRunner::class)
class PlaybackModeTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private lateinit var controller: ServiceController<PlaybackService>
    private val service get() = controller.get()
    private lateinit var model: PlayerViewModel

    private fun id(surah: Int, ayah: Int) = AyahMapping.surahAyahToGlobal(surah, ayah)
    private val state get() = PlayerStateHolder.uiState.value
    private val player get() = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }.get(service) as Player

    @Before
    fun setUp() {
        PlayerSettings.init(app)
        LearnedAyahsStore.init(app)
        LearnedAyahsStore.clear()
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        PlayerSettings.repeatMode = RepeatMode.OFF
        PlayerSettings.useWordClips = false
        PlayerSettings.repeatWord = false
        PlayerSettings.lastGlobalId = 0
        PlaylistStore.latest = null
        PlayerStateHolder.resetState()
        controller = Robolectric.buildService(PlaybackService::class.java).create()
    }

    @After
    fun tearDown() {
        controller.destroy()
        PlaylistStore.latest = null
        PlayerStateHolder.resetState()
        LearnedAyahsStore.clear()
        PlayerSettings.playbackMode = PlaybackMode.DEFAULT
        PlayerSettings.lastGlobalId = 0
    }

    /** The process is gone, and the app opens again. */
    private fun reopen() {
        PlayerStateHolder.forgetLoadedQueue()
        PlayerStateHolder.resetState()
        PlaylistStore.latest = null
        model = PlayerViewModel(app)
        model.loadOnOpen()
        settle()
    }

    @Test
    fun `a pin outside the list does not take the place of where the user was in it`() {
        LearnedAyahsStore.addAll((1..6).map { id(114, it) })
        reopen()
        model.goToLearned(id(114, 4))
        settle()
        for (back in listOf({ reopen() }, { model.setMode(PlaybackMode.REVISE); settle() })) {
            model.goToPin(id(2, 255))
            settle()
            model.next()
            settle()
            assertEquals(id(2, 256), state.currentTrack?.globalId)
            assertEquals(id(114, 4), PlayerSettings.lastGlobalId)
            back()
            assertEquals(PlaybackMode.REVISE, state.mode)
            assertEquals(id(114, 4), state.currentTrack?.globalId)
        }
        model.playSurahFrom(2, 200, persistMode = true, startPlayback = false) // chosen: that is the place now
        settle()
        reopen()
        assertEquals(id(2, 200), state.currentTrack?.globalId)
    }

    @Test
    fun `a pin plays itself in the session of the first marks, when the service has no queue yet`() {
        reopen()
        model.setSurahLearned(1, true)
        settle()
        assertFalse(PlayerStateHolder.isServiceReady())
        assertEquals(PlaybackMode.REVISE, state.mode)
        model.goToPin(id(2, 255))
        model.setRepeatMode(RepeatMode.SURAH)
        settle()
        assertEquals("another repeat keeps the surah", 286, state.tracks.size)
        model.setRepeatMode(RepeatMode.OFF)
        model.goToPin(id(1, 3)) // a learned one, still without the service
        settle()
        assertEquals(id(1, 3), state.currentTrack?.globalId)
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(7, state.tracks.size)
        model.goToPin(id(2, 255))
        settle()
        model.playWithServiceForUi()
        settle()
        assertTrue(PlayerStateHolder.isServiceReady())
        assertEquals(id(2, 255), state.currentTrack?.globalId)
        assertEquals("the opening clip leads to the whole surah", 286, state.tracks.size)
        assertEquals("for now only", PlaybackMode.REVISE, PlayerSettings.playbackMode)
        assertEquals(id(1, 3), PlayerSettings.lastGlobalId)
    }

    @Test
    fun `an ayah unmarked since gives way to the one before it`() {
        LearnedAyahsStore.addAll((1..6).map { id(114, it) })
        PlayerSettings.lastGlobalId = id(114, 4)
        LearnedAyahsStore.toggle(id(114, 4))
        reopen()
        assertEquals(id(114, 3), state.currentTrack?.globalId)
    }

    @Test
    fun `with nothing marked the app opens where it was left`() {
        reopen()
        assertEquals("nowhere yet", null, state.currentTrack)
        model.playSurahFrom(18, 40, persistMode = false, startPlayback = false)
        settle()
        reopen()
        assertEquals(id(18, 40), state.currentTrack?.globalId)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        model.playWithServiceForUi()
        settle()
        assertEquals("and plays from there", id(18, 40), state.currentTrack?.globalId)
        assertEquals(110, state.tracks.size)
    }

    @Test
    fun `a recitation that went on without the app plays on when it opens again`() {
        LearnedAyahsStore.addAll((1..6).map { id(114, it) })
        reopen()
        model.playSurahFrom(2, 255, persistMode = false)
        settle()
        assertTrue(PlayerStateHolder.isListening())
        model = PlayerViewModel(app)
        model.loadOnOpen()
        settle()
        assertEquals(id(2, 255), state.currentTrack?.globalId)
        assertTrue(PlayerStateHolder.isListening())
    }

    @Test
    fun `the word that was tapped repeats, by a clip where the ayah has no timings`() {
        reopen()
        // 2:30 has none with this reciter.
        for ((ayah, clips) in listOf(29 to false, 30 to true)) {
            model.playSurahFrom(2, ayah, persistMode = false, startPlayback = false)
            settle()
            model.repeatWordOf(state.currentTrack!!, 3)
            settle()
            assertEquals("2:$ayah", 3, state.currentWordIndex)
            assertTrue("2:$ayah", PlayerStateHolder.isListening())
            assertEquals(null, state.error)
            assertTrue(state.wordPlayback && PlayerSettings.repeatWord)
            assertEquals("2:$ayah", clips, player.mediaItemCount > 1)
            if (clips) assertEquals(3 to Player.REPEAT_MODE_ONE, player.currentMediaItemIndex to player.repeatMode)
            model.next()
            settle()
            assertEquals("2:$ayah", 4, state.currentWordIndex)
            model.setRepeatWord(false)
            settle()
            assertFalse(state.wordPlayback)
            assertEquals(id(2, ayah), state.currentTrack?.globalId)
        }
    }

    @Test
    fun `another reciter does not undo the switch to the first marks`() {
        reopen()
        model.playSurahFrom(2, 100, persistMode = false)
        settle()
        model.setSurahLearned(114, true)
        settle()
        assertTrue(PlayerStateHolder.followListOnPlay)
        model.setReciter(com.quran.learnedplayer.data.Reciter.AL_HUSARY)
        settle()
        model.playWithServiceForUi()
        settle()
        assertEquals(PlaybackMode.REVISE, state.mode)
        PlayerSettings.reciter = com.quran.learnedplayer.data.Reciter.DEFAULT
    }

    /** Lets the view model work, and hands the service what it was sent. */
    private fun settle() = repeat(20) {
        Thread.sleep(10) // its reads are on another thread
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        generateSequence { shadowOf(app).nextStartedService }.forEach { service.handleCommand(it) }
    }

    private fun open(vararg learned: Int) {
        LearnedAyahsStore.addAll(learned.toList())
        PlaylistStore.latest = runBlocking { LibraryRepository(app).buildLocalSnapshot(LearnedAyahsStore.learnedIds.value) }
        if (learned.isEmpty()) PlayerSettings.playbackMode = PlaybackMode.FULL_SURAH
        model = PlayerViewModel(app)
        model.setMode(PlayerSettings.playbackMode) // before the service has a queue: shows it only
        if (learned.isEmpty()) model.playSurahFrom(112, 1, persistMode = true, startPlayback = false)
        val load = android.content.Intent().setAction(PlaybackService.ACTION_LOAD_PLAYLIST)
            .putExtra(PlaybackService.EXTRA_MODE, PlayerSettings.playbackMode.name)
            .putExtra(PlaybackService.EXTRA_START_GLOBAL, state.currentTrack!!.globalId)
        service.handleCommand(load)
        settle()
    }

    private fun play() { PlayerStateHolder.play(); settle() }
    private fun pause() { PlayerStateHolder.pause(); settle() }

    @Test
    fun `an unlearned pin played in Learned mode does not change the saved mode`() {
        open(id(113, 4))
        model.goToPin(id(112, 2))
        settle()
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        play()
        assertTrue(state.introLabel != null)
        PlayerStateHolder.next() // the end of the opening, as when its clip has played
        assertEquals(id(112, 2), state.currentTrack!!.globalId)
        assertEquals(null, state.introLabel)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        // Nor does changing how it repeats, or a tap elsewhere in the queue during an opening.
        model.setRepeatMode(RepeatMode.SURAH)
        settle()
        service.moveTo(id(112, 1))
        play()
        service.seekTo(2)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        play()
        service.seekTo(500L)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
    }

    @Test
    fun `first marks made during a surah that runs into the next are played after a pause`() {
        open()
        play()
        PlayerStateHolder.next()
        model.addLearned(listOf(id(114, 3)))
        settle()
        assertEquals("the surah goes on", PlaybackMode.FULL_SURAH, state.mode)
        repeat(3) { PlayerStateHolder.next() } // to 112:4
        PlayerStateHolder.next() // 113, after its Bismillah
        assertTrue(state.introLabel != null)
        PlayerStateHolder.next()
        assertEquals(id(113, 1), state.currentTrack!!.globalId)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        pause()
        play()
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(id(114, 3), state.currentTrack!!.globalId)
    }

    @Test
    fun `a surah or a mode chosen after the first marks is what Play plays`() {
        open()
        play()
        model.addLearned(listOf(id(114, 3)))
        settle()
        model.playSurahFrom(110, 1)
        settle()
        pause()
        play()
        assertEquals(id(110, 1), state.currentTrack!!.globalId)
        assertEquals(PlaybackMode.FULL_SURAH, PlayerSettings.playbackMode)
    }

    @Test
    fun `Revise on a surah plays what is learned of it`() {
        open(id(110, 1))
        model.addLearned(listOf(id(113, 2), id(113, 4)))
        model.reviseSurah(113) // at once, before the list has settled
        settle()
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(id(113, 2), state.currentTrack!!.globalId)
        assertTrue(PlayerStateHolder.isListening())
        assertEquals(listOf(id(110, 1), id(113, 2), id(113, 4)), state.tracks.map { it.globalId })
    }

    @Test
    fun `Revise on a surah leaves Full surah for its learned ayahs`() {
        open(id(112, 1), id(112, 2), id(112, 3), id(112, 4))
        play()
        model.playSurahFrom(112, 1)
        settle()
        model.reviseSurah(112)
        settle()
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        repeat(3) { PlayerStateHolder.next() }
        PlayerStateHolder.next() // the list ends here: 113 is not learned
        assertEquals(112, state.currentTrack!!.surah)
    }

    @Test
    fun `an ayah chosen in the surah list plays on only if something was playing`() {
        open(id(110, 1), id(113, 2), id(113, 4))
        model.goToLearned(id(113, 4))
        settle()
        assertEquals(id(113, 4), state.currentTrack!!.globalId)
        assertFalse("it was silent", PlayerStateHolder.isListening())
        // From All surahs: the full surah, still silent, and that is the saved mode now.
        model.playSurahFrom(2, 255, persistMode = true, startPlayback = false)
        settle()
        assertEquals(listOf(id(2, 255), 286, PlaybackMode.FULL_SURAH), listOf(state.currentTrack!!.globalId, state.tracks.size, PlayerSettings.playbackMode))
        assertFalse(PlayerStateHolder.isListening())
        // And back from Learned while it is being recited.
        play()
        model.goToLearned(id(113, 2))
        settle()
        assertEquals(listOf(id(113, 2), PlaybackMode.REVISE, PlaybackMode.REVISE), listOf(state.currentTrack!!.globalId, state.mode, PlayerSettings.playbackMode))
        assertEquals(3, state.tracks.size)
        assertTrue("it was playing", PlayerStateHolder.isListening())
    }

    @Test
    fun `Start revising in the guide leaves Full surah for the learned ayahs`() {
        open(id(112, 1))
        model.setMode(PlaybackMode.FULL_SURAH)
        settle()
        model.addLearned(listOf(id(113, 2)))
        model.startRevising() // at once, before the list has settled
        settle()
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        assertEquals(listOf(id(112, 1), id(113, 2)), state.tracks.map { it.globalId })
    }

    @Test
    fun `the guide's Listen plays the learned ayahs, after a surah heard with nothing marked`() {
        open()
        model.playSurahFrom(1, 1, persistMode = false)
        settle()
        assertTrue(PlayerStateHolder.isListening())
        assertEquals(id(1, 1), state.currentTrack!!.globalId)
        assertEquals(emptySet<Int>(), LearnedAyahsStore.learnedIds.value)
        model.pause() // as opening the guide does
        settle()
        model.addLearned(listOf(id(113, 1), id(113, 2)))
        model.startRevising(play = true) // at once, before the list has settled
        settle()
        assertEquals(PlaybackMode.REVISE, state.mode)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
        assertEquals(listOf(id(113, 1), id(113, 2)), state.tracks.map { it.globalId })
        assertEquals(id(113, 1), state.currentTrack!!.globalId)
        assertTrue(PlayerStateHolder.isListening())
    }

    /** It used to save up to three files first, silently: on a slow connection the first Play seemed to do nothing. */
    @Test
    fun `the first Play starts at once and shows that it is loading`() {
        // As on a first run: nothing is marked, so the service has no queue yet.
        PlaylistStore.latest = runBlocking { LibraryRepository(app).buildLocalSnapshot(emptySet()) }
        PlayerSettings.playbackMode = PlaybackMode.FULL_SURAH
        model = PlayerViewModel(app)
        model.playSurahFrom(1, 1, persistMode = false)
        assertTrue("from the press itself", state.isStarting)
        settle()
        assertTrue(PlayerStateHolder.isListening())
        model.pause()
        settle()
        assertFalse(state.isStarting)
    }

    @Test
    fun `Revise on a surah with nothing learned recites it in full, this once`() {
        open(id(113, 1))
        model.reviseSurah(111)
        settle()
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(id(111, 1), state.currentTrack!!.globalId)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
    }

    @Test
    fun `with every ayah unmarked Play goes on with the full surah`() {
        open(id(113, 4))
        model.removeLearned(listOf(id(113, 4)))
        settle()
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(PlaybackMode.FULL_SURAH, PlayerSettings.playbackMode)
        assertEquals(id(113, 4), state.currentTrack!!.globalId)
        assertEquals(5, state.tracks.size)
        play()
        assertTrue(PlayerStateHolder.isListening())
    }

    @Test
    fun `unmarked while playing, the full surah follows a pause`() {
        open(id(113, 4))
        play()
        model.removeLearned(listOf(id(113, 4)))
        settle()
        assertTrue(PlayerStateHolder.isListening())
        pause()
        play()
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(id(113, 4), state.currentTrack!!.globalId)
        assertTrue(PlayerStateHolder.isListening())
    }

    @Test
    fun `an ayah put on repeat stays on repeat after the first marks`() {
        open()
        play()
        model.addLearned(listOf(id(112, 1)))
        settle()
        assertTrue(PlayerStateHolder.followListOnPlay)
        model.repeatAyah(state.tracks.first { it.globalId == id(112, 3) })
        settle()
        pause()
        play()
        assertEquals(id(112, 3), state.currentTrack!!.globalId)
        assertEquals(RepeatMode.AYAH, PlayerSettings.repeatMode)
    }

    @Test
    fun `an import into an empty list leaves a playing surah alone`() {
        open()
        play()
        PlayerStateHolder.next()
        val file = java.io.File(app.cacheDir, "import.json").apply { writeText("""["114:1-3"]""") }
        model.importExportedFile(android.net.Uri.fromFile(file))
        settle()
        assertEquals(3, LearnedAyahsStore.learnedIds.value.size)
        assertTrue(PlayerStateHolder.isListening())
        assertEquals(id(112, 1), state.currentTrack!!.globalId)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
    }

    @Test
    fun `marking another ayah while paused keeps the place in this one`() {
        open(id(112, 2), id(112, 4))
        play()
        PlayerStateHolder.next()
        pause()
        player.seekTo(700)
        model.addLearned(listOf(id(112, 1)))
        settle()
        assertEquals(3, state.tracks.size)
        assertEquals(id(112, 2), state.currentTrack!!.globalId)
        assertEquals(700L, player.currentPosition)
        assertFalse(PlayerStateHolder.isListening())
    }

    @Test
    fun `marking while a surah opened once is paused stays on its ayah`() {
        open(id(113, 4))
        model.goToPin(id(112, 2))
        settle()
        model.addLearned(listOf(id(114, 1)))
        settle()
        assertEquals(id(112, 2), state.currentTrack!!.globalId)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(PlaybackMode.REVISE, PlayerSettings.playbackMode)
    }
}
