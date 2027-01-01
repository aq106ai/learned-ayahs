# CLAUDE.md — web app

Guidance for `web-app/` (vanilla JS served by `server.py`, or exported static). The Android app's
`android-app-quran-player/CLAUDE.md` explains the shared rules (timings, the learned list,
sources); most web modules are ports of an Android file named in their header comment.

## Tests

```bash
npm test                 # node:test unit tests (tests/unit)
npm run test:server      # server.py
npm run test:e2e         # Playwright, against server.py with seeded audio; no network
```

- **A hash link only queues `hashchange`.** After clicking a nav link, wait for the new view
  (`document.title`, a selector, or `location.hash`) before asserting on what the router changes.
- Stub providers with `openApp(..., { setup: (context) => context.route(...) })`; pass
  `context` to reopen in the same browser profile (Cache Storage included), as
  `tests/e2e/content.test.js` does to check offline reuse.

## Translations, word meanings and tafsir

- `core/catalog.js` (pure, unit-tested) reads `data/content_catalog.json`, the same file and rules
  as Android's `data/ContentCatalog.kt`. Settings hold ids: `translationEdition`,
  `wordMeaningLanguage`, `tafsirEdition`; style is `showWordTranslations` × `showAyahTranslation`.
- `services/content.js` loads editions (bundled Saheeh from `data/`, others from
  `api.quran.com/api/v4`, cleaned and kept in Cache Storage `la-content-v1`) and word meanings a
  surah at a time. **`sw.js` must list `la-content-v1` in its keep set**, or every service-worker
  update deletes the user's downloads.
- `server.py` only serves data files matching `DATA_FILES`, and its CSP `connect-src` must allow
  `https://api.quran.com`.
- The engine caches each ayah's words: when meanings arrive, `engine.refreshWords()` (wired in
  `main.js` via `onContentLoaded`) swaps them in and re-emits `track`.
- Tafsir: `views/tafsir.js` (player header's book button) shows `content.ayahTafsir`, whose HTML
  `core/tafsirText.js` has turned into plain blocks; the view builds its own elements and sets only
  textContent. Never insert provider HTML (`innerHTML`, `DOMParser` into the page, …).
- Mushaf style: **words of the Qur'an go in the page through `views/quranText.js`** (`quranText`,
  `setQuran`), never as plain text. The Madinah mushaf font, the default, needs our text written its own way
  (`core/quranCoding.js`): that is drawn as generated content (`.quran-ink::before`), while
  `textContent`, copying and screen readers keep our text. It is only used once the font has loaded,
  since another font would draw that coding with wrong marks. Video frames take `request.drawQuran`.
- `main.js` sets `--quran-font` from `content.mushafFamilySync()` for the other styles and all other
  Arabic; CSS uses `var(--quran-font)`, video frames `request.arabicFont`. Fonts are served from the Android app's
  `res/font` (`QURAN_FONTS` in server.py, also copied by `--export-static`).
- App language (`core/i18n.js`, `views/uiLanguage.js`): every shown string is `tx('English', {name})`.
  The local variable `t` is the current track all over the views, which is why the function is
  `tx`. The language is read synchronously when i18n.js loads (localStorage `la.uiLanguage`, else
  the browser's) so module-level labels are already translated; changing it reloads the page.
  `<html lang dir>` is set at boot, and the CSS uses logical properties (`inset-inline-start`,
  `padding-inline-start`, `text-align: start`) — a physical `left`/`right` breaks right to left
  (a skip link at `left: -999px` widened the page by 999 px). Tables are generated:
  `android-app-quran-player/.setup/make_ui_strings.py`. `surahName` is Arabic script in Urdu and
  Arabic; `surahNameLatin` is for the ref parser and search.
- **The welcome** (`views/intro.js`) is three full-screen steps, with its rules in `core/welcome.js`
  (`android-app-quran-player/CLAUDE.md` explains them). `sessionStorage` `la.guideOpen` holds its page and what was
  marked before it, because choosing a language reloads the page. Each page is an entry in the browser's history with
  the same address, so a phone's own Back goes one step back and the router hears nothing of it. `onDone` is called
  within the tap that ends it, because a browser lets a page make a sound only from one. Views open it with `guide()`
  from their context (`guide('know')` for "Choose what you know").
- **Links to an ayah** (`core/ayahLink.js`): the host, `server.py` or `sw.js` redirects `/67/12` to `/#/67/12`, because
  the app's files are found next to the page; `openLink` in `main.js` opens it (`engine.openLink`, no sound, the saved
  mode and place kept) and replaces the address by `#/player`. `sessionStorage` `la.byLink` marks the visit: the welcome waits for
  one that begins at the site's own address, a reload included.
- **The player's tips**, what a tap on the ayah asks, and the three dots from the ayah are `views/tip.js`,
  `views/firstTips.js`, `views/tapMenu.js` and `lib/hold.js` (`android-app-quran-player/CLAUDE.md` explains them). The
  tap's menu opens at `click`, not at `pointerup`, or the click that follows would land on it.
- **The Android app is offered** by `views/getApp.js` (the `#/android` page and the card on Android devices);
  `core/androidApp.js` has both links and the rule for when the card shows. The card (`views/topCard.js`) is above
  the page, not over it, and `.player` gives up its height (`--offer-height`), so it never covers a header's buttons.
- **Accounts are only in `server.py`**, with usernames, passwords and a cookie; learnedayahs.com is the static export
  and has none. Accounts there, signed in to by an emailed code, wait on the branch `later/accounts` with a list of what
  they still need (`ACCOUNTS_LATER.md` there). A server that is down must leave the app usable: a guest stays a
  guest, and someone signed in keeps the local copy. A session that ends by itself leaves what was not saved yet in
  `la:v1:unsaved:user:…` for the next sign-in.
- **The move to learnedayahs.com** (`core/move.js`, `views/move.js`): on the GitHub Pages address that card offers
  to take the list along instead. The list goes in the link after the `#`, which no server sees, to `#/bring/…`;
  the new address asks before adding it, never removes anything, and takes it out of the address bar at once.
  Never switch GitHub Pages off: shared videos and images carry its QR code.
- **About** (`views/about.js`, `#/about`) holds what the app is for, "Why revise", the sources (`views/terms.js`) and the
  link to `PRIVACY.md`, and nothing of it is in Settings as well. The tab bar of a phone has no room for it: there it is
  in Settings, as the Android app is. On Android all of this is at the end of Settings.
- `views/contentChoices.js` is the translation and tafsir picker in Settings (Android:
  `ui/settings/ContentChoices.kt`).

## Recite & review

**What changed.** The practice coach was removed from both apps, and rule 6 of `CONTRIBUTING.md` said
not to bring it back. The owner has since approved this one for both apps, because it does not have the fault
that killed the other. That one used the browser's Arabic speech recognition, which would not return the
word: reciting Al-Ikhlas 112:1 one word at a time it answered `والله` for قُلْ هُوَ ٱللَّهُ and never returned قُلْ.
Nothing downstream could fix that. This one hears *sounds*, through a small model trained on Qur'an
recitation, on the device. Do not reach for `SpeechRecognition` here.

**Android runs these same files** (`lib/recite/`, `core/reciteJudge.js`, `core/reciteEngine.js`,
`services/reciteWorker.js`) in a hidden WebView, packaged by its build. A change to the judge, the engine
or the worker's messages changes both apps: run the Android unit tests too. Its flow is
`ReciteController.kt`, the counterpart of `views/recite.js`; change both.

**The parts.** `views/recite.js` (the panel, in the place of the player's controls) →
`services/recite.js` (consent size, microphone, worker) → `services/reciteWorker.js` →
`lib/recite/` (Tilawa + ONNX Runtime: **the ear**) and `core/reciteJudge.js` (**the judge**).
`settings.recite` shows the header button; nothing is fetched until it is pressed.

**Rules that are easy to undo by accident:**
- **Never show a doubtful word as correct.** Tilawa's `position` events showed 15 of 24 skipped words
  as recited, so they only mark "about here" on a covered word. Uncovering and marking come from the
  judge alone.
- `judge()` answers *not sure* for borderline, low-confidence and doubtful last words. `check()` is the
  original alignment kept as the reference (held to its Python by golden vectors); the app does not
  call it.
- **Thresholds (`TUNING`) are chosen on one set of ayahs and reported on another**
  (`tools/recite-engine/bench.mjs` keeps the split; results are in its README). Do not adjust them to
  make one clip pass.
- What cannot be recovered: the model sometimes reports the expected word although it was not said.
  The screen and the docs say that it misses mistakes; keep saying so. It does not mark added words.
- **The student's flow comes first** (the owner's request). `whatNow()` decides, by the audio's own
  clock: no mistake → `moveOn()` to the next ayah; a mistake the student has gone past or paused on →
  `correct()` plays the word and listens again from it, `MAX_REPLAYS` times. Self-corrections are why
  it does not interrupt at once.
- **Moving on never restarts the engine**, or words said meanwhile would be lost: the next ayah's turn
  begins in the same session at `judged.endFrame` (`after` in `begin()`). It waits for the last word's
  final sound (`ended`), because a long vowel looks like silence.
- Joined to the ayah before (within `runOn` frames), a first word may lose sounds or, if short, vanish:
  *not sure* unless other sounds took its place. After a pause it gets no such allowance.
- Resumed from a word, "back to the beginning" is only believed when words there were right (`restart`);
  otherwise the ayah's first word takes the blame for the one that is wrong again.
- `lost` counts speech that fits nowhere in the ayah, so a student who left an ayah out hears of it. A
  run-up from the ayah before (`preceding`) fits: many students recite that way.
- `begin()` runs once at a time. Two at once open two microphones, and only one is ever closed.
- The judge takes one ayah at a time. Four ayahs are not offered (`UNAVAILABLE`), because the reference
  divides them differently; `reciteJudge.test.js` checks the word counts of all 6236.
- **Everything the app plays closes its ears** (`muted` in `openMicrophone`), and the microphone is
  released on finish, close, ayah change, leaving the player, anything else playing, and when the
  system stops the sound (a watch in `openMicrophone`: the silence limits run on the audio's clock).
- It never touches the learned list and gives no score. The owner asked for a list of mistakes: it is
  `store.mistakes`, on this device only, never in the account's data. The student's voice stays in memory
  (`core/recording.js`) and must never be written to disk or sent.
- **Words that were not clear have a list of their own** (`store.checks`, "Words to check", below the mistakes
  in the same panel), under the same storage rules. They never interrupt, are never called or counted as
  mistakes, and bring up no card. `noteChecks()` takes *not sure* for `partly`, `unclear` and `missed`, and
  `last` only when the ayah was completed; never `opening`, nor `ending` (a last word so little in doubt that
  listing it would only be noise). It runs when the ayah is over, so that a word put
  right in the same attempt is not listed. A word is in one list only: the mistakes win.
- **Hear yourself plays the recording in which something wrong was heard**, not the latest: a try after the
  word was played is likelier to be right, and flagged falsely. `merged()` keeps the first of an attempt; the
  list keeps its own until Done, with the reason that goes with it (`onMistake` in `views/player.js`, `note()`
  on Android). Only a word that was missed, given or looked at (`hearsMistake`) gives way to a later one.
  For a missed word the clip holds just its neighbours, and `explain()` says so. `saidAround()` keeps the
  stretch where the word went wrong when all of it is too long. `tools/recite-engine/own-voice.mjs` plants
  mistakes and listens to what the button would play.
- Stuck for `PAUSE_SILENCE_MS`, `remind()` plays the next word (`nextToShow()`, as for a look: never one just
  said that was only not clear). It is noted as forgotten only once the
  student goes on from it, because someone who has simply stopped forgot nothing.
- **One way to end: Finish.** While reciting there is no Close: `back()` (Escape, the header's microphone;
  on Android also Back) shows the marks first, or a mistake not yet acted on would be lost. A second press
  leaves, and so does the first when nothing was recited.
- **Covered if and only if the ayah is in the learned list** and the words are not chosen to stay in sight (`reading`, decided afresh for each ayah and each
  attempt). Another is read aloud: its words are dimmed (`.to-read`, on the page's own colour so that 4.5:1
  holds over any picture) until recited, there is no tip or look at the next word, and a word given to a
  reader who paused is not noted as forgotten. Everything else, mistakes included, is the same.
- Tapping any covered word asks for the next one (`askToPeek`): there is no visible button for it (the
  owner's choice), only one that a keyboard or a screen reader reaches. How to do it is said (`.recite-tip`)
  in the first `TIP_TIMES` visits, until it has been done once. A double tap shows one word, and the results'
  buttons, which come up where Finish was, ignore the first `SETTLE_MS`.
- **Whichever way it ends, `keepMistakes()`** puts what was already heard to be wrong in the list (`close()`,
  `message()`), but not the last word heard, which may have been cut short. `noteGiven()` does the same for a
  word that was given: it runs before every `given = -1`.
- **The options** (`core/reciteOptions.js`, Android `recite/ReciteOptions.kt`; change both, with their tests) are in the
  panel, not over it, so that the ayah shows what is being chosen. While they are open (`choosing`) no sound goes to
  the engine, so the audio's clock stands still, and what was heard just before is acted on once they close. Left alone
  they change nothing. Until the student stops is the default, until no mistakes is theirs to choose (the owner's choices).
- A repeat goes on in the same engine session too. A time round has a mistake in it if a word was wrong, given or looked
  at, or if it was begun from a later word; *not sure* is none. `pass` is this time round the surah, `tries` the times
  round with a mistake. A surah on repeat skips the `UNAVAILABLE` ayahs. With a repeat on, a word wrong a third time is
  passed over (`passOver()`) instead of ending it, because it may be the app that mishears.
- The card that offers the list lies over the top of the ayah, never over the header (its microphone is the
  way out) or the results.
- `peek()` uncovers the next word at the student's request and notes it at once, in the
  same turn.
- The page follows the last *confirmed* word, not the first covered one: an unclear word can stay covered,
  and following it stopped a long ayah from scrolling. Once two later words are right it is uncovered as
  *not sure* (`.unsure`), never as correct, and never noted as a mistake.

**Engine files.** `static/js/lib/recite/` and `core/reciteEngine.js` are built by
`tools/recite-engine/build.mjs` from versions pinned in its lockfile (`npm ci --ignore-scripts && node
build.mjs`; CI runs `--check`). They are committed so the app keeps having no build step. The CSP rules
out blob workers and inline import maps, which is why the worker and the audio worklet are files.
The model is **never committed**. `server.py` keeps its own copy (`ReciteModels`, `RECITE_FILES`: the same paths,
sizes and checksums as `reciteEngine.js`), from our `recite-models-v3` release
(`.github/workflows/recite-models.yml` made it), then Tilawa's; `--recite-models` names another host
instead, in index.html's meta tag and the CSP. The engine checks its checksum again.
- **Never fetch from tilawa.dev, and never follow its latest model**: on 24 December 2026 it removed the v3 models
  the day v6 came out, and nobody could start. Browsers cannot read a GitHub release (no CORS header);
  Android can, and does (`ReciteModel.DOWNLOADS`). A new model is adopted only after `bench.mjs` favours it.
- `sw.js` keeps `la-recite-v1` (the model) across updates, and names its engine cache after `ENGINE`,
  which must equal `ENGINE_VERSION` (`tests/unit/sw.test.js`).
- Tilawa's telemetry is off (`telemetry: false`), and so are its pronunciation mode and word verifier.

**Word clips are a different feature and still work.** They serve word-by-word *playback*
(`engine.wordPlayback`, `core/wordSync.js`); their Settings download sits in a **Word audio**
section, named for playback, as it does on Android.

## The list in several tabs

Every tab holds its own copy of the profile in `localStorage`, so **a tab never writes its copy as it is**:
`persistLocal()` first takes in what is there (`takeInSaved()`), with what was changed in this tab since it last
read or wrote it (`seen`) on top, additions and removals alike. An older tab once wiped a list just by moving to
its next ayah. `catchUp()` shows another tab's changes at once (the `storage` event, or coming back on screen),
but the merge on writing is what keeps them. `v: 2` in the copy says that a tab which does this wrote it; what is
missing from a copy without it was not removed by anyone. Recite & review's two lists (`mistakes`, `checks`) are
still written whole.

## Audio saved for offline

`services/offline.js` saves it under the address the player asks for, and `sw.js` answers from there: `/audio/`
from our own server, and `AUDIO_SITES` (everyayah.com and audio.qurancdn.com) on the static site, which plays
them directly. A new audio host goes in both `core/reciters.js` and `AUDIO_SITES` (`tests/unit/sw.test.js`).

## The account's data

`state/store.js` keeps `base`, the account's data as this browser last saw it, and sends the server only
what differs from it (`PUT /api/data` `changes`: ayahs added and removed, pins set and removed, settings set).
**Never send a whole list again**: it undoes what another device did since. What comes back, from a save
or a `pull()`, becomes the new `base` with the changes not yet saved put on top. `server.py` still takes
whole fields, for older pages. One save runs at a time.

**Pins** (`core/pins.js`, on screen `views/pins.js`; Android `data/PinsStore.kt`, `ui/Pins.kt`) took the place of
bookmarks. A pin has an id of its own, so a rename and a move from two devices both hold, and two can be on one ayah.
Without a name it shows its ayah and follows it: nothing is ever stored as a name that the user did not type.
- Bookmarks stay, only as the list of the pins' ayahs, for pages and files from before: `followBookmarks` does to the
  pins what such a page did to them. **A pin made from a bookmark must get the same id everywhere** (`b255`):
  `core/pins.js`, `server.py` and `PinsStore.kt` each make them, and so does the accounts API that waits with `later/accounts`.
- The local copy of the pins has a key of its own (`la:v1:pins:…`), because an older page still open writes the profile
  without them; `pins: true` in the profile says that a page which knows them wrote it (`readProfile`).
- An ayah is pinned from the player's three dots. The pin in the title row is there only on a pinned ayah, so that
  someone new has no button to wonder about; it opens the pin's dialog, or the list when two are here. The card that
  follows a new pin offers the name, Undo, and the other pins to have here instead. The Pinned tab is there only while
  there is a pin.
- Android's pins stay on the phone. The shape is the account's already, for the day it has a sign-in.

**Play follows the list** (`engine.js followList`): the first marks bring Learned ayahs mode, the last one
gone brings Full Surah. A surah being listened to plays on, and `followOnPlay` makes the change when Play is
next pressed, unless a mode or surah was chosen meanwhile.

## Player: views, word playback and colours

- What is on screen and what plays are separate. `settings.wordView` picks the word reader or the
  whole ayah. `engine.wordPlayback` (`settings.useWordClips || settings.repeatWord`) plays one
  word at a time in either view and either mode; there is no word-by-word `PlaybackMode`.
- The footer's Repeat row is one choice of four (Ayah, Surah, Word, Off): `engine.setRepeat`
  clears `repeatWord`, `engine.setRepeatWord` sets repeat to OFF. Word clips ("Recite individual words") switches the reciter off.
- `views/sceneColours.js` owns the scene palette: it is set on `<html>` so every page and dialog
  follows the player's background, and the last scene is kept in localStorage `la.sceneColours`.
  The player only adds the `scene` / `light-scene` classes that make its bars see-through.
