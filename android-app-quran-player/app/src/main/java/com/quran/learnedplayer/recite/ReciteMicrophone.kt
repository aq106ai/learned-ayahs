package com.quran.learnedplayer.recite

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat

/** Everything here is called, and answers, on the main thread. */
interface Microphone {
    fun allowed(): Boolean

    /**
     * Opens it, or throws [ReciteFailure] ("denied" or "busy"). [onLost]: the system took the sound
     * away (a call, another app). The student's voice only ever goes to [onSamples].
     */
    fun open(onSamples: (ShortArray) -> Unit, onLost: (code: String) -> Unit): Open

    interface Open {
        /** Safe to call more than once. */
        fun release()
    }
}

/**
 * The phone's microphone. It holds the audio focus while open, which silences other apps and is how
 * a call, an alarm or another player says that it needs the sound.
 */
class PhoneMicrophone(private val context: Context) : Microphone {
    override fun allowed() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // checked by allowed(); a revoked one throws or fails to start
    override fun open(onSamples: (ShortArray) -> Unit, onLost: (code: String) -> Unit): Microphone.Open {
        if (!allowed()) throw ReciteFailure("denied")
        val main = Handler(Looper.getMainLooper())
        val audio = context.getSystemService(AudioManager::class.java)
        val open = OpenMicrophone(main, audio, onSamples, onLost)
        // Not GAIN_TRANSIENT_EXCLUSIVE: with it, an incoming call does not ring aloud.
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            // A message's ping only asks others to be quieter (CAN_DUCK); it does not end a recitation.
            .setOnAudioFocusChangeListener(
                { if (it == AudioManager.AUDIOFOCUS_LOSS || it == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) open.lost() },
                main,
            )
            .build()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) throw ReciteFailure("busy")
        open.onRelease = { audio.abandonAudioFocusRequest(focus) }
        try {
            val least = AudioRecord.getMinBufferSize(RECITE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            // VOICE_RECOGNITION: without the clean-up filters meant for calls, which distort recitation.
            val record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, RECITE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                maxOf(least * 2, RECITE_RATE * 2), // a second, so that a busy moment loses nothing
            )
            open.record = record
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) throw ReciteFailure("busy")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) open.watchForSilencing()
            open.start()
        } catch (e: Exception) {
            open.release()
            throw e as? ReciteFailure ?: ReciteFailure("busy", e.message ?: "busy")
        }
        return open
    }

    private class OpenMicrophone(
        private val main: Handler,
        private val audio: AudioManager,
        private val onSamples: (ShortArray) -> Unit,
        private val onLost: (String) -> Unit,
    ) : Microphone.Open {
        var record: AudioRecord? = null
        var onRelease: () -> Unit = {}
        @Volatile private var released = false
        private var reader: Thread? = null

        fun start() {
            val from = record!!
            reader = Thread({ read(from) }, "recite-mic").apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
        }

        /** The reader owns the end of the recorder: releasing it under a running read() can crash. */
        private fun read(from: AudioRecord) {
            while (!released) {
                val block = ShortArray(BLOCK)
                val n = from.read(block, 0, BLOCK)
                if (n < 0) {
                    main.post { lost("lost") }
                    break
                }
                // A call also takes the focus; this is for phones where that comes late, or not at all.
                // One that rings silently does neither, and does not disturb a recitation until answered.
                if (audio.mode in CALLS) {
                    main.post { lost() }
                    break
                }
                if (n > 0) main.post { if (!released) onSamples(if (n == BLOCK) block else block.copyOf(n)) }
            }
            while (!released) Thread.sleep(20)
            from.release()
        }

        fun lost(code: String = "interrupted") {
            if (!released) onLost(code)
        }

        /** Android 10+ gives silence, not an error, to an app that lost the microphone. */
        @RequiresApi(Build.VERSION_CODES.Q)
        fun watchForSilencing() {
            record!!.registerAudioRecordingCallback(
                { main.post(it) },
                object : AudioManager.AudioRecordingCallback() {
                    override fun onRecordingConfigChanged(configs: List<AudioRecordingConfiguration>) {
                        if (configs.any { it.isClientSilenced }) lost(if (audio.mode in CALLS) "interrupted" else "silenced")
                    }
                },
            )
        }

        override fun release() {
            if (released) return
            released = true
            // Stopping at once turns the system's microphone light off; read() then returns.
            runCatching { record?.stop() }
            if (reader == null) record?.release()
            onRelease()
        }
    }

    private companion object {
        const val BLOCK = 1365 // some 85 ms: the web microphone's block
        val CALLS = setOf(AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION)
    }
}
