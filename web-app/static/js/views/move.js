// The move to our own address: the card on the old one, and what the new one asks when a list arrives.
// core/move.js has the addresses and the link.

import { dialog, h, icon, toast } from '../lib/dom.js';
import { moveUrl, readBrought } from '../core/move.js';
import { WEB_APP_URL } from '../video/plan.js';
import { plusPins } from './common.js';
import { topCard } from './topCard.js';

import { tx } from '../core/i18n.js';

/** On the old address only (main.js), in place of the card for the Android app. Closed, it is back next visit. */
export function moveOffer({ store, ...rest }) {
  let closed = false;
  let show = () => {};
  store.on((what) => { if (['learned', 'pins', 'all'].includes(what)) show(); });
  return topCard({
    ...rest,
    may: ({ route, welcome, reciting, playing }) => !closed && route !== 'video' && !welcome && !reciting && !playing,
    card(update) {
      const text = h('p', { class: 'small muted' });
      const link = h('a', { class: 'btn small primary', 'data-testid': 'move-go' });
      show = () => {
        const some = store.learned.size || store.listPins().length;
        const address = new URL(WEB_APP_URL).host;
        text.textContent = some
          ? tx('Our new address is {address}. Your learned ayahs and pins can come with you.', { address })
          : tx('Our new address is {address}.', { address });
        link.textContent = some ? tx('Take my list with me') : tx('Open the new address');
        link.href = moveUrl({ learned: store.learned, pins: store.listPins() });
      };
      show();
      return h('div', { class: 'get-app-card move', 'data-testid': 'move-card' },
        h('div', { class: 'text' }, h('strong', {}, tx('Learned Ayahs has moved')), text),
        link,
        h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), 'data-testid': 'move-close', onClick: () => { closed = true; update(); } }, icon('x')));
    },
  });
}

/** A list came with the link: shows what it is and asks. Adds, never removes. True once it is here. */
export async function bringList(store, params) {
  const { learned, pins } = readBrought(params);
  if (!learned.size && !pins.length) return false;
  const fresh = [...learned].filter((id) => !store.learned.has(id)).length;
  const newPins = store.newPins(pins);
  if (fresh || newPins.length) {
    const n = learned.size;
    const ok = await dialog({
      title: tx('Bring your list here?'),
      content: h('div', { class: 'stack', 'data-testid': 'bring' },
        h('p', {}, tx('This is the list you marked at our old address.')),
        n ? h('p', { class: 'muted' }, n !== 1
          ? tx('{n} ayahs, {fresh} of them not marked yet.', { n, fresh })
          : fresh ? tx('1 ayah, not marked yet.') : tx('1 ayah, already marked.')) : null,
        pins.length ? h('p', { class: 'muted' }, plusPins(pins.length)) : null,
        h('p', { class: 'tiny muted' }, tx('Importing adds to what you have already marked; nothing is removed.'))),
      actions: [
        { label: tx('Cancel'), value: false },
        { label: tx('Bring my list'), value: true, primary: true },
      ],
    });
    if (!ok) return false;
    if (fresh) store.addLearned(learned);
    store.addPins(pins);
  }
  store.setSetting('seenIntro', true); // the old address has shown the welcome already
  toast(tx('Your list is here.'));
  return true;
}
