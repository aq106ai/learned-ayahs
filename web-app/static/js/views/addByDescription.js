// Bulk-add ayahs by typing references, or by pasting what an AI assistant wrote.
// Port of ui/settings/AddByDescriptionScreen.kt. The app itself never calls any AI service.

import { append, clear, h, icon, toast } from '../lib/dom.js';
import { formatRefs } from '../core/ayahRef.js';
import { llmPrompt, parseLearned } from '../core/learnedExport.js';
import { addedText, learnedCountsBySurah } from './common.js';

import { tx } from '../core/i18n.js';

/**
 * The box, its preview and the prompt to copy: the whole of the page below its heading, and a step
 * of the welcome guide. `onAdded` is told after Add. `level` is the heading level of its parts.
 */
export function addByDescription(store, { onAdded = () => {}, level = 2 } = {}) {
  const current = h('div', { class: 'notice small', style: { marginTop: '16px' }, 'data-testid': 'current-selection' });
  const preview = h('p', { class: 'small', 'data-testid': 'description-preview' });
  const ignored = h('p', { class: 'small notice error', hidden: true });
  const input = h('textarea', {
    class: 'input',
    id: 'refs',
    placeholder: tx('36:1-83, Al-Mulk, 78-114'),
    'data-testid': 'description-field',
  });
  const add = h('button', { class: 'btn primary', type: 'button', disabled: true, 'data-testid': 'description-apply' }, icon('plus'), tx('Add'));
  let applied = null;

  function renderCurrent() {
    const ids = store.learned;
    const surahs = learnedCountsBySurah(ids).size;
    append(clear(current), [
      h('strong', {}, ids.size === 1 ? tx('Already marked · 1 ayah') : surahs === 1 ? tx('Already marked · {n} ayahs in 1 surah', { n: ids.size }) : tx('Already marked · {n} ayahs in {surahs} surahs', { n: ids.size, surahs })),
      ids.size ? h('div', { class: 'muted', style: { marginTop: '6px', wordBreak: 'break-word' } }, formatRefs(ids).join(', ')) : null,
    ]);
  }

  function renderPreview() {
    const text = input.value;
    const parsed = parseLearned(text);
    const fresh = [...parsed.ids].filter((id) => !store.learned.has(id)).length;
    if (applied != null) preview.textContent = addedText(applied);
    else if (!text.trim()) preview.textContent = tx('Nothing entered yet.');
    else if (!parsed.ids.size) preview.textContent = tx("Couldn't read any ayahs from that.");
    else if (parsed.ids.size === 1) preview.textContent = fresh ? tx('Will mark 1 ayah.') : tx('1 ayah, already marked.');
    else preview.textContent = tx('Will mark {n} ayahs · {fresh} new.', { n: parsed.ids.size, fresh });
    ignored.hidden = !parsed.unparsed.length;
    ignored.textContent = parsed.unparsed.length ? tx('Ignored: {0}', { 0: parsed.unparsed.join(', ') }) : '';
    add.disabled = !parsed.ids.size;
  }

  input.addEventListener('input', () => {
    applied = null;
    renderPreview();
  });
  add.addEventListener('click', () => {
    const parsed = parseLearned(input.value);
    applied = store.addLearned(parsed.ids);
    input.value = '';
    renderPreview();
    toast(addedText(applied));
    onAdded();
  });

  const copy = h('button', {
    class: 'btn',
    type: 'button',
    'data-testid': 'copy-llm-prompt',
    onClick: async () => {
      try {
        await navigator.clipboard.writeText(llmPrompt());
        toast(tx('Prompt copied. Paste it into any AI assistant, then add your description.'));
      } catch {
        input.value = llmPrompt();
        renderPreview();
        toast(tx('Could not reach the clipboard; the prompt is in the box above to copy.'));
      }
    },
  }, icon('copy'), tx('Copy AI prompt'));

  const el = h(
    'div',
    {},
    h('section', { class: 'card stack' },
      h('div', { class: 'field' },
        h('label', { for: 'refs' }, tx('Ayah references, or JSON from an AI assistant')),
        h('p', { class: 'muted small', style: { margin: 0 } }, tx("Type what you've learned — for example: 36:1-83,  2:255,  Al-Baqarah 1-5,  112,  78-114")),
        input,
      ),
      preview,
      ignored,
      h('div', { class: 'row' }, add),
    ),
    h('section', { class: 'card stack' },
      h(`h${level}`, {}, tx('Describe it in your own words')),
      h('p', { class: 'muted small', style: { margin: 0 } },
        tx('Copy the prompt into any AI assistant, describe your memorisation in your own words, then paste its reply into the box above. Nothing is sent anywhere by this app.')),
      h('div', {}, copy),
    ),
    current,
  );
  renderCurrent();
  renderPreview();
  const off = store.on((what) => {
    if (what === 'learned' || what === 'all') {
      renderCurrent();
      renderPreview();
    }
  });
  return { el, input, destroy: off };
}

export function addByDescriptionView({ store }) {
  const form = addByDescription(store);
  const el = h('div', { class: 'page page-narrow' },
    h('a', { class: 'btn ghost small back', href: '#/many' }, icon('chevronLeft'), tx('Mark many ayahs at once')),
    h('h1', { style: { margin: '12px 0' } }, tx('Type the ayahs you know')),
    form.el);
  return { el, destroy: form.destroy, title: tx('Type the ayahs you know') };
}
