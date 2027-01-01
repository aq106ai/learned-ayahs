// The playback engine — the web counterpart of the Android app's PlaybackService.
//
// Independent axes, exactly as on Android:
//   PlaybackMode  REVISE (your learned ayahs) · FULL_SURAH (every ayah of the surah)
//   RepeatMode    OFF · SURAH (the queue loops) · AYAH (the ayah repeats, with an optional pause
//                 before each repeat)
//   Word playback (settings.useWordClips or settings.repeatWord): the ayah plays one word at a
//                 time, in either mode and with either view on screen. Word clips are
//                 Quran.com's own recording; without them each word is cut from the ayah's
//                 audio. repeatWord repeats the word until Next; it is the footer's fourth
//                 Repeat choice, so choosing it turns the others off.
//
// Rules carried over from PlaybackService:
//   - A session (this page's life) opens with A'udhu billah + Bismillah, once, before the first
//     ayah played, whichever it is. After that Bismillah alone plays before ayah 1 of a surah (not
//     1:1, never At-Tawbah). Only when the ayah starts fresh — not when resuming mid-ayah, not on
//     a repeat, never in word playback.
//   - Next always steps one ayah (one word in word playback). During an intro, Next/Previous skip
//     to the ayah. In FULL_SURAH, running off either end moves into the neighbouring surah.
//     Elsewhere the queue wraps only under repeat SURAH.
//   - Previous goes to the previous ayah; it never "restarts the current one".
//   - Word highlighting uses the reciter's validated segments or nothing — never an estimate.
//   - When a word reader is open, every controller's Next/Previous steps words (stepWordHook).

import { tx } from '../core/i18n.js';
import {
  takesBismillah,
  PlaybackMode,
  QueueBuilder,
  RepeatMode,
  buildMaster,
  globalToSurahAyah,
  isValidGlobalId,
  playbackModeLabel,
  surahAyahToGlobal,
  trackTitle,
} from '../core/quran.js';
import { REMOTE, audioUrls, reciterFromKey } from '../core/reciters.js';
import { activeWordIndex, ayahEndMs } from '../core/wordSync.js';
import * as quran from '../services/quranData.js';

const INTRO_REPLAY_THRESHOLD_MS = 500;


export class PlayerEngine extends EventTarget {
  /**
   * @param {import('../state/store.js').Store} store
   * @param {{proxy: boolean}} options proxy: audio comes from the server's same-origin cache
   */
  constructor(store, { proxy }) {
    super();
    this.store = store;
    this.serverProxy = proxy;
    this.elements = [new Audio(), new Audio()];
    for (const el of this.elements) {
      el.preload = 'auto';
      el.addEventListener('ended', (e) => e.target === this.audio && this.onEnded());
      el.addEventListener('error', (e) => e.target === this.audio && this.onError());
      el.addEventListener('playing', (e) => e.target === this.audio && this.setPlaying(true));
      // Only a pause that sticks counts: not the one fired at the natural end of a clip, nor one
      // the engine immediately follows with play() (word boundaries, intro → ayah).
      el.addEventListener('pause', (e) => {
        const a = e.target;
        // The engine's own pause where an overlong file's ayah ends (cutAtAyahEnd) is an end.
        if (a.dataset.cutPause) {
          delete a.dataset.cutPause;
          return;
        }
        if (a === this.audio && !this.swapping && a.paused && !a.ended) this.setPlaying(false);
      });
      el.addEventListener('loadedmetadata', (e) => e.target === this.audio && this.emit('tick'));
      el.addEventListener('waiting', (e) => e.target === this.audio && this.emit('state'));
    }
    this.audio = this.elements[0];
    this.spare = this.elements[1];
    this.master = [];
    this.queue = [];
    this.index = 0;
    this.surah = 1;
    this.mode = PlaybackMode.REVISE;
    this.repeat = RepeatMode.OFF;
    this.playing = false;
    this.wantPlay = false; // sound was asked for, and nothing has stopped it since
    this.intro = null; // 'AUDHU' | 'BISMILLAH'
    this.sessionOpened = false;
    this.followOnPlay = false; // see followList
    this.visiting = null; // the ayah that a surah was opened at for now only: see savePlace
    this.gapTimer = null;
    this.gapPending = false;
    this.words = [];
    this.segments = null;
    this.wordIndex = 0;
    this.wordBoundaryMs = null;
    this.wordFileMode = false;
    this.stepWordHook = null;
    this.triedRemote = false;
    this.error = null;
    this.rafId = 0;
    this.positionMs = 0;
    this.setupMediaSession();

    store.on((what) => {
      if (what === 'learned' || what === 'all') this.onLearnedChanged(what);
      if (what === 'settings' || what === 'all') this.onSettingsChanged();
    });
  }

  // -- state -------------------------------------------------------------------------------

  emit(type) {
    this.dispatchEvent(new Event(type));
  }

  on(type, fn) {
    this.addEventListener(type, fn);
    return () => this.removeEventListener(type, fn);
  }

  get reciter() {
    return reciterFromKey(this.store.settings.reciter);
  }

  get urls() {
    return audioUrls({ proxy: this.serverProxy && !this.store.settings.streamDirect });
  }

  get track() {
    return this.queue[this.index] ?? null;
  }

  /**
   * Still on this ayah. By id: a change to the learned list rebuilds the queue's track objects,
   * and comparing objects dropped timings that arrived meanwhile (no highlight, no ayah end).
   */
  isTrack(track) {
    return Boolean(track) && this.track?.globalId === track.globalId;
  }

  get contentWords() {
    return this.words.filter((w) => !w.isEnd);
  }

  /** One word at a time: Word clips is on, or Repeat is set to Word. */
  get wordPlayback() {
    const s = this.store.settings;
    return Boolean(s.useWordClips || s.repeatWord);
  }

  get repeatWord() {
    return Boolean(this.store.settings.repeatWord);
  }

  get durationMs() {
    if (this.intro || this.wordPlayback) return 0;
    const d = this.audio.duration;
    if (!Number.isFinite(d)) return 0;
    return this.ayahEndMs() ?? d * 1000;
  }

  /** Where the current ayah ends in its file, when the file runs on past it; else null. */
  ayahEndMs() {
    const track = this.track;
    if (!track || this.intro || this.audio.dataset.src !== this.ayahUrl(track)) return null;
    return ayahEndMs(this.segments, this.audio.duration * 1000);
  }

  /**
   * At the end of an ayah whose file runs on (ayahEndMs): stop there and carry on as if the file
   * had ended. Returns true when it did.
   */
  cutAtAyahEnd() {
    // Once cut the audio is paused: a repeat's pause, or the queue's end, must not cut again.
    if (this.wordPlayback || this.intro || !this.playing || this.gapPending || this.audio.paused) return false;
    const end = this.ayahEndMs();
    if (end == null || this.positionMs < end) return false;
    this.audio.dataset.cutPause = '1';
    this.audio.pause();
    this.onEnded();
    return true;
  }

  get introLabel() {
    if (this.intro === 'AUDHU') return tx("A'udhu Billah");
    if (this.intro === 'BISMILLAH') return tx('Bismillah');
    return null;
  }

  get modeLabel() {
    return playbackModeLabel(this.mode, this.repeat, this.repeatWord);
  }

  /** The word to highlight: the playing word, by validated timings, or -1. */
  get activeWord() {
    if (this.wordPlayback) return this.wordIndex;
    if (this.intro || !this.segments) return -1;
    if (!this.playing && this.positionMs <= 0) return -1;
    return activeWordIndex(this.positionMs, this.segments, this.contentWords.length);
  }

  setPlaying(playing) {
    if (this.playing === playing) return;
    this.playing = playing;
    if (playing) this.startTicker();
    this.updateMediaSession();
    this.emit('state');
  }

  // -- loading -----------------------------------------------------------------------------

  /** Restores mode, repeat and position from the store (the last ayah played). */
  restore() {
    const s = this.store.settings;
    // Word by word used to be a third mode, whose "repeat ayah" repeated the word.
    if (s.playbackMode === 'WORD_BY_WORD') {
      const repeatedWord = s.repeatMode === RepeatMode.AYAH;
      this.store.setSetting('playbackMode', PlaybackMode.REVISE);
      if (repeatedWord) {
        this.store.setSetting('repeatMode', RepeatMode.OFF);
        this.store.setSetting('repeatWord', true);
      }
    }
    this.mode = PlaybackMode[this.store.settings.playbackMode] ?? PlaybackMode.REVISE;
    this.repeat = RepeatMode[this.store.settings.repeatMode] ?? RepeatMode.OFF;
    this.master = buildMaster(this.store.learned);
    // Nothing marked yet: play in Full Surah Mode, which needs no marks. For this session only,
    // so once ayahs are marked the saved mode (Revise by default) applies again.
    if (!this.master.length && this.mode === PlaybackMode.REVISE) this.mode = PlaybackMode.FULL_SURAH;
    const last = this.store.progress.lastGlobalId;
    let start = isValidGlobalId(last) ? last : this.master[0]?.globalId ?? 1;
    // The last ayah may be from Full Surah Mode, in a surah with nothing learned: revising starts
    // at the first learned ayah instead (else Repeat: Surah would leave an empty queue).
    if (this.mode !== PlaybackMode.FULL_SURAH && this.master.length) {
      const startSurah = globalToSurahAyah(start)[0];
      if (!this.master.some((t) => t.surah === startSurah)) start = this.master[0].globalId;
    }
    this.surah = globalToSurahAyah(start)[0];
    this.rebuildQueue(start);
    this.loadIndex(this.index, { autoplay: false, save: false });
  }

  rebuildQueue(keepGlobalId) {
    // From a surah with nothing learned, to the next one that has: else Repeat: Surah would leave an empty queue.
    if (this.mode !== PlaybackMode.FULL_SURAH && this.master.length && !this.master.some((t) => t.surah === this.surah)) {
      this.surah = (this.master.find((t) => t.globalId > keepGlobalId) ?? this.master[0]).surah;
    }
    this.queue = QueueBuilder.buildQueue(this.master, this.mode, this.repeat, this.surah);
    if (!this.queue.length && this.mode !== PlaybackMode.FULL_SURAH) {
      this.index = 0;
      return;
    }
    let i = this.queue.findIndex((t) => t.globalId === keepGlobalId);
    if (i < 0) {
      // Nearest ayah at or after the one we were on, else the first.
      i = this.queue.findIndex((t) => t.globalId > keepGlobalId);
      if (i < 0) i = 0;
    }
    this.index = i;
  }

  /**
   * The first ayahs marked: play those from now on. With nothing marked only Full Surah Mode could
   * play, so it was no choice. A list that comes with an account brings its own saved mode, and a
   * surah being listened to is left to play: the change then waits for Play to be pressed after a
   * pause, unless the user has chosen a mode, a surah or an ayah by then. With the last mark gone it is
   * Full Surah Mode again, for this session, from the ayah on screen.
   */
  followList(what) {
    this.followOnPlay = false;
    if (!this.master.length) {
      if (this.mode === PlaybackMode.REVISE) this.mode = PlaybackMode.FULL_SURAH;
      return;
    }
    if (what === 'learned') {
      this.store.setSetting('playbackMode', PlaybackMode.REVISE);
      this.visiting = null; // it is marked here, and so no visit any more
      if (this.track) this.savePlace(this.track.globalId);
    } else if (this.visiting !== null) return; // the list came from elsewhere: the ayah of the link stays
    if (this.playingOrAboutTo) {
      this.followOnPlay = true;
      return;
    }
    this.useSavedMode();
  }

  useSavedMode() {
    this.followOnPlay = false;
    this.mode = PlaybackMode[this.store.settings.playbackMode] ?? PlaybackMode.REVISE;
    if (this.mode === PlaybackMode.REVISE && !this.master.some((t) => t.surah === this.surah)) this.surah = this.master[0].surah;
  }

  onLearnedChanged(what) {
    const current = this.track?.globalId;
    const hadMarks = this.master.length > 0;
    const modeBefore = this.mode;
    this.master = buildMaster(this.store.learned);
    if (hadMarks !== this.master.length > 0) this.followList(what);
    if (this.mode === modeBefore && this.mode === PlaybackMode.FULL_SURAH) {
      this.emit('state');
      return;
    }
    this.keepAyah(current, { save: what === 'learned' });
    this.emit('state');
  }

  /** The queue again, going on at this ayah where it was if it is still there, else at the next one. */
  keepAyah(current, { save = true } = {}) {
    this.rebuildQueue(current ?? this.master[0]?.globalId ?? 1);
    if (this.track?.globalId === current) return;
    const wasPlaying = this.playing;
    if (this.track) this.loadIndex(this.index, { autoplay: wasPlaying, save });
    else this.stop();
  }

  onSettingsChanged() {
    const reciterKey = this.store.settings.reciter;
    const clips = this.store.settings.useWordClips;
    const direct = this.store.settings.streamDirect;
    const word = this.wordPlayback;
    if (this.lastReciterKey === undefined) {
      Object.assign(this, { lastReciterKey: reciterKey, lastClips: clips, lastDirect: direct, lastWord: word });
      return;
    }
    const wasWord = this.lastWord;
    const changed = reciterKey !== this.lastReciterKey || clips !== this.lastClips || direct !== this.lastDirect || word !== wasWord;
    Object.assign(this, { lastReciterKey: reciterKey, lastClips: clips, lastDirect: direct, lastWord: word });
    if (changed && this.track) {
      // A new reciter means new audio and new timings; keep the ayah, restart it. Going into or
      // out of word playback keeps the word that was being recited.
      let startWord = 0;
      let startMs = 0;
      if (wasWord && word) startWord = this.wordIndex;
      else if (wasWord) startMs = this.segments?.[this.wordIndex]?.[0] ?? 0;
      else if (word && this.segments && !this.intro && this.positionMs > 0) {
        startWord = Math.max(activeWordIndex(this.positionMs, this.segments, this.contentWords.length), 0);
      }
      this.loadIndex(this.index, { autoplay: this.isActive, suppressIntro: !this.intro, startWord, startMs, save: false });
    }
  }

  ayahUrl(track) {
    return this.urls.ayah(this.reciter, track.surah, track.ayah);
  }

  setSource(el, url) {
    if (el.dataset.src !== url) {
      el.dataset.src = url;
      el.src = url;
    }
  }

  /** Word meanings in the chosen language arrived (services/content.js): show them, as above. */
  refreshWords() {
    const track = this.track;
    if (!track || !quran.isTextLoaded()) return;
    const words = quran.wordsSync(track.surah, track.ayah);
    if (words.map((w) => w.translation).join('\u0000') === this.words.map((w) => w.translation).join('\u0000')) return;
    this.words = words;
    this.emit('track');
  }

  async loadAyahData(track) {
    await quran.loadText();
    if (this.store.settings.showWordTranslations || this.wordPlayback) {
      quran.loadTranslations().then(() => {
        if (this.isTrack(track)) {
          this.words = quran.wordsSync(track.surah, track.ayah);
          this.emit('track');
        }
      }, () => {});
    }
    const reciter = this.reciter;
    this.words = quran.wordsSync(track.surah, track.ayah);
    this.segments = quran.segmentsSync(reciter, track.surah, track.ayah);
    if (!this.segments) {
      quran.loadTimings(reciter).then(() => {
        if (this.isTrack(track) && this.reciter.key === reciter.key) {
          this.segments = quran.segmentsSync(reciter, track.surah, track.ayah);
          this.emit('track');
        }
      }, () => {});
    }
  }

  /**
   * Makes queue[index] current. `startWord` (word mode) is 0 or Infinity for "last word". `save`: as the place
   * to come back to. Not when nobody asked to go there: an account's own place may still be on its way.
   */
  loadIndex(index, { autoplay = false, startMs = 0, startWord = 0, suppressIntro = false, starting = true, save = true } = {}) {
    this.cancelGap();
    this.intro = null;
    this.error = null;
    this.triedRemote = false;
    if (!this.queue.length) {
      this.words = [];
      this.segments = null;
      this.emit('track');
      this.emit('state');
      return;
    }
    this.index = Math.min(Math.max(index, 0), this.queue.length - 1);
    const track = this.track;
    this.surah = track.surah;
    if (save) this.savePlace(track.globalId);
    this.words = quran.wordsSync(track.surah, track.ayah);
    this.segments = quran.segmentsSync(this.reciter, track.surah, track.ayah);
    this.positionMs = startMs;
    const ready = this.loadAyahData(track);

    if (this.wordPlayback) {
      ready.then(() => {
        if (!this.isTrack(track)) return;
        const count = this.contentWords.length;
        const word = startWord === Infinity ? Math.max(count - 1, 0) : Math.min(startWord, Math.max(count - 1, 0));
        this.loadWord(word, { autoplay });
      });
    } else {
      const url = this.ayahUrl(track);
      if (this.spare.dataset.src === url && this.audio.dataset.src !== url) {
        // Gapless: the next ayah is already buffered in the spare element.
        this.swapping = true;
        this.audio.pause();
        [this.audio, this.spare] = [this.spare, this.audio];
        this.swapping = false;
      } else {
        this.setSource(this.audio, url);
      }
      try {
        this.audio.currentTime = startMs / 1000;
      } catch {
        // Not seekable yet; it starts from 0, which is what startMs usually is.
      }
      if (autoplay) {
        if (!suppressIntro && this.introFor(track, starting) && startMs < INTRO_REPLAY_THRESHOLD_MS) this.startIntro(this.introFor(track, starting));
        else this.startAudio();
      } else {
        this.audio.pause();
      }
      this.preloadNext();
    }
    this.updateMediaSession();
    this.emit('track');
    this.emit('state');
  }

  /**
   * Remembers the ayah for the next time. Not one that a link opened, or a pin outside the learned list, which
   * would take the place of where someone was. For someone who revises the visit lasts until they choose an
   * ayah or a mode themselves, since what follows in that surah is no place in their list either.
   */
  savePlace(globalId) {
    if (this.visiting !== null) {
      if (globalId === this.visiting) return;
      if (this.revises) return;
      this.visiting = null;
    }
    // Nor one that such a surah goes on to from a learned ayah chosen in it.
    if (this.revises && !this.followOnPlay && !this.master.some((t) => t.globalId === globalId)) return;
    this.store.setLastGlobalId(globalId);
  }

  preloadNext() {
    if (this.wordPlayback || this.repeat === RepeatMode.AYAH) return;
    let next = this.queue[this.index + 1];
    if (!next && this.repeat === RepeatMode.SURAH) next = this.queue[0];
    if (!next || this.introFor(next)) return; // it starts with an intro anyway
    this.setSource(this.spare, this.ayahUrl(next));
    this.spare.load();
  }

  /**
   * The clip that comes before `track`, or null. The opening goes before whichever ayah the session
   * is `starting` with; playback already under way waits for a surah's start to say it.
   */
  introFor(track, starting = false) {
    if (this.wordPlayback || !track) return null;
    if (!this.sessionOpened && (starting || track.ayah === 1)) return 'AUDHU';
    return track.ayah === 1 && takesBismillah(track.surah, track.ayah) ? 'BISMILLAH' : null;
  }

  startAudio() {
    this.wantPlay = true;
    // A clip that failed to load (e.g. while offline) is fetched again on the next attempt.
    if (this.audio.error) this.audio.load();
    const p = this.audio.play();
    if (p) p.catch((err) => this.onPlayRejected(err));
  }

  onPlayRejected(err) {
    if (err?.name === 'NotAllowedError') {
      this.setPlaying(false);
      this.emit('state');
    }
  }

  // -- intro -------------------------------------------------------------------------------

  startIntro(step) {
    this.intro = step;
    this.setSource(this.audio, step === 'AUDHU' ? this.urls.audhu() : this.urls.bismillah());
    this.audio.currentTime = 0;
    this.startAudio();
    this.updateMediaSession();
    this.emit('state');
  }

  advanceIntro() {
    if (this.intro === 'AUDHU' && takesBismillah(this.track?.surah, this.track?.ayah)) {
      this.startIntro('BISMILLAH');
      return;
    }
    this.finishIntro();
  }

  finishIntro({ play = true } = {}) {
    this.sessionOpened = true; // or skipped, or not to be had
    this.intro = null;
    this.setSource(this.audio, this.ayahUrl(this.track));
    this.audio.currentTime = 0;
    if (play) this.startAudio();
    this.preloadNext();
    this.updateMediaSession();
    this.emit('state');
  }

  // -- transport ---------------------------------------------------------------------------

  play() {
    if (this.followOnPlay && !this.isActive) {
      const current = this.track?.globalId;
      this.useSavedMode();
      this.keepAyah(current);
    }
    if (!this.track) return;
    this.error = null;
    this.triedRemote = false;
    const resumingFromGap = this.gapPending;
    this.cancelGap();
    if (this.intro) {
      this.startAudio();
      return;
    }
    if (this.wordPlayback) {
      if (this.audio.ended || this.wordBoundaryReached) this.loadWord(this.wordIndex, { autoplay: true });
      else this.startAudio();
      return;
    }
    if (this.audio.ended) this.audio.currentTime = 0;
    const atStart = this.audio.currentTime * 1000 < INTRO_REPLAY_THRESHOLD_MS;
    const intro = this.introFor(this.track, true);
    if (intro && atStart && !resumingFromGap) {
      this.startIntro(intro);
      return;
    }
    this.startAudio();
  }

  pause() {
    this.wantPlay = false;
    this.cancelGap();
    this.audio.pause();
    this.setPlaying(false);
    this.emit('state');
  }

  toggle() {
    if (this.playing || this.gapPending) this.pause();
    else this.play();
  }

  stop() {
    this.wantPlay = false;
    this.cancelGap();
    this.audio.pause();
    this.intro = null;
    this.setPlaying(false);
    this.emit('state');
  }

  /** The sound asked for may still be on its way. */
  get playingOrAboutTo() {
    return this.isActive || (this.wantPlay && !this.audio.paused && !this.audio.ended);
  }

  get isActive() {
    return this.playing || this.gapPending;
  }

  next() {
    if (this.intro) return this.finishIntro();
    if (this.wordPlayback) return this.stepWord(1);
    if (this.stepWordHook?.(1)) return undefined;
    return this.stepAyah(1);
  }

  prev() {
    if (this.intro) return this.finishIntro();
    if (this.wordPlayback) return this.stepWord(-1);
    if (this.stepWordHook?.(-1)) return undefined;
    return this.stepAyah(-1);
  }

  /**
   * One ayah forward/back, whatever the mode (word playback lands on the first/last word).
   * Returns false when there is nowhere to go: the end of a queue that does not loop.
   */
  stepAyah(delta, { resume = this.isActive } = {}) {
    if (!this.queue.length) return false;
    const last = this.queue.length - 1;
    const target = this.index + delta;
    const startWord = delta > 0 ? 0 : Infinity;
    if (this.mode === PlaybackMode.FULL_SURAH && this.repeat !== RepeatMode.SURAH && (target > last || target < 0)) {
      this.surah = delta > 0 ? QueueBuilder.nextSurahAll(this.surah) : QueueBuilder.prevSurahAll(this.surah);
      this.queue = QueueBuilder.surahAllAyahs(this.surah);
      this.loadIndex(delta > 0 ? 0 : this.queue.length - 1, { autoplay: resume, startWord, starting: false });
      return true;
    }
    if (target >= 0 && target <= last) {
      this.loadIndex(target, { autoplay: resume, startWord, starting: false });
      return true;
    }
    if (this.repeat === RepeatMode.SURAH) {
      this.loadIndex((target + this.queue.length) % this.queue.length, { autoplay: resume, startWord, starting: false });
      return true;
    }
    // Next during the pause before a repeat, with nowhere further to go: play on.
    if (resume && !this.playing && !this.wordPlayback) this.play();
    return false;
  }

  /** The ayah stepAyah(1) would go to, or null at the end of a list or the Qur'an, looping or not. */
  get following() {
    return this.queue[this.index + 1] ?? this.nextSurahStart;
  }

  /** The first ayah after this surah, likewise. */
  get afterSurah() {
    return this.queue.find((t) => t.globalId > this.track.globalId && t.surah !== this.track.surah) ?? this.nextSurahStart;
  }

  /** The ayahs of the surah on screen that are in the queue. */
  get surahTracks() {
    return this.queue.filter((t) => t.surah === this.track.surah);
  }

  get nextSurahStart() {
    if (this.mode !== PlaybackMode.FULL_SURAH || this.repeat === RepeatMode.SURAH) return null;
    const next = QueueBuilder.nextSurahAll(this.surah);
    return next > this.surah ? QueueBuilder.surahAllAyahs(next)[0] : null;
  }

  /** Shows one of those ayahs without playing it (Recite & review). */
  moveTo(track) {
    if (track.globalId === this.track?.globalId) return;
    if (!this.queue.some((t) => t.globalId === track.globalId)) {
      if (this.mode !== PlaybackMode.FULL_SURAH) return;
      this.surah = track.surah;
      this.queue = QueueBuilder.surahAllAyahs(track.surah);
    }
    this.loadIndex(this.queue.findIndex((t) => t.globalId === track.globalId), { autoplay: false, starting: false });
  }

  /** Word mode's "edge pages" and Android's skipAyah. */
  skipAyah(forward) {
    this.stepAyah(forward ? 1 : -1);
  }

  seek(ms) {
    if (this.intro || this.wordPlayback) return;
    this.cancelGap();
    try {
      this.audio.currentTime = Math.max(ms, 0) / 1000;
    } catch {
      return;
    }
    this.positionMs = Math.max(ms, 0);
    this.emit('tick');
  }

  /**
   * Jumps to an ayah of the current queue (or loads its surah in FULL_SURAH) and plays. One outside the list
   * that someone revises needs its full surah, for now only: the saved mode and place stay.
   */
  playGlobal(globalId, { autoplay = true } = {}) {
    if (this.revises && !this.master.some((t) => t.globalId === globalId)) {
      this.openAyah(...globalToSurahAyah(globalId), { visit: true, autoplay });
      return;
    }
    this.followOnPlay = false;
    this.visiting = null;
    let i = this.queue.findIndex((t) => t.globalId === globalId);
    if (i < 0) {
      const [surah] = globalToSurahAyah(globalId);
      if (this.mode === PlaybackMode.FULL_SURAH || !this.master.some((t) => t.globalId === globalId)) {
        const revises = this.revises; // on from a link or a pin: Full Surah is for now only
        this.setModeInternal(PlaybackMode.FULL_SURAH);
        if (revises) this.store.setSetting('playbackMode', PlaybackMode.REVISE);
      }
      this.surah = surah;
      this.queue = QueueBuilder.buildQueue(this.master, this.mode, this.repeat, surah);
      i = Math.max(this.queue.findIndex((t) => t.globalId === globalId), 0);
    }
    this.loadIndex(i, { autoplay });
  }

  /** Whether the learned list is what they play: another surah is then opened for now only. */
  get revises() {
    return this.master.length > 0 && this.store.settings.playbackMode === PlaybackMode.REVISE;
  }

  /**
   * A link to an ayah (core/ayahLink.js), as openAyah. The place someone had is kept (savePlace). Without marks
   * and still at the Qur'an's first ayah they had none, and a reload is to find the link's ayah again.
   */
  openLink(surah, ayah = 1) {
    const had = this.master.length > 0 || this.store.progress.lastGlobalId > 1 || this.store.starting !== null;
    this.openAyah(surah, ayah, { visit: had });
  }

  /**
   * An ayah on screen and ready to play, in Full Surah Mode for now: the saved mode is still the user's own
   * choice. A page may not make a sound before it is touched.
   */
  openAyah(surah, ayah = 1, { visit = false, autoplay = false } = {}) {
    this.followOnPlay = false;
    this.visiting = visit ? surahAyahToGlobal(surah, ayah) : null;
    this.mode = PlaybackMode.FULL_SURAH;
    this.surah = surah;
    this.queue = QueueBuilder.buildQueue(this.master, this.mode, this.repeat, surah);
    this.loadIndex(ayah - 1, { autoplay });
  }

  /** The surah screen's "listen from here": full-surah playback starting at that ayah. */
  playSurahFrom(surah, ayah = 1) {
    this.setModeInternal(PlaybackMode.FULL_SURAH);
    this.surah = surah;
    this.queue = QueueBuilder.surahAllAyahs(surah);
    this.loadIndex(ayah - 1, { autoplay: true });
  }

  /**
   * The surah list: to an ayah, in the mode of the tab it was chosen from. What was playing plays on from
   * there; what was silent stays silent, for someone who came to read or recite.
   */
  goTo(globalId, mode) {
    const autoplay = this.playingOrAboutTo;
    if (mode !== this.mode) this.queue = []; // the other mode's
    this.setModeInternal(mode);
    this.playGlobal(globalId, { autoplay });
  }

  /** As goTo, and the saved mode stays. */
  goToPin(globalId) {
    const saved = this.store.settings.playbackMode;
    this.playGlobal(globalId, { autoplay: this.playingOrAboutTo });
    if (this.master.length) this.store.setSetting('playbackMode', saved);
  }

  /**
   * The surah screen's Revise: its learned ayahs, from the first, in Learned ayahs mode. A surah with none
   * is recited in full, for now only: the saved mode and place stay, unless nothing at all is learned.
   */
  reviseSurah(surah) {
    const first = this.master.find((t) => t.surah === surah);
    if (first) {
      this.setModeInternal(PlaybackMode.REVISE);
      this.surah = surah;
      this.rebuildQueue(first.globalId);
      this.loadIndex(this.index, { autoplay: true });
      return;
    }
    if (this.revises) this.openAyah(surah, 1, { visit: true, autoplay: true });
    else this.playSurahFrom(surah, 1);
  }

  setModeInternal(mode) {
    this.followOnPlay = false;
    this.visiting = null;
    this.mode = mode;
    this.store.setSetting('playbackMode', mode);
  }

  setMode(mode) {
    if (mode === this.mode) {
      this.setModeInternal(mode); // chosen now, whatever is saved
      if (this.track) this.savePlace(this.track.globalId); // no visit any more
      return;
    }
    // Back from a surah opened for now only to revising: to where they were in their list.
    const outside = this.visiting !== null || (this.revises && !this.master.some((t) => t.globalId === this.track?.globalId));
    const back = outside && mode === PlaybackMode.REVISE ? this.store.progress.lastGlobalId : 0;
    const current = back || (this.track?.globalId ?? this.master[0]?.globalId ?? 1);
    const wasPlaying = this.isActive;
    this.setModeInternal(mode);
    this.surah = globalToSurahAyah(current)[0];
    this.rebuildQueue(current);
    this.loadIndex(this.index, { autoplay: wasPlaying, suppressIntro: !this.intro });
  }

  /** Off, Surah or Ayah. Choosing one leaves Repeat: Word, unless `keepWord`. */
  setRepeat(repeat, { keepWord = false } = {}) {
    if (!keepWord && this.repeatWord) this.store.setSetting('repeatWord', false);
    if (repeat === this.repeat) {
      this.updateMediaSession();
      this.emit('state');
      return;
    }
    const current = this.track?.globalId ?? this.master[0]?.globalId ?? 1;
    this.repeat = repeat;
    this.store.setSetting('repeatMode', repeat);
    const before = this.track;
    this.rebuildQueue(current);
    if (this.track?.globalId !== before?.globalId) this.loadIndex(this.index, { autoplay: this.isActive });
    this.preloadNext();
    this.updateMediaSession();
    this.emit('state');
  }

  /** Repeat: Word, the fourth repeat choice: the word being recited repeats until Next. */
  setRepeatWord(on) {
    if (on === this.repeatWord) return;
    if (on) this.setRepeat(RepeatMode.OFF, { keepWord: true });
    this.store.setSetting('repeatWord', on);
    this.updateMediaSession();
    this.emit('state');
  }

  /** Plays word `i` of an ayah again and again, until Next. */
  playWordOnRepeat(globalId, i) {
    if (this.track?.globalId !== globalId) this.playGlobal(globalId);
    this.followOnPlay = false;
    this.setRepeatWord(true);
    this.loadIndex(this.index, { autoplay: true, startWord: i, suppressIntro: true });
  }

  setRevisionDelay(seconds) {
    this.store.setSetting('revisionDelaySeconds', seconds);
    this.emit('state');
  }

  // -- revision gap --------------------------------------------------------------------------

  parkThen(action) {
    const delay = this.store.settings.revisionDelaySeconds;
    if (delay <= 0) {
      action();
      return;
    }
    this.gapPending = true;
    this.emit('state');
    this.gapTimer = setTimeout(() => {
      this.gapPending = false;
      this.gapTimer = null;
      action();
    }, delay * 1000);
  }

  cancelGap() {
    if (this.gapTimer) clearTimeout(this.gapTimer);
    this.gapTimer = null;
    if (this.gapPending) {
      this.gapPending = false;
      this.emit('state');
    }
  }

  // -- ending / errors -----------------------------------------------------------------------

  onEnded() {
    if (this.intro) {
      this.advanceIntro();
      return;
    }
    if (this.wordPlayback) {
      this.onWordEnded();
      return;
    }
    if (this.repeat === RepeatMode.AYAH) {
      this.parkThen(() => {
        this.audio.currentTime = 0;
        this.startAudio();
      });
      return;
    }
    const last = this.queue.length - 1;
    if (this.index < last) this.loadIndex(this.index + 1, { autoplay: true, starting: false });
    else if (this.repeat === RepeatMode.SURAH) this.loadIndex(0, { autoplay: true, starting: false });
    else this.setPlaying(false); // end of the queue
  }

  onError() {
    if (this.intro) {
      // An intro clip that cannot load is skipped, never allowed to block the ayah. A pause sticks.
      this.finishIntro({ play: this.wantPlay });
      return;
    }
    // A preload that failed is retried when the ayah is actually played; nothing to report yet.
    if (!this.wantPlay) return;
    const src = this.audio.dataset.src ?? '';
    const remote = src.startsWith('audio/everyayah/')
      ? `${REMOTE.everyayah}/${src.slice('audio/everyayah/'.length)}`
      : src.startsWith('audio/wbw/')
        ? `${REMOTE.wordClips}/${src.slice('audio/wbw/'.length)}`
        : null;
    if (remote && !this.triedRemote) {
      // The server's cache could not fetch it; the browser may still reach the source directly.
      this.triedRemote = true;
      this.setSource(this.audio, remote);
      this.startAudio();
      return;
    }
    this.error = this.track ? tx("Couldn't load audio for {ref}.", { ref: `${this.track.surah}:${this.track.ayah}` }) : tx("Couldn't load audio.");
    this.wantPlay = false;
    this.setPlaying(false);
    this.emit('error');
    this.emit('state');
  }

  /** After a load error: try the current ayah (or word) again. */
  retry() {
    if (!this.track) return;
    this.error = null;
    this.triedRemote = false;
    if (this.wordPlayback) this.loadWord(this.wordIndex, { autoplay: true });
    else this.loadIndex(this.index, { autoplay: true, suppressIntro: true });
  }

  // -- word by word --------------------------------------------------------------------------

  usesWordClips() {
    return this.store.settings.useWordClips || !this.segments || !this.segments.length;
  }

  loadWord(i, { autoplay }) {
    const track = this.track;
    const count = this.contentWords.length;
    if (!track || !count) {
      this.emit('state');
      return;
    }
    this.cancelGap();
    this.wordIndex = Math.min(Math.max(i, 0), count - 1);
    this.wordBoundaryReached = false;
    this.wordFileMode = this.usesWordClips();
    if (this.wordFileMode) {
      this.wordBoundaryMs = null;
      this.setSource(this.audio, this.urls.word(track.surah, track.ayah, this.wordIndex));
      this.audio.currentTime = 0;
    } else {
      // Cut on the *next word's onset*: QUL's segment ends are often too early.
      const seg = this.segments;
      this.setSource(this.audio, this.ayahUrl(track));
      this.wordBoundaryMs = seg[this.wordIndex + 1]?.[0] ?? null;
      const startAt = seg[this.wordIndex][0] / 1000;
      const seekTo = () => {
        try {
          this.audio.currentTime = startAt;
        } catch {
          // ignored: retried on loadedmetadata
        }
      };
      if (this.audio.readyState >= 1) seekTo();
      else this.audio.addEventListener('loadedmetadata', seekTo, { once: true });
    }
    if (autoplay) this.startAudio();
    else this.audio.pause();
    this.updateMediaSession();
    this.emit('word');
    this.emit('state');
  }

  /** Word ended (clip finished, or the seek boundary was reached). */
  onWordEnded() {
    if (this.repeatWord) {
      this.parkThen(() => this.loadWord(this.wordIndex, { autoplay: true }));
      return;
    }
    this.stepWord(1, { force: true });
  }

  stepWord(delta, { force = false } = {}) {
    const resume = force || this.isActive;
    const count = this.contentWords.length;
    const target = this.wordIndex + delta;
    if (count && target >= 0 && target < count) {
      this.loadWord(target, { autoplay: resume });
      return;
    }
    // The last word of a repeating ayah, reached by playing: the ayah starts again.
    if (force && this.repeat === RepeatMode.AYAH) {
      this.parkThen(() => this.loadWord(0, { autoplay: true }));
      return;
    }
    // Running off either end of the ayah loads the neighbouring ayah's words; in a full surah
    // that can be the next surah's.
    if (!this.stepAyah(delta > 0 ? 1 : -1, { resume }) && force) this.setPlaying(false);
  }

  /** Word overlay in whole-ayah modes: seeks the ayah to a word when the setting allows it. */
  seekToWord(i) {
    if (!this.store.settings.seekInsideAyahAudio || !this.segments?.[i]) return false;
    this.seek(this.segments[i][0]);
    return true;
  }

  /**
   * Word playback cut from the ayah's audio: the playing word has reached the next word's onset,
   * or, for the last word of an ayah whose file runs on, the ayah's end.
   */
  wordBoundaryHit() {
    if (!this.wordPlayback || this.wordFileMode || this.wordBoundaryReached) return false;
    const boundary = this.wordBoundaryMs ?? this.ayahEndMs();
    return boundary != null && this.positionMs >= boundary;
  }

  // -- ticker ------------------------------------------------------------------------------

  startTicker() {
    if (this.rafId) return;
    const tick = () => {
      this.rafId = 0;
      if (!this.playing) return;
      this.positionMs = this.audio.currentTime * 1000;
      if (this.wordBoundaryHit()) {
        this.wordBoundaryReached = true;
        this.audio.pause();
        this.onWordEnded();
      } else {
        this.cutAtAyahEnd();
      }
      this.emit('tick');
      this.rafId = requestAnimationFrame(tick);
    };
    this.rafId = requestAnimationFrame(tick);
    // Background tabs throttle rAF; timeupdate keeps the seek boundary honest there.
    if (!this.timeupdateBound) {
      this.timeupdateBound = true;
      for (const el of this.elements) {
        el.addEventListener('timeupdate', () => {
          if (el !== this.audio || !this.playing || document.visibilityState === 'visible') return;
          this.positionMs = el.currentTime * 1000;
          if (this.wordBoundaryHit()) {
            this.wordBoundaryReached = true;
            el.pause();
            this.onWordEnded();
          } else {
            this.cutAtAyahEnd();
          }
        });
      }
    }
  }

  // -- media session (lock screen, headset, car) ---------------------------------------------

  setupMediaSession() {
    if (!('mediaSession' in navigator)) return;
    const ms = navigator.mediaSession;
    const handlers = {
      play: () => this.play(),
      pause: () => this.pause(),
      stop: () => this.stop(),
      nexttrack: () => this.next(),
      previoustrack: () => this.prev(),
      seekto: (d) => this.seek(d.seekTime * 1000),
    };
    for (const [action, fn] of Object.entries(handlers)) {
      try {
        ms.setActionHandler(action, fn);
      } catch {
        // Unsupported action in this browser.
      }
    }
  }

  updateMediaSession() {
    if (!('mediaSession' in navigator) || typeof MediaMetadata === 'undefined') return;
    const t = this.track;
    if (!t) return;
    let title = trackTitle(t.surah, t.ayah);
    if (this.introLabel) title = `${this.introLabel} · ${title}`;
    if (this.wordPlayback) title += ` · ${tx('word {n}', { n: this.wordIndex + 1 })}`;
    navigator.mediaSession.metadata = new MediaMetadata({
      title,
      artist: this.reciter.displayName,
      album: this.modeLabel,
      artwork: [{ src: new URL('icons/icon.svg', document.baseURI).href, sizes: 'any', type: 'image/svg+xml' }],
    });
    navigator.mediaSession.playbackState = this.playing ? 'playing' : 'paused';
  }
}

export { surahAyahToGlobal };
