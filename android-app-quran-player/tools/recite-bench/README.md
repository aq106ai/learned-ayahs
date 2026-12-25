# Recite & review on a device

Plays recorded recitation through the app's real engine (the hidden WebView and the model) and compares
its marks, clip by clip, with the web benchmark's `lite` marks: clean, swapped, missing and wrong last
word, stopped early, repeat, restart, self-correction, isti'adhah, basmalah, resumed from a word, and
twenty ayahs in a row at the pace of speech. It also measures loading, speed and how far the marks run
behind the voice. It does not use the microphone.

```bash
(cd ../web-app/tools/recite-engine && npm ci --ignore-scripts)   # once
./gradlew assemblePreview -PreciteBench                           # a test build with the bench in it
adb -s SERIAL install -r app/build/outputs/apk/preview/*-preview.apk
node tools/recite-bench/bench.mjs --serial SERIAL                 # --reciters A,B  --ayahs 4  --adb PATH
```

Keep the screen on and the app in front. The first run downloads the reciters' audio from everyayah.com
and the model from Tilawa's GitHub release to the computer, into `web-app/tools/recite-engine/.cache/`, which git
ignores: **never commit either**. What is copied to the device is removed at the end.

The bench is an exported activity, so it is only in builds made with `-PreciteBench`. Never give such
a build to anyone; install a plain `assemblePreview` over it afterwards.

## Results (December 2026)

On an Android 12 phone with 4 GB of memory, WebView 159, R8 build, the reporting ayahs of one reciter
(Maher Al Muaiqly). **Expect worse in use**: these are a professional's recordings, not a voice through a
microphone.

| Clip | Same marks as the web | Planted mistake caught | False mistakes |
|---|---|---|---|
| Clean ayah | 13/13 | | 0/13 |
| Swapped word | 12/12 | 10/12 | 1/12 |
| Missing word | 12/12 | 11/12 | 0/12 |
| Wrong last word | 12/12 | 7/12 | 0/12 |
| Stopped early, between words | 12/12 | | 0/12 |
| Stopped early, inside a word | 12/12 | | 0/12 |
| Phrase repeated | 12/12 | | 0/12 |
| Restarted from the beginning | 12/12 | | 0/12 |
| Wrong word, then corrected | 12/12 | | 0/12 |
| Isti'adhah first | 12/12 | | 0/12 |
| Basmalah first | 12/12 | | 0/12 |
| Resumed from a word | 12/12 | | 0/12 |

- Engine ready in 7.9 s. 1.39 times real time over 23 minutes of sound.
- 83:1-20 at the pace of speech: went on after every ayah and never stopped wrongly; behind the voice by
  143 ms (median), 276 ms (95%), 328 ms (most).
