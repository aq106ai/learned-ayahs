# Recite & review: engine files and measurements

Nothing here is part of the app. It builds the files in `static/js/lib/recite/`, and measures the
feature on real recitation. Everything is pinned in `package-lock.json`.

```bash
npm ci --ignore-scripts
node build.mjs           # rebuild the committed engine files (--check only compares; CI runs that)
node bench.mjs           # the real models on recorded clips: prints the tables (--tune: thresholds)
node bench.mjs --live    # the same clips piece by piece: when the app plays a word or goes on
node bench.mjs --runs    # ayah after ayah without a break: does it keep up, does it stop wrongly?
node bench.mjs --export DIR  # the clips as sound, for the Android bench (see below)
node browser.mjs         # after bench.mjs: the whole feature in Chromium, clips as its microphone
```

`bench.mjs` and `browser.mjs` need `everyayah.com` and `github.com` (Tilawa's releases). They keep what they download in
`.cache/`, which git ignores: **never commit the audio or the models**. How the clips are made, how
tuning is kept apart from scoring, and what the figures cannot show are at the top of `bench.mjs`.
Behind a proxy, Node also needs `NODE_USE_ENV_PROXY=1`.

The Android app runs the same engine and judge; `android-app-quran-player/tools/recite-bench/` plays these
clips through it on a device.

**To update the engine:** change the versions in `package.json`, run `npm install --ignore-scripts`,
`node build.mjs` and `node bench.mjs`, set `ENGINE` in `static/sw.js` to the new `ENGINE_VERSION`, and
update `THIRD_PARTY_NOTICES.md`.

## Results (December 2026, Tilawa 2.5.1)

Four professional reciters, 36 ayahs, half for tuning and half reported here. **Expect worse in use:**
no learner, child, phone or ordinary microphone is in these figures, and Tilawa's training data
includes everyayah.com recordings. The reported half was looked at more than once while the judge was
being changed; the changes themselves were made from the tuning half and the unit tests.

"First alignment" is `check()`, before stopping early and "not sure" were handled. It catches a few
more wrong last words than `judge()`, and calls most early stops a mistake.

On the tuning half, moving any one threshold a step gained at most 3%. `doubt` below 0.3 and `repeat`
above 0.35 were clearly worse.

**The `lite` tables are of the judge as it is now. The `full` ones were measured before its last change**
(`stub`, `lead`, `soft` 0.75 and `lastDoubt` 0.1), and have not been run again.

### `full` model

| Planted mistake | Exact word caught | Not caught, but not shown as correct | Shown as correct | Another word wrongly flagged | First alignment: caught | Tilawa's checker: caught |
|---|---|---|---|---|---|---|
| Swapped word | 52/64 | 9/64 | 3/64 | 0/64 | 53/64 | 53/64 |
| Missing word | 62/64 | 1/64 | 1/64 | 1/64 | 64/64 | 53/64 |
| Wrong last word | 47/64 | 15/64 | 2/64 | 0/64 | 49/64 | 6/64 |

| Nothing wrong | Clips with a false "mistake" | Words "not sure" | First alignment: false | Tilawa's checker: false |
|---|---|---|---|---|
| Clean ayah | 0/65 | 1/582 | 1/65 | 0/65 |
| Stopped early, between words | 0/64 | 5/466 | 22/64 | 0/64 |
| Stopped early, inside a word | 1/64 | 2/339 | 47/64 | 0/64 |
| Phrase repeated | 0/64 | 0/575 | 1/64 | 0/64 |
| Restarted from the beginning | 0/64 | 0/575 | 0/64 | 0/64 |
| Wrong word, then corrected | 0/64 | 2/575 | 1/64 | 22/64 |
| Isti'adhah first | 1/64 | 0/575 | 1/64 | 0/64 |
| Basmalah first | 1/64 | 0/575 | 1/64 | 1/64 |
| Resumed from a word | 3/64 | 13/292 | 5/64 | 0/64 |

Left out, a phrase is repeated: Maher Al Muaiqly 89:15, Maher Al Muaiqly 11:59, Maher Al Muaiqly 38:15, Maher Al Muaiqly 12:72, Maher Al Muaiqly 2:161, Maher Al Muaiqly 18:32, Maher Al Muaiqly 56:70, Maher Al Muaiqly 21:41, Maher Al Muaiqly 40:71, Maher Al Muaiqly 2:155, Maher Al Muaiqly 3:90, Mohamed Siddiq Al-Minshawi (Murattal) 2:40, Mishary Rashid Alafasy 12:72, Mishary Rashid Alafasy 3:90, Mishary Rashid Alafasy 2:40. Clean clip only, words not heard clearly enough to cut: Maher Al Muaiqly 26:124.

By reciter (reporting ayahs): Maher Al Muaiqly caught 28/36, false 0/109; Mahmoud Khalil Al-Husary caught 45/54, false 3/162; Mohamed Siddiq Al-Minshawi (Murattal) caught 44/51, false 3/153; Mishary Rashid Alafasy caught 44/51, false 0/153.

### `lite` model

| Planted mistake | Exact word caught | Not caught, but not shown as correct | Shown as correct | Another word wrongly flagged | First alignment: caught | Tilawa's checker: caught |
|---|---|---|---|---|---|---|
| Swapped word | 60/64 | 4/64 | 0/64 | 1/64 | 59/64 | 47/64 |
| Missing word | 62/64 | 1/64 | 1/64 | 2/64 | 63/64 | 58/64 |
| Wrong last word | 47/64 | 17/64 | 0/64 | 2/64 | 54/64 | 4/64 |

| Nothing wrong | Clips with a false "mistake" | Words "not sure" | First alignment: false | Tilawa's checker: false |
|---|---|---|---|---|
| Clean ayah | 0/66 | 5/595 | 2/66 | 0/66 |
| Stopped early, between words | 0/64 | 8/458 | 24/64 | 0/64 |
| Stopped early, inside a word | 0/64 | 14/332 | 42/64 | 0/64 |
| Phrase repeated | 0/64 | 4/574 | 1/64 | 0/64 |
| Restarted from the beginning | 1/64 | 1/574 | 1/64 | 0/64 |
| Wrong word, then corrected | 1/64 | 2/574 | 2/64 | 16/64 |
| Isti'adhah first | 1/64 | 6/574 | 2/64 | 0/64 |
| Basmalah first | 1/64 | 3/574 | 1/64 | 0/64 |
| Resumed from a word | 2/64 | 19/299 | 4/64 | 1/64 |

Left out, a phrase is repeated: Maher Al Muaiqly 89:15, Maher Al Muaiqly 11:59, Maher Al Muaiqly 38:15, Maher Al Muaiqly 12:72, Maher Al Muaiqly 2:161, Maher Al Muaiqly 18:32, Maher Al Muaiqly 56:70, Maher Al Muaiqly 21:41, Maher Al Muaiqly 40:71, Maher Al Muaiqly 2:155, Maher Al Muaiqly 3:90, Mishary Rashid Alafasy 12:72, Mishary Rashid Alafasy 3:90, Mishary Rashid Alafasy 2:40. Clean clip only, words not heard clearly enough to cut: Maher Al Muaiqly 26:124, Mohamed Siddiq Al-Minshawi (Murattal) 2:224.

By reciter (reporting ayahs): Maher Al Muaiqly caught 29/36, false 0/109; Mahmoud Khalil Al-Husary caught 47/54, false 5/162; Mohamed Siddiq Al-Minshawi (Murattal) caught 47/51, false 0/154; Mishary Rashid Alafasy caught 46/51, false 1/153.

### As it happens (`--live`, reporting ayahs)

What the app does first with each clip. A missed or doubted mistake goes on to the next ayah; a doubt is
said on screen. "Kept waiting" is right for a student who stopped.

`full` model:

| Clip | Played the planted word | Played another word | Went on to the next ayah | Kept waiting |
|---|---|---|---|---|
| Clean ayah |  | 0/65 | 65/65 | 0/65 |
| Swapped word | 52/64 | 0/64 | 12/64 | 0/64 |
| Missing word | 61/64 | 1/64 | 2/64 | 0/64 |
| Wrong last word | 47/64 | 0/64 | 14/64 | 3/64 |
| Stopped early, between words |  | 0/64 | 0/64 | 64/64 |
| Stopped early, inside a word |  | 1/64 | 3/64 | 60/64 |
| Phrase repeated |  | 0/64 | 64/64 | 0/64 |
| Restarted from the beginning |  | 0/64 | 64/64 | 0/64 |
| Wrong word, then corrected |  | 3/64 | 61/64 | 0/64 |
| Isti'adhah first |  | 1/64 | 63/64 | 0/64 |
| Basmalah first |  | 0/64 | 64/64 | 0/64 |
| Resumed from a word |  | 3/64 | 61/64 | 0/64 |

`lite` model:

| Clip | Played the planted word | Played another word | Went on to the next ayah | Kept waiting |
|---|---|---|---|---|
| Clean ayah |  | 0/66 | 66/66 | 0/66 |
| Swapped word | 57/64 | 3/64 | 4/64 | 0/64 |
| Missing word | 60/64 | 2/64 | 2/64 | 0/64 |
| Wrong last word | 47/64 | 2/64 | 8/64 | 7/64 |
| Stopped early, between words |  | 0/64 | 0/64 | 64/64 |
| Stopped early, inside a word |  | 0/64 | 3/64 | 61/64 |
| Phrase repeated |  | 0/64 | 64/64 | 0/64 |
| Restarted from the beginning |  | 1/64 | 63/64 | 0/64 |
| Wrong word, then corrected |  | 4/64 | 60/64 | 0/64 |
| Isti'adhah first |  | 1/64 | 63/64 | 0/64 |
| Basmalah first |  | 1/64 | 63/64 | 0/64 |
| Resumed from a word |  | 2/64 | 62/64 | 0/64 |

### Ayah after ayah (`--runs`, four reciters)

The recordings joined with their own silence removed. These passages were not used to set the rules: an
earlier set (20, 75, 82, 88) showed that a joined first word loses sounds, or vanishes if it is short,
and is not reported.

| Model | Passage | Silence between ayahs | Ayahs gone through | Words "not sure" | On to the next, after the ayah ended (median, latest) | Stopped at |
|---|---|---|---|---|---|---|
| full | 74:1-25 | 0.1 s | 100/100 | 4 | 0.3 s, 1.1 s | - |
| full | 83:1-20 | 0.1 s | 74/80 | 3 | 0.3 s, 1.0 s | 83:15 mistake at word 1 (AL_MINSHAWI) |
| full | 19:1-12 | 0.7 s | 48/48 | 7 | -0.2 s, 0.5 s | - |
| full | 89:1-20 | 0 s | 80/80 | 2 | 0.3 s, 0.8 s | - |
| lite | 74:1-25 | 0.1 s | 100/100 | 8 | 0.3 s, 1.0 s | - |
| lite | 83:1-20 | 0.1 s | 80/80 | 33 | 0.3 s, 1.7 s | - |
| lite | 19:1-12 | 0.7 s | 39/48 | 3 | -0.2 s, 0.2 s | 19:4 mistake at word 6 (AL_AFASY) |
| lite | 89:1-20 | 0 s | 80/80 | 30 | 0.3 s, 1.8 s | - |

### Does "Hear yourself" play the mistake? (`own-voice.mjs`)

One wrong word is planted in each ayah, the app's own steps find it, and the recording that the button would
play is listened to afresh. Three runs: `lite` with MAHER_AL_MUAIQLY (26 ayahs) and AL_HUSARY (34), `full`
with AL_MINSHAWI (36).

| Planted | Caught | The wrong word is heard in the recording |
|---|---|---|
| Another word, and the ayah goes on | 91/96 | 88/91 |
| Another word said twice, and the ayah goes on | 91/96 | 89/91 |
| Another word in place of the last | 75/93 | 72/75 |
| The word left out | 90/96 | nothing wrong to hear: only right words in 89/90 |

After the word was played and recited rightly, 1 of 93 was called wrong again, and once another word was.

```bash
node own-voice.mjs --tier lite --reciter MAHER_AL_MUAIQLY --ayahs 36 --cache SOME_TEMP_FOLDER
```

### Ordinary people

Public recordings of ordinary reciters, each played as it happens, half of the reciters for tuning and the
other half reported. They are not in this repository, and v3 was trained on two of their three sources, so
**expect worse in use**. Left out: 15 recordings that start partway or hold another ayah.

| `lite`, reported half | Before the last change | Now |
|---|---|---|
| Correct ayah wrongly interrupted | 1/302 | 1/302 |
| Correct, stopped early, wrongly interrupted | 2/226 | 2/226 |
| Planted mistake: the exact word played | 446/678 | 447/678 |
| Planted mistake: another word played | 14/678 | 14/678 |
| Planted mistake: shown as correct | 79/678 | 46/678 |
| Words "not sure" in the 302 correct ayahs | 6 | 22 |

`full`: 2/302 interrupted before and now; of 223 planted mistakes 151 caught both times, and shown as correct
31, now 23.
