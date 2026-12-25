package com.quran.learnedplayer

import androidx.compose.ui.test.ComposeTimeoutException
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
 * A session opens with A'udhu Billah and Bismillah, whichever ayah it starts on; after that
 * only Bismillah is said, before each surah that has one. Items run on without a gap, so an ayah 1 that the player so much as enters
 * before its intro is heard: the order of items is the test.
 */
class SurahChangeTest : BaseAppTest() {
    /** The end of a surah and the start of the next, into At-Tawbah and then twice more. */
    private val ayahs = listOf(8 to 75, 9 to 1, 111 to 5, 112 to 1, 113 to 5, 114 to 1)
    private val ids = ayahs.map { (surah, ayah) -> AyahMapping.surahAyahToGlobal(surah, ayah) }

    override fun seedLearnedAyahs() = ids.toSet()

    private fun silence(seconds: Int): ByteArray = ByteBuffer.allocate(44 + 32000 * seconds).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray()); putInt(capacity() - 8); put("WAVEfmt ".toByteArray())
        putInt(16); putShort(1); putShort(1); putInt(16000); putInt(32000)
        putShort(2); putShort(16); put("data".toByteArray()); putInt(capacity() - 44)
    }.array()

    override fun beforeLaunch() {
        val downloader = AudioDownloader(InstrumentationRegistry.getInstrumentation().targetContext)
        // 111:5 ends with its file. 113:5's file runs on past the ayah, so the service ends it itself.
        ayahs.zip(listOf(2, 2, 3, 2, 30, 2)).forEach { (place, seconds) ->
            val track = QueueBuilder.buildQueue(emptyList(), PlaybackMode.FULL_SURAH, RepeatMode.OFF, place.first)[place.second - 1]
            val file = downloader.localFileFor(track).apply { parentFile!!.mkdirs() }
            file.writeBytes(silence(seconds))
            for (intro in listOf(QuranConstants.AUDHU_FILENAME, QuranConstants.BISMILLAH_FILENAME)) {
                File(file.parentFile, intro).writeBytes(silence(if (intro == QuranConstants.AUDHU_FILENAME) 4 else 1))
            }
        }
    }

    private val model by lazy { ViewModelProvider(composeRule.activity)[PlayerViewModel::class.java] }
    private val items = mutableListOf<String?>()
    private lateinit var player: ExoPlayer

    /** Plays, and from here on [items] is what the player has held. */
    private fun play(start: () -> Unit) {
        awaitTag(TAG_EXPAND_PANEL)
        composeRule.runOnIdle { model.setRepeatMode(RepeatMode.OFF); start() }
        composeRule.waitUntil(40000) { model.uiState.value.isPlaying }
        composeRule.runOnIdle {
            val service = PlayerStateHolder::class.java.getDeclaredField("service").apply { isAccessible = true }.get(PlayerStateHolder)!!
            player = service.javaClass.getDeclaredField("player").apply { isAccessible = true }.get(service) as ExoPlayer
            items += player.currentMediaItem?.mediaId
            player.addListener(object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { items += mediaItem?.mediaId }
            })
        }
    }

    private fun playUntil(globalId: Int) {
        var stops = 0
        try {
            composeRule.waitUntil(60000) {
                // System UI, still tidying away the last test's notification on a slow device, may stop
                // the player. A student would press Play, which must carry on from there.
                composeRule.runOnUiThread {
                    if (player.playbackState == Player.STATE_IDLE && player.playerError == null && stops < 3) {
                        stops++
                        model.playWithServiceForUi()
                    }
                    items.lastOrNull() == globalId.toString() && model.uiState.value.introLabel == null
                }
            }
        } catch (e: ComposeTimeoutException) {
            val state = composeRule.runOnIdle {
                "at ${player.currentMediaItem?.mediaId} ${player.currentPosition}/${player.duration}, state ${player.playbackState}, " +
                    "playWhenReady ${player.playWhenReady}, pauseAtEnd ${player.pauseAtEndOfMediaItems}, error ${player.playerError}"
            }
            throw AssertionError("stuck $state, after $stops stops and $items", e)
        }
        composeRule.runOnIdle { model.pause() }
        println("SurahChangeTest: the system stopped the player $stops times")
    }

    @Test fun nothing_of_the_next_surah_is_played_before_its_intro() {
        play { model.playWithServiceForUi() }
        assertEquals(ids[0], model.uiState.value.currentTrack!!.globalId)
        playUntil(ids.last())
        val ayah = ids.map { it.toString() }
        // After an intro the queue is loaded afresh, so the ayah it introduced is reported then.
        assertEquals(
            listOf("audhubillah", "bismillah", ayah[0], ayah[1], ayah[2], "bismillah", ayah[3], ayah[4], "bismillah", ayah[5]),
            items.toList(),
        )
    }

    @Test fun next_into_another_surah_says_bismillah_and_not_audhu_again() {
        play { model.playSurahFrom(111, 5) }
        playUntil(ids[2])
        items.clear()
        composeRule.runOnIdle { model.next() }
        playUntil(ids[3])
        // The new surah is loaded, held while Bismillah is said, and loaded again to play.
        assertEquals(listOf(ids[3].toString(), "bismillah", ids[3].toString()), items.toList())
    }
}
