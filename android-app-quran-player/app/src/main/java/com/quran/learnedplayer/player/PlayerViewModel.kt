package com.quran.learnedplayer.player

import com.quran.learnedplayer.ui.i18n.tx
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.AyahWord
import com.quran.learnedplayer.data.ContentRepository
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.LearnedAyahsExport
import com.quran.learnedplayer.data.LibraryRepository
import com.quran.learnedplayer.data.PinsStore
import com.quran.learnedplayer.data.PlaylistSnapshot
import com.quran.learnedplayer.data.PlaylistStore
import com.quran.learnedplayer.data.QuranConstants
import com.quran.learnedplayer.data.QuranDataRepository
import com.quran.learnedplayer.data.QueueBuilder
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.service.PlaybackService
import com.quran.learnedplayer.service.PlayerStateHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One ayah of a surah as shown in the browse/mark screen. */
data class SurahAyah(
    val ayah: Int,
    val globalId: Int,
    val words: List<AyahWord>,
)

class PlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = LibraryRepository(application)
    private val quranData = QuranDataRepository(application)
    private var downloadJob: Job? = null
    /** [downloadJob] when it saves ayahs, which belong to a reciter, and not word clips. */
    private var ayahSaveJob: Job? = null
    /** The ayah whose words are currently in the UI state (null: none loaded). */
    private var textGlobalId: Int? = null

    /** Bumped to reload the current ayah's text and timings: a new playlist, a new reciter. */
    private val textReload = MutableStateFlow(0)

    val uiState: StateFlow<PlayerUiState> = PlayerStateHolder.uiState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PlayerUiState(),
    )

    /** Ayahs the user has marked learned in-app (global ids), for the browse/mark UI. */
    val learnedIds: StateFlow<Set<Int>> = LearnedAyahsStore.learnedIds

    val reciter: StateFlow<Reciter> = PlayerSettings.reciterFlow

    val wordReciter: StateFlow<com.quran.learnedplayer.data.WordReciter> = PlayerSettings.wordReciterFlow

    val useWordClips: StateFlow<Boolean> = PlayerSettings.useWordClipsFlow

    val showWordTranslations: StateFlow<Boolean> = PlayerSettings.showWordTranslationsFlow

    val swipeToNavigate: StateFlow<Boolean> = PlayerSettings.swipeToNavigateFlow

    fun setShowWordTranslations(show: Boolean) {
        PlayerSettings.showWordTranslations = show
    }

    fun setSwipeToNavigate(enabled: Boolean) {
        PlayerSettings.swipeToNavigate = enabled
    }

    /**
     * Switches reciter and rebuilds the playlist: every track's remote URL and cache path is
     * derived from the reciter, so the existing tracks would otherwise still point at the old
     * one. Playback stops rather than continuing in the previous voice mid-ayah. So does a save
     * under way, which was for the previous reciter; what it has saved stays under that name.
     */
    fun setReciter(reciter: Reciter) {
        if (PlayerSettings.reciter == reciter) return
        if (uiState.value.isPlaying || PlayerStateHolder.isListening()) pause()
        val wasSaving = stopSavingAyahs()
        val was = PlayerStateHolder.uiState.value
        val on = was.currentTrack
        PlayerSettings.reciter = reciter
        textReload.value++ // word timings belong to the recitation: resolve them again
        if (on != null && (was.mode == PlaybackMode.FULL_SURAH || LearnedAyahsStore.learnedIds.value.isEmpty())) {
            // A surah is open, whose ayahs need not be marked: it stays, and the list behind it is made again.
            val follow = PlayerStateHolder.followListOnPlay
            playSurahFrom(on.surah, on.ayah, persistMode = false, startPlayback = false)
            PlayerStateHolder.followListOnPlay = follow // a reciter is no choice of what to play
            rebuildMaster()
        } else {
            refreshPlaylist()
        }
        if (wasSaving) say(tx("Saving stopped because the reciter changed. Save again to keep {0} offline.", reciter.displayName))
    }

    private fun stopSavingAyahs(): Boolean {
        val running = ayahSaveJob?.isActive == true
        ayahSaveJob?.cancel()
        ayahSaveJob = null
        return running
    }

    /**
     * Deletes the saved ayahs of every reciter (the word clips stay), after which they stream again. Also the
     * way out for a phone where, up to 1.6.1, a reciter changed during a save left one voice under another's name.
     */
    fun removeSavedRecitations() {
        stopSavingAyahs()
        if (PlayerStateHolder.isListening()) pause()
        viewModelScope.launch {
            repository.removeSavedRecitations()
            PlaylistStore.latest = PlaylistStore.latest?.let { list -> list.copy(tracks = list.tracks.map { it.copy(localPath = null) }) }
            PlayerStateHolder.updateIntroCache(audhuCached = false, bismillahCached = false)
            val state = PlayerStateHolder.uiState.value
            if (PlayerStateHolder.isServiceReady()) {
                // Its queue points at the files that are gone.
                sendModeIntent(
                    state.mode, state.repeatMode, state.currentTrack?.surah ?: 0, state.currentTrack?.globalId ?: 0,
                    persistMode = false, keepPosition = true,
                )
            } else {
                PlayerStateHolder.updateQueue(state.tracks.map { it.copy(localPath = null) }, state.currentIndex)
            }
            PlayerStateHolder.setDownloadProgress(tx("Saved recitations removed."))
        }
    }

    fun setWordReciter(reciter: com.quran.learnedplayer.data.WordReciter) {
        if (PlayerSettings.wordReciter == reciter) return
        if (uiState.value.isPlaying && uiState.value.wordPlayback) pause()
        PlayerSettings.wordReciter = reciter
        if (PlayerSettings.wordPlayback && PlayerSettings.useWordClips) {
            applyModeChange(uiState.value.mode, PlayerSettings.repeatMode)
        }
    }

    fun setUseWordClips(enabled: Boolean) {
        PlayerSettings.useWordClips = enabled
        applyModeChange(uiState.value.mode, PlayerSettings.repeatMode)
    }

    /** Repeat: Word. One choice among the repeat chips, so it clears the others. */
    fun setRepeatWord(enabled: Boolean) {
        PlayerSettings.repeatWord = enabled
        if (enabled) PlayerSettings.repeatMode = RepeatMode.OFF
        applyModeChange(uiState.value.mode, PlayerSettings.repeatMode)
    }

    fun setWordView(enabled: Boolean) {
        // Only what is on screen changes: what plays (Word clips, Repeat: Word) is the same in
        // both views.
        PlayerSettings.wordView = enabled
    }

    /** The first word of an ayah, the prompt a section peeks at. Bundled, so no network. */
    suspend fun firstWordOf(surah: Int, ayah: Int): String? = withContext(Dispatchers.IO) {
        quranData.wordsFor(surah, ayah).firstOrNull { !it.isEnd }?.text
    }

    /**
     * Every ayah of [surah] with its words, for the surah browse/mark screen. Served from the
     * bundled asset (all 6236 ayahs), so it works offline; the first call also warms the cache.
     * Never waits for the network: [fetchSurahMeanings] brings meanings in another language.
     */
    suspend fun loadSurahWords(surah: Int): List<SurahAyah> = withContext(Dispatchers.IO) {
        val count = QuranConstants.VERSE_COUNTS.getOrNull(surah - 1) ?: return@withContext emptyList()
        (1..count).map { ayah ->
            SurahAyah(
                ayah = ayah,
                globalId = AyahMapping.surahAyahToGlobal(surah, ayah),
                words = quranData.wordsFor(surah, ayah),
            )
        }
    }

    /** The chosen language's meanings for [surah], when they are shown; [ContentRepository.version] tells of them. */
    suspend fun fetchSurahMeanings(surah: Int) {
        if (!PlayerSettings.showWordTranslations) return
        withContext(Dispatchers.IO) { ContentRepository.ensureMeanings(surah) { s, a -> quranData.wordsForSync(s, a) } }
    }

    init {
        viewModelScope.launch {
            // collectLatest: a newer ayah (or a reload) cancels a load still in flight, so a
            // stale load can neither overwrite the current ayah's words nor be thrown away
            // without a replacement — which left the reader stuck on "Loading ayah text…".
            combine(
                uiState.map { it.currentTrack?.globalId }.distinctUntilChanged(),
                textReload,
            ) { globalId, _ -> globalId }
                .collectLatest {
                    val track = uiState.value.currentTrack ?: return@collectLatest
                    loadAyahText(track)
                }
        }
        viewModelScope.launch {
            // Word meanings in another language come a surah at a time, as that surah comes up.
            combine(
                uiState.map { it.currentTrack?.surah }.distinctUntilChanged(),
                PlayerSettings.wordMeaningLanguageFlow,
                PlayerSettings.showWordTranslationsFlow,
            ) { surah, lang, show -> (if (show) surah else null) to lang }
                .collectLatest { (surah, lang) ->
                    if (surah == null || lang == "en") return@collectLatest
                    withContext(Dispatchers.IO) {
                        ContentRepository.ensureMeanings(surah, lang) { s, a -> quranData.wordsForSync(s, a) }
                    }
                }
        }
        viewModelScope.launch {
            // Meanings that arrived, or a different language: swap them in under the same words,
            // without blanking the ayah (which would reset the word reader).
            combine(ContentRepository.version, PlayerSettings.wordMeaningLanguageFlow) { v, l -> v to l }
                .distinctUntilChanged()
                .collectLatest {
                    val track = uiState.value.currentTrack ?: return@collectLatest
                    if (textGlobalId != track.globalId) return@collectLatest
                    val current = uiState.value.ayahWords
                    val fresh = withContext(Dispatchers.IO) { quranData.wordsForSync(track.surah, track.ayah) }
                    if (textGlobalId == track.globalId && fresh.size == current.size &&
                        fresh.map { it.translation } != current.map { it.translation }
                    ) {
                        PlayerStateHolder.replaceWordMeanings(fresh)
                    }
                }
        }
    }

    /** The app opens. A recitation that went on without it, once it was swiped away, is left to play. */
    fun loadOnOpen() {
        if (PlaylistStore.latest == null || !PlayerStateHolder.isListening()) refreshPlaylist()
    }

    /** The user's own marks are the only source; nothing is read from storage. */
    fun refreshPlaylist(autoPlay: Boolean = false) {
        viewModelScope.launch {
            PlayerStateHolder.setLoading(tx("Loading your learned ayahs…"))
            onPlaylistLoaded(
                repository.buildLocalSnapshot(LearnedAyahsStore.learnedIds.value),
                autoPlay,
            )
        }
    }

    /**
     * Marks/unmarks [globalId]. Rebuilds the master silently; the on-screen queue is refreshed in
     * place only when playback isn't running through the service (the service owns its queue and
     * rebuilds on next load).
     */
    fun toggleLearned(globalId: Int) {
        LearnedAyahsStore.toggle(globalId)
        rebuildMaster()
    }

    /** Adds [ids] to the selection — used by import and add-by-description. */
    fun addLearned(ids: Collection<Int>) {
        if (ids.isEmpty()) return
        LearnedAyahsStore.addAll(ids)
        rebuildMaster()
    }

    fun removeLearned(ids: Collection<Int>) {
        if (ids.isEmpty()) return
        LearnedAyahsStore.removeAll(ids)
        rebuildMaster()
    }

    /**
     * Marks or clears every ayah of [surah] in one action.
     *
     * Whole surahs are how people actually describe what they have memorised — "I know Al-Mulk" —
     * and marking 30 ayahs one circle at a time is a chore that put people off recording an
     * accurate list at all. Partial surahs count as not-yet-complete, so the first tap completes
     * the surah rather than clearing the ayahs already marked; only a fully marked surah clears.
     */
    fun setSurahLearned(surah: Int, learned: Boolean) {
        val count = QuranConstants.VERSE_COUNTS.getOrNull(surah - 1) ?: return
        val ids = (1..count).map { AyahMapping.surahAyahToGlobal(surah, it) }
        if (learned) addLearned(ids) else removeLearned(ids)
    }

    private companion object {
        const val LIST_SETTLE_MS = 300L
    }

    private var masterJob: Job? = null

    private fun rebuildMaster() {
        // Only the newest list may land: two quick taps, or marking everything and undoing it, build two.
        masterJob?.cancel()
        masterJob = viewModelScope.launch {
            val before = PlaylistStore.latest
            val snapshot = repository.buildLocalSnapshot(LearnedAyahsStore.learnedIds.value)
            PlaylistStore.latest = snapshot
            val modeChanged = followList(before, snapshot)
            if (!PlayerStateHolder.isServiceReady()) {
                // A surah opened once, for a pin say, is not in the list and stays as it is.
                if (!PlayerStateHolder.openedOnce) rebuildPreview()
                return@launch
            }
            // The service plays the queue it loaded, so it needs the new list too, or Play would keep to
            // the old one. Not while it is playing, and once for a run of quick taps.
            delay(LIST_SETTLE_MS)
            val state = PlayerStateHolder.uiState.value
            if (!PlayerStateHolder.isListening() && (modeChanged || state.mode == PlaybackMode.REVISE)) {
                sendModeIntent(
                    state.mode, state.repeatMode, state.currentTrack?.surah ?: 0, state.currentTrack?.globalId ?: 0,
                    persistMode = false, keepPosition = true,
                )
            }
        }
    }

    /**
     * The first ayahs marked: play those from now on. With nothing marked only Full Surah Mode could
     * play, so it was no choice; with the last mark gone it is that again. A surah being listened to is
     * left to play: the change then waits for Play to be pressed after a pause
     * ([PlayerStateHolder.followListOnPlay]). True when the session is to change mode now.
     */
    private fun followList(before: PlaylistSnapshot?, now: PlaylistSnapshot): Boolean {
        if (before == null || before.tracks.isEmpty() == now.tracks.isEmpty()) return false
        PlayerStateHolder.followListOnPlay = false
        val mode = if (now.tracks.isEmpty()) PlaybackMode.FULL_SURAH else PlaybackMode.REVISE
        PlayerSettings.playbackMode = mode
        if (PlayerStateHolder.uiState.value.mode == mode) return false
        if (PlayerStateHolder.isListening()) {
            PlayerStateHolder.followListOnPlay = true
            return false
        }
        PlayerStateHolder.updateMode(mode, PlayerSettings.repeatMode)
        return true
    }

    private val _imported = Channel<Unit>(Channel.CONFLATED) // kept while the screen is being remade

    /** Ayahs were added from a file. The welcome guide, if that is where it was asked for, goes on to the player. */
    val imported: Flow<Unit> = _imported.receiveAsFlow()

    /** Merges a previously exported selection (this app's own sync format) into the current one. */
    fun importExportedFile(uri: Uri) {
        viewModelScope.launch {
            repository.readExported(uri)
                .onSuccess { (ids, pins) ->
                    val fresh = ids.count { it !in LearnedAyahsStore.learnedIds.value }
                    addLearned(ids) // as marking them does, so that a surah being listened to plays on
                    PinsStore.addAll(pins)
                    val added = if (fresh == 1) tx("Added 1 ayah.") else tx("Added {0} ayahs.", fresh)
                    say(if (pins.isEmpty()) added else "$added ${if (pins.size == 1) tx("Plus 1 pin.") else tx("Plus {0} pins.", pins.size)}")
                    _imported.trySend(Unit)
                }
                .onFailure { error -> say(error.message ?: tx("Couldn't import that file")) }
        }
    }

    /** Writes the current selection to [uri] chosen from the SAF create-document picker. */
    fun exportTo(uri: Uri) {
        viewModelScope.launch {
            val payload = LearnedAyahsExport.export(LearnedAyahsStore.learnedIds.value, pins = PinsStore.pins.value)
            repository.writeExport(uri, payload)
                .onSuccess { say(LearnedAyahsStore.learnedIds.value.size.let { if (it == 1) tx("Exported 1 ayah.") else tx("Exported {0} ayahs", it) }) }
                .onFailure { error -> say(error.message ?: tx("Couldn't export")) }
        }
    }

    /** Import and export start from three pages and a dialog; a toast is seen, and read out, over any. */
    private fun say(message: String) = Toast.makeText(getApplication(), message, Toast.LENGTH_LONG).show()

    fun setMode(mode: PlaybackMode) {
        PlayerStateHolder.followListOnPlay = false
        PlayerSettings.playbackMode = mode
        applyModeChange(mode, PlayerSettings.repeatMode)
    }

    /** Off, Surah or Ayah. Choosing one leaves Repeat: Word, which is the fourth choice. */
    fun setRepeatMode(repeat: RepeatMode) {
        PlayerSettings.repeatWord = false
        PlayerSettings.repeatMode = repeat
        applyModeChange(uiState.value.mode, repeat)
    }

    /** Plays [track], which was tapped, again and again. The sound may have gone on since. */
    fun repeatAyah(track: AyahTrack) {
        PlayerStateHolder.followListOnPlay = false
        PlayerSettings.repeatWord = false
        PlayerSettings.repeatMode = RepeatMode.AYAH
        val mode = PlayerStateHolder.uiState.value.mode
        PlayerStateHolder.updateMode(mode, RepeatMode.AYAH)
        if (PlayerStateHolder.isServiceReady()) {
            sendModeIntent(mode, RepeatMode.AYAH, track.surah, track.globalId, autoPlay = true, persistMode = false)
        } else {
            playWithService()
        }
    }

    /** Plays the word at [index] of [track], which was tapped, again and again, until Next. */
    fun repeatWordOf(track: AyahTrack, index: Int) {
        PlayerStateHolder.followListOnPlay = false
        PlayerSettings.repeatWord = true
        PlayerSettings.repeatMode = RepeatMode.OFF
        val mode = PlayerStateHolder.uiState.value.mode
        PlayerStateHolder.updateMode(mode, RepeatMode.OFF)
        // At once: the word reader follows the word that plays, and would turn away until the service has said this.
        PlayerStateHolder.uiState.value.let { now ->
            if (now.currentTrack?.globalId == track.globalId) PlayerStateHolder.updateWordIndex(index, now.ayahWords.count { !it.isEnd })
        }
        if (PlayerStateHolder.isServiceReady()) {
            sendModeIntent(mode, RepeatMode.OFF, track.surah, track.globalId, autoPlay = true, persistMode = false, startWord = index)
        } else {
            playWithService(startWord = index)
        }
    }

    /** Skip in the welcome: Al-Fatihah on screen, silent. The list may still be loading, and would take its place. */
    fun openFatiha() {
        viewModelScope.launch {
            while (PlaylistStore.latest == null) delay(LIST_SETTLE_MS)
            playSurahFrom(1, 1, persistMode = false, startPlayback = false)
        }
    }

    private fun applyModeChange(mode: PlaybackMode, repeat: RepeatMode, play: Boolean = false) {
        val current = uiState.value.currentTrack
        // From a surah opened once back to revising: to where they were in their list.
        val back = PlayerSettings.lastGlobalId.takeIf { it > 0 && mode == PlaybackMode.REVISE && PlayerStateHolder.openedOnce }
        val at = back ?: current?.globalId ?: 0
        PlayerStateHolder.updateMode(mode, repeat)

        val surah = back?.let { AyahMapping.globalToSurahAyah(it).first }
            ?: current?.surah
            ?: QueueBuilder.learnedSurahs(PlaylistStore.latest?.tracks ?: emptyList()).firstOrNull()
            ?: 1

        if (PlayerStateHolder.isServiceReady()) {
            // The service rebuilds the queue and pushes it to the UI — updating it
            // here as well would double-swap the list.
            // Not saved here: [setMode] has, and the other choices are not one of mode.
            sendModeIntent(mode, repeat, surah, at, autoPlay = play, persistMode = false)
        } else {
            rebuildPreview(at)
            if (play) playWithService()
        }
    }

    fun setRevisionDelay(seconds: Int) {
        PlayerSettings.revisionDelaySeconds = seconds
    }

    /** What a queue is to be made for: the saved mode, or the surah that is open for now only. */
    private val modeOnScreen: PlaybackMode
        get() = if (PlayerStateHolder.openedOnce) PlaybackMode.FULL_SURAH else PlayerSettings.playbackMode

    /** The queue shown before the service has one, at the ayah [at] or the last one before it. */
    private fun rebuildPreview(at: Int = uiState.value.currentTrack?.globalId ?: 0) {
        val master = PlaylistStore.latest?.tracks ?: emptyList()
        val mode = modeOnScreen
        val repeat = PlayerSettings.repeatMode
        val surah = at.takeIf { it > 0 }?.let { AyahMapping.globalToSurahAyah(it).first }
            ?: QueueBuilder.learnedSurahs(master).firstOrNull()
            ?: 1
        var queue = QueueBuilder.buildQueue(master, mode, repeat, surah).ifEmpty { master }
        if (mode == PlaybackMode.FULL_SURAH) queue = repository.attachLocalPathsSync(queue)
        PlayerStateHolder.updateQueue(queue, queue.indexOfLast { it.globalId <= at }.coerceAtLeast(0))
    }

    fun downloadAllLearned() {
        val snapshot = PlaylistStore.latest ?: return
        if (downloadJob?.isActive == true) return
        if (PlayerSettings.wordPlayback && PlayerSettings.useWordClips) {
            downloadRecitationWordClips()
            return
        }
        ayahSaveJob = viewModelScope.launch {
            val tracks = snapshot.tracks
            val total = tracks.size
            val updated = tracks.toMutableList()
            var done = 0
            var failed = 0

            PlayerStateHolder.setDownloadProgress(tx("Saving intro clips…"))
            val (audhuOk, bismillahOk) = withContext(Dispatchers.IO) { repository.cacheIntroClips() }
            PlayerStateHolder.updateIntroCache(audhuOk, bismillahOk)

            for ((i, track) in tracks.withIndex()) {
                val cached = if (track.localPath != null) {
                    track
                } else {
                    withContext(Dispatchers.IO) { repository.cacheTrack(track) }
                }
                if (cached.localPath != null) {
                    updated[i] = cached
                    done++
                } else {
                    failed++
                }
                PlayerStateHolder.setDownloadProgress(
                    tx("Saving offline… {0}/{1}", done + failed, total) +
                        if (failed > 0) tx(" ({0} failed)", failed) else "",
                )
            }
            mergeLocalPaths(updated)
            showSaved(updated)
            PlayerStateHolder.updateIntroCache(repository.isAudhuCached(), repository.isBismillahCached())
            PlayerStateHolder.setDownloadProgress(
                when {
                    failed == 0 && audhuOk && bismillahOk ->
                        if (done == 1) tx("1 ayah + intro clips saved for offline playback") else tx("{0} ayahs + intro clips saved for offline playback", done)
                    failed == 0 ->
                        if (done == 1) tx("1 ayah saved · intro clips need connection") else tx("{0} ayahs saved · intro clips need connection", done)
                    audhuOk && bismillahOk ->
                        tx("{0} saved · {1} failed · intro clips saved", done, failed)
                    else ->
                        tx("{0} saved · {1} failed · intro clips need connection", done, failed)
                },
            )
        }
        downloadJob = ayahSaveJob
    }

    /**
     * The files just [saved], for the queue that is open. It stays the same queue: another one on screen than
     * the service plays, and a tap on an ayah would play a different one.
     */
    private fun showSaved(saved: List<AyahTrack>) {
        PlayerStateHolder.updateLocalPaths(saved)
        val state = PlayerStateHolder.uiState.value
        if (state.mode == PlaybackMode.REVISE && PlayerStateHolder.isServiceReady() && !PlayerStateHolder.isListening()) {
            sendModeIntent(
                state.mode, state.repeatMode, state.currentTrack?.surah ?: 0, state.currentTrack?.globalId ?: 0,
                persistMode = false, keepPosition = true,
            )
        }
    }

    private suspend fun downloadLearnedWordAudio() {
        val tracks = PlaylistStore.latest?.tracks ?: return
        val downloader = com.quran.learnedplayer.data.WordAudioDownloader(getApplication())
        PlayerStateHolder.setDownloadProgress(tx("Saving word audio…"))
        val (done, failed) = downloader.downloadForTracks(
            tracks,
            wordCountFor = { surah, ayah -> quranData.contentWordCount(surah, ayah) },
            onProgress = { d, t, f ->
                PlayerStateHolder.setDownloadProgress(
                    tx("Saving word audio… {0}/{1}", d, t) + if (f > 0) tx(" ({0} failed)", f) else "",
                )
            },
        )
        PlayerStateHolder.setDownloadProgress(
            if (failed == 0) tx("{0} word clips saved for offline playback", done)
            else tx("{0} word clips saved · {1} failed", done, failed),
        )
    }

    fun downloadRecitationWordClips() {
        if (downloadJob?.isActive == true) return
        downloadJob = viewModelScope.launch { downloadLearnedWordAudio() }
    }

    private fun onPlaylistLoaded(snapshot: PlaylistSnapshot, autoPlay: Boolean) {
        PlaylistStore.latest = snapshot
        // Nothing marked yet: the learned list is empty, so start in Full Surah Mode, which plays
        // every ayah of a surah without needing any marks. Saved, so the menu offers the way back.
        if (snapshot.tracks.isEmpty() && PlayerSettings.playbackMode == PlaybackMode.REVISE) {
            PlayerSettings.playbackMode = PlaybackMode.FULL_SURAH
        }
        PlayerStateHolder.updateMode(PlayerSettings.playbackMode, PlayerSettings.repeatMode)
        textReload.value++
        // What shows until the service answers with its own queue (see preparePlaybackService). The ayah
        // shown is also saved as the last one, which the service then opens: in Full Surah Mode it has
        // to come from its surah, since it need not be in the learned list. Nor need anything be marked.
        val last = PlayerSettings.lastGlobalId
        val shown = if (last > 0 && PlayerSettings.playbackMode == PlaybackMode.FULL_SURAH) {
            val surah = AyahMapping.globalToSurahAyah(last).first
            snapshot.copy(tracks = repository.attachLocalPathsSync(QueueBuilder.surahAllAyahs(surah)))
        } else {
            snapshot
        }
        // Unmarked since, it is the one before it, as for the service.
        PlayerStateHolder.updatePlaylist(shown, shown.tracks.indexOfLast { it.globalId <= last }.coerceAtLeast(0))
        viewModelScope.launch {
            val audhuCached = withContext(Dispatchers.IO) { repository.isAudhuCached() }
            val bismillahCached = withContext(Dispatchers.IO) { repository.isBismillahCached() }
            PlayerStateHolder.updateIntroCache(audhuCached, bismillahCached)
        }
        preparePlaybackService()
        if (autoPlay) {
            playWithService()
        }
    }

    private suspend fun loadAyahText(track: AyahTrack) {
        // A reload for the ayah already on screen keeps its words (re-blanking them would reset
        // the word reader) and only resolves the timings again.
        val haveWords = textGlobalId == track.globalId && PlayerStateHolder.uiState.value.ayahWords.isNotEmpty()
        if (!haveWords) {
            textGlobalId = null
            PlayerStateHolder.updateAyahText(emptyList(), loading = true)
            val words = withContext(Dispatchers.IO) {
                quranData.wordsFor(track.surah, track.ayah)
            }
            textGlobalId = track.globalId
            PlayerStateHolder.updateAyahText(words = words, loading = false)
            if (PlayerSettings.wordPlayback) {
                val count = words.count { !it.isEnd }
                val idx = PlayerStateHolder.uiState.value.currentWordIndex
                PlayerStateHolder.updateWordIndex(if (count == 0) 0 else idx.coerceIn(0, count - 1), count)
            }
        }

        val segments = withContext(Dispatchers.IO) {
            quranData.timingsFor(track.surah, track.ayah)
        }
        PlayerStateHolder.updateWordTimings(
            segments = segments.orEmpty(),
            exact = !segments.isNullOrEmpty(),
        )
    }

    /**
     * Records newly saved files on the *current* master list. Replacing it with the snapshot a long
     * download started from would quietly undo every ayah marked or unmarked while it ran. A file
     * only counts for the same recording: after a reciter change the old reciter's file is not it.
     */
    private fun mergeLocalPaths(saved: List<AyahTrack>) {
        val byId = saved.filter { it.localPath != null }.associateBy { it.globalId }
        if (byId.isEmpty()) return
        val latest = PlaylistStore.latest ?: return
        PlaylistStore.latest = latest.copy(
            tracks = latest.tracks.map { track ->
                val file = byId[track.globalId]
                if (file != null && file.remoteUrl == track.remoteUrl) {
                    track.withLocalPath(file.localPath!!)
                } else {
                    track
                }
            },
        )
    }

    private fun preparePlaybackService() {
        // A user who has marked nothing has an empty playlist. Starting the service anyway would
        // put a foreground media notification on screen for an empty queue.
        if (PlaylistStore.latest?.tracks.isNullOrEmpty()) return
        // The service derives surah + queue + index entirely from startGlobal when surah is 0
        // (loadForMode falls back to surahOfGlobal(startGlobal)), so passing the persisted last
        // position with no surah override is what actually restores it — regardless of mode, and
        // even if that ayah isn't in the learned list. Passing uiState's own (possibly wrong,
        // best-effort) surah here would override that derivation with the wrong surah.
        // Resolved by the service when it loads, so a Next pressed while it starts isn't undone.
        startPlaybackService(autoPlay = false, startGlobal = PlaybackService.START_FROM_LAST_POSITION, surah = 0)
    }

    private fun playWithService(startWord: Int = -1) {
        if (PlaylistStore.latest == null) return
        // The holder's own state: this ViewModel's copy of it can still be behind a queue set just now.
        val current = PlayerStateHolder.uiState.value.currentTrack
        // At once, while the app is in the foreground (Android 8+ refuses to start a service from the
        // background). What is not saved on this phone yet is streamed: saving it first left the first
        // Play silent, with nothing to show for it, until up to three files had arrived.
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.play()
        } else {
            PlayerStateHolder.updateStarting(true) // the service says how it goes on
            startPlaybackService(autoPlay = true, startGlobal = current?.globalId ?: 0, startWord = startWord)
        }
        savePlayed?.cancel()
        savePlayed = viewModelScope.launch {
            // Once it is heard, so that saving does not hold up the sound on a slow connection.
            PlayerStateHolder.uiState.first { it.isPlaying }
            withContext(Dispatchers.IO) {
                repository.cacheIntroClips()
                current?.let { track ->
                    val cached = repository.cacheTrack(track)
                    if (cached.localPath != null) mergeLocalPaths(listOf(cached))
                }
            }
            PlayerStateHolder.updateIntroCache(
                repository.isAudhuCached(),
                repository.isBismillahCached(),
            )
        }
    }

    /** Saves the opening clips and the ayah Play began with, for the next time. */
    private var savePlayed: Job? = null

    fun playWithServiceForUi() = playWithService()

    fun playOrResume(onRequestPermission: (() -> Unit) -> Unit) {
        if (PlaylistStore.latest == null) return
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.play()
        } else {
            onRequestPermission { playWithService() }
        }
    }

    fun pause() {
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.pause()
        }
    }

    fun togglePlayPause(onPlayRequested: ((() -> Unit) -> Unit)? = null) {
        if (uiState.value.isPlaying) {
            pause()
        } else if (onPlayRequested != null) {
            onPlayRequested { playWithServiceForUi() }
        } else {
            playWithServiceForUi()
        }
    }

    fun next() {
        // The service applies this too, for external controllers; check here as well so the
        // word reader still steps words before playback has ever started.
        if (!PlayerStateHolder.isServiceReady() && PlayerStateHolder.stepWord(1)) return
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.next()
            return
        }
        // The holder's own state, not this ViewModel's copy of it: the copy catches up
        // asynchronously, so a second quick press could read the index from before the first
        // and step to the same ayah again — two taps of Next would move only one ayah.
        val state = PlayerStateHolder.uiState.value
        if (state.tracks.isEmpty()) return
        // Next always steps one ayah — matching swipe/tap. FULL_SURAH is the one case a queue
        // can run out mid-traversal (repeat SURAH wraps below instead); running past the last
        // ayah crosses into the next surah rather than stalling at the end.
        if (state.mode == PlaybackMode.FULL_SURAH && state.repeatMode != RepeatMode.SURAH &&
            state.currentIndex >= state.tracks.lastIndex
        ) {
            navigateSurahPreview(forward = true)
            return
        }
        val nextIndex = if (state.repeatMode == RepeatMode.SURAH) {
            (state.currentIndex + 1) % state.tracks.size
        } else {
            (state.currentIndex + 1).coerceAtMost(state.tracks.lastIndex)
        }
        PlayerStateHolder.updateIndex(nextIndex)
    }

    fun skipAyah(forward: Boolean) {
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.skipAyah(forward)
            return
        }
        if (forward) next() else previous()
    }

    /**
     * One word forward or back while words play one at a time, whichever view is on screen.
     *
     * The word reader registers its own hook ([PlayerStateHolder.stepWord]) and owns the step
     * there. The whole-ayah view registers nothing — it only lights the word being recited — so
     * without this its "Previous word"/"Next word" buttons fell through to a plain ayah skip and
     * moved a whole ayah. Running off either end of the ayah moves to the next one, as the
     * reader's edge pages do.
     */
    fun stepWordOrAyah(forward: Boolean) {
        val delta = if (forward) 1 else -1
        if (PlayerStateHolder.stepWord(delta)) return
        val state = PlayerStateHolder.uiState.value
        val words = state.ayahWords.count { !it.isEnd }
        val next = state.currentWordIndex + delta
        if (words > 0 && next in 0 until words) {
            PlayerStateHolder.seekToWord(next)
            // Only carry on playing if it already was: a tap while paused moves, it doesn't start.
            if (state.isPlaying) PlayerStateHolder.play()
            return
        }
        skipAyah(forward)
    }

    fun playWord(wordIndex: Int) {
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.seekToWord(wordIndex)
            PlayerStateHolder.play()
        } else {
            val count = uiState.value.wordCount
            val words = uiState.value.ayahWords.count { !it.isEnd }
            PlayerStateHolder.updateWordIndex(wordIndex, if (count > 0) count else words)
        }
    }

    fun previous() {
        // See next(): covers the word reader before the service exists.
        if (!PlayerStateHolder.isServiceReady() && PlayerStateHolder.stepWord(-1)) return
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.previous()
            return
        }
        val state = PlayerStateHolder.uiState.value // see next()
        if (state.tracks.isEmpty()) return
        if (state.mode == PlaybackMode.FULL_SURAH && state.repeatMode != RepeatMode.SURAH &&
            state.currentIndex <= 0
        ) {
            navigateSurahPreview(forward = false)
            return
        }
        val prevIndex = if (state.repeatMode == RepeatMode.SURAH) {
            (state.currentIndex - 1 + state.tracks.size) % state.tracks.size
        } else {
            (state.currentIndex - 1).coerceAtLeast(0)
        }
        PlayerStateHolder.updateIndex(prevIndex)
    }

    /** Crosses a FULL_SURAH boundary in the preview (pre-playback) path — landing on the first
     *  ayah going forward, or the last ayah going backward, same convention as the service. */
    private fun navigateSurahPreview(forward: Boolean) {
        val master = PlaylistStore.latest?.tracks ?: return
        val state = PlayerStateHolder.uiState.value // see next()
        val curSurah = state.currentTrack?.surah
            ?: QueueBuilder.learnedSurahs(master).firstOrNull()
            ?: return
        val newSurah = if (forward) {
            QueueBuilder.nextSurahAll(curSurah)
        } else {
            QueueBuilder.prevSurahAll(curSurah)
        }
        var queue = QueueBuilder.buildQueue(master, state.mode, state.repeatMode, newSurah).ifEmpty { master }
        queue = repository.attachLocalPathsSync(queue)
        val startIndex = if (forward) 0 else (queue.size - 1).coerceAtLeast(0)
        PlayerStateHolder.updateQueue(queue, startIndex)
    }

    fun seekTo(index: Int) {
        PlayerStateHolder.followListOnPlay = false
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.seekTo(index)
            return
        }
        PlayerStateHolder.updateIndex(index)
        if (uiState.value.isPlaying) {
            playWithServiceForUi()
        }
    }

    fun seekTo(positionMs: Long) {
        if (PlayerStateHolder.isServiceReady()) {
            PlayerStateHolder.seekTo(positionMs)
            PlayerStateHolder.play()
            return
        }
        PlayerStateHolder.updateProgress(positionMs, uiState.value.durationMs)
        playWithServiceForUi()
    }

    /**
     * Moves to [surah]:[ayah] in full-surah mode (streams every ayah of the surah).
     * [startPlayback] is true for an explicit Play-from-ayah action (Surah detail);
     * the surah list passes false: what was playing plays on, and what was silent stays silent.
     */
    fun playSurahFrom(surah: Int, ayah: Int) = playSurahFrom(surah, ayah, persistMode = true)

    /**
     * [persistMode] is false for jumps the user didn't frame as "switch to full surah" — a
     * tap on a pin, say. The session still streams the surah (there's no other way to reach an
     * ayah outside the learned queue), but the *saved* mode is left alone, so the next thing
     * that rebuilds the queue — and the next app start — returns to the mode they actually chose.
     */
    fun playSurahFrom(
        surah: Int,
        ayah: Int,
        persistMode: Boolean,
        startPlayback: Boolean = true,
    ) {
        if (PlaylistStore.latest == null) return
        if (persistMode) PlayerSettings.playbackMode = PlaybackMode.FULL_SURAH
        PlayerStateHolder.updateMode(PlaybackMode.FULL_SURAH, PlayerSettings.repeatMode)
        playTrackIn(
            AyahTrack(
                index = ayah,
                globalId = AyahMapping.surahAyahToGlobal(surah, ayah),
                surah = surah,
                ayah = ayah,
                filename = AyahMapping.ayahFilename(surah, ayah),
                remoteUrl = AyahMapping.remoteUrl(surah, ayah),
            ),
            mode = PlaybackMode.FULL_SURAH,
            repeat = PlayerSettings.repeatMode,
            persistMode = persistMode,
            startPlayback = startPlayback,
        )
    }

    /** Ayahs marked a moment ago may not be in the list yet ([rebuildMaster]): they are what is asked for. */
    private suspend fun takeInNewMarks() {
        val ids = LearnedAyahsStore.learnedIds.value
        if (PlaylistStore.latest?.tracks?.size == ids.size && PlaylistStore.latest?.tracks?.all { it.globalId in ids } == true) return
        masterJob?.cancel()
        PlaylistStore.latest = repository.buildLocalSnapshot(ids)
    }

    /** Where the guide ends: the learned ayahs, whatever mode was on when it was opened. [play] recites them. */
    fun startRevising(play: Boolean = false) {
        if (PlaylistStore.latest == null || LearnedAyahsStore.learnedIds.value.isEmpty()) return
        viewModelScope.launch {
            takeInNewMarks()
            PlayerStateHolder.followListOnPlay = false
            PlayerSettings.playbackMode = PlaybackMode.REVISE
            applyModeChange(PlaybackMode.REVISE, PlayerSettings.repeatMode, play)
        }
    }

    /**
     * The surah screen's Revise: plays its learned ayahs, from the first, in Learned ayahs mode. A surah
     * with none is recited in full, for this once: the saved mode stays, unless nothing at all is learned.
     */
    fun reviseSurah(surah: Int) {
        if (PlaylistStore.latest == null) return
        viewModelScope.launch {
            takeInNewMarks()
            val master = PlaylistStore.latest?.tracks.orEmpty()
            val first = master.firstOrNull { it.surah == surah }
            if (first == null) {
                playSurahFrom(surah, 1, persistMode = master.isEmpty())
                return@launch
            }
            reviseFrom(master, first, play = true)
        }
    }

    private fun reviseFrom(master: List<AyahTrack>, track: AyahTrack, play: Boolean) {
        val repeat = PlayerSettings.repeatMode
        PlayerStateHolder.followListOnPlay = false
        PlayerSettings.playbackMode = PlaybackMode.REVISE
        PlayerStateHolder.updateMode(PlaybackMode.REVISE, repeat)
        val queue = QueueBuilder.buildQueue(master, PlaybackMode.REVISE, repeat, track.surah)
        PlayerStateHolder.updateQueue(queue, queue.indexOfFirst { it.globalId == track.globalId })
        if (PlayerStateHolder.isServiceReady()) {
            sendModeIntent(PlaybackMode.REVISE, repeat, track.surah, track.globalId, autoPlay = play, persistMode = true)
        } else if (play) {
            playWithServiceForUi()
        }
    }

    /**
     * The surah list's Learned tab: to a learned ayah, in Learned ayahs mode. What was playing plays on from
     * there; what was silent stays silent, for someone who came to read or recite.
     */
    fun goToLearned(globalId: Int) {
        if (PlaylistStore.latest == null) return
        viewModelScope.launch {
            takeInNewMarks()
            val master = PlaylistStore.latest?.tracks.orEmpty()
            val track = master.firstOrNull { it.globalId == globalId } ?: return@launch
            if (uiState.value.mode == PlaybackMode.REVISE && PlayerStateHolder.isServiceReady()) {
                PlayerSettings.playbackMode = PlaybackMode.REVISE
                selectTrack(track)
            } else {
                reviseFrom(master, track, play = false)
            }
        }
    }

    /**
     * Jumps to a pinned ayah without starting playback. A learned one moves
     * inside the current queue; one that isn't learned borrows full-surah for the
     * session but does not persist that mode.
     */
    fun goToPin(globalId: Int) {
        val master = PlaylistStore.latest?.tracks ?: return
        val track = master.firstOrNull { it.globalId == globalId }
        if (track != null) {
            selectTrack(track)
        } else {
            val (surah, ayah) = AyahMapping.globalToSurahAyah(globalId)
            playSurahFrom(surah, ayah, persistMode = false, startPlayback = false)
        }
    }

    /** Moves to [track] without starting playback. Play starts audio. */
    fun selectTrack(track: AyahTrack) =
        playTrackIn(
            track,
            PlayerSettings.playbackMode,
            PlayerSettings.repeatMode,
            startPlayback = false,
        )

    /** Plays [track] — used when the user explicitly asked to play (Surah detail). */
    fun playTrack(track: AyahTrack) =
        playTrackIn(track, PlayerSettings.playbackMode, PlayerSettings.repeatMode)

    /** [playTrack] with the mode supplied rather than read from settings, so a one-off jump can
     *  use a queue shape the user's saved mode wouldn't build. See [playSurahFrom]. */
    private fun playTrackIn(
        track: AyahTrack,
        mode: PlaybackMode,
        repeat: RepeatMode,
        persistMode: Boolean = true,
        startPlayback: Boolean = true,
    ) {
        val master = PlaylistStore.latest?.tracks ?: return
        PlayerStateHolder.followListOnPlay = false

        if (mode == PlaybackMode.FULL_SURAH || mode == PlaybackMode.WORD_BY_WORD ||
            repeat == RepeatMode.SURAH
        ) {
            var queue = QueueBuilder.buildQueue(master, mode, repeat, track.surah).ifEmpty { master }
            if (mode == PlaybackMode.FULL_SURAH) queue = repository.attachLocalPathsSync(queue)
            val qIndex = queue.indexOfFirst { it.globalId == track.globalId }.coerceAtLeast(0)
            if (!PlayerStateHolder.isServiceReady()) PlayerStateHolder.updateMode(mode, repeat)
            PlayerStateHolder.updateQueue(queue, qIndex)
            if (PlayerStateHolder.isServiceReady()) {
                // The service loads the queue at this ayah itself; seeking here as well
                // would race the intent and briefly play the wrong ayah.
                sendModeIntent(
                    mode, repeat, track.surah, track.globalId,
                    autoPlay = startPlayback, persistMode = persistMode,
                )
            } else if (startPlayback) {
                playWithServiceForUi()
            }
            return
        }

        val masterIndex = master.indexOfFirst { it.globalId == track.globalId }
        if (masterIndex < 0) return
        if (PlayerStateHolder.isServiceReady()) {
            // The service still holds the queue it loaded. If ayahs were marked or unmarked since, the
            // same index is another ayah there, so it loads the present list at this ayah instead.
            val loaded = uiState.value.tracks
            if (loaded.size != master.size || loaded.indices.any { loaded[it].globalId != master[it].globalId }) {
                sendModeIntent(mode, repeat, track.surah, track.globalId, autoPlay = startPlayback, persistMode = persistMode)
                return
            }
            PlayerStateHolder.seekTo(masterIndex)
            if (startPlayback) PlayerStateHolder.play()
        } else {
            // The queue as well: a surah opened once may be on screen.
            PlayerStateHolder.updateMode(mode, repeat)
            PlayerStateHolder.updateQueue(master, masterIndex)
            if (startPlayback) playWithServiceForUi()
        }
    }

    private fun startPlaybackService(
        autoPlay: Boolean,
        startGlobal: Int,
        surah: Int = PlayerStateHolder.uiState.value.currentTrack?.surah ?: 0,
        startWord: Int = -1,
    ) {
        if (PlaylistStore.latest == null) return
        val context = getApplication<Application>()
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_LOAD_PLAYLIST
            putExtra(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
            putExtra(PlaybackService.EXTRA_MODE, modeOnScreen.name)
            putExtra(PlaybackService.EXTRA_PERSIST_MODE, !PlayerStateHolder.openedOnce)
            putExtra(PlaybackService.EXTRA_REPEAT, PlayerSettings.repeatMode.name)
            putExtra(PlaybackService.EXTRA_SURAH, surah)
            putExtra(PlaybackService.EXTRA_START_GLOBAL, startGlobal)
            putExtra(PlaybackService.EXTRA_START_WORD, startWord)
        }
        startServiceCompat(context, intent)
    }

    private fun sendModeIntent(
        mode: PlaybackMode,
        repeat: RepeatMode,
        surah: Int,
        startGlobal: Int,
        autoPlay: Boolean = false,
        persistMode: Boolean = true,
        keepPosition: Boolean = false,
        startWord: Int = -1,
    ) {
        val context = getApplication<Application>()
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = PlaybackService.ACTION_SET_MODE
            putExtra(PlaybackService.EXTRA_MODE, mode.name)
            putExtra(PlaybackService.EXTRA_REPEAT, repeat.name)
            putExtra(PlaybackService.EXTRA_SURAH, surah)
            putExtra(PlaybackService.EXTRA_START_GLOBAL, startGlobal)
            putExtra(PlaybackService.EXTRA_AUTO_PLAY, autoPlay)
            putExtra(PlaybackService.EXTRA_PERSIST_MODE, persistMode)
            putExtra(PlaybackService.EXTRA_KEEP_POSITION, keepPosition)
            putExtra(PlaybackService.EXTRA_START_WORD, startWord)
        }
        startServiceCompat(context, intent)
    }

    /**
     * Sends a command to the playback service.
     *
     * A plain start, not startForegroundService: the service enters the foreground itself when
     * playback actually starts, and startForegroundService would oblige it to do so within
     * seconds even for a command that plays nothing — a crash when it doesn't. Commands come from
     * the UI, so the app is in the foreground; should one arrive after it has gone to the
     * background (where Android 8+ refuses to start services), a running service takes it
     * directly, and otherwise it is dropped rather than crashing the app.
     */
    private fun startServiceCompat(context: Application, intent: Intent) {
        try {
            context.startService(intent)
        } catch (e: IllegalStateException) {
            if (!PlayerStateHolder.deliverCommand(intent)) PlayerStateHolder.updateStarting(false)
        }
    }
}
