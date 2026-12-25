// Where the welcome guide leads (the rule of guideEnd in ui/home/IntroDialog.kt; change both).

/**
 * 'player' once something was marked in the guide, ready to revise it. Otherwise a first run goes on
 * to the surah list, to mark there, and a guide opened again from Settings stays where it was (null).
 * `had` is what was marked when the guide was opened. On a first run a list that came with an account
 * counts as well: there is something to revise.
 */
export function guideEnd({ firstRun, had, learned }) {
  if (firstRun) return learned.size ? 'player' : 'surahs';
  for (const id of learned) if (!had.has(id)) return 'player';
  return null;
}
