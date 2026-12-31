package com.quran.learnedplayer.service

import com.quran.learnedplayer.ui.i18n.tx
import com.quran.learnedplayer.data.PlaylistSnapshot
import com.quran.learnedplayer.player.PlayerSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object PlayerStateHolder {
    private val _uiState = MutableStateFlow(com.quran.learnedplayer.player.PlayerUiState())
    val uiState: StateFlow<com.quran.learnedplayer.player.PlayerUiState> = _uiState.asStateFlow()

    private var service: PlaybackService? = null

    fun attachService(playbackService: PlaybackService) {
        service = playbackService
    }

    fun detachService() {
        service = null
        updateStarting(false)
    }

    /** A service is running *and* has loaded a queue (see [PlaybackService.hasLoadedQueue]). */
    fun isServiceReady(): Boolean = service?.hasLoadedQueue == true

    /** Playing, or between two sounds of it (loading, an opening clip, the revision gap). */
    fun isListening(): Boolean = service?.playbackOngoing() == true

    /**
     * The first ayahs were marked, or the last unmarked, while a surah was being listened to. It plays
     * on; the next Play after a pause uses the saved mode and the present list, unless the user has
     * chosen a mode, a surah or an ayah by then, which clears this.
     */
    var followListOnPlay = false

    /** Whether a service is registered at all, loaded or not. For the instrumented tests' reset. */
    @androidx.annotation.VisibleForTesting
    fun hasService(): Boolean = service != null

    /**
     * Makes a running service count as not yet loaded, so the next launch's load restores the
     * saved position instead of carrying on from wherever the service was. For the instrumented
     * tests, whose reset rewrites that position under a service still running from the last test.
     */
    @androidx.annotation.VisibleForTesting
    fun forgetLoadedQueue() {
        service?.forgetLoadedQueue()
    }

    /** Hands [intent] straight to a running service; false when there is none. */
    fun deliverCommand(intent: android.content.Intent): Boolean {
        val running = service ?: return false
        running.handleCommand(intent)
        return true
    }

    /**
     * Set by the word-by-word reader while it is on screen. When present, Next/Previous move one
     * word instead of one ayah — for *every* controller, since the notification, lock screen,
     * Bluetooth and Android Auto all funnel through the service's skip methods.
     */
    private var wordStepHandler: ((Int) -> Boolean)? = null
    private var bypassWordStep = false

    fun setWordStepHandler(handler: ((Int) -> Boolean)?) {
        wordStepHandler = handler
    }

    /** Returns true when a word reader consumed the step, so the caller must not skip the ayah. */
    fun stepWord(delta: Int): Boolean =
        if (bypassWordStep) false else wordStepHandler?.invoke(delta) ?: false

    /**
     * Runs [block] with the word-step hook disabled. The reader needs this when it walks off the
     * end of an ayah and asks for a real ayah change: without it, its own hook would swallow the
     * request and step a word instead, and the reader could never cross a boundary.
     */
    fun skippingWordStep(block: () -> Unit) {
        bypassWordStep = true
        try {
            block()
        } finally {
            bypassWordStep = false
        }
    }

    /**
     * Restores the initial UI state. Exists for the instrumented tests: this holder is a
     * process-wide singleton, so without it one test's error/queue leaks into the next.
     */
    @androidx.annotation.VisibleForTesting
    fun resetState() {
        wordStepHandler = null
        bypassWordStep = false
        followListOnPlay = false
        _uiState.value = com.quran.learnedplayer.player.PlayerUiState()
    }

    /**
     * A surah is open for now only, for a pin outside the learned list, say: the saved mode is still to revise
     * that list. Not when its first ayahs were marked a moment ago, while the surah is listened to.
     */
    val openedOnce: Boolean
        get() = _uiState.value.mode == com.quran.learnedplayer.player.PlaybackMode.FULL_SURAH &&
            PlayerSettings.playbackMode == com.quran.learnedplayer.player.PlaybackMode.REVISE &&
            com.quran.learnedplayer.data.LearnedAyahsStore.learnedIds.value.isNotEmpty() && !followListOnPlay

    /**
     * Remembers the ayah for the next start. One in a surah [openedOnce] would take the place of where the user
     * was in their list, and is no place in it.
     */
    private fun savePlace(track: com.quran.learnedplayer.data.AyahTrack?) {
        if (track != null && !openedOnce) PlayerSettings.lastGlobalId = track.globalId
    }

    /** Files saved for these ayahs, on the queue as it is: the one the service plays. */
    fun updateLocalPaths(saved: List<com.quran.learnedplayer.data.AyahTrack>) {
        val byUrl = saved.filter { it.localPath != null }.associateBy { it.remoteUrl }
        _uiState.update { state -> state.copy(tracks = state.tracks.map { track -> byUrl[track.remoteUrl]?.let { track.withLocalPath(it.localPath!!) } ?: track }) }
    }

    fun updatePlaylist(snapshot: PlaylistSnapshot, index: Int) {
        val safeIndex = index.coerceIn(0, (snapshot.tracks.size - 1).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                isLoading = false,
                error = null,
                sourceFileName = snapshot.sourceFileName,
                tracks = snapshot.tracks,
                currentIndex = safeIndex,
                downloadProgress = null,
                loadingMessage = tx("Ready"),
            )
        }
        savePlace(snapshot.tracks.getOrNull(safeIndex))
    }

    /** Shows [track] without playing it, before or after the service has loaded a queue. */
    fun moveTo(track: com.quran.learnedplayer.data.AyahTrack) {
        val running = service?.takeIf { it.hasLoadedQueue }
        if (running != null) {
            running.moveTo(track.globalId)
            return
        }
        val index = _uiState.value.tracks.indexOfFirst { it.globalId == track.globalId }
        if (index >= 0) {
            updateIndex(index)
            return
        }
        updateMode(com.quran.learnedplayer.player.PlaybackMode.FULL_SURAH, _uiState.value.repeatMode)
        updateQueue(com.quran.learnedplayer.data.QueueBuilder.surahAllAyahs(track.surah), track.ayah - 1)
    }

    fun updateIndex(index: Int) {
        val tracks = _uiState.value.tracks
        val safeIndex = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        _uiState.update { it.copy(currentIndex = safeIndex) }
        // Persist here, not only in the ViewModel collector: Next/Previous from the UI or
        // lock-screen happen on this path, and SharedPreferences.apply() from a collector can
        // lose the write if the process is killed (or a test re-reads prefs) immediately after.
        savePlace(tracks.getOrNull(safeIndex))
    }

    fun updateWordIndex(index: Int, wordCount: Int) {
        val safe = if (wordCount <= 0) 0 else index.coerceIn(0, wordCount - 1)
        _uiState.update { it.copy(currentWordIndex = safe, wordCount = wordCount) }
    }

    fun updatePlaying(isPlaying: Boolean) {
        _uiState.update { it.copy(isPlaying = isPlaying) }
    }

    fun updateStarting(isStarting: Boolean) {
        _uiState.update { it.copy(isStarting = isStarting) }
    }

    fun updateProgress(positionMs: Long, durationMs: Long) {
        _uiState.update { it.copy(positionMs = positionMs, durationMs = durationMs) }
    }

    fun updateMode(
        mode: com.quran.learnedplayer.player.PlaybackMode,
        repeatMode: com.quran.learnedplayer.player.RepeatMode,
    ) {
        _uiState.update { it.copy(mode = mode, repeatMode = repeatMode, wordPlayback = PlayerSettings.wordPlayback) }
    }

    /** Replaces the active queue (e.g. when switching to/within a surah mode) keeping the source. */
    fun updateQueue(tracks: List<com.quran.learnedplayer.data.AyahTrack>, index: Int) {
        val safeIndex = index.coerceIn(0, (tracks.size - 1).coerceAtLeast(0))
        _uiState.update {
            it.copy(
                isLoading = false,
                error = null,
                tracks = tracks,
                currentIndex = safeIndex,
            )
        }
        savePlace(tracks.getOrNull(safeIndex))
    }

    fun setLoading(message: String) {
        _uiState.update {
            it.copy(
                isLoading = true,
                loadingMessage = message,
                error = null,
            )
        }
    }

    fun setDownloadProgress(text: String) {
        _uiState.update { it.copy(downloadProgress = text) }
    }

    fun setError(message: String) {
        _uiState.update {
            it.copy(
                isLoading = false,
                error = message,
                downloadProgress = null,
            )
        }
    }

    fun updateAyahText(
        words: List<com.quran.learnedplayer.data.AyahWord>,
        loading: Boolean,
    ) {
        _uiState.update {
            it.copy(
                ayahWords = words,
                ayahTextLoading = loading,
                // Segments belong to the previous ayah — clear until the new ones load.
                wordSegments = emptyList(),
                wordSyncExact = false,
            )
        }
    }

    /**
     * The same ayah's words with different meanings (a word-meaning language arrived). Unlike
     * [updateAyahText] this keeps the timings: it is the same recording of the same words, and
     * clearing them would switch highlighting off until the next ayah.
     */
    fun replaceWordMeanings(words: List<com.quran.learnedplayer.data.AyahWord>) {
        _uiState.update { state ->
            if (state.ayahWords.size != words.size || state.ayahWords.map { it.text } != words.map { it.text }) state
            else state.copy(ayahWords = words)
        }
    }

    fun updateWordTimings(segments: List<LongRange>, exact: Boolean) {
        _uiState.update {
            it.copy(
                wordSegments = segments,
                wordSyncExact = exact,
            )
        }
    }

    fun updateIntroLabel(label: String?) {
        _uiState.update {
            it.copy(
                introLabel = label,
                positionMs = if (label != null) 0L else it.positionMs,
                durationMs = if (label != null) 0L else it.durationMs,
            )
        }
    }

    fun updateIntroCache(audhuCached: Boolean, bismillahCached: Boolean) {
        _uiState.update {
            it.copy(
                audhuCached = audhuCached,
                bismillahCached = bismillahCached,
            )
        }
    }

    fun play() = service?.play()
    fun pause() = service?.pause()
    fun next() = service?.skipNext()
    fun previous() = service?.skipPrevious()
    fun seekTo(index: Int) = service?.seekTo(index)
    fun seekTo(positionMs: Long) = service?.seekTo(positionMs)
    fun seekToWord(wordIndex: Int) = service?.seekToWord(wordIndex)
    fun skipAyah(forward: Boolean) = service?.skipAyah(forward)
}
