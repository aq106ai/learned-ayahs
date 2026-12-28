package com.quran.learnedplayer.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.quran.learnedplayer.player.PlayerSettings
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Each reciter's files stay in that reciter's folder.
 *
 * The folder was the chosen reciter's at the moment of saving, while the address came with the ayah. Someone
 * who changed reciter during "Save learned ayahs for offline" was left with the old voice saved as the new one.
 */
@RunWith(RobolectricTestRunner::class)
class AudioDownloaderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val downloader = AudioDownloader(context)
    private val mp3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 4)

    private fun folder(reciter: Reciter) = File(context.filesDir, "audio/${reciter.folder}")

    @Before
    fun setUp() {
        PlayerSettings.init(context)
        PlayerSettings.reciter = Reciter.MAHER_AL_MUAIQLY
    }

    @After
    fun tearDown() {
        PlayerSettings.reciter = Reciter.DEFAULT
        File(context.filesDir, "audio").deleteRecursively()
    }

    @Test
    fun `an ayah is saved under its own reciter after the choice has changed`() {
        val maher = QueueBuilder.surahAllAyahs(112).first()
        PlayerSettings.reciter = Reciter.AL_HUSARY
        assertEquals(File(folder(Reciter.MAHER_AL_MUAIQLY), "112001.mp3"), downloader.localFileFor(maher))
        assertEquals(File(folder(Reciter.AL_HUSARY), "112001.mp3"), downloader.localFileFor(QueueBuilder.surahAllAyahs(112).first()))
    }

    @Test
    fun `a file saved by one reciter is not taken for another's`() = runBlocking {
        val maher = QueueBuilder.surahAllAyahs(112).first()
        PlayerSettings.reciter = Reciter.AL_HUSARY
        val husary = QueueBuilder.surahAllAyahs(112).first()
        val file = File(folder(Reciter.AL_HUSARY), "112001.mp3").apply { parentFile!!.mkdirs(); writeBytes(mp3) }
        assertNull(downloader.attachLocalPathsSync(listOf(maher)).single().localPath)
        // Both at once, as while a new list is being built.
        assertEquals(listOf(null, file.path), downloader.attachLocalPathsSync(listOf(maher, husary)).map { it.localPath })
    }
}
