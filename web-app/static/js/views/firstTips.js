// The first tips: a few words beside the button they are about, one after the other. Each leaves by itself after a
// few seconds or at one tap, and none of them asks for anything. The player (views/player.js) says when; Android's
// are ui/FirstTips.kt.

import { h, icon } from '../lib/dom.js';
import { tx } from '../core/i18n.js';

/** Long enough to read twice. A tip that is being used, or has the keyboard's focus, stays. */
export const TIP_MS = 8000;
const EDGE = 8;
const GAP = 10;

/** A tap anywhere on a tip closes it, this button included: on a phone it can stand over Play. */
const closeButton = () => h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'first-tip-close' }, icon('x'));

/** Calls `gone` after TIP_MS, but not while `host` is in use. Returns how to call it off. */
function leaveLater(host, gone) {
  let timer = setTimeout(function leave() {
    if (host.contains(document.activeElement) || host.matches(':hover')) timer = setTimeout(leave, 1000);
    else gone();
  }, TIP_MS);
  return () => clearTimeout(timer);
}

/**
 * `run(tips, onDone)` shows them in turn. A tip is {testid, text, anchor, side}: `anchor()` is the button on screen
 * now, or null, which leaves that tip out; `side()` is where the tip stands, 'below', 'above' or 'beside' it.
 * `stop()` ends them all, without `onDone`.
 */
export function pointingTips() {
  const host = h('div', { class: 'point-host', role: 'status', hidden: true });
  document.body.append(host);
  let frame = 0;
  let callOff = () => {};

  function hide() {
    callOff();
    cancelAnimationFrame(frame);
    host.hidden = true;
    host.replaceChildren();
  }

  /** Again at every frame: the page may be turned, the side panel folded, or a card put above the player. */
  function follow(card, { anchor, side }, gone) {
    const button = anchor();
    if (!button) { gone(); return; }
    const box = button.getBoundingClientRect();
    const [w, tall] = [card.offsetWidth, card.offsetHeight];
    const at = side();
    const rtl = document.documentElement.dir === 'rtl';
    const [midX, midY] = [box.left + box.width / 2, box.top + box.height / 2];
    let left = rtl ? box.right - w : box.left;
    let top = at === 'above' ? box.top - tall - GAP : box.bottom + GAP;
    if (at === 'beside') {
      left = rtl ? box.left - w - GAP : box.right + GAP;
      top = midY - tall / 2;
    } else if (at === 'above') left = midX - w / 2;
    left = Math.max(EDGE, Math.min(left, document.documentElement.clientWidth - w - EDGE));
    top = Math.max(EDGE, Math.min(top, window.innerHeight - tall - EDGE));
    card.dataset.side = at;
    card.style.left = `${Math.round(left)}px`;
    card.style.top = `${Math.round(top)}px`;
    card.style.setProperty('--arrow', `${Math.round(at === 'beside' ? midY - top : midX - left)}px`);
    frame = requestAnimationFrame(() => follow(card, { anchor, side }, gone));
  }

  function run([tip, ...rest], onDone = () => {}) {
    hide();
    if (!tip) { onDone(); return; }
    const button = tip.anchor();
    if (!button) { run(rest, onDone); return; }
    const next = () => run(rest, onDone);
    const dismiss = () => {
      const focused = host.contains(document.activeElement);
      next();
      if (focused) tip.anchor()?.focus({ preventScroll: true });
    };
    const card = h('div', {
      class: 'point-tip', 'data-testid': tip.testid, onClick: dismiss,
      onKeydown: (e) => { if (e.key === 'Escape') { e.stopPropagation(); dismiss(); } },
    }, h('p', {}, tip.text), closeButton());
    host.hidden = false;
    host.replaceChildren(card);
    callOff = leaveLater(host, next);
    follow(card, tip, next);
  }

  return { run, stop: hide, destroy() { hide(); host.remove(); } };
}

/** That a swipe moves between ayahs, over the foot of the ayah. `room()`: the free height there. */
export function swipeTip({ room }) {
  const host = h('div', { class: 'swipe-host', role: 'status', hidden: true });
  let callOff = () => {};

  function close() {
    callOff();
    host.hidden = true;
    host.replaceChildren();
  }
  const fits = () => host.firstChild.offsetHeight + 2 * EDGE <= room();

  return {
    el: host,
    close,
    /** False when there is no room for it: another ayah may leave some. */
    show() {
      host.hidden = false;
      host.replaceChildren(h('div', {
        class: 'swipe-tip', 'data-testid': 'tip-swipe', onClick: close,
        onKeydown: (e) => { if (e.key === 'Escape') { e.stopPropagation(); close(); } },
      }, icon('swipe'), h('p', {}, tx('Swipe right for the next ayah, left for the one before.')), closeButton()));
      if (!fits()) { close(); return false; }
      callOff = leaveLater(host, close);
      return true;
    },
    /** The ayah has changed under it. */
    check() { if (!host.hidden && !fits()) close(); },
  };
}
