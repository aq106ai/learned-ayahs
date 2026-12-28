// The welcome's silent showing of what the app does (port of ui/home/GuideDemo.kt), with the words of
// 112:1. First listening: each word lights up. Then reciting: the words are covered, appear as they are
// "heard", and one is put right. It opens no microphone, plays nothing and downloads nothing. It runs
// once; reduced motion shows the end.

import { h, icon } from '../lib/dom.js';
import { tx } from '../core/i18n.js';
import { quranText } from './quranText.js';

const WORDS = ['قُلْ', 'هُوَ', 'ٱللَّهُ', 'أَحَدٌ'];
const LISTEN = tx('Listen: each word lights up as it is recited.');
const RECITE = tx('Recite: the words are covered, and each appears once it is heard.');
const WRONG = tx('A word that sounded wrong is played for you. Recite on from it.');
/** [words uncovered, the word lit (or -1), the word being put right (or -1), the caption, how long it stays (ms)] */
const STEPS = [
  [4, -1, -1, LISTEN, 900],
  [4, 0, -1, LISTEN, 700],
  [4, 1, -1, LISTEN, 700],
  [4, 2, -1, LISTEN, 900],
  [4, 3, -1, LISTEN, 1300],
  [0, -1, -1, RECITE, 2400],
  [1, -1, -1, RECITE, 900],
  [2, -1, -1, RECITE, 1500],
  [2, -1, 2, WRONG, 3400],
  [3, -1, -1, RECITE, 1100],
  [4, -1, -1, RECITE, 0],
];

export function guideDemo() {
  let timer = 0;
  const words = WORDS.map((w) => h('span', { class: 'word' }, quranText('span', { class: 'ar' }, w)));
  const mode = h('span', { class: 'guide-demo-mode' });
  const caption = h('p', { class: 'small', style: { margin: 0 }, 'data-testid': 'guide-demo-caption' });
  const again = h('button', { class: 'btn small ghost', type: 'button', 'data-testid': 'guide-demo-again', onClick: () => show(0) }, icon('refresh'), tx('Show it again'));
  // The captions change by themselves, so a screen reader is given them all at once instead.
  const el = h('div', { class: 'guide-demo', 'data-testid': 'guide-demo' },
    h('div', { 'aria-hidden': 'true' }, mode, h('div', { class: 'arabic', lang: 'ar', dir: 'rtl' }, words), caption),
    h('ol', { class: 'sr-only' }, [...new Set(STEPS.map((s) => s[3]))].map((t) => h('li', {}, t))),
    again);
  function show(i) {
    clearTimeout(timer);
    const [open, lit, fixing, text, stay] = STEPS[i];
    el.dataset.step = String(i);
    words.forEach((w, n) => {
      w.classList.toggle('active', n === lit);
      w.classList.toggle('covered', n >= open && n !== fixing);
      w.classList.toggle('fixing', n === fixing);
    });
    mode.replaceChildren(icon(text === LISTEN ? 'headphones' : 'mic'));
    caption.textContent = text;
    again.style.visibility = stay ? 'hidden' : '';
    // The page may have been turned meanwhile: then nothing is left to show.
    if (stay) timer = setTimeout(() => { if (el.isConnected) show(i + 1); }, stay);
  }
  show(globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches ? STEPS.length - 1 : 0);
  return el;
}
