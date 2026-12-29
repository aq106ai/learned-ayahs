// Pins on screen: what comes up once an ayah is pinned in the player, and the dialog that names a pin, moves it
// or removes it. The rules are in core/pins.js; the list is a tab of views/surahPanel.js. Android: ui/Pins.kt.

import { dialog, h, icon, toast } from '../lib/dom.js';
import { tx } from '../core/i18n.js';
import { MAX_NAME } from '../core/pins.js';
import { VERSE_COUNTS, globalToSurahAyah, surahAyahToGlobal, surahLabel, surahName } from '../core/quran.js';

/** As in the player's header: "Al-Mulk · Ayah 12". */
export function placeOf(globalId) {
  const [surah, ayah] = globalToSurahAyah(globalId);
  return `${surahName(surah)} · ${tx('Ayah {n}', { n: ayah })}`;
}

export const pinLabel = (pin) => pin.name || placeOf(pin.ayah);

/** Removes a pin; for a while it can be put back. */
export function removePin(store, id) {
  const were = { [id]: store.pins[id] };
  store.removePin(id);
  toast(tx('Pin removed.'), { action: { label: tx('Undo'), onClick: () => store.restorePins(were) } });
}

/** Its name and its ayah, both to be changed. `now`: the ayah on screen, if there is one. */
export async function editPin(store, id, now = null) {
  const pin = store.pins[id];
  if (!pin) return;
  const [startSurah, startAyah] = globalToSurahAyah(pin.ayah);
  const name = h('input', { class: 'input', id: 'pin-name', maxlength: String(MAX_NAME), dir: 'auto', autocomplete: 'off', value: pin.name, 'data-testid': 'pin-name' });
  const surah = h('select', { class: 'select', id: 'pin-surah', 'data-testid': 'pin-surah' },
    VERSE_COUNTS.map((_, i) => h('option', { value: String(i + 1) }, surahLabel(i + 1))));
  const ayah = h('input', { class: 'input', id: 'pin-ayah', type: 'number', inputmode: 'numeric', min: '1', 'data-testid': 'pin-ayah', 'aria-describedby': 'pin-problem' });
  const problem = h('p', { class: 'small pin-problem', id: 'pin-problem', role: 'alert' });
  const chosen = () => {
    const n = Number(ayah.value);
    return Number.isInteger(n) && n >= 1 && n <= VERSE_COUNTS[surah.value - 1] ? surahAyahToGlobal(Number(surah.value), n) : null;
  };
  const here = now && h('button', {
    class: 'btn small', type: 'button', 'data-testid': 'pin-here',
    onClick: () => { place(...globalToSurahAyah(now)); name.focus(); },
  }, icon('pin'), tx('Move to the ayah on screen'));
  function draw() {
    const at = chosen();
    // Without a name it shows its ayah, which is what stands in the empty field.
    name.placeholder = at ? placeOf(at) : '';
    problem.textContent = '';
    ayah.removeAttribute('aria-invalid');
    if (here) here.hidden = at === now;
  }
  function place(toSurah, toAyah) {
    surah.value = String(toSurah);
    ayah.value = String(toAyah);
    ayah.max = String(VERSE_COUNTS[toSurah - 1]);
    draw();
  }
  place(startSurah, startAyah);
  surah.addEventListener('change', () => place(Number(surah.value), 1));
  ayah.addEventListener('input', draw);
  const content = h('div', {
    class: 'stack pin-form', 'data-testid': 'pin-form',
    onKeydown: (e) => {
      if (e.key !== 'Enter' || e.isComposing || e.target.tagName !== 'INPUT') return;
      e.preventDefault();
      e.currentTarget.closest('.dialog').querySelector('.btn.primary').click();
    },
  },
    h('div', { class: 'field' }, h('label', { for: 'pin-name' }, tx('Name')), name),
    h('div', { class: 'pin-place' },
      h('div', { class: 'field' }, h('label', { for: 'pin-surah' }, tx('Surah')), surah),
      h('div', { class: 'field' }, h('label', { for: 'pin-ayah' }, tx('Ayah')), ayah)),
    here,
    problem);
  const does = await dialog({
    title: tx('Edit pin'),
    content,
    actions: [
      { label: tx('Remove pin'), value: 'remove', danger: true },
      { label: tx('Cancel'), value: null },
      {
        label: tx('Save'), value: 'save', primary: true,
        onClick: () => {
          if (chosen()) return true;
          problem.textContent = tx('This surah has {0} ayahs.', { 0: VERSE_COUNTS[surah.value - 1] });
          ayah.setAttribute('aria-invalid', 'true');
          ayah.focus();
          return false;
        },
      },
    ],
  });
  if (does === 'remove') removePin(store, id);
  else if (does === 'save') store.editPin(id, { name: name.value, ayah: chosen() });
}

const SHOWN_MS = 10000;
/** Pins to choose from on the card; all of them are in the list. */
const OFFERED = 12;

/**
 * The card over the foot of the ayah once it is pinned: to name the pin, to take it back, or to have one of the
 * others here in its place. It goes after ten seconds, unless it is being used, and is about the ayah that was
 * pinned, though the player may have gone on.
 */
export function pinCard({ store, edit }) {
  const host = h('div', { class: 'pin-host', role: 'status', hidden: true });
  let timer = 0;

  function close() {
    clearTimeout(timer);
    host.hidden = true;
    host.replaceChildren();
  }
  function leaveLater() {
    clearTimeout(timer);
    timer = setTimeout(() => {
      if (host.contains(document.activeElement) || host.matches(':hover')) leaveLater();
      else close();
    }, SHOWN_MS);
  }
  const button = (testid, cls, onClick, ...content) => h('button', { class: cls, type: 'button', 'data-testid': testid, onClick }, ...content);

  /** `more` gets the Undo button to put beside its own; without it, Undo stands beside the text. */
  function show(text, undo, more) {
    const takeBack = button('pin-undo', 'btn ghost small', () => { close(); undo(); }, tx('Undo'));
    host.hidden = false;
    host.replaceChildren(h('div', {
      class: 'pin-card', 'data-testid': 'pin-card',
      onKeydown: (e) => { if (e.key === 'Escape') { e.stopPropagation(); close(); } },
    },
      h('div', { class: 'pin-card-head' },
        icon('pin', { filled: true }),
        h('strong', { dir: 'auto' }, text),
        more ? null : takeBack,
        h('button', { class: 'btn ghost icon-only', type: 'button', 'aria-label': tx('Close'), title: tx('Close'), onClick: close }, icon('x'))),
      more?.(takeBack)));
    leaveLater();
  }

  /** A new pin. */
  function pinned(id) {
    const { ayah } = store.pins[id];
    const others = store.listPins().filter((pin) => pin.ayah !== ayah);
    // Those with a name first: a name is for a pin that stays and moves along.
    const offered = [...others.filter((pin) => pin.name), ...others.filter((pin) => !pin.name)].slice(0, OFFERED);
    const instead = (pin) => {
      const were = { [pin.id]: store.pins[pin.id] };
      if (!were[pin.id]) { close(); return; } // removed meanwhile
      const { [id]: _, ...rest } = store.pins;
      store.setPins({ ...rest, [pin.id]: { ...were[pin.id], ayah } });
      show(pin.name ? tx('{0} is here now.', { 0: pin.name }) : tx('Pinned: {0}', { 0: placeOf(ayah) }), () => store.restorePins(were));
    };
    show(tx('Pinned: {0}', { 0: placeOf(ayah) }), () => store.removePin(id),
      (takeBack) => h('div', { class: 'pin-card-more' },
        h('div', { class: 'pin-card-row' },
          button('pin-name-it', 'btn small', () => { close(); edit(id); }, icon('edit'), tx('Name this pin')), takeBack),
        offered.length ? h('div', { class: 'pin-card-row pin-card-others' },
          h('span', { class: 'small muted' }, tx('Or move a pin here:')),
          ...offered.map((pin) => h('button', {
            class: 'chip', type: 'button', dir: 'auto', 'data-testid': 'pin-move', 'data-pin': pin.id,
            'aria-label': tx('Move {0} here', { 0: pinLabel(pin) }), onClick: () => instead(pin),
          }, pinLabel(pin)))) : null));
  }

  return { el: host, pinned, close };
}
