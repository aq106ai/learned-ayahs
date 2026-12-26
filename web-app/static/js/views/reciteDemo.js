// A small silent showing of Recite & review for the welcome (port of ui/recite/ReciteDemo.kt): the
// words of 112:1 are covered, appear as they are "heard", one is put right, and it goes on. It opens
// no microphone, plays nothing and downloads nothing. It runs once; reduced motion shows the end.

import { h, icon } from '../lib/dom.js';
import { tx } from '../core/i18n.js';
import { quranText } from './quranText.js';

const WORDS = ['قُلْ', 'هُوَ', 'ٱللَّهُ', 'أَحَدٌ'];
/** [words uncovered, the word being put right or -1, the caption, how long it stays (ms)] */
const STEPS = [
  [0, -1, tx('The ayah is covered. You recite it from memory.'), 2600],
  [1, -1, tx('Each word appears once it is heard.'), 900],
  [2, -1, tx('Each word appears once it is heard.'), 1700],
  [2, 2, tx('A word that sounded wrong is played for you. Recite on from it.'), 3400],
  [3, -1, tx('Each word appears once it is heard.'), 1100],
  [4, -1, tx('The ayah is done, and it goes on to the next one by itself.'), 0],
];

export function reciteDemo() {
  let timer = 0;
  const words = WORDS.map((w) => h('span', { class: 'word' }, quranText('span', {}, w)));
  const caption = h('p', { class: 'small', style: { margin: 0 }, 'data-testid': 'recite-demo-caption' });
  const again = h('button', { class: 'btn small ghost', type: 'button', 'data-testid': 'recite-demo-again', onClick: () => show(0) }, icon('refresh'), tx('Show it again'));
  // The captions change by themselves, so a screen reader is given them all at once instead.
  const el = h('div', { class: 'recite-demo stack', 'data-testid': 'recite-demo' },
    h('div', { 'aria-hidden': 'true' }, h('div', { class: 'arabic', lang: 'ar', dir: 'rtl' }, words), caption),
    h('ol', { class: 'sr-only' }, [...new Set(STEPS.map((s) => s[2]))].map((t) => h('li', {}, t))),
    h('div', {}, again));
  function show(i) {
    clearTimeout(timer);
    const [open, fixing, text, stay] = STEPS[i];
    el.dataset.step = String(i);
    words.forEach((w, n) => {
      w.classList.toggle('covered', n >= open && n !== fixing);
      w.classList.toggle('fixing', n === fixing);
    });
    caption.textContent = text;
    // The page may have been turned meanwhile: then nothing is left to show.
    if (stay) timer = setTimeout(() => { if (el.isConnected) show(i + 1); }, stay);
  }
  show(globalThis.matchMedia?.('(prefers-reduced-motion: reduce)').matches ? STEPS.length - 1 : 0);
  return el;
}
