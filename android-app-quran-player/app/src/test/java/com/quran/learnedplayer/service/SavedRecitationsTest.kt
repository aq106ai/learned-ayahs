package com.quran.learnedplayer.service

import android.app.Application
import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.data.AtomicDownload
import com.quran.learnedplayer.data.AudioDownloader
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.LibraryRepository
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.data.Reciter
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
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** "Save learned ayahs for offline" and removing what it saved: the real service and view model, a stand-in for the network. */
@RunWith(RobolectricTestRunner::class)
class SavedRecitationsTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val audio = File(app.filesDir, "audio")
    private val network = AtomicDownload.connect
    private lateinit var controller: ServiceController<PlaybackService>
    private lateinit var model: PlayerViewModel
    private val state get() = PlayerStateHolder.uiState.value
    private val player get() = PlaybackService::class.java.getDeclaredField("player").apply { isAccessible = true }.get(controller.get()) as Player

    /** Opened when the download of [heldFile] begins, and waited for before it ends. */
    private val began = CountDownLatch(1)
    private val mayEnd = CountDownLatch(1)
    private var heldFile: String? = null

    @Before
    fun setUp() {
        PlayerSettings.init(app)
        LearnedAyahsStore.init(app)
        LearnedAyahsStore.clear()
        PlayerSettings.reciter = Reciter.MAHER_AL_MUAIQLY
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        PlayerSettings.repeatMode = RepeatMode.OFF
        PlayerSettings.useWordClips = false
        PlayerSettings.repeatWord = false
        PlayerSettings.lastGlobalId = 0
        PlayerStateHolder.resetState()
        audio.deleteRecursively()
        AtomicDownload.connect = ::answer
        LearnedAyahsStore.addAll((1..3).map { AyahMapping.surahAyahToGlobal(112, it) })
        PlaylistStore.latest = runBlocking { LibraryRepository(app).buildLocalSnapshot(LearnedAyahsStore.learnedIds.value) }
        controller = Robolectric.buildService(PlaybackService::class.java).create()
        model = PlayerViewModel(app)
        model.setMode(PlaybackMode.REVISE)
    }

    @After
    fun tearDown() {
        mayEnd.countDown()
        settle()
        controller.destroy()
        AtomicDownload.connect = network
        audio.deleteRecursively()
        PlaylistStore.latest = null
        PlayerStateHolder.resetState()
        LearnedAyahsStore.clear()
        PlayerSettings.reciter = Reciter.DEFAULT
        PlayerSettings.playbackMode = PlaybackMode.DEFAULT
        PlayerSettings.lastGlobalId = 0
    }

    /** An "MP3" that holds the address it was asked for at, so that a file tells whose voice it is. */
    private fun answer(address: String): HttpURLConnection = object : HttpURLConnection(URL(address)) {
        private val body = "ID3$address".toByteArray()
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = 200
        override fun getContentLengthLong() = body.size.toLong()
        override fun getInputStream() = body.inputStream().also {
            if (heldFile != null && address.endsWith(heldFile!!)) {
                began.countDown()
                mayEnd.await(10, TimeUnit.SECONDS)
            }
        }
    }

    private fun settle() = repeat(20) {
        Thread.sleep(10) // the files are saved on another thread
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
        generateSequence { shadowOf(app).nextStartedService }.forEach { controller.get().handleCommand(it) }
    }

    /** The queue that the service holds: the player itself has only the opening clip at first. */
    @Suppress("UNCHECKED_CAST")
    private fun loaded() = PlaybackService::class.java.getDeclaredField("tracks").apply { isAccessible = true }.get(controller.get()) as List<AyahTrack>
    private fun voices(tracks: List<AyahTrack>) =
        tracks.map { track -> Reciter.entries.firstOrNull { it.folder in track.remoteUrl }?.folder }

    private fun savedAyahs(reciter: Reciter) =
        File(audio, reciter.folder).listFiles().orEmpty().filter { it.name.startsWith("112") }.sortedBy { it.name }

    @Test
    fun `changing reciter during a save stops it and mixes no voices`() {
        heldFile = "MaherAlMuaiqly128kbps/112002.mp3"
        model.downloadAllLearned()
        repeat(200) { if (began.count > 0) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() } }
        assertEquals("the second ayah is on its way", 0, began.count)
        model.setReciter(Reciter.AL_HUSARY)
        assertTrue(ShadowToast.getTextOfLatestToast().contains(Reciter.AL_HUSARY.displayName))
        mayEnd.countDown()
        settle()
        assertEquals(listOf("112001.mp3", "112002.mp3"), savedAyahs(Reciter.MAHER_AL_MUAIQLY).map { it.name })
        assertEquals("nothing under the new name", emptyList<File>(), savedAyahs(Reciter.AL_HUSARY))
        assertTrue(state.tracks.all { it.localPath == null })

        model.downloadAllLearned() // for the new reciter, at once
        settle()
        assertEquals(3, savedAyahs(Reciter.AL_HUSARY).size)
        for (reciter in listOf(Reciter.MAHER_AL_MUAIQLY, Reciter.AL_HUSARY)) {
            for (file in savedAyahs(reciter)) assertTrue(file.path, file.readText().contains("/${reciter.folder}/${file.name}"))
        }
        assertTrue(state.tracks.all { it.localPath?.contains(Reciter.AL_HUSARY.folder) == true })
    }

    @Test
    fun `with nothing marked, another reciter takes over the surah that is open`() {
        LearnedAyahsStore.clear()
        model.refreshPlaylist()
        settle()
        model.playSurahFrom(1, 3, persistMode = false) // as after Skip in the welcome
        settle()
        assertEquals((1..7).map { Reciter.MAHER_AL_MUAIQLY.folder }, voices(loaded()))
        model.setReciter(Reciter.AL_HUSARY)
        settle()
        assertEquals("the surah stays on screen", (1..7).map { Reciter.AL_HUSARY.folder }, voices(state.tracks))
        assertEquals(AyahMapping.surahAyahToGlobal(1, 3), state.currentTrack?.globalId)
        assertEquals("and that is what plays", (1..7).map { Reciter.AL_HUSARY.folder }, voices(loaded()))
    }

    @Test
    fun `with ayahs marked, another reciter still takes over the surah that is open`() {
        val at = AyahMapping.surahAyahToGlobal(2, 100)
        model.refreshPlaylist() // as the app does when it opens
        settle()
        for (chosen in listOf(true, false)) { // Full Surah Mode, and a surah opened once from the learned list
            model.setReciter(Reciter.MAHER_AL_MUAIQLY)
            model.setMode(PlaybackMode.REVISE)
            settle()
            model.playSurahFrom(2, 100, persistMode = chosen, startPlayback = false)
            settle()
            model.setReciter(Reciter.AL_HUSARY)
            settle()
            assertEquals("$chosen", at, state.currentTrack?.globalId)
            assertEquals(if (chosen) at else AyahMapping.surahAyahToGlobal(112, 1), PlayerSettings.lastGlobalId)
            assertEquals(List(286) { Reciter.AL_HUSARY.folder }, voices(loaded()))
            assertEquals("the learned list too", List(3) { Reciter.AL_HUSARY.folder }, voices(PlaylistStore.latest!!.tracks))
            assertEquals(if (chosen) PlaybackMode.FULL_SURAH else PlaybackMode.REVISE, PlayerSettings.playbackMode)
        }
    }

    @Test
    fun `the app opens at the ayah it was left at in Full Surah Mode, marked or not`() {
        val at = AyahMapping.surahAyahToGlobal(2, 100)
        PlayerSettings.playbackMode = PlaybackMode.FULL_SURAH
        PlayerStateHolder.forgetLoadedQueue()
        PlayerStateHolder.resetState()
        PlayerSettings.lastGlobalId = at
        model.refreshPlaylist() // as the app does when it opens
        settle()
        assertEquals(at, state.currentTrack?.globalId)
        assertEquals(at, PlayerSettings.lastGlobalId)
        assertEquals(PlaybackMode.FULL_SURAH, state.mode)
        assertEquals(286, loaded().size)
    }

    @Test
    fun `a save that ends leaves the surah that is open, and the next tap goes to the right ayah`() {
        model.refreshPlaylist()
        settle()
        heldFile = "112003.mp3"
        model.downloadAllLearned()
        repeat(200) { if (began.count > 0) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle() } }
        model.goToPin(AyahMapping.surahAyahToGlobal(2, 255))
        settle()
        mayEnd.countDown()
        settle()
        assertEquals(3, savedAyahs(Reciter.MAHER_AL_MUAIQLY).size)
        assertEquals(loaded().map { it.globalId }, state.tracks.map { it.globalId })
        assertEquals(AyahMapping.surahAyahToGlobal(2, 255), state.currentTrack?.globalId)
        model.goToPin(AyahMapping.surahAyahToGlobal(112, 2))
        settle()
        assertEquals(AyahMapping.surahAyahToGlobal(112, 2), state.currentTrack?.globalId)
        assertEquals(loaded().map { it.globalId }, state.tracks.map { it.globalId })
    }

    @Test
    fun `removing saved recitations leaves the word clips, the list and the place, and plays from the internet`() {
        model.downloadAllLearned()
        settle()
        val other = File(audio, "${Reciter.AL_HUSARY.folder}/112001.mp3").apply { parentFile!!.mkdirs(); writeText("ID3") }
        val clip = File(audio, "wbw/quran_com_wbw/112_001_001.mp3").apply { parentFile!!.mkdirs(); writeText("ID3") }
        model.refreshPlaylist()
        settle()
        PlayerStateHolder.seekTo(1)
        settle()
        assertEquals("file", player.getMediaItemAt(1).localConfiguration!!.uri.scheme)
        assertTrue(AudioDownloader(app).savedBytes() > 0)

        model.removeSavedRecitations()
        settle()
        assertEquals(emptyList<File>(), savedAyahs(Reciter.MAHER_AL_MUAIQLY))
        assertFalse(other.exists())
        assertTrue(clip.exists())
        assertEquals(0L, AudioDownloader(app).savedBytes())
        assertEquals(3, LearnedAyahsStore.learnedIds.value.size)
        assertEquals(AyahMapping.surahAyahToGlobal(112, 2), state.currentTrack!!.globalId)
        assertTrue(state.tracks.all { it.localPath == null })
        assertEquals((1..3).map { "https" }, (0 until player.mediaItemCount).map { player.getMediaItemAt(it).localConfiguration!!.uri.scheme })
        assertFalse(state.audhuCached || state.bismillahCached)
    }

    @Test
    fun `removing before anything has played leaves nothing pointing at a file`() {
        model.downloadAllLearned()
        settle()
        PlayerStateHolder.forgetLoadedQueue()
        assertTrue(state.tracks.all { it.localPath != null })
        model.removeSavedRecitations()
        settle()
        assertTrue(state.tracks.all { it.localPath == null })
        assertTrue(PlaylistStore.latest!!.tracks.all { it.localPath == null })
        model.downloadAllLearned()
        settle()
        assertEquals("they can be saved again", 3, savedAyahs(Reciter.MAHER_AL_MUAIQLY).size)
    }
}
