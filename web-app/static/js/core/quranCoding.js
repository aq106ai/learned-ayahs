// Our text, written the way one mushaf font wants it (content_catalog.json "codings"): the Madinah
// mushaf font keeps the marks in places of its own, and draws some of ours as black blobs. The same
// rules as Android's data/QuranCoding.kt; .setup/make_content_catalog.py has them, with reasons.
//
// The result is for drawing with that font and nothing else. Never store, copy, share, search or read
// it aloud, and never code a text twice.

const compiled = new WeakMap();

/** [text], a word or words joined by spaces, in the coding [rules] ([[pattern, replacement], …]). */
export function codeText(rules, text) {
  if (!compiled.has(rules)) compiled.set(rules, rules.map(([pattern, to]) => [new RegExp(pattern, 'g'), to]));
  return compiled.get(rules).reduce((t, [pattern, to]) => t.replace(pattern, to), text);
}

/** The face for Arabic drawn as it is written: a style without a coding of its own. */
export const plainFace = (catalog) => ({ family: catalog?.mushafStyles?.find((m) => !m.coding)?.family ?? 'Scheherazade New', draw: null });

/**
 * How a mushaf style draws our text: `{family, draw}`. `draw` is null for a font that takes the text
 * as it is. An unknown style is the default.
 */
export function quranFace(catalog, id) {
  const styles = catalog?.mushafStyles ?? [];
  const style = styles.find((m) => m.id === id) ?? styles.find((m) => m.id === catalog?.defaults?.mushafStyle);
  const rules = catalog?.codings?.[style?.coding];
  // No catalog yet, or a coding this version does not know: the font would misdraw the text.
  if (!style || (style.coding && !rules)) return plainFace(catalog);
  return { family: style.family, draw: rules ? (text) => codeText(rules, text) : null };
}
