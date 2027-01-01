// Recite & review: the panel that takes the place of the player's controls while a student recites
// from memory, starting with the ayah on screen. An ayah that is not in the learned list is not covered:
// it is there to be read aloud, and checked like any other.
//
// It keeps the student's flow. An ayah with no mistake leads straight to the next, with the
// microphone open throughout. A word that was wrong is played, and so is the next word when the
// student is stuck; listening goes on from it. The results are for stopping, for the end of the
// list, and for a word that stays wrong.
//
// Its options (core/reciteOptions.js) are in the panel, beside Finish: words hidden or dimmed, and an ayah
// or a surah round again. While they are open nothing is listened to, and it goes on from the same word.
//
// The ear is lib/recite in a worker (services/recite.js); the judge is core/reciteJudge.js. This
// file is the conversation: consent to the download, listening, the result. It never touches the
// learned list. Mistakes go to a list on this device (`onMistake`); the student's own voice is kept
// in memory only (core/recording.js), to hear a mistake again, and is gone with the player.
//
// phase: loading → ready → starting → listening ⇄ correcting
//                                    listening → checking → results
//        `message` (with a way on) for anything that stops it

import { dialog, h, icon, toast } from '../lib/dom.js';
import { surahName } from '../core/quran.js';
import { ReciteRepeat, ReciteUntil, ReciteWords, afterAyah, reciteOptions, wayOn } from '../core/reciteOptions.js';
import { Recording } from '../core/recording.js';
import { MOVED_ON, Reason, WordResult, nextToShow, saidAround, whatNow } from '../core/reciteJudge.js';
import { downloadMegabytes, microphoneProblem, modelIsCached, modelTier, offersAyah, openEngine, openMicrophone, prepareAudio } from '../services/recite.js';
import { quranText } from './quranText.js';
import { wordClips } from './wordClip.js';
import { tx } from '../core/i18n.js';

const megabytes = (bytes) => Math.round(bytes / 1e6);

/** Behind this much, the device is slower than the recitation: say so. */
const BEHIND_MS = 4000;

/** A word is played this often. Wrong again after that, the student decides: we may be mishearing. */
const MAX_REPLAYS = 2;
/** After the student has looked at a word: time to go on by themselves before it is also played. */
const AFTER_PEEK_MS = 7000;
/** Around a stretch of the student's own voice, so that it does not begin or end abruptly. */
const MARGIN_MS = 250;
const FRAME_MS = 40;
/** Tapped again sooner than this it is a double tap, not a wish for one more word. */
const DOUBLE_TAP_MS = 700;
/** Buttons change under the finger: a second tap on one is not a choice of the next. */
export const SETTLE_MS = 600;
/** Nothing is listened to while the options are open, so no silence ends it: this does. */
const OPTIONS_MS = 120_000;
/** How to see the next word is said this many times, or until the student has done it. */
const TIP_TIMES = 3;
const TIP_KEY = 'la.reciteTips';

const tipsSeen = () => { try { return Number(localStorage.getItem(TIP_KEY)) || 0; } catch { return TIP_TIMES; } };
const setTipsSeen = (n) => { try { localStorage.setItem(TIP_KEY, String(n)); } catch { /* said again next time */ } };

const problemText = (code) => ({
  insecure: tx('The microphone needs a secure page. Open this app over HTTPS, or at localhost on this computer.'),
  unsupported: tx('This browser cannot run Recite & review. Try an up-to-date Chrome, Edge, Firefox or Safari.'),
  denied: tx("The microphone is blocked for this site. Allow it in your browser's site settings, then try again."),
  missing: tx('No microphone was found. Connect one, then try again.'),
  busy: tx('The microphone could not be opened. Another app may be using it.'),
  lost: tx('The microphone was disconnected.'),
  offline: tx('You are offline, and the listening model is not on this device yet. Connect to the internet to download it once.'),
  network: tx('The download did not finish. Check your connection, then try again.'),
  integrity: tx('The downloaded file was damaged, so it was not kept. Please try again.'),
  engine: tx('The listening model could not start on this device.'),
  idle: tx('Listening has stopped, because nothing was heard for a while.'),
  other: tx('Something was heard, but none of it was this ayah. Try again from its first word.'),
  nothing: tx("The ayah was not heard. Check that the right microphone is on and recite a little closer to it."),
})[code] ?? tx('Something went wrong while listening. Please try again.');

const RESULT_LABEL = {
  [WordResult.CORRECT]: () => tx('Correct'),
  [WordResult.MISTAKE]: () => tx('Mistake'),
  [WordResult.NOT_REACHED]: () => tx('Not reached'),
  [WordResult.NOT_SURE]: () => tx('Not sure'),
};

/** Whether the student's own voice at a word that is in the list for this reason holds something wrong. */
export const hearsMistake = ({ reason }) => ![Reason.MISSED, 'forgotten', 'peeked'].includes(reason);

/** What was wrong with a word, for the student. `own`: their voice at it can be heard. */
export function explain(word) {
  if (word.reason === 'forgotten') return tx('You paused here, and the word was played.');
  if (word.reason === 'peeked') return tx('You looked at this word before reciting it.');
  if (word.result === WordResult.CORRECT) return tx('This word was heard as expected.');
  if (word.result === WordResult.NOT_REACHED) return tx('You had stopped before this word, or it was not heard.');
  if (word.result === WordResult.MISTAKE) {
    if (word.reason === Reason.MISSED) {
      const missed = tx('This word was not heard. It may have been skipped.');
      return word.own ? `${missed} ${tx('Your recording plays the words around it. If you hear this word there, the app missed it.')}` : missed;
    }
    if (word.reason === Reason.DIFFERENT) return tx('Something else was heard in place of this word.');
    return tx('Part of this word sounded different from what was expected.');
  }
  if (word.reason === Reason.OPENING) return tx('The first word was not heard. You may have skipped it, or said it just as listening began.');
  if (word.reason === Reason.LAST || word.reason === Reason.ENDING) return tx('This was the last thing heard, and it was not clear enough to judge.');
  if (word.reason === Reason.PARTLY) return tx('Some of this word sounded different, but not enough to call it a mistake.');
  if (word.reason === Reason.MISSED) {
    const hardly = tx('This word was hardly heard, or not at all.');
    return word.own ? `${hardly} ${tx('Your recording plays the words around it. If you hear this word there, the app missed it.')}` : hardly;
  }
  return tx('This word was not heard clearly enough to judge.');
}

/**
 * `corrected`: some word was wrong at first, and played. `reminded`: some word was given. `since`: the word
 * the student chose to begin from; those before it were not asked for.
 */
function summary(words, { corrected, reminded, since = 0 }) {
  const has = (r) => words.some((w) => w?.result === r);
  const doubt = has(WordResult.NOT_SURE) || words.some((w, i) => !w && i >= since);
  if (has(WordResult.MISTAKE) || (corrected && doubt)) return tx('Some words may need another look.');
  if (corrected) return tx('Mistakes were found and corrected.');
  if (doubt) return tx('No mistakes were found, but some words were not clear.');
  if (words.at(-1).result === WordResult.NOT_REACHED) return tx('No mistakes were found in what you recited. You stopped before the end.');
  if (has(WordResult.NOT_REACHED)) return tx('Some words may need another look.');
  if (reminded) return tx('No mistakes were found. You were reminded of a word.');
  return tx('Every word was heard as expected.');
}

/** The way to the lists. Words that were only unclear are never counted as mistakes. */
export const reviewLabel = (mistakes, checks) => (mistakes ? tx('Mistakes to review ({n})', { n: mistakes }) : tx('Words to check ({n})', { n: checks }));

/** Asked once, before anything is downloaded. */
const askToDownload = (tier) => dialog({
  title: tx('Download the listening model?'),
  content: h('div', { class: 'stack', 'data-testid': 'recite-consent' },
    h('p', {}, tx('To listen to you recite, the app needs a one-time download of up to {n} MB. It is then kept on this device and works offline.', { n: downloadMegabytes(tier) })),
    h('p', {}, tx('Your voice stays on this device and is never sent anywhere. Your recitation is kept only until you leave the player, so that you can hear a mistake again.')),
    h('p', { class: 'small muted' }, tx('This is a practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher.'))),
  actions: [
    { label: tx('Not now'), value: false },
    { label: tx('Download'), value: true, primary: true },
  ],
});

/** Ends the engine and frees its memory, when the player is left. */
export function closeListener(shared) {
  shared.listener?.close();
  shared.listener = null;
}

/**
 * Starts on engine.track, and moves the player on as the student goes (`globalId` says to which
 * ayah). `shared.listener` is the engine once it is loaded, which the player keeps for next time
 * (closeListener), and `shared.tip` whether it says how to see the next word: true, 'done' once the
 * student has, or false. `onClose()` runs once, after everything else is released; `onNext()` after the
 * student chose the next ayah. `onMistake({id, word, kind, wav})` for each word that was wrong or
 * had to be given; `onCheck` likewise for each that was not clear, which is no mistake; `onReview()` opens
 * the list of them, when `mistakes()` or `checks()` of them are waiting. `start`: the word to begin from.
 * `onward`: reached by "Next ayah", so it is covered from the first moment, before the checks are done.
 * `isLearned(globalId)`: only those ayahs are covered. `options()`: the settings that hold the panel's options, and `setOption(key, value)` changes one. `onSession(on)` as the student begins to be heard, and once when that is over, however it ends.
 * @returns {{el, globalId, listening, attach(wordEls), focus(), keepInView(), refresh(), back(), close()}}
 */
export function recite({ engine, shared, onClose, onNext, onMistake, onCheck = () => {}, onReview, onSession = () => {}, mistakes, checks = () => 0, isLearned = () => true, options: saved = () => ({}), setOption = () => {}, start = 0, onward = false }) {
  let track = engine.track;
  const options = () => reciteOptions(saved());
  const inSightFor = (t) => options().words === ReciteWords.DIMMED || !isLearned(t.globalId);
  let reading = inSightFor(track); // its words stay in sight; decided afresh for each ayah
  const tier = modelTier();
  const wordCount = engine.contentWords.length;
  let phase = null;
  let closed = false;
  let heard = false; // a session is on: see onSession
  let loading = null; // the engine while it loads; shared.listener afterwards
  let context = null;
  let mic = null;
  let turn = null;
  let from = start < wordCount ? start : 0;
  let judged = null; // the latest turn's answer
  let words = null; // the results on show: earlier words keep theirs when resuming partway
  let open = new Set(); // words uncovered while listening
  let unsure = new Set(); // words the student has gone past that were not clear: shown, but never as correct
  let peeked = new Set(); // words the student asked to see
  let quietUntil = 0; // see AFTER_PEEK_MS, by the audio sent
  let prompt = '';
  let hint = -1;
  let selected = -1;
  let wordEls = [];
  let sentMs = 0;
  let recording = new Recording();
  let fixing = -1; // the word that was wrong or forgotten, shown while the student recites from it
  let replays = new Map(); // how often each word of this ayah was played
  let help = { corrected: false, reminded: false, since: from }; // what it was played for; see summary()
  let reminder = false; // `fixing` was forgotten, not wrong
  let given = -1; // a word played because the student was stuck; noted once they go on from it
  let behind = false; // the engine has yet to hear the last few seconds
  let peekDue = false; // a look asked for meanwhile
  let tapped = -Infinity; // when a look was last asked for, by the audio sent
  let settled = 0; // when the buttons now on screen begin to count
  let noted = new Map(); // words of this ayah already in the list of mistakes, and why
  let checked = new Set(); // words of this ayah already in the list of words to check
  let kept = new Set(); // mistakes of an earlier attempt, dealt with then: not noted unless made again
  let carried = false; // this ayah was reached by reciting, not chosen
  let lastAyah = ''; // how the ayah before went
  let before = null; // that ayah and its marks, for a student who stops right after it
  let beginning = false;
  let choosing = false; // the options are open, and nothing is listened to
  let optionsTimer = 0;
  let redraw = () => {}; // what the panel shows but for them
  const offers = (t) => offersAyah(t.surah, t.ayah);
  let partway = from > 0; // begun from a later word, which is not the whole ayah
  let helped = false; // a word of this ayah was given, dimmed or not
  let oncemore = false; // this is the ayah just recited, once more
  let tries = 0; // times round with a mistake, of this ayah or of this surah
  let pass = newPass(track); // this time round the surah; see afterAyah()

  const panel = h('section', { class: 'recite-panel', tabindex: '-1', 'aria-label': tx('Recite & review'), 'data-testid': 'recite-panel' });
  const status = h('p', { class: 'recite-status', role: 'status', 'aria-live': 'polite', 'data-testid': 'recite-status' });
  const meter = h('span');
  const bar = h('span');

  const clips = wordClips(engine);
  const button = (label, iconName, testid, onClick, cls = '') => h('button', { class: `btn ${cls}`.trim(), type: 'button', 'data-testid': testid, onClick }, iconName ? icon(iconName) : null, label);
  /** The live region stays in place between draws, or screen readers would miss its changes. */
  const body = h('div', { class: 'recite-body' });
  /** The way on: always in sight, while the rest scrolls. */
  const foot = h('div', { class: 'recite-foot' });
  /** The way out. Not while reciting: Finish shows the marks first, so that no mistake is lost. */
  const leaveBtn = h('button', { class: 'btn ghost icon-only recite-leave', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'recite-close', onClick: () => close() }, icon('x'));
  panel.append(h('div', { class: 'recite-said' }, status, h('div', { class: 'recite-scroll' }, body)), foot, leaveBtn);
  const focus = () => panel.focus({ preventScroll: true });
  const show = (text, rest, buttons, { leave = true } = {}) => {
    // Keyboard focus stays on a button that is still there, else in the panel. On opening it moves
    // here from the microphone button, where a stray Space would close the panel again.
    const active = document.activeElement;
    const keep = !active || active === document.body || body.contains(active) || foot.contains(active) || (active === leaveBtn && !leave);
    const had = foot.contains(active) ? active.dataset.testid : null;
    status.textContent = text;
    body.replaceChildren(...rest.filter(Boolean));
    foot.replaceChildren(...buttons.filter(Boolean));
    foot.classList.toggle('three', Boolean(foot.querySelector('[data-testid=recite-onward]')));
    leaveBtn.hidden = !leave;
    const same = had && foot.querySelector(`[data-testid="${had}"]:not(:disabled)`);
    if (same) same.focus({ preventScroll: true });
    else if (keep) focus();
  };

  function newPass(t) {
    return { whole: engine.surahTracks.find(offers)?.globalId === t.globalId, clean: true };
  }

  const settle = () => { settled = performance.now() + SETTLE_MS; };
  const once = (act) => () => { if (performance.now() >= settled) act(); };

  /**
   * While reciting: Finish, in one place throughout. Tapping the covered words shows the next one; for
   * those who cannot tap them there is a button that only a keyboard or a screen reader comes to.
   */
  function reciteButtons(onFinish) {
    const end = button(tx('Finish'), 'square', 'recite-stop', once(onFinish));
    end.setAttribute('aria-label', tx('Finish and see your marks'));
    end.disabled = !onFinish;
    end.firstElementChild.classList.add('filled');
    const look = onFinish && !reading ? button(tx('Show next word'), null, 'recite-peek', askToPeek, 'recite-peek') : null;
    look?.setAttribute('aria-disabled', String(phase !== 'listening'));
    const choose = button(null, 'sliders', 'recite-options', () => choosingNow(true), 'icon-only');
    choose.setAttribute('aria-label', tx('Options'));
    choose.title = tx('Options');
    choose.disabled = !onFinish;
    const on = onFinish && theWayOn() ? button(onwardLabel(), null, 'recite-onward', once(leaveBehind)) : null;
    return [look, choose, end, on];
  }

  // -- options -----------------------------------------------------------------------------

  const around = () => ({ surah: engine.surahTracks, following: engine.following, beyond: engine.afterSurah });
  /** The way on for someone whose every try has a mistake in it. */
  const theWayOn = () => wayOn(options(), around(), { tries, offers });
  const onwardLabel = () => (options().repeat === ReciteRepeat.AYAH ? tx('Next ayah') : tx('Next surah'));

  /** Opens or closes them. Listening waits meanwhile, or the silence would pass for being stuck. */
  function choosingNow(on) {
    if (on === choosing || (on && !['listening', 'correcting'].includes(phase))) return;
    choosing = on;
    clearTimeout(optionsTimer);
    if (on) optionsTimer = setTimeout(leftOpen, OPTIONS_MS);
    settle(); // Finish comes up where Done was
    if (on) drawOptions();
    else redraw();
    paint();
    (on ? foot.querySelector('[data-testid=recite-options-done]') : foot.querySelector('[data-testid=recite-options]'))?.focus({ preventScroll: true });
  }

  /** The options were opened and forgotten: the microphone may not stay on for that. */
  function leftOpen() {
    if (!choosing || closed) return;
    if (!marksSoFar()) message('idle', begin);
    else if (phase === 'correcting') leaveWord();
    else finish();
  }

  function choose(key, value) {
    setOption(key, value);
    if (key === 'reciteWords') reading = inSightFor(track);
    else tries = 0;
    drawOptions();
    paint();
    body.querySelector(`[data-testid="${key}-${value}"]`)?.focus({ preventScroll: true });
  }

  function drawOptions() {
    const now = options();
    const row = (label, key, value, choices) => h('div', { class: 'recite-option', role: 'group', 'aria-label': label },
      h('div', { class: 'label', 'aria-hidden': 'true' }, label),
      h('div', { class: 'chips' }, choices.map(([v, text]) => h('button', { class: 'chip', type: 'button', 'aria-pressed': String(v === value), 'data-testid': `${key}-${v}`, onClick: () => choose(key, v) }, text))));
    show(tx('Options'), [
      row(tx('Words'), 'reciteWords', now.words, [[ReciteWords.HIDDEN, tx('Hidden')], [ReciteWords.DIMMED, tx('Dimmed')]]),
      row(tx('Repeat'), 'reciteRepeat', now.repeat, [[ReciteRepeat.OFF, tx('Off')], [ReciteRepeat.AYAH, tx('Ayah')], [ReciteRepeat.SURAH, tx('Surah')]]),
      now.repeat === ReciteRepeat.OFF ? null : row(tx('Repeat until'), 'reciteUntil', now.until, [[ReciteUntil.STOP, tx('I stop')], [ReciteUntil.CLEAN, tx('No mistakes')]]),
      h('p', { class: 'small muted' }, tx('Not listening while the options are open.')),
    ], [button(tx('Done'), null, 'recite-options-done', () => choosingNow(false), 'primary')], { leave: false });
  }

  // -- words on screen ---------------------------------------------------------------------

  /** While true nothing of the ayah may be shown but the words already recited. */
  const covering = () => ['starting', 'listening', 'correcting', 'checking'].includes(phase) || (onward && phase === 'opening');

  /** Not recited yet. Covered, unless the ayah is there to be read: then dimmed. */
  const waiting = (i) => i >= from && !open.has(i) && !unsure.has(i) && !peeked.has(i) && i !== fixing;
  /** Covered words keep their place: only their visibility changes. */
  const hiddenWord = (i) => !reading && waiting(i);
  /** Not clear, in this turn or before the word this one began from. */
  const unclear = (i) => !open.has(i) && i !== fixing && (unsure.has(i) || (i < from && words?.[i]?.result === WordResult.NOT_SURE));

  function paint() {
    const covered = covering();
    const results = phase === 'results' ? words : null;
    wordEls[0]?.parentElement?.classList.toggle('covering', covered && !reading); // hides the translation too
    wordEls.forEach((el, i) => {
      const hidden = covered && hiddenWord(i);
      el.classList.toggle('covered', hidden);
      el.classList.toggle('to-read', covered && reading && waiting(i));
      el.classList.toggle('here', hidden && i === hint);
      el.classList.toggle('tappable', hidden && phase === 'listening');
      const shown = i === fixing || (peeked.has(i) && !unsure.has(i));
      el.classList.toggle('fixing', covered && shown && !open.has(i));
      el.classList.toggle('given', (shown && i !== fixing) || reminder);
      el.classList.toggle('unsure', covered && unclear(i));
      const result = results?.[i];
      el.classList.toggle('selected', Boolean(result) && i === selected);
      if (result) {
        el.dataset.result = result.result;
        el.setAttribute('role', 'button');
        el.setAttribute('tabindex', '0');
        el.setAttribute('aria-pressed', String(i === selected));
        el.setAttribute('aria-label', `${engine.contentWords[i]?.text ?? ''}: ${RESULT_LABEL[result.result]()}`);
      } else {
        delete el.dataset.result;
        for (const name of ['role', 'tabindex', 'aria-pressed', 'aria-label']) el.removeAttribute(name);
      }
    });
  }

  /** A long ayah scrolls: keep the word that matters now in sight. */
  let inSight = -1;
  let followed = -1; // the word after the last one heard
  function bringIntoView(i) {
    if (i === inSight || !wordEls[i]) return;
    inSight = i;
    wordEls[i].scrollIntoView({ block: 'center', inline: 'nearest', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
  }
  /** The text was laid out again: the same word, at once. */
  const keepInView = () => wordEls[inSight]?.scrollIntoView({ block: 'center', inline: 'nearest', behavior: 'auto' });

  function attach(els) {
    wordEls = els;
    els.forEach((el, i) => {
      el.addEventListener('click', () => { if (el.classList.contains('covered')) askToPeek(); else select(i); });
      el.addEventListener('keydown', (e) => {
        if (e.key !== 'Enter' && e.key !== ' ') return;
        e.preventDefault();
        select(i);
      });
    });
    paint();
  }

  function select(i) {
    if (phase !== 'results' || !words?.[i]) return;
    selected = i;
    drawResults();
    paint();
    bringIntoView(i);
  }

  // -- phases ------------------------------------------------------------------------------

  function go(next, draw) {
    if (closed) return;
    phase = next;
    panel.dataset.phase = next;
    redraw = draw;
    // Still choosing when a word has been played: it listens once that is done. Anything else ends it.
    if (!['listening', 'correcting'].includes(next)) choosing = false;
    if (!choosing) draw();
    paint();
    if (['listening', 'correcting', 'checking'].includes(next)) session(true);
    else if (next === 'results' || next === 'message') session(false);
  }

  function session(on) {
    if (heard === on) return;
    heard = on;
    onSession(on);
  }

  function message(code, retry) {
    keepMistakes();
    turn?.drop();
    turn = null;
    releaseMic();
    settle();
    go('message', () => show(problemText(code), [carried && lastAyah ? h('p', { class: 'small muted', 'data-testid': 'recite-note' }, lastAyah) : null], [retry ? button(tx('Try again'), 'refresh', 'recite-retry', once(retry), 'primary') : null]));
    panel.dataset.problem = code;
  }

  /** One at a time: a second tap would open a second microphone, and nothing would close the first. */
  async function begin() {
    if (beginning) return;
    beginning = true;
    try { await prepare(); } finally { beginning = false; }
  }

  async function prepare() {
    // Made now, inside the tap: iOS will not start one later.
    context ??= typeof AudioContext === 'undefined' ? null : prepareAudio();
    delete panel.dataset.problem;
    const problem = await microphoneProblem();
    if (closed) return;
    if (problem) { message(problem, problem === 'insecure' || problem === 'unsupported' ? null : begin); return; }
    if (shared.listener) { await listen(); return; }
    if (await modelIsCached(tier)) {
      if (closed) return;
      go('starting', () => show(tx('Getting ready…'), [], reciteButtons(null)));
      if (await load()) await listen();
      return;
    }
    if (closed) return;
    if (navigator.onLine === false) { message('offline', begin); return; }
    if (!(await askToDownload(tier)) || closed) { close(); return; }
    await download();
  }

  async function download() {
    releaseMic(); // no microphone, and no audio context, while downloading
    const note = h('p', { class: 'small muted', 'data-testid': 'recite-progress' });
    go('loading', () => {
      bar.style.width = '0%';
      show(tx('Downloading the listening model…'), [h('div', { class: 'progress' }, bar), note], [button(tx('Cancel'), 'x', 'recite-cancel', close)], { leave: false });
    });
    const ok = await load((loaded, total) => {
      bar.style.width = `${Math.round((loaded / total) * 100)}%`;
      note.textContent = loaded < total
        ? tx('{n} of {total} MB', { n: megabytes(loaded), total: megabytes(total) })
        : tx('Getting ready…');
    });
    // A tap of its own: the one that began this is too long ago to open the microphone on iOS.
    if (ok) standBy();
  }

  const standBy = () => go('ready', () => show(!isLearned(track.globalId) ? tx('Ready. This ayah is not in your learned list, so its words stay in sight. Read it aloud.') : reading ? tx('Ready. The words stay in sight, dimmed until you recite them.') : tx('Ready. The ayah will be covered while you recite it from memory.'), [], [button(tx('Start reciting'), 'mic', 'recite-start', begin, 'primary')]));

  async function load(onProgress) {
    loading = openEngine({ tier, onProgress });
    const opened = loading;
    try {
      await opened.ready;
      if (closed) return false;
      shared.listener = opened;
      loading = null;
      return true;
    } catch (err) {
      opened.close();
      loading = null;
      if (!closed) message(err.code === 'network' && navigator.onLine === false ? 'offline' : err.code, begin);
      return false;
    }
  }

  /** The app must never hear itself: anything it plays closes our ears. */
  const appIsPlaying = () => clips.playing || engine.elements.some((a) => a && !a.paused && !a.ended);

  const outOfSight = () => document.visibilityState === 'hidden';

  async function listen() {
    // Never open a microphone in a tab nobody is looking at: wait there for a tap.
    if (outOfSight()) { releaseMic(); standBy(); return; }
    engine.pause();
    clips.stop();
    context ??= prepareAudio();
    fixing = -1;
    freshTurn();
    go('starting', () => show(tx('Getting ready…'), [], reciteButtons(null)));
    const myContext = context;
    let opened;
    try {
      opened = await openMicrophone(myContext, {
        muted: appIsPlaying,
        onLevel: (level, isMuted) => {
          meter.style.width = `${Math.min(100, Math.round(level * 500))}%`;
          panel.classList.toggle('muted-mic', isMuted);
        },
        onLost: () => { if (phase === 'listening') finish(); else if (phase === 'correcting') message('lost', begin); },
        onSamples: (samples, rate) => {
          if (phase !== 'listening' || choosing) return;
          sentMs += (samples.length / rate) * 1000;
          recording.push(samples, rate); // before the worker takes the buffer away
          turn?.push(samples, rate);
        },
      });
    } catch (err) {
      if (context === myContext) context = null;
      if (!closed) message(err.code, begin);
      return;
    }
    if (closed || context !== myContext) { opened.release(); return; }
    mic = opened;
    if (outOfSight()) { releaseMic(); standBy(); return; }
    settle();
    hearTurn();
  }

  function freshTurn() {
    open = new Set();
    unsure = new Set();
    peeked = new Set();
    peekDue = false;
    behind = false;
    quietUntil = 0;
    followed = -1;
    hint = -1;
    judged = null;
    inSight = -1;
  }

  /** The microphone is open: listen to this ayah from `from`. `after`: see openEngine's begin(). */
  function hearTurn(after = null) {
    bringIntoView(from);
    if (after === null) {
      sentMs = 0;
      tapped = -Infinity;
      recording = new Recording();
    }
    if (shared.tip === undefined && !reading) {
      const seen = tipsSeen();
      shared.tip = seen < TIP_TIMES;
      if (shared.tip) setTipsSeen(seen + 1);
    }
    turn = shared.listener.begin({ surah: track.surah, ayah: track.ayah, from, after }, { update, done, error: stopped });
    go('listening', () => {
      const what = fixing >= 0 ? tx('Listening. Recite from the marked word.')
        : reading ? (from ? tx('Listening. Read aloud from the first dimmed word, or from the beginning.') : tx('Listening. Read this ayah aloud.'))
          : from ? tx('Listening. Recite from the first covered word, or from the beginning.') : tx('Listening. Recite the ayah from memory.');
      prompt = carried ? `${oncemore ? tx('Ayah {n}, once more', { n: track.ayah }) : tx('Ayah {n}', { n: track.ayah })} · ${what}` : what;
      show(prompt, [
        theWayOn() ? h('p', { class: 'small muted', 'data-testid': 'recite-tries' }, options().repeat === ReciteRepeat.AYAH ? tx('You have recited this ayah {n} times. Try again, or go on to the next.', { n: tries }) : tx('You have recited this surah {n} times. Try again, or go on to the next.', { n: tries })) : null,
        lastAyah ? h('p', { class: 'small muted', 'data-testid': 'recite-note' }, lastAyah) : null,
        h('div', { class: 'recite-meter', 'aria-hidden': 'true' }, meter),
        h('p', { class: 'small muted recite-muted' }, tx('Not listening while audio plays.')),
        h('p', { class: 'small muted recite-behind', hidden: true }, tx('This device is catching up with you…')),
        // Its room stays once it is no longer needed, so that nothing moves under the student's finger.
        shared.tip && !reading ? h('p', { class: `small muted recite-tip${shared.tip === 'done' ? ' done' : ''}`, 'aria-hidden': 'true', 'data-testid': 'recite-tip' }, tx('Stuck? Tap the covered words to see the next one.')) : null,
      ], reciteButtons(finish), { leave: false });
    });
  }

  /** The covered words were tapped: a double tap shows one word, not two. */
  function askToPeek() {
    if (reading || choosing || phase !== 'listening' || sentMs - tapped < DOUBLE_TAP_MS) return;
    tapped = sentMs;
    if (shared.tip) shared.tip = 'done';
    setTipsSeen(TIP_TIMES);
    panel.querySelector('.recite-tip')?.classList.add('done');
    peek();
  }

  /**
   * A look at the next word, for a student who cannot recall it. Listening goes on undisturbed. It
   * is in the list at once, unlike a word we chose to play: this student said they needed it.
   */
  function peek() {
    if (phase !== 'listening') return;
    // What was said last is not heard yet: showing "the next word" now could show, and note, one just recited.
    if (behind) { peekDue = true; return; }
    let i = judged ? nextToShow(judged) : from;
    for (let k = from; k < i; k++) if (judged.words[k]?.result === WordResult.NOT_SURE) unsure.add(k);
    while (i < wordEls.length && !hiddenWord(i)) i++;
    if (i >= wordEls.length) { paint(); return; }
    peeked.add(i);
    help = { ...help, reminded: true };
    quietUntil = sentMs + AFTER_PEEK_MS;
    note(i, 'peeked');
    status.textContent = tx('The next word is shown, and added to your mistakes to review.');
    paint();
    bringIntoView(i);
  }

  function update(data) {
    if (phase !== 'listening') return;
    judged = data.judged;
    data.confirmed.forEach((i) => open.add(i));
    hint = data.hint;
    behind = sentMs - data.clockMs >= BEHIND_MS;
    const catchingUp = panel.querySelector('.recite-behind');
    if (catchingUp) catchingUp.hidden = !behind;
    for (const i of passed(data)) unsure.add(i);
    if (peeked.size && [...peeked].every((i) => open.has(i) || unsure.has(i)) && !choosing && status.textContent !== prompt) status.textContent = prompt;
    paint();
    // Follow the student, not the first covered word: one that was not clear may stay covered behind them.
    const next = Math.min(Math.max(-1, ...data.confirmed) + 1, wordEls.length - 1);
    if (data.confirmed.length && next !== followed) {
      followed = next;
      bringIntoView(next);
    }
    if (given >= 0 && data.confirmed.length) {
      note(given, 'forgotten');
      given = -1;
    }
    if (choosing) return; // what was said before they were opened is heard, and acted on once they close
    if (peekDue && !behind) { peekDue = false; peek(); }
    const now = whatNow(data.judged, { ...data, underWay: carried || fixing >= 0 });
    // Someone who has just looked at a word is given time to say it.
    if (sentMs < quietUntil && (now?.type === 'paused' || now?.type === 'nothing' || (now?.type === 'mistake' && peeked.has(now.word)))) return;
    if (now?.type === 'mistake') correct(now.word);
    else if (now?.type === 'next') moveOn();
    else if (now?.type === 'paused') remind(now.word);
    else if (now) finish();
  }

  /** Words that were not clear, once two after them were right: nothing is given away by showing them. */
  const passed = (data) => data.judged.words.flatMap((w, i) => (w?.result === WordResult.NOT_SURE && data.confirmed.filter((k) => k > i).length >= MOVED_ON ? [i] : []));

  /**
   * This turn's marks over those of earlier turns at the same ayah. A student who went back to the
   * beginning and stopped has not unsaid the words up to the one resumed from. Wrong again after it was
   * played, a word keeps the first recording: that is what went wrong, and a later try may be right and
   * misheard.
   */
  const merged = () => judged.words.map((w, i) => {
    const earlier = words?.[i] ?? null;
    if (!w || (earlier && w.result === WordResult.NOT_REACHED && (i <= from || earlier.result === WordResult.MISTAKE))) return earlier;
    if (w.result === WordResult.MISTAKE) kept.delete(i);
    if (w.result === WordResult.MISTAKE && earlier?.result === WordResult.MISTAKE && earlier.own && !earlier.past && hearsMistake(earlier)) return earlier;
    return w.result === WordResult.MISTAKE || w.result === WordResult.NOT_SURE ? { ...w, own: said(i) } : w;
  });

  /** The student's own voice at that word, with the words around it. */
  function said(i) {
    const [a, b] = saidAround(judged, i);
    return recording.wav(Math.max(0, a * FRAME_MS - MARGIN_MS), (b + 1) * FRAME_MS + MARGIN_MS);
  }

  /**
   * Into the list of words to look at again, once for each time the ayah is recited. A word looked at,
   * given or not heard, and then recited wrongly says so instead, with the student's voice, and still
   * counts once.
   */
  function note(i, kind, own = null) {
    const again = noted.has(i);
    if (again && (hearsMistake({ reason: noted.get(i) }) || !hearsMistake({ reason: kind }))) return;
    noted.set(i, kind);
    onMistake({ id: track.globalId, word: i, kind, wav: own, again });
  }

  /** The ayah is over, or as good as it will get: on to the next or round again, with no break in the listening. */
  function moveOn() {
    const all = merged();
    const clean = !partway && !helped && !help.corrected && !help.reminded && !all.some((w) => w?.result === WordResult.MISTAKE);
    pass.clean &&= clean;
    const next = afterAyah(options(), track, around(), { clean, pass, offers });
    if (!next) { finish(); return; }
    lastAyah = `${tx('Ayah {n}', { n: track.ayah })}: ${summary(all, help)}`;
    noteGiven();
    noteChecks(all);
    const after = judged.endFrame;
    before = { track, words: all, help };
    const bySurah = options().repeat === ReciteRepeat.SURAH;
    const round = bySurah && next.surah === track.surah && next.globalId <= track.globalId;
    if (round || next.globalId === track.globalId) tries += 1;
    else if (!bySurah || next.surah !== track.surah) tries = 0;
    if (round || next.surah !== track.surah) pass = { whole: true, clean: true };
    enter(next, after);
  }

  /** `after`: the frame the ayah before ended in, or null to listen afresh. */
  function enter(next, after) {
    oncemore = next.globalId === track.globalId;
    track = next; // before the player hears of it, or it would close this panel
    reading = inSightFor(track);
    from = 0;
    partway = false;
    words = null;
    fixing = -1;
    newCount();
    carried = true;
    freshTurn();
    tapped = sentMs; // a tap meant for the ayah before is not one for this
    engine.moveTo(next);
    hearTurn(after);
  }

  /** Every try had a mistake in it, and the student would rather go on. */
  function leaveBehind() {
    const next = theWayOn();
    if (!next || !['listening', 'correcting'].includes(phase)) return;
    keepMistakes();
    clips.stop();
    turn?.drop();
    turn = null;
    tries = 0;
    lastAyah = '';
    pass = { whole: next.surah !== track.surah, clean: true };
    enter(next, null);
  }

  function newCount() {
    replays = new Map();
    help = { corrected: false, reminded: false, since: words ? words.findIndex(Boolean) : from };
    given = -1;
    helped = false;
    noted = new Map();
    checked = new Set();
    kept = new Set();
  }

  function correct(i) {
    if ((replays.get(i) ?? 0) >= MAX_REPLAYS) {
      if (options().repeat === ReciteRepeat.OFF || judged.words[i]?.result !== WordResult.MISTAKE) finish();
      else passOver(i);
      return;
    }
    help = { ...help, corrected: true };
    reminder = false;
    given = -1;
    words = merged();
    if (words[i].result === WordResult.MISTAKE) note(i, words[i].reason, words[i].own);
    playFrom(i, tx('Listen to this word, then recite from it.'), wordCard(i));
  }

  /**
   * Wrong however often it is played, and we may be mishearing. With a repeat on, that does not end it: the
   * word keeps its mark, and the student goes on from the one after it.
   */
  function passOver(i) {
    const all = merged();
    note(i, all[i].reason, all[i].own);
    if (i + 1 >= wordEls.length) { moveOn(); return; }
    words = all;
    given = -1;
    reminder = true;
    playFrom(i + 1, tx('Leave that word for now. Listen to the next one, then go on from it.'), nextWordCard(i + 1));
  }

  const nextWordCard = (i) => h('div', { class: 'recite-word', 'data-testid': 'recite-word' }, quranText('span', { class: 'arabic', lang: 'ar' }, engine.contentWords[i]?.text));

  /** Nothing for a while: the next word may have been forgotten. Someone who is reading it forgot nothing. */
  function remind(i) {
    if (i >= wordEls.length) { finish(); return; }
    if ((replays.get(i) ?? 0) >= MAX_REPLAYS) {
      if (!carried || begun(merged())) { finish(); return; }
      newCount();
      words = null;
      message('idle', begin);
      return;
    }
    helped = true;
    if (!reading) help = { ...help, reminded: true };
    reminder = true;
    given = reading ? -1 : i;
    words = merged();
    playFrom(i, tx('Stuck? Listen to the next word, then go on from it.'), nextWordCard(i));
  }

  /** Every mistake about to be shown is in the list too, and every word that was not clear in its own. */
  const noteAll = () => {
    words.forEach((w, i) => { if (w?.result === WordResult.MISTAKE && !kept.has(i)) note(i, w.reason, w.own); });
    noteChecks(words);
  };

  /**
   * Words that were not clear: nothing interrupts the student for them, but they can be looked at later.
   * Not a first word, which may have been said as listening began, nor a last one cut short by stopping.
   * From an attempt before this one, they were listed then, and may be Done.
   */
  function noteChecks(list, counts = () => true) {
    const reasons = [Reason.PARTLY, Reason.UNCLEAR, Reason.MISSED, ...(judged?.complete ? [Reason.LAST] : [])];
    list.forEach((w, i) => {
      if (w?.result !== WordResult.NOT_SURE || w.past || !reasons.includes(w.reason) || noted.has(i) || checked.has(i) || !counts(i)) return;
      checked.add(i);
      onCheck({ id: track.globalId, word: i, kind: w.reason, wav: w.own });
    });
  }

  /**
   * Ended without the marks (the ayah changed, something was played, the engine failed): what was already
   * heard to be wrong is in the list all the same. The last thing heard is left out unless the student
   * had finished, because it may have been cut short.
   */
  function keepMistakes() {
    if (!['listening', 'correcting', 'checking'].includes(phase)) return;
    if (!judged || !begun(judged.words)) { if (words && begun(words)) noteAll(); return; }
    noteGiven();
    const last = phase === 'checking' ? Infinity : judged.words.findLastIndex((w) => w && w.result !== WordResult.NOT_REACHED);
    const all = merged();
    all.forEach((w, i) => {
      if (w?.result === WordResult.MISTAKE && !kept.has(i) && (judged.words[i]?.result !== WordResult.MISTAKE || i < last)) note(i, w.reason, w.own);
    });
    noteChecks(all, (i) => judged.words[i]?.result !== WordResult.NOT_SURE || i < last);
  }

  /** The word given to a student who was stuck, if they have recited it since: they had forgotten it. */
  function noteGiven() {
    if (given >= 0 && judged?.words[given]?.result === WordResult.CORRECT) note(given, 'forgotten');
    given = -1;
  }

  /** Whether any word of this ayah was recited. */
  const begun = (list) => list.some((w) => w && w.result !== WordResult.NOT_REACHED);

  /** Plays a word, then listens again from it. The microphone stays open, but deaf. */
  function playFrom(i, text, card) {
    replays.set(i, (replays.get(i) ?? 0) + 1);
    turn.drop();
    turn = null;
    from = i;
    fixing = i;
    freshTurn();
    go('correcting', () => show(text, [card], reciteButtons(leaveWord), { leave: false }));
    bringIntoView(i);
    hear(i, () => { if (phase === 'correcting') hearTurn(); });
  }

  /** The engine failed while listening. Trying again loads it afresh. */
  function stopped() {
    turn = null;
    closeListener(shared);
    message('stopped', begin);
  }

  function finish() {
    if (phase !== 'listening') return;
    const current = turn;
    releaseMic();
    go('checking', () => show(tx('Checking…'), [], reciteButtons(null)));
    current.stop();
  }

  function done(data) {
    if (phase !== 'checking') return;
    turn = null;
    judged = data.judged;
    noteGiven();
    if (!begun(judged.words)) {
      nothingNew(data.heardAny);
      return;
    }
    words = merged();
    noteAll();
    showResults();
  }

  /** Stopped before saying any more of this ayah: the marks from before, if there are any. */
  function nothingNew(heardAny) {
    if (words && begun(words)) { noteAll(); showResults(); }
    else if (carried && before) backToBefore();
    else {
      newCount();
      message(heardAny ? 'other' : 'nothing', begin);
    }
  }

  /** Stopped while a word was being played. */
  function leaveWord() {
    clips.stop();
    given = -1;
    nothingNew(false);
  }

  /** Stopped before the next ayah was begun: the marks to show are those of the ayah just recited. */
  function backToBefore() {
    ({ track, words } = before); // before the player hears of it, as in enter()
    reading = inSightFor(track);
    newCount();
    help = before.help;
    before = null;
    from = 0;
    carried = false;
    lastAyah = '';
    engine.moveTo(track);
    showResults();
  }

  function showResults() {
    clips.stop();
    releaseMic();
    fixing = -1;
    settle();
    const first = (r) => words.findIndex((w) => w?.result === r);
    selected = [WordResult.MISTAKE, WordResult.NOT_SURE].map(first).find((i) => i >= 0) ?? -1;
    go('results', drawResults);
    inSight = -1;
    bringIntoView(selected >= 0 ? selected : help.since);
  }

  /** A word, its mark and what was wrong. `more`: its buttons, once there is time to listen back. */
  const wordCard = (i, ...more) => h('div', { class: 'recite-word', 'data-testid': 'recite-word', 'data-result': words[i].result },
    h('div', { class: 'recite-word-head' },
      quranText('span', { class: 'arabic', lang: 'ar' }, engine.contentWords[i]?.text),
      h('strong', {}, RESULT_LABEL[words[i].result]())),
    h('p', { class: 'small', 'data-testid': 'recite-why' }, explain(more.length ? words[i] : { ...words[i], own: null })),
    ...more);

  function drawResults() {
    const legend = h('ul', { class: 'recite-legend small', 'aria-label': tx('What the marks mean') },
      Object.values(WordResult).filter((r) => words.some((w) => w?.result === r)).map((r) => h('li', { 'data-result': r }, RESULT_LABEL[r]())));
    const detail = words[selected] ? wordCard(selected, h('div', { class: 'recite-word-actions' },
      button(tx('Hear this word'), 'volume', 'recite-hear', () => hear(selected)),
      words[selected].own ? button(tx('Hear yourself'), 'headphones', 'recite-own', () => clips.own(words[selected].own)) : null,
      selected > 0 ? button(tx('Recite from this word'), 'mic', 'recite-from', () => again(selected), 'whole') : null)) : h('p', { class: 'small muted' }, tx('Choose a word to hear it.'));
    show(summary(words, help), [legend, detail,
      mistakes() || checks() ? button(reviewLabel(mistakes(), checks()), 'list', 'recite-mistakes', () => { clips.stop(); onReview(); }, 'small ghost') : null,
      h('p', { class: 'small muted recite-note' }, tx('A practice aid: it misses some mistakes and does not judge tajweed.'))], [
      button(tx('Try again'), 'refresh', 'recite-again', once(() => again(0)), 'primary wide'),
      button(tx('Next ayah'), null, 'recite-next', once(nextAyah), 'narrow'),
    ]);
  }

  function again(at) {
    reading = inSightFor(track);
    from = at;
    partway = at > 0;
    oncemore = false;
    tries = 0;
    pass = newPass(track);
    if (!at) words = null;
    newCount();
    // The marks stay, but they are in the list already, or were marked Done: only a new mistake is noted.
    if (at) {
      kept = new Set(words.flatMap((w, i) => (w?.result === WordResult.MISTAKE ? [i] : [])));
      words = words.map((w) => w && { ...w, past: true }); // see merged()
    }
    carried = false;
    lastAyah = '';
    before = null;
    begin();
  }

  function nextAyah() {
    // Moving on closes this panel: the player does so whenever the ayah changes.
    if (engine.stepAyah(1, { resume: false })) onNext();
    else toast(tx('This is the last ayah here.'));
  }

  // -- hearing a word ----------------------------------------------------------------------

  const hear = (i, then) => clips.word(track.surah, track.ayah, i, then);

  // -- letting go --------------------------------------------------------------------------

  function releaseMic() {
    mic?.release();
    mic = null;
    context?.close().catch(() => {});
    context = null;
    panel.classList.remove('muted-mic');
  }

  /**
   * Back, Escape and the microphone button: first out of the options. Then, while reciting, first the marks, as Finish. With nothing
   * to mark, or pressed again, out.
   */
  function back() {
    if (choosing) { choosingNow(false); return; }
    const marks = marksSoFar();
    if (phase === 'listening' && marks) finish();
    else if (phase === 'correcting' && marks) leaveWord();
    else close();
  }

  const marksSoFar = () => (judged && begun(judged.words)) || (words && begun(words)) || (carried && before) || behind;

  function close() {
    if (closed) return;
    clearTimeout(optionsTimer);
    keepMistakes();
    closed = true;
    document.removeEventListener('visibilitychange', onHidden);
    window.removeEventListener('pagehide', close);
    turn?.drop();
    turn = null;
    releaseMic();
    clips.stop();
    loading?.close(); // cancels a download
    loading = null;
    onClose();
    session(false);
  }

  // Out of sight, stop listening: what was heard so far is judged.
  const onHidden = () => {
    if (!outOfSight()) return;
    if (phase === 'correcting') leaveWord();
    else finish();
  };
  document.addEventListener('visibilitychange', onHidden);
  window.addEventListener('pagehide', close);

  if (shared.tip === 'done') shared.tip = false;
  if (!wordCount) queueMicrotask(close);
  else {
    go('opening', () => show(`${surahName(track.surah)} · ${tx('Ayah {n}', { n: track.ayah })}`, [], reciteButtons(null)));
    begin();
  }

  return {
    el: panel,
    get globalId() { return track.globalId; },
    get listening() { return covering(); },
    attach,
    focus,
    keepInView,
    /** The list of mistakes may have changed. */
    refresh() { if (phase === 'results') drawResults(); },
    back,
    close,
  };
}
