// Every place that shows words of the Qur'an makes them here, so that a mushaf style whose font has a
// coding of its own (core/quranCoding.js) can draw them. What is in the page stays our own text: it is
// what is copied, found, read by a screen reader and returned by textContent. The font's coding is only
// ever generated content, which none of those see.
//
// Arabic that does not come from here is drawn in Scheherazade New, never in one with a coding.
// tests/unit/quranDrawing.test.js looks for places that forgot.

import { h } from '../lib/dom.js';
import { quranFaceSync, usableFace } from '../services/content.js';

const MARK = 'quran-text';
/** The face with a coding that is in use: chosen, and its font has arrived. Null: our text as it is. */
let coded = null;
const listeners = new Set();

/** Our text drawn in [face], or as it is when that needs no coding. */
function paint(el, text, face) {
  if (!face?.draw || !text) {
    el.textContent = text;
    return;
  }
  // The font is named here and has no substitute: another one would draw the coding wrongly.
  el.replaceChildren(
    h('span', { class: 'quran-ink', 'aria-hidden': 'true', 'data-ink': face.draw(text), style: { fontFamily: `"${face.family}"` } }),
    h('span', { class: 'sr-only' }, text),
  );
}

/** Puts words of the Qur'an in [el], in the chosen mushaf style, now and when the style changes. */
export function setQuran(el, text) {
  el.classList.add(MARK);
  paint(el, text ?? '', coded);
  return el;
}

/** An element holding words of the Qur'an. */
export const quranText = (tag, props, text) => setQuran(h(tag, props), text);

/** A sample in a style that need not be the chosen one. It stays empty until that font is here. */
export function quranSample(props, text, face) {
  const el = h('span', { ...props, style: { fontFamily: `"${face.family}"` } });
  usableFace(face).then((ok) => { if (ok) paint(el, text, face); });
  return el;
}

/** The style may have changed: draws what is on screen again, once its font is here. */
export async function applyMushafStyle() {
  const face = quranFaceSync();
  const usable = await usableFace(face);
  const next = usable?.draw ? usable : null;
  if (quranFaceSync().family !== face.family) return; // changed again meanwhile
  if ((next?.family ?? null) === (coded?.family ?? null)) return;
  coded = next;
  for (const el of document.querySelectorAll(`.${MARK}`)) paint(el, el.textContent, coded);
  listeners.forEach((fn) => fn());
}

/** Called after the words on screen were drawn again: their sizes may have changed. Returns an unsubscribe. */
export function onQuranRedrawn(fn) {
  listeners.add(fn);
  return () => listeners.delete(fn);
}
