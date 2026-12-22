// Recite & review (beta): the panel that takes the place of the player's controls while a student
// recites the ayah on screen from memory, and marks its words afterwards.
//
// The ear is lib/recite in a worker (services/recite.js); the judge is core/reciteJudge.js. This
// file is the conversation: consent to the download, listening, the result. It never touches the
// learned list, and keeps no recording and no history.
//
// phase: loading → ready → starting → listening → checking → results
//        `message` (with a way on) for anything that stops it

import { dialog, h, icon, toast } from '../lib/dom.js';
import { surahName } from '../core/quran.js';
import { audioUrls } from '../core/reciters.js';
import { Reason, WordResult, endOfTurn } from '../core/reciteJudge.js';
import { downloadMegabytes, microphoneProblem, modelIsCached, modelTier, openEngine, openMicrophone, prepareAudio } from '../services/recite.js';
import { tx } from '../core/i18n.js';

const megabytes = (bytes) => Math.round(bytes / 1e6);

/** Behind this much, the device is slower than the recitation: say so. */
const BEHIND_MS = 4000;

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
  nothing: tx("The ayah was not heard. Check that the right microphone is on and recite a little closer to it."),
})[code] ?? tx('Something went wrong while listening. Please try again.');

const RESULT_LABEL = {
  [WordResult.CORRECT]: () => tx('Correct'),
  [WordResult.MISTAKE]: () => tx('Mistake'),
  [WordResult.NOT_REACHED]: () => tx('Not reached'),
  [WordResult.NOT_SURE]: () => tx('Not sure'),
};

/** What was wrong with a word, for the student. */
function explain(word) {
  if (word.result === WordResult.CORRECT) return tx('This word was heard as expected.');
  if (word.result === WordResult.NOT_REACHED) return tx('You had stopped before this word, or it was not heard.');
  if (word.result === WordResult.MISTAKE) {
    if (word.reason === Reason.MISSED) return tx('This word was not heard. It may have been skipped.');
    if (word.reason === Reason.DIFFERENT) return tx('Something else was heard in place of this word.');
    return tx('Part of this word sounded different from what was expected.');
  }
  if (word.reason === Reason.OPENING) return tx('The first word was not heard. You may have skipped it, or said it just as listening began.');
  if (word.reason === Reason.LAST) return tx('This was the last thing heard, and it was not clear enough to judge.');
  if (word.reason === Reason.PARTLY) return tx('Some of this word sounded different, but not enough to call it a mistake.');
  return tx('This word was not heard clearly enough to judge.');
}

function summary(words, judged) {
  const has = (r) => words.some((w) => w?.result === r);
  if (has(WordResult.MISTAKE)) return tx('Some words may need another look.');
  if (has(WordResult.NOT_SURE)) return tx('No mistakes were found, but some words were not clear.');
  if (has(WordResult.NOT_REACHED) || !judged.complete) return tx('No mistakes were found in what you recited. You stopped before the end.');
  return tx('Every word was heard as expected.');
}

/** Asked once, before anything is downloaded. */
const askToDownload = (tier) => dialog({
  title: tx('Download the listening model?'),
  content: h('div', { class: 'stack', 'data-testid': 'recite-consent' },
    h('p', {}, tx('To listen to you recite, the app needs a one-time download of up to {n} MB. It is then kept on this device and works offline.', { n: downloadMegabytes(tier) })),
    h('p', {}, tx('Your voice stays on this device. It is not recorded, saved or sent anywhere.')),
    h('p', { class: 'small muted' }, tx('This is a beta practice aid. It misses some mistakes and does not judge tajweed. It does not replace reciting to a teacher.'))),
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
 * Starts on engine.track. `shared.listener` is the engine once it is loaded, which the player keeps
 * from ayah to ayah (closeListener). `onClose()` runs once, after everything else is released;
 * `onNext()` after moving to the next ayah.
 * @returns {{el, globalId, attach(wordEls), focus(), close()}}
 */
export function recite({ engine, shared, onClose, onNext }) {
  const track = engine.track;
  const tier = modelTier();
  const wordCount = engine.contentWords.length;
  let phase = null;
  let closed = false;
  let loading = null; // the engine while it loads; shared.listener afterwards
  let context = null;
  let mic = null;
  let turn = null;
  let from = 0;
  let judged = null; // the latest turn's answer
  let words = null; // the results on show: earlier words keep theirs when resuming partway
  let open = new Set(); // words uncovered while listening
  let hint = -1;
  let selected = -1;
  let wordEls = [];
  let sentMs = 0;
  let clip = null;

  const panel = h('section', { class: 'recite-panel', tabindex: '-1', 'aria-label': tx('Recite & review'), 'data-testid': 'recite-panel' });
  const status = h('p', { class: 'recite-status', role: 'status', 'aria-live': 'polite', 'data-testid': 'recite-status' });
  const meter = h('span');
  const bar = h('span');

  const button = (label, iconName, testid, onClick, cls = '') => h('button', { class: `btn ${cls}`.trim(), type: 'button', 'data-testid': testid, onClick }, iconName ? icon(iconName) : null, label);
  const closeButton = () => button(tx('Close'), 'x', 'recite-close', close, 'ghost');
  const row = (...buttons) => h('div', { class: 'row wrap recite-actions' }, buttons);
  /** The live region stays in place between draws, or screen readers would miss its changes. */
  const body = h('div', { class: 'recite-body' });
  panel.append(status, body);
  const focus = () => panel.focus({ preventScroll: true });
  const show = (text, ...rest) => {
    // Keyboard focus stays in the panel when the button that had it is replaced. On opening it
    // moves here from the microphone button, where a stray Space would close the panel again.
    const keep = !document.activeElement || document.activeElement === document.body || body.contains(document.activeElement);
    status.textContent = text;
    body.replaceChildren(...rest.filter(Boolean));
    if (keep) focus();
  };

  // -- words on screen ---------------------------------------------------------------------

  /** While true nothing of the ayah may be shown but the words already recited. */
  const covering = () => ['starting', 'listening', 'checking'].includes(phase);

  /** Covered words keep their place: only their visibility changes. */
  function paint() {
    const covered = covering();
    const results = phase === 'results' ? words : null;
    wordEls[0]?.parentElement?.classList.toggle('covering', covered); // hides the translation too
    wordEls.forEach((el, i) => {
      el.classList.toggle('covered', covered && i >= from && !open.has(i));
      el.classList.toggle('here', covered && i === hint && i >= from && !open.has(i));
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
  function bringIntoView(i) {
    if (i === inSight || !wordEls[i]) return;
    inSight = i;
    wordEls[i].scrollIntoView({ block: 'center', inline: 'nearest', behavior: matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' });
  }

  function attach(els) {
    wordEls = els;
    els.forEach((el, i) => {
      el.addEventListener('click', () => select(i));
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
  }

  // -- phases ------------------------------------------------------------------------------

  function go(next, draw) {
    if (closed) return;
    phase = next;
    panel.dataset.phase = next;
    draw();
    paint();
  }

  function message(code, retry) {
    releaseMic();
    go('message', () => show(problemText(code), row(retry ? button(tx('Try again'), 'refresh', 'recite-retry', retry, 'primary') : null, closeButton())));
    panel.dataset.problem = code;
  }

  async function begin() {
    // Made now, inside the tap: iOS will not start one later.
    context ??= typeof AudioContext === 'undefined' ? null : prepareAudio();
    delete panel.dataset.problem;
    const problem = await microphoneProblem();
    if (closed) return;
    if (problem) { message(problem, problem === 'insecure' || problem === 'unsupported' ? null : begin); return; }
    if (shared.listener) { await listen(); return; }
    if (await modelIsCached(tier)) {
      if (closed) return;
      go('starting', () => show(tx('Getting ready…'), row(closeButton())));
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
      show(tx('Downloading the listening model…'), h('div', { class: 'progress' }, bar), note, row(button(tx('Cancel'), 'x', 'recite-cancel', close)));
    });
    const ok = await load((loaded, total) => {
      bar.style.width = `${Math.round((loaded / total) * 100)}%`;
      note.textContent = loaded < total
        ? tx('{n} of {total} MB', { n: megabytes(loaded), total: megabytes(total) })
        : tx('Getting ready…');
    });
    // A tap of its own: the one that began this is too long ago to open the microphone on iOS.
    if (ok) go('ready', () => show(tx('Ready. The ayah will be covered while you recite it from memory.'), row(button(tx('Start reciting'), 'mic', 'recite-start', begin, 'primary'), closeButton())));
  }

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
  const appIsPlaying = () => [...engine.elements, clip].some((a) => a && !a.paused && !a.ended);

  async function listen() {
    engine.pause();
    stopClip();
    context ??= prepareAudio();
    open = new Set();
    hint = -1;
    judged = null;
    sentMs = 0;
    inSight = -1;
    go('starting', () => show(tx('Getting ready…'), row(closeButton())));
    const myContext = context;
    let opened;
    try {
      opened = await openMicrophone(myContext, {
        muted: appIsPlaying,
        onLevel: (level, isMuted) => {
          meter.style.width = `${Math.min(100, Math.round(level * 500))}%`;
          panel.classList.toggle('muted-mic', isMuted);
        },
        onLost: () => { if (phase === 'listening') finish(); },
        onSamples: (samples, rate) => {
          if (phase !== 'listening') return;
          sentMs += (samples.length / rate) * 1000;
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
    bringIntoView(from);
    turn = shared.listener.begin({ surah: track.surah, ayah: track.ayah, from }, { update, done, error: stopped });
    go('listening', () => show(
      from ? tx('Listening. Recite from the first covered word, or from the beginning.') : tx('Listening. Recite the ayah from memory.'),
      h('div', { class: 'recite-meter', 'aria-hidden': 'true' }, meter),
      h('p', { class: 'small muted recite-muted' }, tx('Not listening while audio plays.')),
      h('p', { class: 'small muted recite-behind', hidden: true }, tx('This device is catching up with you…')),
      row(button(tx('Stop'), 'square', 'recite-stop', finish, 'primary'), closeButton())));
  }

  function update(data) {
    if (phase !== 'listening') return;
    judged = data.judged;
    data.confirmed.forEach((i) => open.add(i));
    hint = data.hint;
    const behind = panel.querySelector('.recite-behind');
    if (behind) behind.hidden = sentMs - data.elapsedMs < BEHIND_MS;
    paint();
    const next = wordEls.findIndex((el) => el.classList.contains('covered'));
    if (next > from) bringIntoView(next);
    if (endOfTurn(data.judged, data)) finish();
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
    go('checking', () => show(tx('Checking…'), row(closeButton())));
    current.stop();
  }

  function done(data) {
    if (phase !== 'checking') return;
    turn = null;
    judged = data.judged;
    if (!data.heardAny || judged.words.every((w) => !w || w.result === WordResult.NOT_REACHED)) { message('nothing', begin); return; }
    const before = words;
    words = judged.words.map((w, i) => w ?? before?.[i] ?? null);
    const first = (r) => words.findIndex((w) => w?.result === r);
    selected = [WordResult.MISTAKE, WordResult.NOT_SURE].map(first).find((i) => i >= 0) ?? -1;
    go('results', drawResults);
    inSight = -1;
    bringIntoView(Math.max(selected, 0));
  }

  function drawResults() {
    const word = words[selected];
    const legend = h('ul', { class: 'recite-legend small', 'aria-label': tx('What the marks mean') },
      Object.values(WordResult).filter((r) => words.some((w) => w?.result === r)).map((r) => h('li', { 'data-result': r }, RESULT_LABEL[r]())));
    const detail = word ? h('div', { class: 'recite-word', 'data-testid': 'recite-word', 'data-result': word.result },
      h('div', { class: 'recite-word-head' },
        h('span', { class: 'arabic', lang: 'ar' }, engine.contentWords[selected]?.text ?? ''),
        h('strong', {}, RESULT_LABEL[word.result]())),
      h('p', { class: 'small', 'data-testid': 'recite-why' }, explain(word)),
      row(
        button(tx('Hear this word'), 'volume', 'recite-hear', () => hear(selected), 'small'),
        selected > 0 ? button(tx('Recite from this word'), 'mic', 'recite-from', () => again(selected), 'small') : null),
    ) : h('p', { class: 'small muted' }, tx('Choose a word to hear it.'));
    show(summary(words, judged), legend, detail,
      row(
        button(tx('Try again'), 'refresh', 'recite-again', () => again(0), 'primary'),
        button(tx('Next ayah'), 'next', 'recite-next', nextAyah),
        h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'recite-close', onClick: close }, icon('x'))),
      h('p', { class: 'small muted recite-note' }, tx('A practice aid (beta): it misses some mistakes and does not judge tajweed.')));
  }

  function again(start) {
    from = start;
    if (!start) words = null;
    begin();
  }

  function nextAyah() {
    // Moving on closes this panel: the player does so whenever the ayah changes.
    if (engine.stepAyah(1, { resume: false })) onNext();
    else toast(tx('This is the last ayah here.'));
  }

  // -- hearing a word ----------------------------------------------------------------------

  function stopClip() {
    clip?.pause();
    clip = null;
  }

  function hear(i) {
    engine.pause();
    stopClip();
    const audio = new Audio(engine.urls.word(track.surah, track.ayah, i));
    clip = audio;
    const failed = () => { if (clip === audio) toast(tx("That word's audio could not be loaded."), { error: true }); };
    // As the player does: the server's cache first, then the source itself.
    const direct = audioUrls({ proxy: false }).word(track.surah, track.ayah, i);
    let retried = audio.src === direct;
    audio.addEventListener('error', () => {
      if (retried) { failed(); return; }
      retried = true;
      audio.src = direct;
      if (clip === audio) audio.play().catch(() => {});
    });
    audio.play().catch(() => {});
  }

  // -- letting go --------------------------------------------------------------------------

  function releaseMic() {
    mic?.release();
    mic = null;
    context?.close().catch(() => {});
    context = null;
    panel.classList.remove('muted-mic');
  }

  function close() {
    if (closed) return;
    closed = true;
    document.removeEventListener('visibilitychange', onHidden);
    window.removeEventListener('pagehide', close);
    turn?.drop();
    turn = null;
    releaseMic();
    stopClip();
    loading?.close(); // cancels a download
    loading = null;
    onClose();
  }

  // Out of sight, stop listening: what was heard so far is judged.
  const onHidden = () => { if (document.visibilityState === 'hidden') finish(); };
  document.addEventListener('visibilitychange', onHidden);
  window.addEventListener('pagehide', close);

  if (!wordCount) queueMicrotask(close);
  else {
    go('opening', () => show(`${surahName(track.surah)} · ${tx('Ayah {n}', { n: track.ayah })}`, row(closeButton())));
    begin();
  }

  return {
    el: panel,
    globalId: track.globalId,
    attach,
    focus,
    close,
  };
}
