// The interface language picker (port of ui/settings/UiLanguagePicker.kt): the browser's, or one
// we ship, each named in its own script. Choosing one reloads the page in it (core/i18n.js).

import { h } from '../lib/dom.js';
import { languageChosen } from '../core/contentLanguage.js';
import { UI_LANGUAGES, setUiLanguage, tx, uiLanguage, uiLanguageChoice } from '../core/i18n.js';

/** `browser: false` leaves out "Browser's language" and shows the language in use: in the welcome. */
export function uiLanguagePicker({ browser = true } = {}) {
  const choice = browser ? uiLanguageChoice() : uiLanguage();
  const options = [...(browser ? [['', tx("Browser's language")]] : []), ...UI_LANGUAGES.map((l) => [l.code, l.nativeName])];
  return h('div', { class: 'chips', role: 'radiogroup', 'aria-label': tx('App language') }, options.map(([code, label]) => h('button', {
    class: 'chip', type: 'button', role: 'radio', lang: code || undefined,
    'aria-checked': String(choice === code), 'aria-pressed': String(choice === code),
    'data-testid': `ui-language-${code || 'browser'}`,
    onClick: () => {
      if (choice === code) return;
      if (code) languageChosen(); // the translation and word meanings come along
      setUiLanguage(code);
    },
  }, label)));
}
