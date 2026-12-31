// The options of the ayah, at a tap on it until "on every tap" is chosen: someone new does not know that a tap moves on
// to the next ayah. Android's is ui/TapMenu.kt; the player (views/player.js) says what each choice does, and has
// "Ayah options" in the three dots, for whoever does not tap.

import { h, icon } from '../lib/dom.js';

const EDGE = 8;

/** What a tap on the ayah does. Two settings hold it: `tapToAdvance`, and `tapAsks` for the options. */
export const TapChoice = Object.freeze({ OPTIONS: 'options', NEXT: 'next', NOTHING: 'nothing' });
export const tapChoice = ({ tapToAdvance, tapAsks }) => (!tapToAdvance ? TapChoice.NOTHING : tapAsks ? TapChoice.OPTIONS : TapChoice.NEXT);
export function chooseTap(store, choice) {
  if (choice !== TapChoice.NOTHING) store.setSetting('tapAsks', choice === TapChoice.OPTIONS);
  store.setSetting('tapToAdvance', choice !== TapChoice.NOTHING);
}

/**
 * A small menu beside the tap. `items`: {label, icon, testid, act}, with null for a line between two. A tap
 * outside, Escape and Tab close it and do nothing else.
 * @returns {{close: () => void}}
 */
export function tapMenu({ title, items, at }) {
  const before = document.activeElement;
  const buttons = [];
  const menu = h('div', { class: 'tap-menu', role: 'menu', 'aria-label': title, 'data-testid': 'tap-menu', onKeydown: onKey },
    h('p', { class: 'small muted' }, title),
    ...items.map((item) => {
      if (!item) return h('hr');
      const button = h('button', {
        class: 'btn ghost', type: 'button', role: 'menuitem', 'data-testid': item.testid,
        onClick: (e) => {
          if (e.detail > 1) return; // a double click on the ayah: near its foot the menu opens under the pointer
          close();
          item.act();
        },
      }, icon(item.icon), h('span', {}, item.label));
      buttons.push(button);
      return button;
    }));
  const wrap = h('div', { class: 'tap-scrim', onClick: (e) => { if (e.target === wrap) close(); } }, menu);

  function close() {
    if (!wrap.isConnected) return;
    wrap.remove();
    if (before?.isConnected) before.focus({ preventScroll: true });
  }
  function onKey(e) {
    e.stopPropagation(); // the player's own keys
    const now = buttons.indexOf(document.activeElement);
    const to = { ArrowDown: now + 1, ArrowUp: now - 1, Home: 0, End: buttons.length - 1 }[e.key];
    if (to !== undefined) {
      e.preventDefault();
      buttons[(to + buttons.length) % buttons.length].focus();
    } else if (e.key === 'Escape' || e.key === 'Tab') {
      e.preventDefault();
      close();
    }
  }

  document.body.append(wrap);
  const within = (value, size, room) => Math.max(EDGE, Math.min(value, room - size - EDGE));
  menu.style.left = `${within(at.x - menu.offsetWidth / 2, menu.offsetWidth, wrap.clientWidth)}px`;
  menu.style.top = `${within(at.y + EDGE, menu.offsetHeight, wrap.clientHeight)}px`;
  buttons[0].focus({ preventScroll: true });
  return { close };
}
