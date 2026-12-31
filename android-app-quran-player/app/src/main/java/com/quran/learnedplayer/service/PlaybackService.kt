package com.quran.learnedplayer.service

import com.quran.learnedplayer.ui.i18n.tx
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.quran.learnedplayer.MainActivity
import com.quran.learnedplayer.R
import com.quran.learnedplayer.data.WordSync
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.LibraryRepository
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.data.QueueBuilder
import com.quran.learnedplayer.data.WordAudio
import com.quran.learnedplayer.data.WordAudioDownloader
import com.quran.learnedplayer.player.PlaybackMode
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.player.RepeatMode
import com.quran.learnedplayer.player.playbackModeLabel
import java.io.File
import kotlinx.coroutines.runBlocking

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var player: ExoPlayer? = null
    private var mediaSession: MediaSession? = null

    /** The active ayah queue currently loaded into the player (or navigated in word mode). */
    private var tracks: List<AyahTrack> = emptyList()
    private var mode: PlaybackMode = PlaybackMode.DEFAULT
    private var repeatMode: RepeatMode = RepeatMode.DEFAULT
    // Snapshot settings only when applying a command: callbacks must describe the loaded audio.
    private var wordPlayback = false
    private var wordClips = false
    private var repeatWord = false
    private var wordUnavailable = false
    private val unitRepeat: Boolean get() = if (wordPlayback) repeatWord else repeatMode == RepeatMode.AYAH
    private var currentSurah: Int = 1

    /** Word clips for the current ayah when [mode] is WORD_BY_WORD and clips are on. */
    private var wordItems: List<WordAudio> = emptyList()
    private var wordAyahIndex: Int = 0

    /** Word timestamps inside the ayah MP3 when Play → Word by word uses the original reciter. */
    private var ayahSeekSegments: List<LongRange> = emptyList()
    private var ayahSeekWordIndex: Int = 0
    private var ayahSeekWordCount: Int = 0

    private fun usingWordClips(): Boolean =
        wordPlayback && wordClips

    private fun ayahSeekActive(): Boolean =
        wordPlayback && !wordClips

    private val quranData by lazy { QuranDataRepository(this) }
    private val wordDownloader by lazy { WordAudioDownloader(this) }

    /** The full learned ("master") list, used to derive surah queues. */
    private val master: List<AyahTrack>
        get() = PlaylistStore.latest?.tracks ?: emptyList()

    private enum class IntroStep { NONE, AUDHU, BISMILLAH }

    private var introStep = IntroStep.NONE
    private var introResumeIndex = 0

    /** Stops a single bad clip from skipping into the next one, which fails the same way. */
    private var playerErrorBurst = 0

    private fun resolveIntroUri(filename: String, remoteUrl: String): Uri {
        val local = File(filesDir, "audio/${QuranConstants.RECITER_FOLDER}/$filename")
        return if (local.exists() && local.length() > 0L) {
            Uri.fromFile(local)
        } else {
            Uri.parse(remoteUrl)
        }
    }

    private fun audhuMediaItem(): MediaItem = introMediaItem(
        title = tx("A'udhu Billah"),
        filename = QuranConstants.AUDHU_FILENAME,
        remoteUrl = QuranConstants.AUDHU_URL,
        mediaId = "audhubillah",
    )

    private fun bismillahMediaItem(): MediaItem = introMediaItem(
        title = tx("Bismillah"),
        filename = QuranConstants.BISMILLAH_FILENAME,
        remoteUrl = QuranConstants.BISMILLAH_URL,
        mediaId = "bismillah",
    )

    private fun introMediaItem(
        title: String,
        filename: String,
        remoteUrl: String,
        mediaId: String,
    ): MediaItem =
        MediaItem.Builder()
            .setUri(resolveIntroUri(filename, remoteUrl))
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(PlayerSettings.reciter.displayName)
                    .build(),
            )
            .build()

    /** A session (the life of this service) opens with A'udhu Billah and Bismillah, once. */
    private var sessionOpened = false

    /**
     * The clip that comes before [track], if any. The opening goes before whichever ayah the
     * session is [starting] with; playback already under way waits for a surah's start to say it.
     * After that, Bismillah goes before every surah that has one.
     */
    private fun introFor(track: AyahTrack?, starting: Boolean = false): IntroStep = when {
        wordPlayback || track == null -> IntroStep.NONE
        !sessionOpened && (starting || track.ayah == 1) -> IntroStep.AUDHU
        track.ayah == 1 && takesBismillah(track) -> IntroStep.BISMILLAH
        else -> IntroStep.NONE
    }

    /** At-Tawbah is recited without Bismillah, and 1:1 is the Bismillah: the clip would say it twice. */
    private fun takesBismillah(track: AyahTrack) =
        track.surah != QuranConstants.NO_BISMILLAH_SURAH && !(track.surah == 1 && track.ayah == 1)

    /** The item playback will run on into, when it is an ayah 1 that needs its intro first; else null. */
    private fun introAhead(): Int? {
        val p = player ?: return null
        if (introStep != IntroStep.NONE || unitRepeat) return null
        return p.nextMediaItemIndex.takeIf {
            it != C.INDEX_UNSET && it != p.currentMediaItemIndex && introFor(tracks.getOrNull(it)) != IntroStep.NONE
        }
    }

    /**
     * Items run on without a gap, so by the time [Player.Listener.onMediaItemTransition] reports an
     * ayah 1, its first sound is already at the speaker, heard before the intro. So the player
     * itself stops at the end of the ayah before, and `onPlayWhenReadyChanged` starts the intro.
     * Set as an item starts, not near its end: ExoPlayer re-seeks if it has read ahead by then.
     */
    private fun updatePauseBeforeIntro() {
        player?.pauseAtEndOfMediaItems = introAhead() != null
    }

    private fun currentTrack(): AyahTrack? =
        if (wordPlayback) {
            tracks.getOrNull(wordAyahIndex)
        } else {
            tracks.getOrNull(player?.currentMediaItemIndex ?: 0)
        }

    private val handler = Handler(Looper.getMainLooper())

    /** True while playback is paused in the revision-mode gap between repeats. */
    private var revisionGapPending = false

    /**
     * True from the moment [parkForRevisionGap] seeks to 0 until playback actually
     * resumes. [play] must consult this — position 0 here means "just finished a
     * repeat, waiting," not "ayah 1 starting fresh," so it must not replay the
     * A'udhu/Bismillah intro the way a genuine fresh start would.
     */
    private var revisionGapParked = false

    private val revisionGapResume = Runnable {
        revisionGapPending = false
        revisionGapParked = false
        player?.play()
    }

    private fun cancelRevisionGap() {
        revisionGapParked = false
        if (!revisionGapPending) return
        revisionGapPending = false
        handler.removeCallbacks(revisionGapResume)
    }

    private val progressTicker = object : Runnable {
        override fun run() {
            val current = player ?: return
            pushProgress(current)
            maybeCutAtAyahEnd(current)
            maybeParkBeforeRevisionRepeat(current)
            maybeParkAtWordEnd(current)
            if (current.isPlaying) {
                handler.postDelayed(this, nextTickDelay(current))
            }
        }
    }

    /**
     * Pauses just *before* REPEAT_MODE_ONE would naturally loop the ayah, instead of
     * reacting to the loop after the fact: by the time `onMediaItemTransition(REASON_REPEAT)`
     * fires, ExoPlayer has already started rendering audio from position 0 of the new
     * loop, so `pause()` there can't un-play the sliver of audio already sent to the
     * speaker — audible as the first word restarting before the gap silence kicks in.
     * Checking a few ticks ahead avoids that entirely; `onMediaItemTransition`'s
     * REASON_REPEAT handling stays as a fallback for the rare case duration isn't
     * known yet (e.g. very early in playback).
     */
    /** This ayah's own timings, looked up once per ayah for [ayahEndMs]. */
    private var endTimings: Pair<Int, List<LongRange>?>? = null

    /**
     * Where the playing ayah ends in its file when the file runs on past it
     * ([WordSync.ayahEndMs]), else null. Whole-ayah items only: not intros, not word clips.
     */
    private fun ayahEndMs(p: Player): Long? {
        if (introStep != IntroStep.NONE || (wordPlayback && !ayahSeekActive())) return null
        val track = currentTrack() ?: return null
        val duration = p.duration
        if (duration <= 0L || duration == C.TIME_UNSET) return null
        val timings = endTimings?.takeIf { it.first == track.globalId }?.second
            ?: quranData.timingsFor(PlayerSettings.reciter, track.surah, track.ayah)
                .also { endTimings = track.globalId to it }
        return WordSync.ayahEndMs(timings, duration)
    }

    /**
     * Past the end of an ayah whose file runs on (see [ayahEndMs]): carry on exactly as if the
     * file had ended there. A repeating ayah starts again (after its pause); otherwise the
     * player is moved to the item's end, so its own transition to the next ayah, the queue's
     * end or a surah change happens as usual.
     */
    private fun maybeCutAtAyahEnd(p: Player) {
        if (wordPlayback || !p.isPlaying || revisionGapPending) return
        val end = ayahEndMs(p) ?: return
        if (p.currentPosition < end) return
        if (unitRepeat) {
            if (PlayerSettings.revisionDelaySeconds > 0) parkForRevisionGap() else p.seekTo(0)
        } else {
            // Not by way of the item's end when an intro is next: the player is to stop there (see
            // updatePauseBeforeIntro), and this check would seek it back before it could, for ever.
            val next = introAhead()
            if (next != null) {
                beginSurahIntro(next)
            } else if (p.currentPosition < p.duration - PROGRESS_INTERVAL_MS) {
                // Once: at the end already, seeking again on every tick would keep a slow phone from
                // ever reaching the next ayah.
                p.seekTo(p.currentMediaItemIndex, p.duration)
            }
        }
    }

    private fun maybeParkBeforeRevisionRepeat(p: Player) {
        if (ayahSeekActive()) return
        if (!unitRepeat || introStep != IntroStep.NONE) return
        if (PlayerSettings.revisionDelaySeconds <= 0) return
        if (!p.isPlaying) return
        val duration = p.duration
        if (duration <= REVISION_GAP_LEAD_MS * 2 || duration == C.TIME_UNSET) return
        if (duration - p.currentPosition <= REVISION_GAP_LEAD_MS) {
            parkForRevisionGap()
        }
    }

    private var playerListener: Player.Listener = newPlayerListener()

    private fun newPlayerListener() = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            PlayerStateHolder.updatePlaying(isPlaying)
            updateNotification()
            if (isPlaying) {
                startProgressTicker()
            } else {
                stopProgressTicker()
                scheduleForegroundCheck()
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                val p = player ?: return
                val next = introAhead()
                val atEnd = p.duration == C.TIME_UNSET || p.currentPosition >= p.duration - PROGRESS_INTERVAL_MS
                if (next != null && atEnd) {
                    beginSurahIntro(next)
                    return
                }
                // Repeat, word playback or the place in the queue changed as the player was
                // stopping: carry on as that change asks.
                when {
                    wordPlayback -> Unit
                    unitRepeat -> p.seekTo(0)
                    atEnd -> p.seekToNextMediaItem()
                }
                p.play()
                return
            }
            // Headphones unplugged, or another app took the audio for good: ExoPlayer pauses
            // itself. That pause is the user's, so a queued revision-gap resume must not restart
            // playback behind their back (or over the other app).
            if (!playWhenReady && (
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY ||
                        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS
                    )
            ) {
                cancelRevisionGap()
                scheduleForegroundCheck()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (introStep != IntroStep.NONE) {
                // The player is holding an intro clip, not a queue item — keep the UI
                // pointing at the ayah the intro belongs to.
                PlayerStateHolder.updateIndex(introResumeIndex)
                updateNotification()
                return
            }
            if (wordPlayback) {
                if (usingWordClips()) {
                    val wordIndex = player?.currentMediaItemIndex ?: 0
                    PlayerStateHolder.updateWordIndex(wordIndex, wordItems.size)
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT &&
                        unitRepeat &&
                        PlayerSettings.revisionDelaySeconds > 0
                    ) {
                        parkForRevisionGap()
                    }
                }
                updateNotification()
                return
            }
            val index = player?.currentMediaItemIndex ?: 0
            PlayerStateHolder.updateIndex(index)

            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT && repeatMode == RepeatMode.AYAH) {
                // REPEAT_MODE_ONE just looped the same ayah — optionally hold here so
                // the user has think-time (or can press Next) before it plays again.
                if (PlayerSettings.revisionDelaySeconds > 0) {
                    parkForRevisionGap()
                }
                updateNotification()
                return
            }

            val track = tracks.getOrNull(index)
            if (
                introFor(track) != IntroStep.NONE &&
                player?.playWhenReady == true &&
                (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK
                    )
            ) {
                player?.pause()
                beginSurahIntro(index)
                updateNotification()
                return
            }
            updateNotification()
        }

        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            if (introStep != IntroStep.NONE) {
                // Intro clip failed to load (e.g. offline and not cached) — skip it
                // and play the ayah itself instead of freezing playback. Loading is retried while
                // paused too, and a pause must stick.
                finishIntroAndResume(play = player?.playWhenReady == true)
                return
            }
            pause()
            PlayerStateHolder.setError(tx("Audio unavailable. Connect to the internet or download this audio, then press Play to retry."))
        }

        override fun onEvents(player: Player, events: Player.Events) {
            pushStarting()
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_REPEAT_MODE_CHANGED,
                )
            ) {
                updatePauseBeforeIntro()
            }
            if (events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_PLAYBACK_STATE_CHANGED,
                    Player.EVENT_IS_PLAYING_CHANGED,
                )
            ) {
                pushProgress(player)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) playerErrorBurst = 0
            if (playbackState != Player.STATE_ENDED) return
            if (introStep != IntroStep.NONE) {
                when (introStep) {
                    IntroStep.AUDHU -> {
                        val track = tracks.getOrNull(introResumeIndex)
                        if (track != null && takesBismillah(track)) {
                            startIntroBismillah()
                        } else {
                            finishIntroAndResume()
                        }
                    }
                    IntroStep.BISMILLAH -> finishIntroAndResume()
                    IntroStep.NONE -> Unit
                }
                return
            }
            if (wordPlayback) {
                if (usingWordClips()) onWordPlaylistEnded() else onAyahSeekWordEnded()
            }
        }
    }

    /**
     * After REPEAT_MODE_ONE loops an ayah in revision mode: stay at position 0, silent
     * for [PlayerSettings.revisionDelaySeconds], then play again.
     */
    private fun parkForRevisionGap() {
        val p = player ?: return
        handler.removeCallbacks(revisionGapResume)
        val gapMs = PlayerSettings.revisionDelaySeconds * 1000L
        if (gapMs > 0) {
            // Set before pausing: the pause's own callbacks must already see the gap, so the
            // session counts as still going (no notification flip, no leaving the foreground).
            revisionGapPending = true
            revisionGapParked = true
            p.pause()
        }
        // With no gap the repeat simply seeks back while playing — pausing for zero seconds only
        // made the player flicker paused/playing (and re-post the notification) on every repeat.
        if (ayahSeekActive()) {
            val start = ayahSeekSegments.getOrNull(ayahSeekWordIndex)?.first ?: 0L
            p.seekTo(start)
            PlayerStateHolder.updateWordIndex(ayahSeekWordIndex, ayahSeekWordCount)
        } else if (wordPlayback && wordItems.isNotEmpty()) {
            val idx = p.currentMediaItemIndex.coerceIn(0, wordItems.lastIndex)
            p.seekTo(idx, 0L)
            PlayerStateHolder.updateWordIndex(idx, wordItems.size)
        } else {
            p.seekTo(0)
        }
        val duration = p.duration
        PlayerStateHolder.updateProgress(
            0L,
            if (duration > 0 && duration != C.TIME_UNSET) duration else 0L,
        )
        if (gapMs > 0) {
            handler.postDelayed(revisionGapResume, gapMs)
        } else {
            revisionGapPending = false
            revisionGapParked = false
            p.play()
        }
        updateNotification()
    }

    private fun pushProgress(player: Player) {
        if (introStep != IntroStep.NONE) {
            PlayerStateHolder.updateProgress(0L, 0L)
            return
        }
        val duration = player.duration
        // An ayah whose file runs on is as long as the ayah, not the file.
        val shown = ayahEndMs(player) ?: duration
        PlayerStateHolder.updateProgress(
            positionMs = player.currentPosition.coerceAtLeast(0L).coerceAtMost(maxOf(shown, 0L)),
            durationMs = if (shown > 0 && shown != C.TIME_UNSET) shown else 0L,
        )
    }

    /**
     * Normally a tick every [PROGRESS_INTERVAL_MS]. While words are cut from the ayah audio, the
     * next tick lands on the current word's end instead: at a fixed 250 ms a word could run up
     * to a quarter of a second into the next one before it was stopped, and a run of short
     * words would leave the word counter (and the highlight, and the next press of Next) behind
     * the recitation.
     */
    private fun nextTickDelay(p: Player): Long {
        if (!ayahSeekActive()) return PROGRESS_INTERVAL_MS
        val untilEnd = (wordCutAt() ?: return PROGRESS_INTERVAL_MS) - p.currentPosition
        return untilEnd.coerceIn(MIN_TICK_MS, PROGRESS_INTERVAL_MS)
    }

    /**
     * Where [maybeParkAtWordEnd] cuts the current word: just before the next word's onset, but
     * never before the word has played [MIN_WORD_PLAY_MS]. The ticker aims at this same point;
     * aiming at the onset alone, it spun every [MIN_TICK_MS] through short words.
     */
    private fun wordCutAt(): Long? {
        val seg = ayahSeekSegments.getOrNull(ayahSeekWordIndex) ?: return null
        // The last word plays to the file's end, unless the file runs on past the ayah.
        val nextOnset = ayahSeekSegments.getOrNull(ayahSeekWordIndex + 1)?.first
            ?: return player?.let { p -> WordSync.ayahEndMs(ayahSeekSegments, p.duration.takeIf { it != C.TIME_UNSET } ?: 0L) }
        return maxOf(nextOnset - WORD_END_LEAD_MS, seg.first + MIN_WORD_PLAY_MS)
    }

    private fun startProgressTicker() {
        handler.removeCallbacks(progressTicker)
        handler.post(progressTicker)
    }

    private fun stopProgressTicker() {
        handler.removeCallbacks(progressTicker)
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        val exoPlayer = ExoPlayer.Builder(this)
            // Ask for audio focus like any media app: pause for a call or another player, and
            // let navigation prompts duck us.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // Pause when headphones are unplugged instead of carrying on through the speaker.
            .setHandleAudioBecomingNoisy(true)
            // Keep the CPU and Wi-Fi awake while streaming with the screen off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
            .apply { addListener(playerListener) }
        player = exoPlayer
        mediaSession = MediaSession.Builder(this, SessionPlayer(exoPlayer)).build()
        PlayerStateHolder.attachService(this)
    }

    /**
     * Player exposed to the MediaSession, so transport commands from external
     * controllers — Bluetooth (AVRCP), lockscreen / system media controls,
     * Android Auto, watches — go through the service's mode-aware methods, the
     * same path as the on-screen and notification buttons. Raw ExoPlayer calls
     * would bypass the revision gap and surah-intro handling, and ExoPlayer's
     * seekToPrevious() merely restarts the current item once it is >3s in —
     * which in looping revision mode makes the previous button feel dead.
     */
    private inner class SessionPlayer(player: Player) : ForwardingPlayer(player) {
        override fun play() = this@PlaybackService.play()

        override fun pause() = this@PlaybackService.pause()

        override fun setPlayWhenReady(playWhenReady: Boolean) {
            if (playWhenReady) this@PlaybackService.play() else this@PlaybackService.pause()
        }

        override fun seekToNext() = skipNext()

        override fun seekToNextMediaItem() = skipNext()

        override fun seekToPrevious() = skipPrevious()

        override fun seekToPreviousMediaItem() = skipPrevious()

        override fun seekTo(positionMs: Long) = this@PlaybackService.seekTo(positionMs)

        override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
            // A scrub within the current item is a position seek; anything else
            // is a queue jump and must go through the service (which reloads the
            // queue if an intro clip is currently occupying the player).
            if (introStep == IntroStep.NONE && mediaItemIndex == currentMediaItemIndex) {
                this@PlaybackService.seekTo(positionMs)
            } else {
                this@PlaybackService.seekTo(mediaItemIndex)
            }
        }

        override fun seekToDefaultPosition(mediaItemIndex: Int) =
            this@PlaybackService.seekTo(mediaItemIndex)

        override fun stop() {
            // Stop must stick: never let a pending revision-gap resume restart us.
            cancelRevisionGap()
            super.stop()
        }

        // While a surah intro plays, the underlying player holds a single-item
        // playlist, which would strip next/previous from the session and make
        // Bluetooth buttons dead during the intro. Whenever a queue is loaded,
        // keep them advertised — skipNext/skipPrevious handle every state.
        override fun getAvailableCommands(): Player.Commands {
            val commands = super.getAvailableCommands()
            if (tracks.isEmpty()) return commands
            return commands.buildUpon()
                .addAll(
                    Player.COMMAND_SEEK_TO_NEXT,
                    Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    Player.COMMAND_SEEK_TO_PREVIOUS,
                    Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                )
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            getAvailableCommands().contains(command)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onDestroy() {
        cancelRevisionGap()
        stopProgressTicker()
        handler.removeCallbacks(demoteIfIdle)
        PlayerStateHolder.detachService()
        mediaSession?.release()
        mediaSession = null
        player?.release()
        player = null
        super.onDestroy()
    }

    /**
     * Media3 would post its own media notification — under the same id as ours, overwriting it on
     * every player event — and start and stop the foreground service behind our back. This
     * service owns both instead (see [updateNotification] and [promoteToForeground]), so the
     * default is switched off here.
     */
    override fun onUpdateNotification(session: MediaSession, startInForegroundRequired: Boolean) = Unit

    /** Swiping the app away while nothing is playing ends the service and its notification. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!playbackOngoing()) {
            notificationActive = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent == null) {
            // Restarted by the system after the process died. There is nothing to resume, and
            // promoting to the foreground from here is refused on Android 12+ — the crash loop
            // this used to cause. Leave quietly.
            if (!playbackOngoing()) stopSelf()
            return START_NOT_STICKY
        }
        handleCommand(intent)
        // Commands come from the app's own UI and notification; a restart without one (see
        // above) has nothing to do, so the system must not restart this service on its own.
        return START_NOT_STICKY
    }

    /** Carries out one command from the app (see [PlayerStateHolder.deliverCommand]). */
    fun handleCommand(intent: Intent) {
        ensureMasterList()
        when (intent.action) {
            ACTION_LOAD_PLAYLIST -> {
                val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, false)
                val requestedMode = readMode(intent)
                val requestedRepeat = readRepeat(intent)
                val requestedSurah = intent.getIntExtra(EXTRA_SURAH, 0)
                // Read the position now, not when the app sent this: a Next pressed while the
                // service was starting has moved it since (PlayerStateHolder persists every move),
                // and loading the position from before would undo the press.
                val startGlobal = intent.getIntExtra(EXTRA_START_GLOBAL, 0)
                    .let { if (it == START_FROM_LAST_POSITION) PlayerSettings.lastGlobalId else it }
                // Full surah builds its queue from the surah, not the learned list, so it plays
                // for someone who has marked nothing yet — tapping an ayah to hear its surah.
                if (master.isNotEmpty() || requestedMode == PlaybackMode.FULL_SURAH) {
                    loadForMode(
                        requestedMode, requestedRepeat, requestedSurah, startGlobal,
                        persistMode = intent.getBooleanExtra(EXTRA_PERSIST_MODE, true),
                        startWord = intent.getIntExtra(EXTRA_START_WORD, -1),
                    )
                    if (autoPlay) startPlaying()
                }
            }
            ACTION_SET_MODE -> {
                val requestedMode = readMode(intent)
                val requestedRepeat = readRepeat(intent)
                val requestedSurah = intent.getIntExtra(EXTRA_SURAH, 0)
                val startGlobal = intent.getIntExtra(EXTRA_START_GLOBAL, currentGlobalId())
                val autoPlay = intent.getBooleanExtra(EXTRA_AUTO_PLAY, false)
                val persistMode = intent.getBooleanExtra(EXTRA_PERSIST_MODE, true)
                val wasPlaying = playbackOngoing()
                loadForMode(
                    requestedMode, requestedRepeat, requestedSurah, startGlobal,
                    persistMode = persistMode,
                    keepPosition = intent.getBooleanExtra(EXTRA_KEEP_POSITION, false),
                    startWord = intent.getIntExtra(EXTRA_START_WORD, -1),
                )
                if (wasPlaying || autoPlay) startPlaying()
            }
            ACTION_NOTIF_PREV -> skipPrevious()
            ACTION_NOTIF_NEXT -> skipNext()
            ACTION_NOTIF_PLAY_PAUSE -> {
                // "Going on", like the button's label: during a revision gap it reads Pause.
                if (playbackOngoing()) pause() else play()
            }
            ACTION_NOTIF_DISMISSED -> notificationActive = false
        }
        pushStarting() // also when the command led to nothing: the app shows it as starting from the press
        updateNotification()
    }

    /** Asked to play and still loading the sound, which the app shows round its Play button. */
    private fun pushStarting() {
        PlayerStateHolder.updateStarting(player?.let { it.playWhenReady && it.playbackState == Player.STATE_BUFFERING } == true)
    }

    /**
     * Whether a queue has been loaded yet. The service registers with [PlayerStateHolder] in
     * onCreate but loads only when its first command arrives; until then the app keeps driving
     * its own preview, or a Next pressed in between would go to an empty player and be lost.
     */
    @Volatile
    var hasLoadedQueue = false
        private set

    /** See [PlayerStateHolder.forgetLoadedQueue]. */
    internal fun forgetLoadedQueue() {
        hasLoadedQueue = false
        sessionOpened = false
    }

    /**
     * Builds and loads the queue for [requestedMode]/[requestedRepeat]. [requestedSurah] selects
     * the surah for surah-scoped queues (0 = derive from [startGlobal] / current ayah). Playback
     * starts at [startGlobal] if that ayah exists in the queue, otherwise at the first item.
     * [persistMode] saves the mode as the user's choice, so only a command from the app may ask for it:
     * the service's own reloads can be of a surah opened once. [keepPosition] goes on within the ayah
     * that was there, for a queue that changed around it. [startWord], from 0, is where words that play one at a time
     * begin, instead of at the one that was there.
     */
    private fun loadForMode(
        requestedMode: PlaybackMode,
        requestedRepeat: RepeatMode,
        requestedSurah: Int,
        startGlobal: Int,
        persistMode: Boolean = false,
        keepPosition: Boolean = false,
        startWord: Int = -1,
    ) {
        val keptMs = player?.takeIf {
            keepPosition && introStep == IntroStep.NONE && !wordPlayback && it.playbackState != Player.STATE_ENDED
        }?.currentPosition ?: 0L
        val oldGlobal = currentGlobalId()
        val oldWord = if (introStep != IntroStep.NONE) 0 else if (wordPlayback) { // a clip's position is no word's
            if (wordClips) player?.currentMediaItemIndex ?: 0 else ayahSeekWordIndex
        } else currentTrack()?.let { track ->
            quranData.timingsFor(PlayerSettings.reciter, track.surah, track.ayah)
                ?.indexOfLast { (player?.currentPosition ?: 0L) >= it.first }?.coerceAtLeast(0)
        } ?: 0
        val oldTrack = currentTrack()
        val resumeMs = if (wordPlayback && oldTrack != null) {
            quranData.timingsFor(PlayerSettings.reciter, oldTrack.surah, oldTrack.ayah)
                ?.getOrNull(oldWord)?.first ?: 0L
        } else player?.currentPosition ?: 0L
        val wasWordPlayback = wordPlayback
        player?.removeListener(playerListener)
        playerListener = newPlayerListener()
        stopProgressTicker()
        try {
        wordPlayback = PlayerSettings.wordPlayback
        wordClips = PlayerSettings.useWordClips
        repeatWord = PlayerSettings.repeatWord
        wordUnavailable = false
        hasLoadedQueue = true
        cancelRevisionGap()
        clearIntroState()
        endTimings = null // of the last reciter, whose ayah may end elsewhere
        playerErrorBurst = 0
        mode = requestedMode
        repeatMode = requestedRepeat
        // The session always moves to the requested mode; only the *saved* choice is conditional,
        // so a one-off jump into a surah can't quietly redefine what the user picked.
        if (persistMode) PlayerSettings.playbackMode = requestedMode
        PlayerSettings.repeatMode = requestedRepeat

        currentSurah = when {
            requestedSurah > 0 -> requestedSurah
            startGlobal > 0 -> surahOfGlobal(startGlobal)
            else -> QueueBuilder.learnedSurahs(master).firstOrNull() ?: 1
        }

        var queue = QueueBuilder.buildQueue(master, mode, repeatMode, currentSurah)
        if (queue.isEmpty()) {
            // Fallback: if a surah has no learned ayahs, fall back to the full learned list.
            queue = master
        } else if (mode == PlaybackMode.FULL_SURAH) {
            // Prefer already-downloaded files over streaming, same as any other queue.
            queue = attachLocalPaths(queue)
        }
        tracks = queue
        if (queue.isEmpty()) {
            player?.stop()
            player?.clearMediaItems()
            PlayerStateHolder.updateMode(mode, repeatMode)
            PlayerStateHolder.updateQueue(emptyList(), 0)
            return
        }

        val startIndex = startIndexFor(queue, startGlobal)

        if (wordPlayback) {
            applyLoopConfig()
            PlayerStateHolder.updateMode(mode, repeatMode)
            PlayerStateHolder.updateQueue(queue, startIndex)
            loadCurrentWordAyah(startIndex, startWord = if (startWord >= 0) startWord else if (oldGlobal == startGlobal) oldWord else 0, autoPlay = false)
            return
        }

        val current = player

        // Repeat OFF <-> AYAH share the same queue: keep the playback position and
        // just flip loop config instead of reloading (which restarts the ayah).
        if (!wasWordPlayback && current != null && queueMatchesPlayer(queue, current)) {
            applyLoopConfig()
            if (current.playbackState == Player.STATE_IDLE) current.prepare()
            val playerIndex = current.currentMediaItemIndex
            val resolvedIndex =
                if (startGlobal > 0 && queue.getOrNull(playerIndex)?.globalId != startGlobal && startIndex != playerIndex) {
                    current.seekTo(startIndex, 0L)
                    startIndex
                } else {
                    playerIndex
                }
            PlayerStateHolder.updateMode(mode, repeatMode)
            PlayerStateHolder.updateQueue(queue, resolvedIndex)
            return
        }

        current?.apply {
            val sameAyah = queue[startIndex].globalId == oldGlobal
            val startMs = when {
                wasWordPlayback && oldGlobal == startGlobal -> resumeMs
                sameAyah -> keptMs
                else -> 0L
            }
            setMediaItems(queue.map { it.toMediaItem() }, startIndex, startMs)
            applyLoopConfig()
            prepare()
        }

        PlayerStateHolder.updateMode(mode, repeatMode)
        PlayerStateHolder.updateQueue(queue, startIndex)
        } finally {
            player?.let {
                it.addListener(playerListener)
                updatePauseBeforeIntro()
                pushProgress(it)
                PlayerStateHolder.updatePlaying(it.isPlaying)
                pushStarting()
                if (it.isPlaying) startProgressTicker()
            }
        }
    }

    /**
     * The learned list normally arrives from the app's UI. A notification button pressed after the
     * process was gone starts the service on its own, with nothing loaded; build the list the
     * same way the app does rather than playing an empty queue.
     */
    private fun ensureMasterList() {
        if (PlaylistStore.latest != null) return
        PlaylistStore.latest = runBlocking {
            LibraryRepository(this@PlaybackService).buildLocalSnapshot(LearnedAyahsStore.learnedIds.value)
        }
    }

    /** Prefers cached local files over streaming for a synthesised (non-learned-list) queue. */
    private fun attachLocalPaths(queue: List<AyahTrack>): List<AyahTrack> =
        com.quran.learnedplayer.data.AudioDownloader(this).attachLocalPathsSync(queue)

    /** Exact match on [startGlobal], else the nearest earlier ayah (keeps position when the
     *  current ayah doesn't exist in the new queue, e.g. leaving a full-surah loop). */
    private fun startIndexFor(queue: List<AyahTrack>, startGlobal: Int): Int {
        if (startGlobal <= 0) return 0
        val exact = queue.indexOfFirst { it.globalId == startGlobal }
        if (exact >= 0) return exact
        return queue.indexOfLast { it.globalId < startGlobal }.coerceAtLeast(0)
    }

    private fun queueMatchesPlayer(queue: List<AyahTrack>, player: ExoPlayer): Boolean {
        if (queue.isEmpty() || player.mediaItemCount != queue.size) return false
        // Queues are ordered and duplicate-free, so first + last id identify them.
        return queue.indices.all { index ->
            val expected = queue[index].toMediaItem()
            val actual = player.getMediaItemAt(index)
            actual.mediaId == expected.mediaId && actual.localConfiguration?.uri == expected.localConfiguration?.uri
        }
    }

    private fun clearIntroState() {
        if (introStep == IntroStep.NONE) return
        introStep = IntroStep.NONE
        PlayerStateHolder.updateIntroLabel(null)
    }

    /**
     * Rebuilds the current surah queue (after a surah change crossing a FULL_SURAH boundary) and
     * starts from the first ayah, or the last when [startAtEnd] — landing a backward crossing on
     * the previous surah's final ayah, the way the word-by-word reader lands on edge crossings.
     */
    private fun reloadSurah(startAtEnd: Boolean = false) {
        var queue = QueueBuilder.buildQueue(master, mode, repeatMode, currentSurah)
        if (queue.isEmpty()) {
            queue = master
        } else if (mode == PlaybackMode.FULL_SURAH) {
            queue = attachLocalPaths(queue)
        }
        tracks = queue
        val startIndex = if (startAtEnd) (queue.size - 1).coerceAtLeast(0) else 0
        if (wordPlayback) {
            PlayerStateHolder.updateQueue(queue, startIndex)
            loadCurrentWordAyah(startIndex, startWord = if (startAtEnd) Int.MAX_VALUE else 0, autoPlay = true)
            return
        }
        player?.apply {
            // Held until [startPlaying] has seen whether Bismillah comes first.
            pause()
            setMediaItems(queue.map { it.toMediaItem() }, startIndex, 0L)
            applyLoopConfig()
            prepare()
        }
        PlayerStateHolder.updateQueue(queue, startIndex)
        startPlaying()
        updateNotification()
    }

    /** Repeat mode for the active queue, independent of [PlaybackMode]. */
    private fun applyLoopConfig() {
        val p = player ?: return
        // Word files are a per-ayah playlist; looping/wrapping is handled in skip / STATE_ENDED.
        p.repeatMode = when {
            usingWordClips() && repeatWord -> Player.REPEAT_MODE_ONE
            wordPlayback -> Player.REPEAT_MODE_OFF
            repeatMode == RepeatMode.AYAH -> Player.REPEAT_MODE_ONE
            repeatMode == RepeatMode.SURAH -> Player.REPEAT_MODE_ALL
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun surahOfGlobal(globalId: Int): Int =
        master.firstOrNull { it.globalId == globalId }?.surah
            ?: com.quran.learnedplayer.data.AyahMapping.globalToSurahAyah(globalId).first

    private fun currentGlobalId(): Int {
        if (wordPlayback) {
            return tracks.getOrNull(wordAyahIndex)?.globalId ?: 0
        }
        val index = if (introStep != IntroStep.NONE) {
            introResumeIndex
        } else {
            player?.currentMediaItemIndex ?: 0
        }
        return tracks.getOrNull(index)?.globalId ?: 0
    }

    private fun readMode(intent: Intent): PlaybackMode {
        val name = intent.getStringExtra(EXTRA_MODE)
        return PlaybackMode.entries.firstOrNull { it.name == name } ?: PlayerSettings.playbackMode
    }

    private fun readRepeat(intent: Intent): RepeatMode {
        val name = intent.getStringExtra(EXTRA_REPEAT)
        return RepeatMode.entries.firstOrNull { it.name == name } ?: PlayerSettings.repeatMode
    }

    /** Play, as the user presses it. The service's own way on is [startPlaying]. */
    fun play() {
        if (PlayerStateHolder.followListOnPlay && !playbackOngoing()) {
            PlayerStateHolder.followListOnPlay = false
            loadForMode(PlayerSettings.playbackMode, repeatMode, 0, currentGlobalId(), keepPosition = true)
        }
        startPlaying()
    }

    private fun startPlaying() {
        if (wordUnavailable) return
        // Capture before cancelRevisionGap() clears it — a manual Play tap while
        // parked in the revision gap must resume the ayah directly, not replay
        // its intro (position is 0 here because we just finished a repeat, not
        // because the ayah is genuinely starting fresh).
        val resumingFromGapPark = revisionGapParked
        cancelRevisionGap()
        if (introStep != IntroStep.NONE) {
            // The system can stop the player (its media controls dismissed), and play() alone does
            // nothing to a stopped one.
            player?.apply { if (playbackState == Player.STATE_IDLE) prepare(); play() }
            promoteToForeground()
            return
        }
        val p = player ?: return
        // Play must actually start: ExoPlayer ignores play() when IDLE / empty /
        // STATE_ENDED (ayah finished). Playlist taps used to hide this by seeking first.
        if (p.mediaItemCount == 0 || p.playbackState == Player.STATE_IDLE) {
            val startGlobal = currentGlobalId().takeIf { it > 0 } ?: PlayerSettings.lastGlobalId
            loadForMode(mode, repeatMode, currentSurah, startGlobal)
        }
        // Nothing to play (nothing marked, in a mode that plays the learned list): don't put a
        // playback notification up for an empty queue.
        if (p.mediaItemCount == 0) return
        if (wordPlayback && p.playbackState == Player.STATE_ENDED) {
            loadCurrentWordAyah(wordAyahIndex, startWord = 0, autoPlay = true)
            promoteToForeground()
            return
        }
        if (p.playbackState == Player.STATE_ENDED) {
            p.seekTo(p.currentMediaItemIndex.coerceAtLeast(0), 0L)
        }
        val track = currentTrack()
        // Only intro when the ayah is starting fresh — resuming a paused ayah 1
        // mid-way must not replay Bismillah.
        val atAyahStart = p.currentPosition < INTRO_REPLAY_THRESHOLD_MS
        if (introFor(track, starting = true) != IntroStep.NONE && atAyahStart && !resumingFromGapPark) {
            beginSurahIntro(p.currentMediaItemIndex)
            return
        }
        p.play()
        promoteToForeground()
    }

    private fun beginSurahIntro(index: Int) {
        cancelRevisionGap()
        introResumeIndex = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        val audhu = !sessionOpened
        introStep = if (audhu) IntroStep.AUDHU else IntroStep.BISMILLAH
        updatePauseBeforeIntro()
        PlayerStateHolder.updateIndex(introResumeIndex)
        PlayerStateHolder.updateIntroLabel(if (audhu) tx("A'udhu Billah") else tx("Bismillah"))
        player?.apply {
            // The queue's repeat mode (REPEAT_MODE_ONE in revision, ALL in surah modes)
            // would loop this single intro clip forever and STATE_ENDED would never
            // fire — so what follows the clip would never play. Intros never repeat.
            repeatMode = Player.REPEAT_MODE_OFF
            setMediaItem(if (audhu) audhuMediaItem() else bismillahMediaItem())
            prepare()
            play()
        }
        promoteToForeground()
        updateNotification()
    }

    private fun startIntroBismillah() {
        introStep = IntroStep.BISMILLAH
        PlayerStateHolder.updateIntroLabel(tx("Bismillah"))
        player?.apply {
            setMediaItem(bismillahMediaItem())
            prepare()
            play()
        }
        updateNotification()
    }

    private fun finishIntroAndResume(play: Boolean = true) {
        sessionOpened = true // or skipped, or not to be had
        introStep = IntroStep.NONE
        PlayerStateHolder.updateIntroLabel(null)
        PlayerStateHolder.updateProgress(0L, 0L)
        // A full surah plays with nothing marked (see handleCommand); only the learned-list
        // modes have nothing to resume into. Returning here for FULL_SURAH left a new user who
        // tapped an ayah with A'udhu and then silence.
        if (master.isEmpty() && mode != PlaybackMode.FULL_SURAH) return
        val resumeGlobal = tracks.getOrNull(introResumeIndex)?.globalId ?: currentGlobalId()
        loadForMode(mode, repeatMode, currentSurah, resumeGlobal)
        PlayerStateHolder.updateIndex(introResumeIndex)
        if (play) {
            player?.play()
            promoteToForeground()
        }
        updateNotification()
    }

    fun pause() {
        // A user pause during the revision gap must stick — drop the queued resume.
        cancelRevisionGap()
        player?.pause()
        scheduleForegroundCheck()
    }

    fun seekTo(index: Int) {
        // As in skipNext: the silence between repeats was ours, so the chosen ayah plays on.
        val resumeAfterGap = revisionGapPending
        cancelRevisionGap()
        if (introStep != IntroStep.NONE) {
            // The player is holding an intro clip, not the queue — reload the queue
            // at the requested ayah instead of seeking into a 1-item playlist.
            val wasPlaying = playbackOngoing()
            clearIntroState()
            val target = tracks.getOrNull(index)?.globalId ?: 0
            loadForMode(mode, repeatMode, currentSurah, target)
            if (wasPlaying) startPlaying() // with this ayah's own intro
            return
        }
        if (wordPlayback) {
            val ayahIndex = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
            loadCurrentWordAyah(ayahIndex, startWord = 0, autoPlay = resumeAfterGap || player?.playWhenReady == true)
            return
        }
        player?.seekTo(index, 0L)
        PlayerStateHolder.updateIndex(index)
        if (resumeAfterGap) startPlaying()
        // Intro (if the target is ayah 1 and we're playing) is triggered by
        // onMediaItemTransition, so no duplicate handling here.
    }

    /**
     * Shows [globalId] without playing anything, whatever was going on: a waiting intro clip or
     * revision gap would otherwise start sounding while the student recites (Recite & review).
     */
    fun moveTo(globalId: Int) {
        pause()
        val index = tracks.indexOfFirst { it.globalId == globalId }
        if (index >= 0 && introStep == IntroStep.NONE && !wordPlayback) {
            player?.seekTo(index, 0L)
            PlayerStateHolder.updateIndex(index)
        } else {
            // Outside this queue, a session in the ayah's own surah, as a pin opens.
            loadForMode(
                if (index >= 0) mode else PlaybackMode.FULL_SURAH, repeatMode, surahOfGlobal(globalId), globalId,
            )
        }
        updateNotification()
    }

    fun seekTo(positionMs: Long) {
        cancelRevisionGap()
        if (introStep != IntroStep.NONE) {
            val resumeGlobal = tracks.getOrNull(introResumeIndex)?.globalId ?: currentGlobalId()
            clearIntroState()
            loadForMode(mode, repeatMode, currentSurah, resumeGlobal)
        }
        if (ayahSeekActive() && ayahSeekSegments.isNotEmpty()) {
            val idx = ayahSeekSegments.indexOfLast { positionMs >= it.first }.coerceAtLeast(0)
            seekToWord(idx)
            return
        }
        player?.seekTo(positionMs)
        player?.play()
    }

    fun skipNext() {
        if (introStep != IntroStep.NONE) {
            // Skip the intro and go straight to the ayah it was introducing.
            finishIntroAndResume()
            return
        }
        if (wordPlayback) {
            skipWord(forward = true)
            return
        }
        // While the word-by-word reader is open, Next means "next word" for every controller:
        // the notification, lock screen, Bluetooth and Auto all reach the transport through
        // here. The reader only seeks within the current ayah, so nothing below is bypassed.
        if (PlayerStateHolder.stepWord(1)) return
        // Advancing during the revision gap means "move on now" — the gap's pause
        // was ours, so restart playback on the new ayah.
        val resumeAfterGap = revisionGapPending
        cancelRevisionGap()
        // Next always steps one ayah, in every mode — matching swipe/tap. FULL_SURAH is the one
        // case a queue can run out mid-traversal (REPEAT_MODE_ALL under repeat SURAH already
        // wraps within ExoPlayer itself, so this only fires when repeat is OFF/AYAH): running
        // past the last ayah advances into the next surah instead of stalling at the end.
        val atEnd = (player?.currentMediaItemIndex ?: 0) >= tracks.lastIndex
        if (mode == PlaybackMode.FULL_SURAH && repeatMode != RepeatMode.SURAH && atEnd) {
            currentSurah = QueueBuilder.nextSurahAll(currentSurah)
            reloadSurah()
        } else {
            stepMediaItem(forward = true)
            if (resumeAfterGap) startPlaying()
            updateNotification()
        }
    }

    fun skipPrevious() {
        if (introStep != IntroStep.NONE) {
            finishIntroAndResume()
            return
        }
        if (wordPlayback) {
            skipWord(forward = false)
            return
        }
        // See skipNext: the word reader consumes this for every controller when it is open.
        if (PlayerStateHolder.stepWord(-1)) return
        val resumeAfterGap = revisionGapPending
        cancelRevisionGap()
        val atStart = (player?.currentMediaItemIndex ?: 0) <= 0
        if (mode == PlaybackMode.FULL_SURAH && repeatMode != RepeatMode.SURAH && atStart) {
            // Land on the previous surah's last ayah, so paging back and forth across the
            // boundary reads continuously — the same convention the word reader uses.
            currentSurah = QueueBuilder.prevSurahAll(currentSurah)
            reloadSurah(startAtEnd = true)
        } else {
            stepMediaItem(forward = false)
            if (resumeAfterGap) startPlaying()
            updateNotification()
        }
    }

    /**
     * Moves one item through the queue, wrapping only under repeat SURAH.
     *
     * Deliberately *not* `seekToNextMediaItem`/`seekToPreviousMediaItem`: those resolve their
     * target through `Timeline.getNextWindowIndex(..., repeatMode, ...)`, which under
     * `REPEAT_MODE_ONE` (our repeat-AYAH) answers "the current item" — so they silently re-seek
     * to the same ayah and Next/Previous, swipe and tap all appear dead. Computing the index
     * here keeps a step meaning one ayah in every repeat setting, as the gestures promise.
     */
    private fun stepMediaItem(forward: Boolean) {
        val p = player ?: return
        if (tracks.isEmpty()) return
        val current = p.currentMediaItemIndex
        val target = if (forward) current + 1 else current - 1
        val resolved = when {
            target in tracks.indices -> target
            // Only a looping queue wraps; otherwise stay put at the edge.
            repeatMode == RepeatMode.SURAH -> (target + tracks.size) % tracks.size
            else -> return
        }
        p.seekTo(resolved, 0L)
    }

    fun seekToWord(wordIndex: Int) {
        if (!wordPlayback) return
        cancelRevisionGap()
        if (ayahSeekActive()) {
            playAyahSeekWord(wordIndex, play = true)
            return
        }
        val p = player ?: return
        if (wordItems.isEmpty()) return
        val target = wordIndex.coerceIn(0, wordItems.lastIndex)
        p.seekTo(target, 0L)
        PlayerStateHolder.updateWordIndex(target, wordItems.size)
        if (p.playWhenReady) p.play()
        updateNotification()
    }

    fun skipAyah(forward: Boolean) {
        if (!wordPlayback) {
            if (forward) skipNext() else skipPrevious()
            return
        }
        cancelRevisionGap()
        advanceWordAyah(forward)
    }

    /** Network and file errors. Retrying the next word hits the same failure when offline. */
    private fun isUnplayableSource(error: androidx.media3.common.PlaybackException): Boolean {
        val code = error.errorCode
        return code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED ||
            code == androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
    }

    private fun skipWord(forward: Boolean) {
        if (ayahSeekActive()) {
            skipAyahSeekWord(forward)
            return
        }
        val resumeAfterGap = revisionGapPending
        cancelRevisionGap()
        val current = player?.currentMediaItemIndex ?: 0
        val atEnd = wordItems.isEmpty() || current >= wordItems.lastIndex
        val atStart = wordItems.isEmpty() || current <= 0
        when {
            // During a repeat pause the player is paused but the session is still going: a
            // press that crosses into the next ayah must carry on playing there, as one within
            // the ayah does, rather than leave the new ayah loaded and silent.
            forward && atEnd -> {
                if (!advanceWordAyah(forward = true)) player?.pause() else if (resumeAfterGap) startPlaying()
            }
            !forward && atStart -> {
                if (!advanceWordAyah(forward = false)) player?.pause() else if (resumeAfterGap) startPlaying()
            }
            else -> {
                val target = if (forward) current + 1 else current - 1
                player?.seekTo(target, 0L)
                PlayerStateHolder.updateWordIndex(target, wordItems.size)
                if (resumeAfterGap) startPlaying()
                updateNotification()
            }
        }
    }

    private fun skipAyahSeekWord(forward: Boolean) {
        val resumeAfterGap = revisionGapPending
        cancelRevisionGap()
        val last = (ayahSeekWordCount - 1).coerceAtLeast(0)
        val atEnd = ayahSeekWordCount == 0 || ayahSeekWordIndex >= last
        val atStart = ayahSeekWordIndex <= 0
        when {
            forward && atEnd -> {
                if (!advanceWordAyah(forward = true)) player?.pause() else if (resumeAfterGap) startPlaying()
            }
            !forward && atStart -> {
                if (!advanceWordAyah(forward = false)) player?.pause() else if (resumeAfterGap) startPlaying()
            }
            else -> {
                playAyahSeekWord(
                    if (forward) ayahSeekWordIndex + 1 else ayahSeekWordIndex - 1,
                    play = true,
                )
                if (resumeAfterGap) startPlaying()
            }
        }
    }

    /**
     * Ends a word cut from the ayah MP3 at the *next* word's onset. QUL reports onsets accurately
     * and ends often not at all (see CLAUDE.md) — cutting on the reported end clipped words, and
     * for the ~800 words per reciter whose end is within [WORD_END_LEAD_MS] of their start it
     * fired the moment the word began: under repeat it looped without a sound as fast as the
     * player could seek, and otherwise the word was skipped unheard. The last word plays to the
     * end of the file, where STATE_ENDED takes over.
     */
    private fun maybeParkAtWordEnd(p: Player) {
        if (!ayahSeekActive() || !p.isPlaying) return
        val endAt = wordCutAt() ?: return
        if (p.currentPosition >= endAt) {
            onAyahSeekWordEnded()
        }
    }

    private fun onAyahSeekWordEnded() {
        if (ayahSeekSegments.isEmpty()) return
        if (repeatWord) {
            if (PlayerSettings.revisionDelaySeconds > 0) parkForRevisionGap()
            else playAyahSeekWord(ayahSeekWordIndex, play = true)
        } else {
            skipAyahSeekWord(forward = true)
        }
    }

    private fun onWordPlaylistEnded() {
        if (repeatWord) {
            val index = (player?.currentMediaItemIndex ?: 0).coerceAtLeast(0)
            player?.seekTo(index, 0L)
            player?.play()
        } else if (repeatMode == RepeatMode.AYAH) {
            loadCurrentWordAyah(wordAyahIndex, startWord = 0, autoPlay = true)
        } else if (!advanceWordAyah(forward = true)) {
            pause()
        }
    }

    private fun advanceWordAyah(forward: Boolean): Boolean {
        if (tracks.isEmpty()) return false
        val nextIndex = if (forward) wordAyahIndex + 1 else wordAyahIndex - 1
        val resolved = when {
            nextIndex in tracks.indices -> nextIndex
            repeatMode == RepeatMode.SURAH -> (nextIndex + tracks.size) % tracks.size
            mode == PlaybackMode.FULL_SURAH -> {
                val nextSurah = currentSurah + if (forward) 1 else -1
                if (nextSurah !in 1..114) return false
                currentSurah = nextSurah
                reloadSurah(startAtEnd = !forward)
                return true
            }
            else -> return false
        }
        val startWord = if (forward) 0 else Int.MAX_VALUE
        val wasPlaying = player?.playWhenReady == true
        loadCurrentWordAyah(resolved, startWord = startWord, autoPlay = wasPlaying)
        return true
    }

    private fun loadCurrentWordAyah(ayahIndex: Int, startWord: Int, autoPlay: Boolean) {
        if (wordClips) {
            loadWordPlaylist(ayahIndex, startWord, autoPlay)
        } else {
            loadAyahWordSeek(ayahIndex, startWord, autoPlay)
        }
    }

    private fun playAyahSeekWord(wordIndex: Int, play: Boolean) {
        val last = (ayahSeekWordCount - 1).coerceAtLeast(0)
        ayahSeekWordIndex = wordIndex.coerceIn(0, last)
        val start = ayahSeekSegments.getOrNull(ayahSeekWordIndex)?.first ?: 0L
        player?.seekTo(start)
        PlayerStateHolder.updateWordIndex(ayahSeekWordIndex, ayahSeekWordCount)
        if (play) player?.play()
        updateNotification()
    }

    private fun loadAyahWordSeek(ayahIndex: Int, startWord: Int, autoPlay: Boolean) {
        // Per ayah: one ayah without timings must not leave Play dead on the ayahs after it.
        wordUnavailable = false
        wordItems = emptyList()
        if (tracks.isEmpty()) {
            ayahSeekSegments = emptyList()
            ayahSeekWordCount = 0
            ayahSeekWordIndex = 0
            PlayerStateHolder.updateWordIndex(0, 0)
            return
        }
        wordAyahIndex = ayahIndex.coerceIn(0, tracks.lastIndex)
        val raw = tracks[wordAyahIndex]
        val track = attachLocalPaths(listOf(raw)).first()
        currentSurah = track.surah
        ayahSeekSegments = quranData.timingsFor(PlayerSettings.reciter, track.surah, track.ayah).orEmpty()
        if (ayahSeekSegments.isEmpty()) {
            player?.stop()
            wordUnavailable = true
            PlayerStateHolder.updateQueue(tracks, wordAyahIndex)
            PlayerStateHolder.setError(tx("Word timing is unavailable for this ayah and reciter. Turn off Repeat word or turn on Recite individual words."))
            return
        }
        val textCount = quranData.contentWordCount(track.surah, track.ayah)
        ayahSeekWordCount = when {
            ayahSeekSegments.isNotEmpty() -> ayahSeekSegments.size
            else -> textCount
        }
        ayahSeekWordIndex = when {
            ayahSeekWordCount <= 0 -> 0
            startWord == Int.MAX_VALUE -> ayahSeekWordCount - 1
            else -> startWord.coerceIn(0, ayahSeekWordCount - 1)
        }
        val startMs = ayahSeekSegments.getOrNull(ayahSeekWordIndex)?.first ?: 0L
        player?.apply {
            setMediaItems(listOf(track.toMediaItem()), 0, startMs)
            applyLoopConfig()
            prepare()
            if (autoPlay) play()
        }
        PlayerStateHolder.updateQueue(tracks, wordAyahIndex)
        PlayerStateHolder.updateWordIndex(ayahSeekWordIndex, ayahSeekWordCount)
        PlayerStateHolder.updateWordTimings(ayahSeekSegments, exact = ayahSeekSegments.isNotEmpty())
        updateNotification()
    }

    private fun loadWordPlaylist(ayahIndex: Int, startWord: Int, autoPlay: Boolean) {
        wordUnavailable = false
        if (tracks.isEmpty()) {
            wordItems = emptyList()
            PlayerStateHolder.updateWordIndex(0, 0)
            return
        }
        wordAyahIndex = ayahIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[wordAyahIndex]
        currentSurah = track.surah
        val reciter = PlayerSettings.wordReciter
        val wordCount = quranData.contentWordCount(track.surah, track.ayah)
        wordItems = wordDownloader.attachLocalPathsSync(
            WordAudio.itemsFor(reciter, track.surah, track.ayah, wordCount),
            reciter,
        )
        val wordStart = when {
            wordItems.isEmpty() -> 0
            startWord == Int.MAX_VALUE -> wordItems.lastIndex
            else -> startWord.coerceIn(0, wordItems.lastIndex)
        }
        player?.apply {
            if (wordItems.isEmpty()) {
                stop()
            } else {
                setMediaItems(wordItems.map { it.toMediaItem() }, wordStart, 0L)
                applyLoopConfig()
                prepare()
                if (autoPlay) play()
            }
        }
        PlayerStateHolder.updateQueue(tracks, wordAyahIndex)
        PlayerStateHolder.updateWordIndex(wordStart, wordItems.size)
        if (wordItems.isEmpty()) {
            wordUnavailable = true
            PlayerStateHolder.setError(tx("Word clips are unavailable for this ayah."))
        }
        updateNotification()
    }

    private fun WordAudio.toMediaItem(): MediaItem {
        val uri = if (localPath != null) Uri.fromFile(File(localPath)) else Uri.parse(remoteUrl)
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(tx("{0}:{1} · word {2}", surah, ayah, wordIndex + 1))
                    .setArtist(PlayerSettings.wordReciter.displayName)
                    .setAlbumTitle(tx("Word by word"))
                    .build(),
            )
            .build()
    }

    private fun AyahTrack.toMediaItem(): MediaItem {
        val uri = when {
            localPath != null -> Uri.fromFile(File(localPath))
            else -> Uri.parse(remoteUrl)
        }
        return MediaItem.Builder()
            .setUri(uri)
            .setMediaId(globalId.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(label)
                    .setArtist(PlayerSettings.reciter.displayName)
                    .setAlbumTitle(tx("Learned Ayahs"))
                    .build(),
            )
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.playback_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.playback_channel_desc)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun servicePendingIntent(action: String): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /** What the notification shows; posting is skipped when this has not changed. */
    private data class NotificationContent(val title: String, val text: String, val playing: Boolean)

    private fun notificationContent(): NotificationContent {
        val reciterName = if (usingWordClips()) {
            PlayerSettings.wordReciter.displayName
        } else {
            PlayerSettings.reciter.displayName
        }
        return NotificationContent(
            title = PlayerStateHolder.uiState.value.introLabel
                ?: currentTrack()?.label
                ?: getString(R.string.app_name),
            // No per-word counter: it would re-post the notification several times a second in
            // word-by-word mode, and the system counts (and rate-limits) every one of them.
            text = "${playbackModeLabel(mode, repeatMode)} · $reciterName",
            // "Going on" rather than isPlaying, which flickers off at every clip change.
            playing = playbackOngoing(),
        )
    }

    private fun buildNotification(content: NotificationContent): android.app.Notification {
        val isPlaying = content.playing
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .setDeleteIntent(servicePendingIntent(ACTION_NOTIF_DISMISSED))
            .setOngoing(isPlaying)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .addAction(
                android.R.drawable.ic_media_previous,
                tx("Previous"),
                servicePendingIntent(ACTION_NOTIF_PREV),
            )
            .addAction(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) tx("Pause") else tx("Play"),
                servicePendingIntent(ACTION_NOTIF_PLAY_PAUSE),
            )
            .addAction(
                android.R.drawable.ic_media_next,
                tx("Next"),
                servicePendingIntent(ACTION_NOTIF_NEXT),
            )

        mediaSession?.let { session ->
            builder.setStyle(
                androidx.media3.session.MediaStyleNotificationHelper.MediaStyle(session)
                    .setShowActionsInCompactView(0, 1, 2),
            )
        }
        return builder.build()
    }

    /** Set when playback first starts; cleared when the user dismisses the notification. */
    private var notificationActive = false
    private var isForeground = false
    private var lastPostedContent: NotificationContent? = null

    /**
     * Posts the notification if what it shows has changed. Many paths call this on every player
     * event; re-posting identical content is what used to flood the system with thousands of
     * notification updates, so unchanged content is never posted again.
     */
    private fun updateNotification(force: Boolean = false) {
        if (mediaSession == null) return
        if (!notificationActive && !isForeground) return
        val content = notificationContent()
        if (!force && content == lastPostedContent) return
        lastPostedContent = content
        runCatching {
            getSystemService(NotificationManager::class.java)
                .notify(NOTIFICATION_ID, buildNotification(content))
        }
    }

    /** Playback the user expects to be going on — including the pauses this service makes itself
     *  (the revision gap, the step from A'udhu to Bismillah to the ayah, between words). */
    internal fun playbackOngoing(): Boolean {
        val p = player ?: return false
        if (revisionGapPending) return true
        // From clip to clip to ayah is going on; an intro the user or a call paused is not.
        if (introStep != IntroStep.NONE) return p.playWhenReady && p.playbackState != Player.STATE_IDLE
        return p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playbackState != Player.STATE_IDLE
    }

    /**
     * Runs as a foreground service for as long as playback is going on, so the system keeps it
     * alive with the screen off.
     *
     * Android 12+ refuses to *start* a foreground service while the app is in the background,
     * throwing ForegroundServiceStartNotAllowedException. That cannot happen mid-session any more
     * — the service stays in the foreground through its own pauses — but a resume from the
     * background after a real pause can still be refused. Playback then carries on with the
     * notification updated; it must never take the app down.
     */
    private fun promoteToForeground() {
        handler.removeCallbacks(demoteIfIdle)
        notificationActive = true
        val content = notificationContent()
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(content),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                },
            )
            isForeground = true
            lastPostedContent = content
        } catch (e: IllegalStateException) {
            android.util.Log.w(TAG, "Could not enter the foreground; continuing without it", e)
            updateNotification(force = true)
        } catch (e: SecurityException) {
            android.util.Log.w(TAG, "Could not enter the foreground; continuing without it", e)
            updateNotification(force = true)
        }
    }

    /** Leaves the foreground once playback has really stopped, keeping a dismissible notification. */
    private val demoteIfIdle = Runnable {
        if (playbackOngoing() || !isForeground) return@Runnable
        isForeground = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        updateNotification(force = true)
    }

    /**
     * Checks a moment later whether playback has stopped. The delay rides over the pauses the
     * service makes between clips (intro to ayah, word to word), which last milliseconds.
     */
    private fun scheduleForegroundCheck() {
        handler.removeCallbacks(demoteIfIdle)
        handler.postDelayed(demoteIfIdle, DEMOTE_DELAY_MS)
    }

    companion object {
        private const val TAG = "PlaybackService"
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1001
        private const val DEMOTE_DELAY_MS = 1500L
        private const val PROGRESS_INTERVAL_MS = 250L

        /** The shortest wait between ticks while timing a word's end. */
        private const val MIN_TICK_MS = 15L

        /** Below this position an ayah counts as "not started" for intro replay purposes. */
        private const val INTRO_REPLAY_THRESHOLD_MS = 500L

        /**
         * How far before an ayah's natural end to preemptively pause for the revision
         * gap. Must exceed [PROGRESS_INTERVAL_MS] so at least one tick always lands
         * inside this window before the loop would otherwise fire.
         */
        private const val REVISION_GAP_LEAD_MS = 350L
        private const val WORD_END_LEAD_MS = 60L

        /** A word cut from the ayah audio plays at least this long before it can be ended. */
        private const val MIN_WORD_PLAY_MS = 150L

        const val ACTION_LOAD_PLAYLIST = "com.quran.learnedplayer.LOAD_PLAYLIST"
        const val ACTION_SET_MODE = "com.quran.learnedplayer.SET_MODE"
        const val ACTION_NOTIF_PREV = "com.quran.learnedplayer.NOTIF_PREV"
        const val ACTION_NOTIF_NEXT = "com.quran.learnedplayer.NOTIF_NEXT"
        const val ACTION_NOTIF_PLAY_PAUSE = "com.quran.learnedplayer.NOTIF_PLAY_PAUSE"
        const val ACTION_NOTIF_DISMISSED = "com.quran.learnedplayer.NOTIF_DISMISSED"
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_REPEAT = "extra_repeat"

        /** False for a queue load that borrows a mode for one jump (see
         *  `PlayerViewModel.goToPin`) — the session switches, the saved choice doesn't. */
        const val EXTRA_PERSIST_MODE = "extra_persist_mode"

        /** The queue changed around the ayah on screen: go on within it (see [loadForMode]). */
        const val EXTRA_KEEP_POSITION = "extra_keep_position"
        const val EXTRA_SURAH = "extra_surah"
        const val EXTRA_START_GLOBAL = "extra_start_global"

        /** [EXTRA_START_GLOBAL]: wherever the user is when the service loads ([PlayerSettings.lastGlobalId]). */
        const val START_FROM_LAST_POSITION = -1

        /** The word to begin at, from 0, when words play one at a time; -1 for the one that was there. */
        const val EXTRA_START_WORD = "extra_start_word"
        const val EXTRA_AUTO_PLAY = "extra_auto_play"
    }
}
