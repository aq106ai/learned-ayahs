// A small card that says one thing to someone who has marked nothing yet, and offers to choose what they know.
// It stands between the player's header and the ayah, which makes room for it, so it never covers a word or a
// button, and it is gone at one tap. The player (views/player.js) says when; Android's is ui/StartTip.kt.

import { h, icon } from '../lib/dom.js';
import { tx } from '../core/i18n.js';

const TEXT = {
  // The first time a surah is on with nothing marked: from the surah list, or by a link to an ayah.
  start: () => tx('Mark the ayahs you know by heart, and this app will help you revise them.'),
  // "Revise Learned Ayahs" with nothing to revise.
  learned: () => tx('Revising plays only the ayahs you have marked, and none are marked yet.'),
  // Recite & review covers only marked ayahs (views/recite.js).
  recite: () => tx('To hide the words and recite from memory, mark the ayahs you know. Until then the words stay in sight.'),
};

/** `onChoose()` opens the choice of what is known; `onClosed(hadFocus)` after the card is gone. */
export function startTip({ onChoose, onClosed = () => {} }) {
  const host = h('div', { class: 'tip-host', role: 'status', hidden: true });

  function close() {
    if (host.hidden) return;
    const focused = host.contains(document.activeElement);
    host.hidden = true;
    host.replaceChildren();
    onClosed(focused);
  }

  function show(kind) {
    host.hidden = false;
    host.replaceChildren(h('div', {
      class: 'start-tip', 'data-testid': `tip-${kind}`,
      onKeydown: (e) => { if (e.key === 'Escape') { e.stopPropagation(); close(); } },
    },
      h('p', {}, TEXT[kind]()),
      h('button', { class: 'btn small primary', type: 'button', 'data-testid': 'tip-choose', onClick: () => { close(); onChoose(); } }, tx('Choose what you know')),
      h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'tip-close', onClick: close }, icon('x'))));
  }

  return { el: host, show, close };
}
