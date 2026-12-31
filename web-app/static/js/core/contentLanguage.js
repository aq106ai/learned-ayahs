// The translation and the word meanings follow the app's language, so that nobody has to change them in Settings as
// well (port of data/LanguageContent.kt). They do when the language has changed since they last did, or is chosen
// again. Someone from before this keeps what they had until then, and an edition chosen in Settings stays until the
// language changes. Where Quran.com has neither (Arabic), both are hidden rather than shown in English, and what was
// hidden comes back with the next language.
//
// It is kept on this device, as the app's language is.

import { translationById, translationsIn } from './catalog.js';

export const CONTENT_LANGUAGE_KEY = 'la.contentLanguage';

/**
 * What to change in `settings` for the app's `language`, and what to put back later (`hidden`, or null):
 * {settings: {…}, hidden: {words, ayah} | null}. Pure.
 */
export function contentFor(catalog, language, settings, hidden = null) {
  const edition = translationsIn(catalog, language)[0];
  const words = catalog.wordMeanings.some((w) => w.id === language);
  if (!edition && !words) {
    return {
      settings: { showWordTranslations: false, showAyahTranslation: false },
      hidden: hidden ?? { words: settings.showWordTranslations, ayah: settings.showAyahTranslation },
    };
  }
  const changes = {};
  // Another edition in the same language is a choice, and stays.
  if (edition && translationById(catalog, settings.translationEdition).language !== language) changes.translationEdition = edition.id;
  if (words) changes.wordMeaningLanguage = language;
  if (hidden?.words) changes.showWordTranslations = true;
  if (hidden?.ayah) changes.showAyahTranslation = true;
  return { settings: changes, hidden: null };
}

function read() {
  try {
    return JSON.parse(localStorage.getItem(CONTENT_LANGUAGE_KEY));
  } catch {
    return null;
  }
}
function write(value) {
  try {
    localStorage.setItem(CONTENT_LANGUAGE_KEY, JSON.stringify(value));
  } catch {
    // No storage: the app's language does not last either.
  }
}

/** A language was chosen: they follow at the reload that comes with it, also when the app was in it already. */
export function languageChosen() {
  write({ language: null, hidden: read()?.hidden ?? null });
}

/** Hidden for an app language that has none: nothing brings them up in another one unasked. */
export const contentIsHidden = () => Boolean(read()?.hidden);

/** Whether they have to change for `language` now. `fresh`: nothing was ever saved in this browser. */
export function contentIsBehind(language, { fresh = false } = {}) {
  const saved = read();
  if (saved) return saved.language !== language;
  if (fresh && language !== 'en') {
    write({ language: null, hidden: null }); // so that it is still to be done if the catalog cannot be had this time
    return true;
  }
  write({ language, hidden: null }); // English is what a new visit has, and an older one keeps its own
  return false;
}

export function followLanguage(store, catalog, language) {
  const { settings, hidden } = contentFor(catalog, language, store.settings, read()?.hidden);
  for (const [key, value] of Object.entries(settings)) store.setSetting(key, value);
  write({ language, hidden });
}
