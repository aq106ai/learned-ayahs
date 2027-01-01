package com.quran.learnedplayer.recite

import com.quran.learnedplayer.data.AyahTrack
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.player.PlayerSettings
import com.quran.learnedplayer.ui.i18n.tx
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.reflect.KMutableProperty0

enum class RecitePhase { CONSENT, LOADING, READY, STARTING, LISTENING, CORRECTING, CHECKING, RESULTS, MESSAGE }

/** How to see the next word, said to those who have not done it yet. [DONE] keeps its room, so that nothing moves. */
enum class Tip { NONE, SHOWN, DONE }

/** Everything the screen shows of a recitation. */
data class ReciteUi(
    val phase: RecitePhase,
    val track: AyahTrack,
    val words: List<String>,
    val status: String,
    /** How the ayah before went, when this one was reached by reciting. */
    val note: String? = null,
    /** The word being put right, or given ([reminder]), while the student recites from it. */
    val fixing: Int = -1,
    val reminder: Boolean = false,
    /** Words that may not be shown. */
    val covered: Set<Int> = emptySet(),
    /** The ayah is not in the learned list: nothing is covered, and it is read aloud. */
    val reading: Boolean = false,
    /** Its words that have not been recited yet: dimmed. */
    val toRead: Set<Int> = emptySet(),
    /** Words the student asked to see, until they are recited. */
    val peeked: Set<Int> = emptySet(),
    /** Words gone past that were not clear: shown, but never as correct. */
    val unsure: Set<Int> = emptySet(),
    /** About here: where the engine's tracker thinks the student is. Only a hint. */
    val hint: Int = -1,
    /** The word to keep in sight. */
    val focus: Int = -1,
    /** The results, or the mark of the word being put right. */
    val marks: List<Mark?>? = null,
    val selected: Int = -1,
    val problem: String? = null,
    val canRetry: Boolean = false,
    val behind: Boolean = false,
    val tip: Tip = Tip.NONE,
    val options: ReciteOptions = ReciteOptions(),
    /** They are open, and nothing is listened to. */
    val choosing: Boolean = false,
    /** How often the ayah or the surah was recited with a mistake, once there is a way on from it. */
    val tries: Int? = null,
) {
    /** While true nothing of the ayah may be shown but the words already recited, unless it is there to be read. */
    val covering get() = phase in COVERING

    /** Tapping the covered words shows the next one. */
    val canPeek get() = phase == RecitePhase.LISTENING && !choosing && covered.isNotEmpty()

    val card: Mark? get() = marks?.getOrNull(if (phase == RecitePhase.RESULTS) selected else fixing)

    companion object {
        val COVERING = setOf(RecitePhase.STARTING, RecitePhase.LISTENING, RecitePhase.CORRECTING, RecitePhase.CHECKING)
    }
}

data class MicLevel(val level: Float = 0f, val muted: Boolean = false)
data class DownloadProgress(val loaded: Long, val total: Long)

/** The player, as far as a recitation moves it. */
interface RecitePlayer {
    /** The ayah after this one in what is being played, or null at the end. */
    val following: AyahTrack?

    /** [following], and what else is around [track], which is the player's ayah. */
    fun around(track: AyahTrack): Around
    val isPlaying: Boolean

    /** The ayah's words, without the end-of-ayah mark. */
    fun words(surah: Int, ayah: Int): List<String>

    /** Without playing anything. The player's current ayah has changed when this returns. */
    fun moveTo(track: AyahTrack)
    fun pause()
}

/** The phone, or a test's stand-ins. */
class ReciteParts(
    val player: RecitePlayer,
    val mistakes: MistakesStore,
    /** Words that were not clear: no mistakes, but to be looked at. */
    val checks: MistakesStore,
    val clips: ReciteClips,
    val microphone: Microphone,
    val newEngine: () -> ReciteEngine,
    val supported: () -> Boolean,
    val online: () -> Boolean,
    val modelIsHere: () -> Boolean,
    val download: suspend (onProgress: (Long, Long) -> Unit) -> Unit,
    /** How often the student has been told how to see the next word. */
    val tipsSeen: KMutableProperty0<Int> = PlayerSettings::reciteTips,
    /** By global id. Only learned ayahs are covered. */
    val isLearned: (Int) -> Boolean = LearnedAyahsStore::isLearned,
    val options: KMutableProperty0<ReciteOptions> = PlayerSettings::reciteOptions,
)

/**
 * Recite & review: the conversation while a student recites from memory, starting with the ayah on
 * screen. A port of web-app/static/js/views/recite.js; keep the two alike. An ayah that is not in the
 * learned list is not covered: it is there to be read aloud, and checked like any other.
 *
 * It keeps the student's flow. An ayah with no mistake leads straight to the next, with the
 * microphone open throughout. A word that was wrong is played, and so is the next word when the
 * student is stuck; listening goes on from it. The results are for stopping, for the end of the
 * list, and for a word that stays wrong.
 *
 * Its [ReciteOptions] are in the panel, beside Finish: words hidden or dimmed, and an ayah or a surah round
 * again. While they are open nothing is listened to, and it goes on from the same word.
 *
 * The ear and the judge are a [ReciteEngine]; what to do next is the judge's answer ([Heard.now]),
 * by the audio's own clock. This never touches the learned list. Mistakes go to a list on this
 * phone; the student's own voice stays in memory, and is gone with the player ([leave]).
 *
 * phase: consent → loading → ready → starting → listening ⇄ correcting
 *                                               listening → checking → results
 *        `message` (with a way on) for anything that stops it
 *
 * Main thread only.
 */
class ReciteController(private val parts: ReciteParts, private val scope: CoroutineScope) {
    private val _ui = MutableStateFlow<ReciteUi?>(null)

    /** Null when nothing is being recited. */
    val ui: StateFlow<ReciteUi?> = _ui.asStateFlow()

    private val _mic = MutableStateFlow(MicLevel())
    val mic: StateFlow<MicLevel> = _mic.asStateFlow()

    private val _progress = MutableStateFlow<DownloadProgress?>(null)
    val progress: StateFlow<DownloadProgress?> = _progress.asStateFlow()

    /** The screen should ask for the microphone, then call [permissionAnswered]. */
    val permissionAsks = Channel<Unit>(Channel.CONFLATED)

    /** Short messages that need no answer. */
    val notices = Channel<String>(Channel.BUFFERED)

    val mistakes get() = parts.mistakes.list
    val checks get() = parts.checks.list

    private var current: Recitation? = null
    private var visible = true
    private var tip: Tip? = null // decided once for each visit to the player

    private val voices = LinkedHashMap<Pair<Int, Int>, OwnVoice>()

    // -- the engine, kept while the player is open ------------------------------------------

    private var engine: ReciteEngine? = null
    private var engineReady = false
    private var whenReady: ((failure: String?) -> Unit)? = null
    private var idle: Job? = null

    private fun withEngine(then: (failure: String?) -> Unit) {
        if (engineReady) return then(null)
        whenReady = then
        if (engine != null) return
        val mine = parts.newEngine()
        engine = mine
        fun tell(failure: String?) {
            if (engine !== mine) return
            if (failure == null) engineReady = true else closeEngine()
            whenReady.also { whenReady = null }?.invoke(failure)
            if (failure == null && !visible) closeEngineLater() // the wait may have ended while it loaded
        }
        mine.open(onReady = { tell(null) }, onFailed = { tell(it) })
    }

    private fun closeEngine() {
        engineReady = false
        engine.also { engine = null }?.close()
    }

    // -- from the screen --------------------------------------------------------------------

    fun offers(track: AyahTrack?) = track != null && ReciteModel.offers(track.surah, track.ayah)

    /** [from]: the word to begin from. */
    fun start(track: AyahTrack, from: Int = 0) {
        if (current != null) return
        if (!offers(track)) {
            notices.trySend(tx("Recite & review is not available for this ayah."))
            return
        }
        val words = parts.player.words(track.surah, track.ayah)
        if (words.isEmpty()) return
        parts.clips.stop()
        val quiet = !parts.player.isPlaying
        parts.player.pause()
        if (tip == Tip.DONE) tip = Tip.NONE
        current = Recitation(track, words, from.takeIf { it in words.indices } ?: 0).also { it.playerWasQuiet = quiet; it.begin() }
    }

    /** [track], which was tapped: the player, which is at [playerAt], may have gone on since and is taken back. */
    fun startAt(track: AyahTrack, playerAt: Int?) {
        if (current != null) return
        if (playerAt != track.globalId && offers(track)) move(track)
        start(track)
    }

    fun agree() = current?.download() ?: Unit
    fun beginNow() = current?.begin() ?: Unit
    fun stop() = current?.stop() ?: Unit
    /** The covered words were tapped: show the next one. */
    fun peek() = current?.askToPeek() ?: Unit
    /** Back, or the microphone button. */
    fun back() = current?.back() ?: Unit
    fun close() = current?.close() ?: Unit
    fun select(word: Int) = current?.select(word) ?: Unit
    fun hearWord() = current?.hearSelected() ?: Unit
    fun hearYourself() = current?.hearYourself() ?: Unit
    fun reciteFromSelected() = current?.let { it.again(it.selected) } ?: Unit
    fun tryAgain() = current?.again(0) ?: Unit
    fun openOptions() = current?.choosing(true) ?: Unit
    fun closeOptions() = current?.choosing(false) ?: Unit
    fun choose(options: ReciteOptions) = current?.choose(options) ?: Unit
    /** On from an ayah or a surah whose every try had a mistake in it. */
    fun leaveBehind() = current?.leaveBehind() ?: Unit
    fun nextAyah() = current?.nextAyah() ?: Unit

    /** [forever]: the system will not ask again, so only its settings can allow it. */
    fun permissionAnswered(granted: Boolean, forever: Boolean) = current?.permissionAnswered(granted, forever) ?: Unit

    private var moving = false

    /** Takes the player along. On its way it may still tell of the ayah it is leaving, which is no one's change. */
    private fun move(to: AyahTrack) {
        moving = true
        try { parts.player.moveTo(to) } finally { moving = false }
    }

    /** The player's ayah, or whether it plays, has changed. Changed by anyone else, the recitation is over. */
    fun playerChanged(globalId: Int?, isPlaying: Boolean) {
        val now = current?.takeIf { !moving } ?: return
        if (!isPlaying) now.playerWasQuiet = true
        if (globalId != now.track.globalId || (isPlaying && now.playerWasQuiet)) now.close()
    }

    /** Out of sight (another app, or the screen off), stop listening: what was heard so far is judged. */
    fun hidden() {
        if (!visible) return
        visible = false
        current?.hidden()
        parts.clips.stop()
        closeEngineLater()
    }

    /** A quarter of a gigabyte is a lot to hold for someone who has gone elsewhere. */
    private fun closeEngineLater() {
        idle?.cancel()
        idle = scope.launch {
            delay(IDLE_MS)
            if (engineReady && current?.usesEngine != true) closeEngine()
        }
    }

    fun shown() {
        visible = true
        idle?.cancel()
    }

    /** The player is left: the microphone, the engine's memory and the student's voice all go. */
    fun leave() {
        current?.close()
        tip = null
        parts.clips.release()
        whenReady = null
        closeEngine()
        idle?.cancel()
        voices.clear()
    }

    // -- the list of mistakes ---------------------------------------------------------------

    /** It shows and plays words, which would give away an ayah being recited. */
    fun reviewing() {
        if (_ui.value?.covering == true) close()
        parts.clips.stop()
    }

    /** The oldest go when there are too many, those of words that were only not clear before any mistake's. */
    private fun keepVoice(key: Pair<Int, Int>, own: OwnVoice?) {
        voices.remove(key)
        if (own != null) voices[key] = own
        while (voices.size > MAX_VOICES) {
            val mistakes = parts.mistakes.list.value.map { it.id to it.word }.toSet()
            voices.remove(voices.keys.firstOrNull { it != key && it !in mistakes } ?: voices.keys.first())
        }
    }

    fun voiceOf(mistake: Mistake): OwnVoice? = voices[mistake.id to mistake.word]

    /** The list also opens over a playing ayah, which stops: only one thing sounds at a time. */
    fun hear(mistake: Mistake, surah: Int, ayah: Int) {
        parts.player.pause()
        parts.clips.word(surah, ayah, mistake.word)
    }

    fun hearVoice(voice: OwnVoice) {
        parts.player.pause()
        parts.clips.own(voice)
    }

    fun stopClips() = parts.clips.stop()

    fun reviewed(mistake: Mistake) {
        parts.clips.stop()
        voices.remove(mistake.id to mistake.word)
        parts.mistakes.remove(mistake.id, mistake.word)
    }

    fun clearMistakes() = clear(parts.mistakes)

    /** Done with a word that was not clear. */
    fun checked(word: Mistake) {
        parts.clips.stop()
        voices.remove(word.id to word.word)
        parts.checks.remove(word.id, word.word)
    }

    fun clearChecks() = clear(parts.checks)

    private fun clear(store: MistakesStore) {
        parts.clips.stop()
        store.list.value.forEach { voices.remove(it.id to it.word) }
        store.clear()
    }

    fun recite(track: AyahTrack, from: Int = 0) {
        close()
        parts.clips.stop()
        parts.player.moveTo(track)
        start(track, from)
    }

    private class Before(val track: AyahTrack, val texts: List<String>, val marks: List<Mark?>, val help: Help)

    /**
     * [corrected]: some word was wrong at first, and played. [reminded]: some word was given. [since]: the
     * word the student chose to begin from; those before it were not asked for.
     */
    data class Help(val corrected: Boolean = false, val reminded: Boolean = false, val since: Int = 0)

    private inner class Recitation(var track: AyahTrack, var texts: List<String>, start: Int) : TurnListener {
        private var reading = inSight(track) // its words stay in sight; decided afresh for each ayah
        private var phase: RecitePhase? = null
        private var closed = false
        private var status = ""
        private var problem: String? = null
        private var askedPermission = false
        private var download: Job? = null
        private var openMic: Microphone.Open? = null
        private var lostTo: String? = null // why the sound was taken away, if it was
        private var watch: Job? = null
        private var missed = 0
        private var quietFor = 0 // samples still to ignore after the app played something
        private var turn: Turn? = null
        private var from = start
        private var judged: Judged? = null // the latest turn's answer
        private var marks: List<Mark?>? = null // earlier words keep theirs when resuming partway
        private var open = emptySet<Int>() // words uncovered while listening
        private var unsure = emptySet<Int>() // words the student has gone past that were not clear
        private var peeked = emptySet<Int>() // words the student asked to see
        private var quietUntil = 0.0 // see AFTER_PEEK_MS, by the audio sent
        private var followed = -1 // the word after the last one heard
        private var prompt = ""
        private var hint = -1
        var selected = -1
            private set
        private var focus = -1
        private var sentMs = 0.0
        private var behind = false
        private var recording = Recording()
        private var fixing = -1 // the word that was wrong or forgotten, shown while the student recites from it
        private val replays = HashMap<Int, Int>() // how often each word of this ayah was played
        private var help = Help(since = start) // what it was played for
        private var reminder = false // `fixing` was forgotten, not wrong
        private var given = -1 // a word played because the student was stuck; noted once they go on from it
        private var look = 0 // the word the judge would show next
        private var peekDue = false // a look asked for while the engine was behind
        private var tapped = Double.NEGATIVE_INFINITY // when a look was last asked for, by the audio sent
        private val noted = HashMap<Int, String>() // words of this ayah already in the list of mistakes, and why
        private val checked = HashSet<Int>() // words of this ayah already in the list of words to check
        private val kept = HashSet<Int>() // mistakes of an earlier attempt, dealt with then: not noted unless made again
        private var carried = false // this ayah was reached by reciting, not chosen
        private var lastAyah: String? = null // how the ayah before went
        private var choosing = false // the options are open, and nothing is listened to
        private var optionsLeft: Job? = null
        private var partway = start > 0 // begun from a later word, which is not the whole ayah
        private var helped = false // a word of this ayah was given, dimmed or not
        private var onceMore = false // this is the ayah just recited, once more
        private var tries = 0 // times round with a mistake, of this ayah or of this surah
        private var pass = newPass() // this time round the surah; see afterAyah()
        private var before: Before? = null // that ayah, for a student who stops right after it
        var playerWasQuiet = false

        val usesEngine get() = phase in ReciteUi.COVERING || phase == RecitePhase.LOADING

        private fun inSight(t: AyahTrack) = parts.options.get().words == ReciteWords.DIMMED || !parts.isLearned(t.globalId)

        private fun newPass() = Pass(whole = parts.player.around(track).surah.firstOrNull(::offers)?.globalId == track.globalId)

        // -- showing ----------------------------------------------------------------------------

        private fun go(next: RecitePhase, text: String) {
            if (closed) return
            phase = next
            status = text
            // Still choosing when a word has been played: it listens once that is done. Anything else ends it.
            if (next != RecitePhase.LISTENING && next != RecitePhase.CORRECTING) choosing = false
            publish()
        }

        /** Not recited yet. Covered, unless the ayah is there to be read: then dimmed. */
        private fun waiting(): Set<Int> =
            if (phase !in ReciteUi.COVERING) emptySet() else (from until texts.size).filterTo(HashSet()) { waiting(it) }

        private fun waiting(i: Int) = i >= from && i !in open && i !in unsure && i !in peeked && i != fixing

        /** Not clear, in this turn or before the word this one began from. */
        private fun unclear(): Set<Int> =
            unsure + (0 until from).filter { marks?.getOrNull(it)?.result == WordResult.NOT_SURE } - open - fixing

        private fun publish() {
            if (closed) return
            _ui.value = ReciteUi(
                phase = phase!!,
                track = track,
                words = texts,
                status = status,
                note = lastAyah?.takeIf { phase == RecitePhase.LISTENING || (phase == RecitePhase.MESSAGE && carried) },
                fixing = if (phase in ReciteUi.COVERING && fixing !in open) fixing else -1,
                reminder = reminder,
                covered = if (reading) emptySet() else waiting(),
                reading = reading,
                toRead = if (reading) waiting() else emptySet(),
                peeked = if (phase in ReciteUi.COVERING) peeked - open - unsure else emptySet(),
                unsure = if (phase in ReciteUi.COVERING) unclear() else emptySet(),
                hint = hint,
                focus = focus,
                marks = marks.takeIf { phase == RecitePhase.RESULTS || (phase == RecitePhase.CORRECTING && !reminder) },
                selected = selected,
                problem = problem.takeIf { phase == RecitePhase.MESSAGE },
                canRetry = phase == RecitePhase.MESSAGE && problem != "unsupported",
                behind = behind && phase == RecitePhase.LISTENING,
                tip = tip?.takeIf { phase == RecitePhase.LISTENING && !reading } ?: Tip.NONE,
                options = parts.options.get(),
                choosing = choosing,
                tries = tries.takeIf { (phase == RecitePhase.LISTENING || phase == RecitePhase.CORRECTING) && theWayOn() != null },
            )
        }

        fun select(i: Int) {
            if (phase != RecitePhase.RESULTS || marks?.getOrNull(i) == null) return
            selected = i
            focus = i
            publish()
        }

        // -- getting ready ----------------------------------------------------------------------

        private fun message(code: String) {
            keepMistakes()
            turn?.drop()
            turn = null
            parts.clips.stop()
            releaseMic()
            problem = code
            go(RecitePhase.MESSAGE, ReciteTexts.problem(code))
        }

        /** One at a time: a second tap would open a second microphone, and nothing would close the first. */
        fun begin() {
            if (phase != null && phase !in setOf(RecitePhase.READY, RecitePhase.MESSAGE, RecitePhase.RESULTS)) return
            problem = null
            when {
                !parts.supported() -> message("unsupported")
                !parts.modelIsHere() -> if (parts.online()) go(RecitePhase.CONSENT, tx("Download the listening model?")) else message("offline")
                !parts.microphone.allowed() -> {
                    askedPermission = true
                    go(RecitePhase.STARTING, tx("Getting ready…"))
                    permissionAsks.trySend(Unit)
                }
                else -> {
                    go(RecitePhase.STARTING, tx("Getting ready…"))
                    withEngine { failure -> if (!closed) { if (failure == null) listen() else message(failure) } }
                }
            }
        }

        fun permissionAnswered(granted: Boolean, forever: Boolean) {
            if (!askedPermission || phase != RecitePhase.STARTING) return
            askedPermission = false
            if (granted) {
                phase = RecitePhase.READY
                begin()
            } else message(if (forever) "blocked" else "denied")
        }

        fun download() {
            if (phase != RecitePhase.CONSENT) return
            _progress.value = DownloadProgress(0, 0)
            go(RecitePhase.LOADING, tx("Downloading the listening model…"))
            download = scope.launch {
                try {
                    parts.download { loaded, total ->
                        val shown = _progress.value
                        if (shown == null || total != shown.total || loaded == total || loaded - shown.loaded > total / 200) {
                            _progress.value = DownloadProgress(loaded, total)
                        }
                    }
                } catch (e: ReciteFailure) {
                    if (!closed) message(if (e.code == "network" && !parts.online()) "offline" else e.code)
                    return@launch
                }
                _progress.value = null
                go(RecitePhase.LOADING, tx("Getting ready…"))
                withEngine { failure -> if (!closed) { if (failure == null) standBy() else message(failure) } }
            }
        }

        private fun standBy() = go(
            RecitePhase.READY,
            if (!parts.isLearned(track.globalId)) tx("Ready. This ayah is not in your learned list, so its words stay in sight. Read it aloud.")
            else if (reading) tx("Ready. The words stay in sight, dimmed until you recite them.")
            else tx("Ready. The ayah will be covered while you recite it from memory."),
        )

        // -- listening --------------------------------------------------------------------------

        private fun listen() {
            // Never open a microphone nobody is looking at: wait there for a tap.
            if (!visible) return standBy()
            parts.player.pause()
            parts.clips.stop()
            fixing = -1
            freshTurn()
            try {
                missed = 0
                lostTo = null
                quietFor = 0
                openMic = parts.microphone.open(onSamples = ::hear, onLost = ::lost)
            } catch (e: ReciteFailure) {
                return message(e.code)
            }
            // The silence limits run on the audio's own clock, which stops with the audio.
            watch = scope.launch {
                while (true) {
                    delay(WATCH_MS)
                    if (++missed > 2) lost("lost")
                }
            }
            hearTurn()
        }

        private fun lost(code: String) {
            when (phase) {
                RecitePhase.LISTENING -> {
                    lostTo = code
                    finish()
                }
                RecitePhase.CORRECTING -> message(code)
                else -> Unit
            }
        }

        /** The app must never hear itself: anything it plays closes our ears, and so does the room's echo of it. */
        private fun hear(pcm: ShortArray) {
            if (openMic == null) return
            missed = 0
            if (parts.clips.playing || parts.player.isPlaying) quietFor = ECHO
            else if (quietFor > 0) quietFor -= pcm.size
            else {
                _mic.value = MicLevel(level(pcm))
                if (phase != RecitePhase.LISTENING || choosing) return
                sentMs += pcm.size * 1000.0 / RECITE_RATE
                recording.push(pcm)
                turn?.push(pcm)
                return
            }
            _mic.value = MicLevel(muted = true)
        }

        private fun freshTurn() {
            open = emptySet()
            unsure = emptySet()
            peeked = emptySet()
            peekDue = false
            look = from
            quietUntil = 0.0
            followed = -1
            hint = -1
            judged = null
            behind = false
        }

        /** The microphone is open: listen to this ayah from `from`. `after`: see [ReciteEngine.begin]. */
        private fun hearTurn(after: Int? = null) {
            // The system can take the engine's memory while a word is being played.
            val ear = engine?.takeIf { engineReady } ?: return message("stopped")
            focus = from
            if (after == null) {
                sentMs = 0.0
                tapped = Double.NEGATIVE_INFINITY
                recording = Recording()
            }
            if (tip == null && !reading) {
                val seen = parts.tipsSeen.get()
                tip = if (seen < TIP_TIMES) Tip.SHOWN else Tip.NONE
                if (seen < TIP_TIMES) parts.tipsSeen.set(seen + 1)
            }
            turn = ear.begin(track.surah, track.ayah, from, after, underWay = carried || fixing >= 0, this)
            prompt = listeningPrompt()
            go(RecitePhase.LISTENING, prompt)
        }

        private fun listeningPrompt(): String {
            val what = when {
                fixing >= 0 -> tx("Listening. Recite from the marked word.")
                reading && from > 0 -> tx("Listening. Read aloud from the first dimmed word, or from the beginning.")
                reading -> tx("Listening. Read this ayah aloud.")
                from > 0 -> tx("Listening. Recite from the first covered word, or from the beginning.")
                else -> tx("Listening. Recite the ayah from memory.")
            }
            if (!carried) return what
            return "${if (onceMore) tx("Ayah {0}, once more", track.ayah) else tx("Ayah {0}", track.ayah)} · $what"
        }

        /** The covered words were tapped: a double tap shows one word, not two. */
        fun askToPeek() {
            if (reading || choosing || phase != RecitePhase.LISTENING || sentMs - tapped < DOUBLE_TAP_MS) return
            tapped = sentMs
            if (tip == Tip.SHOWN) tip = Tip.DONE
            parts.tipsSeen.set(TIP_TIMES)
            peek()
            publish()
        }

        /**
         * A look at the next word, for a student who cannot recall it. Listening goes on undisturbed.
         * It is in the list at once, unlike a word we chose to play: this student said they needed it.
         */
        private fun peek() {
            if (phase != RecitePhase.LISTENING) return
            // What was said last is not heard yet: showing "the next word" now could show, and note, one just recited.
            if (behind) {
                peekDue = true
                return
            }
            var i = look
            unsure = unsure + (from until i).filter { judged?.marks?.getOrNull(it)?.result == WordResult.NOT_SURE }
            while (i < texts.size && !waiting(i)) i++
            if (i >= texts.size) return publish()
            peeked = peeked + i
            help = help.copy(reminded = true)
            quietUntil = sentMs + AFTER_PEEK_MS
            note(i, Reason.PEEKED)
            focus = i
            status = tx("The next word is shown, and added to your mistakes to review.")
            publish()
        }

        override fun onUpdate(heard: Heard) {
            if (phase != RecitePhase.LISTENING) return
            judged = heard.judged
            open = open + heard.confirmed
            hint = heard.hint
            look = heard.look
            behind = sentMs - heard.clockMs >= BEHIND_MS
            // Not clear, but two words after it were right: nothing is given away by showing it.
            unsure = unsure + heard.judged.marks.indices.filter { i ->
                heard.judged.marks[i]?.result == WordResult.NOT_SURE && heard.confirmed.count { it > i } >= MOVED_ON
            }
            if (peeked.isNotEmpty() && (open + unsure).containsAll(peeked)) status = prompt
            // Follow the student, not the first covered word: one that was not clear may stay covered behind them.
            heard.confirmed.maxOrNull()?.let {
                val next = min(it + 1, texts.lastIndex)
                if (next != followed) {
                    followed = next
                    focus = next
                }
            }
            publish()
            if (given >= 0 && heard.confirmed.isNotEmpty()) {
                note(given, Reason.FORGOTTEN)
                given = -1
            }
            if (choosing) return // what was said before they were opened is heard, and acted on once they close
            if (peekDue && !behind) {
                peekDue = false
                peek()
            }
            // Someone who has just looked at a word is given time to say it.
            val now = heard.now
            if (sentMs < quietUntil && (now?.type == "paused" || now?.type == "nothing" || (now?.type == "mistake" && now.word in peeked))) return
            when (now?.type) {
                null -> Unit
                "mistake" -> correct(now.word)
                "next" -> moveOn()
                "paused" -> remind(now.word)
                else -> finish()
            }
        }

        /**
         * This turn's marks over those of earlier turns at the same ayah. A student who went back to
         * the beginning and stopped has not unsaid the words up to the one resumed from. Wrong again after
         * it was played, a word keeps the first recording: that is what went wrong, and a later try may be
         * right and misheard.
         */
        private fun merged(): List<Mark?> = judged!!.marks.mapIndexed { i, w ->
            val earlier = marks?.getOrNull(i)
            when {
                w == null -> earlier
                earlier != null && w.result == WordResult.NOT_REACHED && (i <= from || earlier.result == WordResult.MISTAKE) -> earlier
                w.result == WordResult.MISTAKE || w.result == WordResult.NOT_SURE -> {
                    val again = w.result == WordResult.MISTAKE
                    if (again) kept.remove(i)
                    if (again && earlier?.result == WordResult.MISTAKE && earlier.own != null && !earlier.past && Reason.hearsMistake(earlier.reason)) earlier
                    else w.copy(own = said(i))
                }
                else -> w
            }
        }

        /** The student's own voice at that word, with the words around it. */
        private fun said(i: Int): OwnVoice? {
            val frames = judged!!.around.getOrNull(i) ?: return null
            return recording.wav(max(0, frames.first * FRAME_MS - MARGIN_MS), (frames.last + 1) * FRAME_MS + MARGIN_MS)?.let(::OwnVoice)
        }

        /**
         * Into the list of words to look at again, once for each time the ayah is recited. A word looked
         * at, given or not heard, and then recited wrongly says so instead, with the student's voice, and
         * still counts once. Until it is Done, the list keeps the recording in which something wrong was
         * heard, and what it says of it: a later one may be a right recitation, misheard.
         */
        private fun note(i: Int, kind: String, own: OwnVoice? = null) {
            val before = noted[i]
            if (before != null && (Reason.hearsMistake(before) || !Reason.hearsMistake(kind))) return
            noted[i] = kind
            val key = track.globalId to i
            val listed = parts.mistakes.list.value.find { it.id == key.first && it.word == i }
            if (listed != null && key in voices && Reason.hearsMistake(listed.kind)) {
                return parts.mistakes.note(track.globalId, i, listed.kind, again = before != null)
            }
            parts.mistakes.note(track.globalId, i, kind, again = before != null)
            keepVoice(key, own)
            parts.checks.remove(track.globalId, i) // a word is in one list only
        }

        /**
         * Words that were not clear: nothing interrupts the student for them, but they can be looked at
         * later. Not a first word, which may have been said as listening began, nor a last one cut short by
         * stopping. From an attempt before this one, they were listed then, and may be Done. A word among
         * the mistakes stays there.
         */
        private fun noteChecks(list: List<Mark?>, counts: (Int) -> Boolean = { true }) {
            val reasons = setOf(Reason.PARTLY, Reason.UNCLEAR, Reason.MISSED) + if (judged?.complete == true) setOf(Reason.LAST) else emptySet()
            list.forEachIndexed { i, w ->
                if (w?.result != WordResult.NOT_SURE || w.past || w.reason !in reasons || i in noted || i in checked || !counts(i)) return@forEachIndexed
                checked += i
                val key = track.globalId to i
                if (parts.mistakes.list.value.any { it.id == key.first && it.word == i }) return@forEachIndexed
                parts.checks.note(track.globalId, i, w.reason!!)
                keepVoice(key, w.own)
            }
        }

        /** The ayah is over, or as good as it will get: on to the next or round again, with no break in the listening. */
        private fun moveOn() {
            val options = parts.options.get()
            val all = merged()
            val clean = !partway && !helped && !help.corrected && !help.reminded && all.none { it?.result == WordResult.MISTAKE }
            pass = pass.copy(clean = pass.clean && clean)
            val next = afterAyah(options, track, parts.player.around(track), clean, pass, ::offers)
            val words = next?.let { parts.player.words(it.surah, it.ayah) }.orEmpty()
            if (next == null || words.isEmpty()) return finish()
            lastAyah = "${tx("Ayah {0}", track.ayah)}: ${ReciteTexts.summary(all, help)}"
            noteGiven()
            noteChecks(all)
            // -1: its last word was not heard to end (passed over). Carrying on from there would hear all of it again.
            val after = judged!!.endFrame.takeIf { it >= 0 }
            before = Before(track, texts, all, help)
            val bySurah = options.repeat == ReciteRepeat.SURAH
            val round = bySurah && next.surah == track.surah && next.globalId <= track.globalId
            if (round || next.globalId == track.globalId) tries++
            else if (!bySurah || next.surah != track.surah) tries = 0
            if (round || next.surah != track.surah) pass = Pass(whole = true)
            enter(next, words, after)
        }

        /** [after]: the frame the ayah before ended in, or null to listen afresh. */
        private fun enter(next: AyahTrack, words: List<String>, after: Int?) {
            onceMore = next.globalId == track.globalId
            track = next // before the player hears of it, or it would close this
            reading = inSight(track)
            texts = words
            from = 0
            partway = false
            marks = null
            fixing = -1
            newCount()
            carried = true
            freshTurn()
            tapped = sentMs // a tap meant for the ayah before is not one for this
            if (!onceMore) move(next)
            hearTurn(after)
        }

        private fun theWayOn() = if (tries < TRIES) null else wayOn(parts.options.get(), parts.player.around(track), tries, ::offers)

        /** Every try had a mistake in it, and the student would rather go on. */
        fun leaveBehind() {
            if (choosing || (phase != RecitePhase.LISTENING && phase != RecitePhase.CORRECTING)) return
            val next = theWayOn() ?: return
            val words = parts.player.words(next.surah, next.ayah).ifEmpty { return }
            keepMistakes()
            parts.clips.stop()
            turn?.drop()
            turn = null
            tries = 0
            lastAyah = null
            pass = Pass(whole = next.surah != track.surah)
            enter(next, words, null)
        }

        // -- options ----------------------------------------------------------------------------

        /** Opens or closes them. Listening waits meanwhile, or the silence would pass for being stuck. */
        fun choosing(on: Boolean) {
            if (on == choosing || (on && phase != RecitePhase.LISTENING && phase != RecitePhase.CORRECTING)) return
            choosing = on
            optionsLeft?.cancel()
            if (on) optionsLeft = scope.launch {
                delay(OPTIONS_MS)
                leftOpen()
            }
            if (!on && phase == RecitePhase.LISTENING) status = listeningPrompt().also { prompt = it }
            publish()
        }

        /** The options were opened and forgotten: the microphone may not stay on for that. */
        private fun leftOpen() {
            if (!choosing || closed) return
            if (marksSoFar()) stop() else message("idle")
        }

        fun choose(options: ReciteOptions) {
            val was = parts.options.get()
            parts.options.set(options)
            if (options.repeat != was.repeat || options.until != was.until) tries = 0
            reading = inSight(track)
            publish()
        }

        private fun newCount() {
            replays.clear()
            help = Help(since = marks?.indexOfFirst { it != null } ?: from)
            given = -1
            helped = false
            noted.clear()
            checked.clear()
            kept.clear()
        }

        private fun correct(i: Int) {
            if ((replays[i] ?: 0) >= MAX_REPLAYS) {
                val wrong = judged?.marks?.getOrNull(i)?.result == WordResult.MISTAKE
                return if (parts.options.get().repeat == ReciteRepeat.OFF || !wrong) finish() else passOver(i)
            }
            help = help.copy(corrected = true)
            reminder = false
            given = -1
            marks = merged()
            marks!![i]?.let { if (it.result == WordResult.MISTAKE) note(i, it.reason ?: Reason.DIFFERENT, it.own) }
            playFrom(i, tx("Listen to this word, then recite from it."))
        }

        /**
         * Wrong however often it is played, and we may be mishearing. With a repeat on, that does not end it:
         * the word keeps its mark, and the student goes on from the one after it.
         */
        private fun passOver(i: Int) {
            val all = merged()
            all[i]?.let { note(i, it.reason ?: Reason.DIFFERENT, it.own) }
            if (i + 1 >= texts.size) return moveOn()
            marks = all
            given = -1
            reminder = true
            playFrom(i + 1, tx("Leave that word for now. Listen to the next one, then go on from it."))
        }

        /** Nothing for a while: the next word may have been forgotten. Someone who is reading it forgot nothing. */
        private fun remind(i: Int) {
            if (i >= texts.size) return finish()
            if ((replays[i] ?: 0) >= MAX_REPLAYS) {
                if (!carried || begun(merged())) return finish()
                newCount()
                marks = null
                return message("idle")
            }
            helped = true
            if (!reading) help = help.copy(reminded = true)
            reminder = true
            given = if (reading) -1 else i
            marks = merged()
            playFrom(i, tx("Stuck? Listen to the next word, then go on from it."))
        }

        /** Plays a word, then listens again from it. The microphone stays open, but deaf. */
        private fun playFrom(i: Int, text: String) {
            replays[i] = (replays[i] ?: 0) + 1
            turn?.drop()
            turn = null
            from = i
            fixing = i
            freshTurn()
            focus = i
            go(RecitePhase.CORRECTING, text)
            parts.clips.word(track.surah, track.ayah, i) { if (!closed && phase == RecitePhase.CORRECTING) hearTurn() }
        }

        /** The engine failed while listening. Trying again loads it afresh. */
        override fun onError() {
            turn = null
            closeEngine()
            if (!closed) message("stopped")
        }

        // -- stopping ---------------------------------------------------------------------------

        fun stop() {
            when (phase) {
                RecitePhase.LISTENING -> finish()
                RecitePhase.CORRECTING -> leaveWord()
                else -> Unit
            }
        }

        fun hidden() = stop()

        /** First out of the options. Then, while reciting, first the marks, as Finish. With nothing to mark, or pressed again, out. */
        fun back() {
            if (choosing) return choosing(false)
            if (marksSoFar() && (phase == RecitePhase.LISTENING || phase == RecitePhase.CORRECTING)) stop() else close()
        }

        private fun marksSoFar() =
            judged?.marks?.let(::begun) == true || marks?.let(::begun) == true || (carried && before != null) || behind

        private fun finish() {
            if (phase != RecitePhase.LISTENING) return
            releaseMic()
            go(RecitePhase.CHECKING, tx("Checking…"))
            turn?.stop()
        }

        override fun onDone(heard: Heard) {
            if (phase != RecitePhase.CHECKING) return
            turn = null
            judged = heard.judged
            noteGiven()
            if (!begun(heard.judged.marks)) return nothingNew(heard.heardAny)
            marks = merged()
            noteAll()
            showResults()
        }

        /** Stopped before saying any more of this ayah: the marks from before, if there are any. */
        private fun nothingNew(heardAny: Boolean) {
            val last = before
            if (marks?.let(::begun) == true) {
                noteAll()
                showResults()
            } else if (carried && last != null) backToBefore(last)
            else {
                newCount()
                message(lostTo ?: if (heardAny) "other" else "nothing")
            }
        }

        /** Stopped while a word was being played. */
        private fun leaveWord() {
            parts.clips.stop()
            turn?.drop()
            turn = null
            given = -1
            nothingNew(false)
        }

        /** Stopped before the next ayah was begun: the marks to show are those of the ayah just recited. */
        private fun backToBefore(last: Before) {
            val same = track.globalId == last.track.globalId
            track = last.track // before the player hears of it, as in enter()
            reading = inSight(track)
            texts = last.texts
            marks = last.marks
            newCount()
            help = last.help
            before = null
            from = 0
            carried = false
            lastAyah = null
            if (!same) move(track)
            showResults()
        }

        /** Every mistake about to be shown is in the list too, and every word that was not clear in its own. */
        private fun noteAll() {
            marks!!.forEachIndexed { i, w -> if (w?.result == WordResult.MISTAKE && i !in kept) note(i, w.reason ?: Reason.DIFFERENT, w.own) }
            noteChecks(marks!!)
        }

        /**
         * Ended without the marks (the ayah changed, something was played, the engine failed): what was
         * already heard to be wrong is in the list all the same. The last thing heard is left out unless
         * the student had finished, because it may have been cut short.
         */
        private fun keepMistakes() {
            if (phase != RecitePhase.LISTENING && phase != RecitePhase.CORRECTING && phase != RecitePhase.CHECKING) return
            val heard = judged?.marks?.takeIf(::begun)
            if (heard == null) {
                if (marks?.let(::begun) == true) noteAll()
                return
            }
            noteGiven()
            val last = if (phase == RecitePhase.CHECKING) texts.size else heard.indexOfLast { it != null && it.result != WordResult.NOT_REACHED }
            val all = merged()
            all.forEachIndexed { i, w ->
                if (w?.result == WordResult.MISTAKE && i !in kept && (heard.getOrNull(i)?.result != WordResult.MISTAKE || i < last)) {
                    note(i, w.reason ?: Reason.DIFFERENT, w.own)
                }
            }
            noteChecks(all) { heard.getOrNull(it)?.result != WordResult.NOT_SURE || it < last }
        }

        /** The word given to a student who was stuck, if they have recited it since: they had forgotten it. */
        private fun noteGiven() {
            if (given >= 0 && judged?.marks?.getOrNull(given)?.result == WordResult.CORRECT) note(given, Reason.FORGOTTEN)
            given = -1
        }

        /** Whether any word of this ayah was recited. */
        private fun begun(list: List<Mark?>) = list.any { it != null && it.result != WordResult.NOT_REACHED }

        private fun showResults() {
            parts.clips.stop()
            releaseMic()
            fixing = -1
            selected = listOf(WordResult.MISTAKE, WordResult.NOT_SURE)
                .map { r -> marks!!.indexOfFirst { it?.result == r } }.firstOrNull { it >= 0 } ?: -1
            focus = if (selected >= 0) selected else help.since
            go(RecitePhase.RESULTS, ReciteTexts.summary(marks!!, help))
        }

        fun hearSelected() {
            if (phase == RecitePhase.RESULTS && selected >= 0) parts.clips.word(track.surah, track.ayah, selected)
        }

        fun hearYourself() {
            if (phase == RecitePhase.RESULTS) marks?.getOrNull(selected)?.own?.let(parts.clips::own)
        }

        fun again(start: Int) {
            if (phase != RecitePhase.RESULTS || start < 0) return
            parts.clips.stop()
            reading = inSight(track)
            from = start
            partway = start > 0
            onceMore = false
            tries = 0
            pass = newPass()
            newCount()
            // The marks stay, but they are in the list already, or were marked Done: only a new mistake is noted.
            if (start > 0) {
                marks!!.forEachIndexed { i, w -> if (w?.result == WordResult.MISTAKE) kept.add(i) }
                marks = marks!!.map { it?.copy(past = true) } // see merged()
            } else marks = null
            carried = false
            lastAyah = null
            before = null
            begin()
        }

        fun nextAyah() {
            if (phase != RecitePhase.RESULTS) return
            val next = parts.player.following
            if (next == null) {
                notices.trySend(tx("This is the last ayah here."))
                return
            }
            close()
            move(next)
            start(next)
        }

        // -- letting go -------------------------------------------------------------------------

        private fun releaseMic() {
            watch?.cancel()
            watch = null
            openMic.also { openMic = null }?.release()
            _mic.value = MicLevel()
        }

        fun close() {
            if (closed) return
            keepMistakes()
            closed = true
            turn?.drop()
            turn = null
            releaseMic()
            parts.clips.stop()
            optionsLeft?.cancel()
            download?.cancel()
            _progress.value = null
            if (current === this) {
                current = null
                _ui.value = null
            }
        }
    }

    companion object {
        /** Behind this much, the phone is slower than the recitation: say so. */
        const val BEHIND_MS = 4000

        /** A word is played this often. Wrong again after that, the student decides: we may be mishearing. */
        const val MAX_REPLAYS = 2

        /** After the student has looked at a word: time to go on by themselves before it is also played. */
        const val AFTER_PEEK_MS = 7000

        /** Tapped again sooner than this it is a double tap, not a wish for one more word. */
        const val DOUBLE_TAP_MS = 700

        /** How to see the next word is said this many times, or until the student has done it. */
        const val TIP_TIMES = 3

        /** As in reciteJudge.js: words right after another before the student has gone past it. */
        const val MOVED_ON = 2

        /** Around a stretch of the student's own voice, so that it does not begin or end abruptly. */
        private const val MARGIN_MS = 250
        private const val FRAME_MS = 40

        /** No samples for two of these: the system has taken the sound away. */
        const val WATCH_MS = 2500L

        /** Samples ignored after the app has played something: 0.3 s. */
        const val ECHO = RECITE_RATE * 3 / 10

        /** Nothing is listened to while the options are open, so no silence ends it: this does. */
        const val OPTIONS_MS = 120_000L

        /** In the background this long, the engine's memory is given back. */
        const val IDLE_MS = 60_000L
        private const val MAX_VOICES = 40

        private fun level(pcm: ShortArray): Float {
            var sum = 0.0
            for (x in pcm) sum += x.toDouble() * x
            return (sqrt(sum / pcm.size) / Short.MAX_VALUE * 5).coerceAtMost(1.0).toFloat()
        }
    }
}
