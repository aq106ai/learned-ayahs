package com.quran.learnedplayer.player

import com.quran.learnedplayer.ui.i18n.tx
import android.content.Context
import android.content.SharedPreferences
import com.quran.learnedplayer.data.AppTheme
import com.quran.learnedplayer.data.LearnedAyahsStore
import com.quran.learnedplayer.data.HiddenContent
import com.quran.learnedplayer.data.Reciter
import com.quran.learnedplayer.data.SurahNames
import com.quran.learnedplayer.data.WordReciter
import com.quran.learnedplayer.recite.ReciteOptions
import com.quran.learnedplayer.recite.ReciteRepeat
import com.quran.learnedplayer.recite.ReciteUntil
import com.quran.learnedplayer.recite.ReciteWords
import com.quran.learnedplayer.ui.theme.applyAppTheme
import com.quran.learnedplayer.ui.theme.applyPlayerBackground
import com.quran.learnedplayer.ui.theme.snapAppearance
import com.quran.learnedplayer.video.PlayerBackgrounds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What plays: your marked ayahs, or a full surah streamed end to end. */
enum class PlaybackMode {
    /** Play through your learned ayahs. */
    REVISE,

    /** Stream every ayah of the current surah, learned or not. */
    FULL_SURAH,

    /**
     * Play learned ayahs one word at a time. Default audio is the selected ayah reciter
     * (seek inside the ayah MP3). [PlayerSettings.useWordClips] switches to Quran.com
     * isolated word files. The reader is the word-by-word screen; Next/Previous step words.
     */
    WORD_BY_WORD,
    ;

    val label: String
        get() = when (this) {
            REVISE -> tx("Learned ayahs")
            FULL_SURAH -> tx("Full surah")
            WORD_BY_WORD -> tx("Word by word")
        }

    companion object {
        val DEFAULT = REVISE

        fun fromKey(key: String?): PlaybackMode = entries.firstOrNull { it.name == key } ?: DEFAULT
    }
}

/**
 * How the active queue repeats. Orthogonal to [PlaybackMode] — either mode can combine with
 * any repeat setting.
 */
enum class RepeatMode {
    /** No loop; Next/Previous move through the queue once. */
    OFF,

    /** The current surah's queue loops end to end. */
    SURAH,

    /** The current ayah repeats; [PlayerSettings.revisionDelaySeconds] pauses between repeats. */
    AYAH,
    ;

    val label: String
        get() = when (this) {
            OFF -> tx("Off")
            SURAH -> tx("Surah")
            AYAH -> tx("Ayah")
        }

    fun labelFor(playbackMode: PlaybackMode): String =
        if (playbackMode == PlaybackMode.WORD_BY_WORD && this == AYAH) tx("Word") else label

    companion object {
        val DEFAULT = OFF

        fun fromKey(key: String?): RepeatMode = entries.firstOrNull { it.name == key } ?: DEFAULT
    }
}

/**
 * How the whole-ayah reader handles an ayah too tall to fit one screen (2:282 is the extreme
 * case — the Qur'an's longest ayah).
 */
enum class AyahOverflowMode {
    /** Scroll to keep the word being recited centred as it plays. */
    AUTO_SCROLL,

    /** Shrink the ayah's font just enough that the whole thing fits without scrolling. */
    FIT_TO_SCREEN,
    ;

    val label: String
        get() = when (this) {
            AUTO_SCROLL -> tx("Auto scroll")
            FIT_TO_SCREEN -> tx("Fit to screen")
        }

    companion object {
        val DEFAULT = AUTO_SCROLL

        fun fromKey(key: String?): AyahOverflowMode =
            entries.firstOrNull { it.name == key } ?: DEFAULT
    }
}

/** What a tap on the ayah does. Two settings hold it: [PlayerSettings.tapToAdvance], and [PlayerSettings.tapAsks] for the options. */
enum class TapChoice {
    /** The ayah's options come up (`ui/TapMenu.kt`). */
    OPTIONS,

    /** On to the next ayah. */
    NEXT,
    NOTHING,
    ;

    val label: String
        get() = when (this) {
            OPTIONS -> tx("Show options")
            NEXT -> tx("Next ayah")
            NOTHING -> tx("Do nothing")
        }

    companion object {
        fun of(tapToAdvance: Boolean, tapAsks: Boolean): TapChoice = if (!tapToAdvance) NOTHING else if (tapAsks) OPTIONS else NEXT
    }
}

/** The label shown wherever the active mode is surfaced (notification, mini bar, playlist headers). */
fun playbackModeLabel(mode: PlaybackMode, repeatMode: RepeatMode, repeatWord: Boolean = PlayerSettings.repeatWord): String = when {
    repeatWord && mode == PlaybackMode.FULL_SURAH -> tx("Full surah · repeat word")
    repeatWord && mode == PlaybackMode.REVISE -> tx("Learned ayahs · repeat word")
    else -> playbackModeLabelOf(mode, repeatMode)
}

private fun playbackModeLabelOf(mode: PlaybackMode, repeatMode: RepeatMode): String = when (mode) {
    PlaybackMode.FULL_SURAH -> when (repeatMode) {
        RepeatMode.OFF -> tx("Full surah")
        RepeatMode.SURAH -> tx("Full surah · repeat")
        RepeatMode.AYAH -> tx("Full surah · repeat ayah")
    }
    PlaybackMode.REVISE -> when (repeatMode) {
        RepeatMode.OFF -> tx("Learned ayahs")
        RepeatMode.SURAH -> tx("Learned ayahs · repeat surah")
        RepeatMode.AYAH -> tx("Learned ayahs · repeat ayah")
    }
    PlaybackMode.WORD_BY_WORD -> when (repeatMode) {
        RepeatMode.OFF -> tx("Word by word")
        RepeatMode.SURAH -> tx("Word by word")
        RepeatMode.AYAH -> tx("Word by word · repeat word")
    }
}

object PlayerSettings {
    private const val PREFS = "player_settings"
    private const val KEY_REVISION_DELAY = "revision_delay_seconds"
    private const val KEY_SEEN_INTRO = "seen_intro"
    private const val KEY_SEEN_START_TIP = "seen_start_tip"
    private const val KEY_SEEN_RECITE_TIP = "seen_recite_tip"
    private const val KEY_SEEN_SWIPE_TIP = "seen_swipe_tip"
    private const val KEY_RECITER = "reciter"
    private const val KEY_WORD_TRANSLATIONS = "show_word_translations"
    private const val KEY_APP_THEME = "app_theme"
    private const val KEY_SWIPE_TO_NAVIGATE = "swipe_to_navigate"
    private const val KEY_TAP_TO_ADVANCE = "tap_to_advance"
    private const val KEY_TAP_ASKS = "tap_asks"
    private const val KEY_RECITE = "recite"
    private const val KEY_RECITE_WORDS = "recite_words"
    private const val KEY_RECITE_REPEAT = "recite_repeat"
    private const val KEY_RECITE_UNTIL = "recite_until"
    private const val KEY_MICROPHONE_REFUSED = "microphone_refused"
    private const val KEY_RECITE_TIPS = "recite_tips"
    private const val KEY_PLAYBACK_MODE = "playback_mode"
    private const val KEY_REPEAT_MODE = "repeat_mode"
    private const val KEY_LAST_GLOBAL_ID = "last_global_id"
    private const val KEY_AYAH_OVERFLOW_MODE = "ayah_overflow_mode"
    private const val KEY_WORD_RECITER = "word_reciter"
    private const val KEY_SEEK_INSIDE_AYAH_AUDIO = "seek_inside_ayah_audio"
    private const val KEY_USE_WORD_CLIPS = "use_word_clips"
    private const val KEY_PLAYER_BACKGROUND = "player_background"
    private const val KEY_AYAH_TRANSLATION = "show_ayah_translation"
    private const val KEY_TRANSLATION_EDITION = "translation_edition"
    private const val KEY_WORD_MEANING_LANGUAGE = "word_meaning_language"
    private const val KEY_TAFSIR_EDITION = "tafsir_edition"
    private const val KEY_MUSHAF_STYLE = "mushaf_style"
    private const val KEY_UI_LANGUAGE = "ui_language"
    private const val KEY_CONTENT_LANGUAGE = "content_language"
    private const val KEY_HIDDEN_CONTENT = "hidden_content"

    /** Catalog ids (`data/ContentCatalog.kt`). A saved id the catalog no longer has falls back there. */
    const val DEFAULT_TRANSLATION_EDITION = "en-saheeh"
    const val DEFAULT_WORD_MEANING_LANGUAGE = "en"
    /** `ui/theme/Type.kt` QuranFonts; the catalog's `mushafStyles`. */
    const val DEFAULT_MUSHAF_STYLE = "uthmani-madinah"

    /** Selectable pause lengths (seconds) between repeats under [RepeatMode.AYAH]. 0 = no pause. */
    val REVISION_DELAY_CHOICES = listOf(0, 3, 5, 10)

    private var prefs: SharedPreferences? = null

    /** Nothing was ever saved before this start of the app. */
    var freshInstall: Boolean = false
        private set

    /** Call once from Application.onCreate to restore persisted settings. */
    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        freshInstall = prefs?.all?.isEmpty() == true
        _revisionDelay.value = prefs?.getInt(KEY_REVISION_DELAY, 0) ?: 0
        _seenIntro.value = prefs?.getBoolean(KEY_SEEN_INTRO, false) ?: false
        _reciter.value = Reciter.fromKey(prefs?.getString(KEY_RECITER, null))
        _showWordTranslations.value = prefs?.getBoolean(KEY_WORD_TRANSLATIONS, true) ?: true
        _appTheme.value = initialTheme()
        _swipeToNavigate.value = prefs?.getBoolean(KEY_SWIPE_TO_NAVIGATE, true) ?: true
        _tapToAdvance.value = prefs?.getBoolean(KEY_TAP_TO_ADVANCE, true) ?: true
        _tapAsks.value = prefs?.getBoolean(KEY_TAP_ASKS, true) ?: true
        _recite.value = prefs?.getBoolean(KEY_RECITE, true) ?: true
        _mode.value = PlaybackMode.fromKey(prefs?.getString(KEY_PLAYBACK_MODE, null))
        _repeatMode.value = RepeatMode.fromKey(prefs?.getString(KEY_REPEAT_MODE, null))
        _lastGlobalId.value = prefs?.getInt(KEY_LAST_GLOBAL_ID, 0)?.takeIf { it in 1..LearnedAyahsStore.TOTAL_AYAHS } ?: 0
        _ayahOverflowMode.value = AyahOverflowMode.fromKey(prefs?.getString(KEY_AYAH_OVERFLOW_MODE, null))
        _wordReciter.value = WordReciter.fromKey(prefs?.getString(KEY_WORD_RECITER, null))
        _seekInsideAyahAudio.value = prefs?.getBoolean(KEY_SEEK_INSIDE_AYAH_AUDIO, false) ?: false
        _useWordClips.value = prefs?.getBoolean(KEY_USE_WORD_CLIPS, false) ?: false
        _playerBackground.value = prefs?.getString(KEY_PLAYER_BACKGROUND, null) ?: PlayerBackgrounds.PLAIN
        snapAppearance(_appTheme.value, _playerBackground.value)
        _showAyahTranslation.value = prefs?.getBoolean(KEY_AYAH_TRANSLATION, false) ?: false
        // Until content languages there was one translation and English meanings: an install
        // from then reads as exactly that, with nothing to migrate.
        _translationEdition.value = prefs?.getString(KEY_TRANSLATION_EDITION, null) ?: DEFAULT_TRANSLATION_EDITION
        _wordMeaningLanguage.value = prefs?.getString(KEY_WORD_MEANING_LANGUAGE, null) ?: DEFAULT_WORD_MEANING_LANGUAGE
        _tafsirEdition.value = prefs?.getString(KEY_TAFSIR_EDITION, null).orEmpty()
        _mushafStyle.value = prefs?.getString(KEY_MUSHAF_STYLE, null) ?: DEFAULT_MUSHAF_STYLE
        _uiLanguage.value = prefs?.getString(KEY_UI_LANGUAGE, null).orEmpty()
        _wordView.value = prefs?.getBoolean("word_view", false) ?: false
        _repeatWord.value = prefs?.getBoolean("repeat_word", false) ?: false
        // Legacy word mode selected the learned queue and reused AYAH for word repeat.
        if (_mode.value == PlaybackMode.WORD_BY_WORD) {
            wordView = true
            repeatWord = _repeatMode.value == RepeatMode.AYAH
            repeatMode = RepeatMode.OFF
            playbackMode = PlaybackMode.REVISE
        }
    }

    /**
     * The saved theme, or Light for a new install. Dark was the default until Light took its place,
     * and it was saved only when picked, so an install with other settings but no theme saved has
     * been looking at Dark all along: it keeps Dark. Either way the theme is saved now, so that a
     * new install's later settings never make it look like an older one.
     */
    private fun initialTheme(): AppTheme {
        val saved = prefs?.getString(KEY_APP_THEME, null)
        if (saved != null) return AppTheme.fromKey(saved)
        val theme = if (prefs?.all?.isNotEmpty() == true) AppTheme.DARK else AppTheme.DEFAULT
        prefs?.edit()?.putString(KEY_APP_THEME, theme.name)?.apply()
        return theme
    }

    private val _wordView = MutableStateFlow(false)
    val wordViewFlow: StateFlow<Boolean> = _wordView.asStateFlow()
    var wordView: Boolean
        get() = _wordView.value
        set(value) { _wordView.value = value; prefs?.edit()?.putBoolean("word_view", value)?.apply() }

    private val _repeatWord = MutableStateFlow(false)
    val repeatWordFlow: StateFlow<Boolean> = _repeatWord.asStateFlow()
    var repeatWord: Boolean
        get() = _repeatWord.value
        set(value) { _repeatWord.value = value; prefs?.edit()?.putBoolean("repeat_word", value)?.apply() }

    /** Words play one at a time, in either view: Word clips is on, or Repeat is set to Word. */
    val wordPlayback: Boolean get() = useWordClips || repeatWord

    private val _mode = MutableStateFlow(PlaybackMode.DEFAULT)
    val mode: StateFlow<PlaybackMode> = _mode.asStateFlow()

    var playbackMode: PlaybackMode
        get() = _mode.value
        set(value) {
            _mode.value = value
            prefs?.edit()?.putString(KEY_PLAYBACK_MODE, value.name)?.apply()
        }

    private val _repeatMode = MutableStateFlow(RepeatMode.DEFAULT)
    val repeatModeFlow: StateFlow<RepeatMode> = _repeatMode.asStateFlow()

    var repeatMode: RepeatMode
        get() = _repeatMode.value
        set(value) {
            _repeatMode.value = value
            prefs?.edit()?.putString(KEY_REPEAT_MODE, value.name)?.apply()
        }

    private val _lastGlobalId = MutableStateFlow(0)

    /** The last ayah the user was on (0 = none yet), restored on the next cold start. */
    var lastGlobalId: Int
        get() = _lastGlobalId.value
        set(value) {
            val valid = value.takeIf { it in 1..LearnedAyahsStore.TOTAL_AYAHS } ?: 0
            _lastGlobalId.value = valid
            prefs?.edit()?.putInt(KEY_LAST_GLOBAL_ID, valid)?.commit()
        }

    private val _revisionDelay = MutableStateFlow(0)
    val revisionDelay: StateFlow<Int> = _revisionDelay.asStateFlow()

    /** Pause (seconds) before the ayah repeats under [RepeatMode.AYAH]; 0 repeats immediately. */
    var revisionDelaySeconds: Int
        get() = _revisionDelay.value
        set(value) {
            val clamped = value.coerceIn(0, 60)
            _revisionDelay.value = clamped
            prefs?.edit()?.putInt(KEY_REVISION_DELAY, clamped)?.apply()
        }

    /** The welcome guide opened again, from Settings or "Choose what you know". Not saved: it is not a first run. */
    val guideOpen = MutableStateFlow(false)

    private val _seenIntro = MutableStateFlow(false)
    val seenIntroFlow: StateFlow<Boolean> = _seenIntro.asStateFlow()

    /** Whether the welcome guide has been finished or skipped; it appears by itself once per install. */
    var seenIntro: Boolean
        get() = _seenIntro.value
        set(value) {
            _seenIntro.value = value
            prefs?.edit()?.putBoolean(KEY_SEEN_INTRO, value)?.apply()
        }

    /**
     * The one-time tips: for someone with nothing marked, at the player's buttons (`ui/FirstTips.kt`) and in Recite &
     * review (`ui/StartTip.kt`); and for everyone, that a swipe moves between ayahs.
     */
    var seenStartTip: Boolean
        get() = prefs?.getBoolean(KEY_SEEN_START_TIP, false) ?: false
        set(value) { prefs?.edit()?.putBoolean(KEY_SEEN_START_TIP, value)?.apply() }
    var seenReciteTip: Boolean
        get() = prefs?.getBoolean(KEY_SEEN_RECITE_TIP, false) ?: false
        set(value) { prefs?.edit()?.putBoolean(KEY_SEEN_RECITE_TIP, value)?.apply() }
    var seenSwipeTip: Boolean
        get() = prefs?.getBoolean(KEY_SEEN_SWIPE_TIP, false) ?: false
        set(value) { prefs?.edit()?.putBoolean(KEY_SEEN_SWIPE_TIP, value)?.apply() }

    private val _reciter = MutableStateFlow(Reciter.DEFAULT)
    val reciterFlow: StateFlow<Reciter> = _reciter.asStateFlow()

    /**
     * Whose recitation to stream. Read by [com.quran.learnedplayer.data.QuranConstants] to build
     * audio URLs and the cache directory, so changing it requires rebuilding the playlist —
     * go through `PlayerViewModel.setReciter` rather than setting this directly.
     */
    var reciter: Reciter
        get() = _reciter.value
        set(value) {
            _reciter.value = value
            prefs?.edit()?.putString(KEY_RECITER, value.name)?.apply()
        }

    private val _showWordTranslations = MutableStateFlow(true)
    val showWordTranslationsFlow: StateFlow<Boolean> = _showWordTranslations.asStateFlow()

    /** Show each word's meaning ([wordMeaningLanguage]) beneath it in the ayah views. */
    var showWordTranslations: Boolean
        get() = _showWordTranslations.value
        set(value) {
            _showWordTranslations.value = value
            prefs?.edit()?.putBoolean(KEY_WORD_TRANSLATIONS, value)?.apply()
        }

    private val _appTheme = MutableStateFlow(AppTheme.DEFAULT)
    val appThemeFlow: StateFlow<AppTheme> = _appTheme.asStateFlow()

    /** The app's colour theme. Setting it restyles every screen immediately. */
    var appTheme: AppTheme
        get() = _appTheme.value
        set(value) {
            _appTheme.value = value
            applyAppTheme(value)
            prefs?.edit()?.putString(KEY_APP_THEME, value.name)?.apply()
        }

    private val _swipeToNavigate = MutableStateFlow(true)
    val swipeToNavigateFlow: StateFlow<Boolean> = _swipeToNavigate.asStateFlow()

    /** Swipe left/right on the player to move between ayahs (or words, in word-by-word). */
    var swipeToNavigate: Boolean
        get() = _swipeToNavigate.value
        set(value) {
            _swipeToNavigate.value = value
            prefs?.edit()?.putBoolean(KEY_SWIPE_TO_NAVIGATE, value)?.apply()
        }

    private val _recite = MutableStateFlow(true)
    val reciteFlow: StateFlow<Boolean> = _recite.asStateFlow()

    /** Whether the player's header shows Recite & review's microphone. Nothing runs until it is pressed. */
    var recite: Boolean
        get() = _recite.value
        set(value) {
            _recite.value = value
            prefs?.edit()?.putBoolean(KEY_RECITE, value)?.apply()
        }

    /** Chosen in Recite & review's own panel. A value it does not know is the one from before there was a choice. */
    var reciteOptions: ReciteOptions
        get() {
            val plain = ReciteOptions()
            fun saved(key: String) = prefs?.getString(key, null)
            return ReciteOptions(
                words = ReciteWords.entries.find { it.name == saved(KEY_RECITE_WORDS) } ?: plain.words,
                repeat = ReciteRepeat.entries.find { it.name == saved(KEY_RECITE_REPEAT) } ?: plain.repeat,
                until = ReciteUntil.entries.find { it.name == saved(KEY_RECITE_UNTIL) } ?: plain.until,
            )
        }
        set(value) {
            prefs?.edit()
                ?.putString(KEY_RECITE_WORDS, value.words.name)
                ?.putString(KEY_RECITE_REPEAT, value.repeat.name)
                ?.putString(KEY_RECITE_UNTIL, value.until.name)
                ?.apply()
        }

    /** How often Recite & review has said how to see the next word (ReciteController). */
    var reciteTips: Int
        get() = prefs?.getInt(KEY_RECITE_TIPS, 0) ?: 0
        set(value) { prefs?.edit()?.putInt(KEY_RECITE_TIPS, value)?.apply() }

    /** Refused once: when Android then stops asking, it is for good, and not a question merely dismissed. */
    var microphoneRefused: Boolean
        get() = prefs?.getBoolean(KEY_MICROPHONE_REFUSED, false) ?: false
        set(value) { prefs?.edit()?.putBoolean(KEY_MICROPHONE_REFUSED, value)?.apply() }

    private val _tapToAdvance = MutableStateFlow(true)
    val tapToAdvanceFlow: StateFlow<Boolean> = _tapToAdvance.asStateFlow()

    /** Tap the player to move to the next ayah (or word, in word-by-word). */
    var tapToAdvance: Boolean
        get() = _tapToAdvance.value
        set(value) {
            _tapToAdvance.value = value
            prefs?.edit()?.putBoolean(KEY_TAP_TO_ADVANCE, value)?.apply()
        }

    private val _tapAsks = MutableStateFlow(true)
    val tapAsksFlow: StateFlow<Boolean> = _tapAsks.asStateFlow()

    /** A tap on the ayah shows its options (`ui/TapMenu.kt`), or, once that is chosen there or in Settings, moves on. */
    var tapAsks: Boolean
        get() = _tapAsks.value
        set(value) {
            _tapAsks.value = value
            prefs?.edit()?.putBoolean(KEY_TAP_ASKS, value)?.apply()
        }

    var tapChoice: TapChoice
        get() = TapChoice.of(tapToAdvance, tapAsks)
        set(value) {
            if (value != TapChoice.NOTHING) tapAsks = value == TapChoice.OPTIONS
            tapToAdvance = value != TapChoice.NOTHING
        }

    private val _ayahOverflowMode = MutableStateFlow(AyahOverflowMode.DEFAULT)
    val ayahOverflowModeFlow: StateFlow<AyahOverflowMode> = _ayahOverflowMode.asStateFlow()

    /** How the whole-ayah reader handles an ayah taller than one screen. */
    var ayahOverflowMode: AyahOverflowMode
        get() = _ayahOverflowMode.value
        set(value) {
            _ayahOverflowMode.value = value
            prefs?.edit()?.putString(KEY_AYAH_OVERFLOW_MODE, value.name)?.apply()
        }

    private val _wordReciter = MutableStateFlow(WordReciter.DEFAULT)
    val wordReciterFlow: StateFlow<WordReciter> = _wordReciter.asStateFlow()

    /** Whose per-word MP3s to stream/cache in word-by-word playback. */
    var wordReciter: WordReciter
        get() = _wordReciter.value
        set(value) {
            _wordReciter.value = value
            prefs?.edit()?.putString(KEY_WORD_RECITER, value.name)?.apply()
        }


    private val _useWordClips = MutableStateFlow(false)
    val useWordClipsFlow: StateFlow<Boolean> = _useWordClips.asStateFlow()

    /**
     * Play → Word by word: Quran.com isolated clips when true; the ayah reciter (seek
     * to each word) when false.
     */
    var useWordClips: Boolean
        get() = _useWordClips.value
        set(value) {
            _useWordClips.value = value
            prefs?.edit()?.putBoolean(KEY_USE_WORD_CLIPS, value)?.apply()
        }

    private val _playerBackground = MutableStateFlow(PlayerBackgrounds.PLAIN)
    val playerBackgroundFlow: StateFlow<String> = _playerBackground.asStateFlow()

    /**
     * What the player shows behind the ayah: [PlayerBackgrounds.PLAIN] (the app theme, the
     * default), [PlayerBackgrounds.MATCHED] or [PlayerBackgrounds.PHOTOS] (chosen per ayah, as in
     * a shared video), or one theme key throughout (a drawn theme, or `photo:<subject>`).
     */
    var playerBackground: String
        get() = _playerBackground.value
        set(value) {
            _playerBackground.value = value
            applyPlayerBackground(value)
            prefs?.edit()?.putString(KEY_PLAYER_BACKGROUND, value)?.apply()
        }

    private val _showAyahTranslation = MutableStateFlow(false)
    val showAyahTranslationFlow: StateFlow<Boolean> = _showAyahTranslation.asStateFlow()

    /**
     * Show the whole ayah's translation ([translationEdition]) under the Arabic. Off by default;
     * choosing a background turns it on, since that's the look of a shared video.
     */
    var showAyahTranslation: Boolean
        get() = _showAyahTranslation.value
        set(value) {
            _showAyahTranslation.value = value
            prefs?.edit()?.putBoolean(KEY_AYAH_TRANSLATION, value)?.apply()
        }

    private val _translationEdition = MutableStateFlow(DEFAULT_TRANSLATION_EDITION)
    val translationEditionFlow: StateFlow<String> = _translationEdition.asStateFlow()

    /** The whole-ayah translation, by catalog id ("en-saheeh", "qc-54", …), never by name. */
    var translationEdition: String
        get() = _translationEdition.value
        set(value) {
            _translationEdition.value = value
            prefs?.edit()?.putString(KEY_TRANSLATION_EDITION, value)?.apply()
        }

    private val _wordMeaningLanguage = MutableStateFlow(DEFAULT_WORD_MEANING_LANGUAGE)
    val wordMeaningLanguageFlow: StateFlow<String> = _wordMeaningLanguage.asStateFlow()

    /** The language of the word-by-word meanings ("en" is bundled; others download per surah). */
    var wordMeaningLanguage: String
        get() = _wordMeaningLanguage.value
        set(value) {
            _wordMeaningLanguage.value = value
            prefs?.edit()?.putString(KEY_WORD_MEANING_LANGUAGE, value)?.apply()
        }

    private val _tafsirEdition = MutableStateFlow("")
    val tafsirEditionFlow: StateFlow<String> = _tafsirEdition.asStateFlow()

    /** The tafsir opened from the player, by catalog id; empty for none. */
    var tafsirEdition: String
        get() = _tafsirEdition.value
        set(value) {
            _tafsirEdition.value = value
            prefs?.edit()?.putString(KEY_TAFSIR_EDITION, value)?.apply()
        }

    private val _mushafStyle = MutableStateFlow(DEFAULT_MUSHAF_STYLE)
    val mushafStyleFlow: StateFlow<String> = _mushafStyle.asStateFlow()

    /** How the Arabic is drawn, by catalog id (font and script). Unknown ids draw the default. */
    var mushafStyle: String
        get() = _mushafStyle.value
        set(value) {
            _mushafStyle.value = value
            prefs?.edit()?.putString(KEY_MUSHAF_STYLE, value)?.apply()
        }

    private val _uiLanguage = MutableStateFlow("")
    val uiLanguageFlow: StateFlow<String> = _uiLanguage.asStateFlow()

    /**
     * The interface language (`ui/i18n/UiStrings.kt`): "" follows the phone, else "en", "ur", "ar", "id".
     * Set it through [com.quran.learnedplayer.ui.i18n.UiStrings] callers that recreate the Activity.
     */
    var uiLanguage: String
        get() = _uiLanguage.value
        set(value) {
            _uiLanguage.value = value
            prefs?.edit()?.putString(KEY_UI_LANGUAGE, value)?.commit()
        }

    /** The app's language that the translation and word meanings last followed (`data/LanguageContent.kt`); null before any. */
    var contentLanguage: String?
        get() = prefs?.getString(KEY_CONTENT_LANGUAGE, null)
        set(value) { prefs?.edit()?.putString(KEY_CONTENT_LANGUAGE, value)?.apply() }

    /** What a language without a translation has hidden, to be shown again with the next one. */
    var hiddenContent: HiddenContent?
        get() = prefs?.getString(KEY_HIDDEN_CONTENT, null)?.let { HiddenContent(words = 'w' in it, ayah = 'a' in it) }
        set(value) {
            prefs?.edit()?.putString(KEY_HIDDEN_CONTENT, value?.let { (if (it.words) "w" else "") + (if (it.ayah) "a" else "") })?.apply()
        }

    private val _seekInsideAyahAudio = MutableStateFlow(false)
    val seekInsideAyahAudioFlow: StateFlow<Boolean> = _seekInsideAyahAudio.asStateFlow()

    /**
     * In Learned / Full surah, seek the ayah MP3 to a tapped or focused word's QUL timestamp.
     * WORD_BY_WORD mode always plays word files and ignores this.
     */
    var seekInsideAyahAudio: Boolean
        get() = _seekInsideAyahAudio.value
        set(value) {
            _seekInsideAyahAudio.value = value
            prefs?.edit()?.putBoolean(KEY_SEEK_INSIDE_AYAH_AUDIO, value)?.apply()
        }

}

data class PlayerUiState(
    val isLoading: Boolean = false,
    val loadingMessage: String = "Scanning Downloads…",
    val downloadProgress: String? = null,
    val error: String? = null,
    val sourceFileName: String? = null,
    val tracks: List<com.quran.learnedplayer.data.AyahTrack> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    /** Play was pressed and its first sound, or the next, is still loading. */
    val isStarting: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val mode: PlaybackMode = PlaybackMode.DEFAULT,
    val repeatMode: RepeatMode = RepeatMode.DEFAULT,
    val wordPlayback: Boolean = false,
    val ayahWords: List<com.quran.learnedplayer.data.AyahWord> = emptyList(),
    val ayahTextLoading: Boolean = false,
    /** Exact per-word [startMs, endMs) recitation segments for the current ayah. */
    val wordSegments: List<LongRange> = emptyList(),
    val wordSyncExact: Boolean = false,
    /** 0-based content-word index while [mode] is WORD_BY_WORD. */
    val currentWordIndex: Int = 0,
    val wordCount: Int = 0,
    val introLabel: String? = null,
    val audhuCached: Boolean = false,
    val bismillahCached: Boolean = false,
) {
    val currentTrack: com.quran.learnedplayer.data.AyahTrack?
        get() = tracks.getOrNull(currentIndex)

    val fullscreenMeta: String
        get() {
            introLabel?.let { return it }
            val track = currentTrack ?: return ""
            return SurahNames.trackTitle(track.surah, track.ayah)
        }

    val modeLabel: String
        get() = playbackModeLabel(mode, repeatMode)
}
