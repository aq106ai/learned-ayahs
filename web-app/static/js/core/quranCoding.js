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

/**
 * How a mushaf style draws our text: `{family, draw}`. `draw` is null for a font that takes the text
 * as it is. An unknown style is the first, the default.
 */
export function quranFace(catalog, id) {
  const styles = catalog?.mushafStyles ?? [];
  const style = styles.find((m) => m.id === id) ?? styles[0];
  const rules = catalog?.codings?.[style?.coding];
  // A coding this version does not know: the font would misdraw the text, so the default draws it.
  if (style?.coding && !rules) return { family: styles[0].family, draw: null };
  return { family: style?.family ?? 'Scheherazade New', draw: rules ? (text) => codeText(rules, text) : null };
}
