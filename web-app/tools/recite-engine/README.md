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

**To update the engine:** change the versions in `package.json`, run `npm install --ignore-scripts`,
`node build.mjs` and `node bench.mjs`, set `ENGINE` in `static/sw.js` to the new `ENGINE_VERSION`, and
update `THIRD_PARTY_NOTICES.md`.
