package com.quran.learnedplayer

import androidx.lifecycle.ViewModelProvider
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.platform.app.InstrumentationRegistry
import com.quran.learnedplayer.data.AudioDownloader
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.QueueBuilder
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerViewModel
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.service.PlayerStateHolder
import com.quran.learnedplayer.ui.TAG_EXPAND_PANEL
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * From the last ayah of a surah into the next one. Items run on without a gap, so an ayah 1 that
 * the player so much as enters before A'udhu Billah is heard: its order of items is the test.
 */
class SurahChangeTest : BaseAppTest() {
    private val last = AyahMapping.surahAyahToGlobal(111, 5)
    private val first = AyahMapping.surahAyahToGlobal(112, 1)

    override fun seedLearnedAyahs() = setOf(last, first)

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun model() = ViewModelProvider(composeRule.activity)[PlayerViewModel::class.java]

    private fun silence(seconds: Int): ByteArray = ByteBuffer.allocate(44 + 32000 * seconds).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(capacity() - 8); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000)
        putShort(2); putShort(16); put("data".toByteArray()); putInt(capacity() - 44)
    }.array()

    private fun file(surah: Int, ayah: Int): File =
        AudioDownloader(context).localFileFor(
            QueueBuilder.buildQueue(emptyList(), PlaybackMode.FULL_SURAH, RepeatMode.OFF, surah)[ayah - 1],
        ).apply { parentFile!!.mkdirs() }

    override fun beforeLaunch() {
        file(112, 1).writeBytes(silence(2))
        for (intro in listOf(QuranConstants.AUDHU_FILENAME, QuranConstants.BISMILLAH_FILENAME)) {
            File(file(112, 1).parentFile, intro).writeBytes(silence(1))
        }
    }

    private fun itemsPlayed(repeat: RepeatMode, seconds: Int): List<String?> {
        file(111, 5).writeBytes(silence(seconds))
        awaitTag(TAG_EXPAND_PANEL)
        composeRule.runOnIdle { model().setRepeatMode(repeat); model().playWithServiceForUi() }
        composeRule.waitUntil(15000) { model().uiState.value.isPlaying }
        assertEquals(last, model().uiState.value.currentTrack!!.globalId)
        val items = mutableListOf<String?>()
        composeRule.runOnIdle {
            val service = PlayerStateHolder::class.java.getDeclaredField("service").apply { isAccessible = true }.get(PlayerStateHolder)!!
            val player = service.javaClass.getDeclaredField("player").apply { isAccessible = true }.get(service) as ExoPlayer
            player.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { items += mediaItem?.mediaId }
            })
        }
        composeRule.waitUntil(20000) { items.count { it == first.toString() } > 0 && items.last() == first.toString() && model().uiState.value.introLabel == null && model().uiState.value.isPlaying }
        assertEquals(first, model().uiState.value.currentTrack!!.globalId)
        composeRule.runOnIdle { model().pause() }
        return items.toList()
    }

    private val inOrder get() = listOf("audhubillah", "bismillah", first.toString())

    @Test fun nothing_of_the_next_surah_is_played_before_its_intro() =
        assertEquals(inOrder, itemsPlayed(RepeatMode.OFF, seconds = 3))

    /** A file that runs on past its ayah is cut by a seek to its end, which must stop there too. */
    @Test fun nor_after_an_ayah_whose_file_runs_on() =
        assertEquals(inOrder, itemsPlayed(RepeatMode.OFF, seconds = 30))
}
