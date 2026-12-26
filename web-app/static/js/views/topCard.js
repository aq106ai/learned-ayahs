// The card above the page: it offers one thing, the Android app (views/getApp.js) or the new address
// (views/move.js), and gives way to the welcome, to playing and to Recite & review.

import { introIsOpen } from './intro.js';

/**
 * The card, in `host`: a live region above the page, which it pushes down, so it never lies over a
 * header's buttons. `may(state)` says whether it may show; `card(update)` makes it. `mounted(route, el)`
 * tells it which page is up.
 */
export function topCard({ host, engine, leaveFocus, may, card }) {
  let route = null;
  let page = null;
  let withdrawn = false; // it gave way to a recitation: not again in this visit, at every pause

  function update() {
    const reciting = Boolean(page?.classList.contains('reciting'));
    const playing = engine.isActive;
    const showing = host.childElementCount > 0;
    const show = !withdrawn && may({ route, welcome: introIsOpen(), reciting, playing });
    if (show === showing) return;
    if (showing && (reciting || playing)) withdrawn = true;
    const focused = host.contains(document.activeElement);
    host.replaceChildren(...(show ? [card(update)] : []));
    if (focused) leaveFocus();
  }

  // The player keeps to the height that is left (app.css, --offer-height).
  new ResizeObserver(() => document.documentElement.style.setProperty('--offer-height', `${host.offsetHeight}px`)).observe(host);
  // Recite & review marks the player's element while it is open; it has no event of its own.
  const recite = new MutationObserver(update);
  engine.on('state', update);
  window.addEventListener('la:intro', update);
  return {
    mounted(name, el) {
      route = name;
      page = el;
      recite.disconnect();
      if (name === 'player') recite.observe(el, { attributes: true, attributeFilter: ['class'] });
      update();
    },
  };
}
