# Recite & review: engine files and measurements

Nothing here is part of the app. It builds the files in `static/js/lib/recite/`, and measures the
feature on real recitation. Everything is pinned in `package-lock.json`.

```bash
npm ci --ignore-scripts
node build.mjs           # rebuild the committed engine files (--check only compares; CI runs that)
node bench.mjs           # the real models on recorded clips: prints the tables (--tune: thresholds)
node browser.mjs         # after bench.mjs: the whole feature in Chromium, clips as its microphone
```

`bench.mjs` and `browser.mjs` need `everyayah.com` and `tilawa.dev`. They keep what they download in
`.cache/`, which git ignores: **never commit the audio or the models**. How the clips are made, how
tuning is kept apart from scoring, and what the figures cannot show are at the top of `bench.mjs`.
Behind a proxy, Node also needs `NODE_USE_ENV_PROXY=1`.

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
| Wrong last word | 47/64 | 16/64 | 1/64 | 1/64 | 54/64 | 5/64 |

| Nothing wrong | Clips with a false "mistake" | Words "not sure" | First alignment: false | Tilawa's checker: false |
|---|---|---|---|---|
| Clean ayah | 0/66 | 4/595 | 2/66 | 0/66 |
| Stopped early, between words | 0/64 | 5/461 | 24/64 | 0/64 |
| Stopped early, inside a word | 0/64 | 6/332 | 42/64 | 0/64 |
| Phrase repeated | 0/64 | 4/574 | 1/64 | 0/64 |
| Restarted from the beginning | 1/64 | 1/574 | 1/64 | 0/64 |
| Wrong word, then corrected | 1/64 | 2/574 | 2/64 | 17/64 |
| Isti'adhah first | 1/64 | 5/574 | 2/64 | 0/64 |
| Basmalah first | 1/64 | 3/574 | 1/64 | 0/64 |
| Resumed from a word | 2/64 | 19/299 | 4/64 | 1/64 |

Left out, a phrase is repeated: Maher Al Muaiqly 89:15, Maher Al Muaiqly 11:59, Maher Al Muaiqly 38:15, Maher Al Muaiqly 12:72, Maher Al Muaiqly 2:161, Maher Al Muaiqly 18:32, Maher Al Muaiqly 56:70, Maher Al Muaiqly 21:41, Maher Al Muaiqly 40:71, Maher Al Muaiqly 2:155, Maher Al Muaiqly 3:90, Mishary Rashid Alafasy 12:72, Mishary Rashid Alafasy 3:90, Mishary Rashid Alafasy 2:40. Clean clip only, words not heard clearly enough to cut: Maher Al Muaiqly 26:124, Mohamed Siddiq Al-Minshawi (Murattal) 2:224.

By reciter (reporting ayahs): Maher Al Muaiqly caught 28/36, false 0/109; Mahmoud Khalil Al-Husary caught 47/54, false 5/162; Mohamed Siddiq Al-Minshawi (Murattal) caught 47/51, false 0/154; Mishary Rashid Alafasy caught 47/51, false 1/153.
