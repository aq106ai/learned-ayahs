package com.quran.learnedplayer.recite

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.ByteArrayDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.quran.learnedplayer.data.WordAudio
import com.quran.learnedplayer.data.WordAudioDownloader
import com.quran.learnedplayer.player.PlayerSettings

/**
 * Plays one word from the reciter's clips, or a stretch of the student's own voice. One thing at a
 * time: starting one stops the other.
 */
interface ReciteClips {
    val playing: Boolean

    /** [then] runs once it has been played, or could not be; not if it was stopped. */
    fun word(surah: Int, ayah: Int, word: Int, then: () -> Unit = {})
    fun own(voice: OwnVoice)
    fun stop()
    fun release()
}

/** A small player of its own, so that the main queue is never disturbed. */
class PlayerClips(private val context: Context, private val onFailure: (own: Boolean) -> Unit) : ReciteClips {
    private val main = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var running: Any? = null

    override val playing get() = running != null

    override fun word(surah: Int, ayah: Int, word: Int, then: () -> Unit) {
        val item = WordAudio.item(PlayerSettings.wordReciter, surah, ayah, word)
        val saved = WordAudioDownloader(context).localFileFor(item).takeIf { it.length() > 0 }
        start(own = false, limitMs = CLIP_MS, then) {
            setMediaItem(MediaItem.fromUri(if (saved != null) Uri.fromFile(saved) else Uri.parse(item.remoteUrl)))
        }
    }

    @OptIn(UnstableApi::class)
    override fun own(voice: OwnVoice) = start(own = true, limitMs = 0, {}) {
        // From memory: the student's voice is never written to a file.
        setMediaSource(ProgressiveMediaSource.Factory { ByteArrayDataSource(voice.wav) }.createMediaSource(MediaItem.fromUri("memory:voice")))
    }

    private fun start(own: Boolean, limitMs: Long, then: () -> Unit, load: ExoPlayer.() -> Unit) {
        stop()
        val mine = Any()
        running = mine
        val p = player ?: ExoPlayer.Builder(context)
            // No focus of its own: while listening the microphone holds it, and losing it there means a call.
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), false)
            .build().also { player = it }
        fun over() {
            if (running !== mine) return
            stop()
            then()
        }
        p.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (running !== mine) p.removeListener(this)
                else if (playbackState == Player.STATE_ENDED) over()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (running !== mine) return
                onFailure(own)
                over()
            }
        })
        p.load()
        p.prepare()
        p.play()
        if (limitMs > 0) main.postAtTime({ over() }, mine, SystemClock.uptimeMillis() + limitMs) // postDelayed takes a token from API 28
    }

    override fun stop() {
        running?.let { main.removeCallbacksAndMessages(it) }
        running = null
        player?.stop()
        player?.clearMediaItems()
    }

    override fun release() {
        stop()
        player?.release()
        player = null
    }

    private companion object {
        /** A word's clip that has not ended by now is not going to. */
        const val CLIP_MS = 6_000L
    }
}
