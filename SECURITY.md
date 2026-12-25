# Security Policy

## Supported versions

Only the latest release of the Android app and the current `main` branch of the web player
receive fixes.

## Reporting a vulnerability

**Please do not open a public issue for security problems.**

Report them privately through GitHub's
[private vulnerability reporting](https://github.com/aq106ai/learned-ayahs/security/advisories/new)
(the **Security → Report a vulnerability** tab of this repository). Please include:

- a description of the issue and its impact;
- steps to reproduce, or a proof of concept;
- the affected app version, or the commit for the web player.

You should get an acknowledgement within a few days. Once a fix is available, we will credit you
in the release notes unless you prefer otherwise.

## Scope notes

- The Android app requests `INTERNET` and notification/foreground-service permissions. It
  requests **no storage permissions**. Anything that reads or writes user files outside the Storage
  Access Framework is a bug.
- Both apps ask for the microphone (`RECORD_AUDIO` on Android) only when someone presses the
  Recite & review button and agrees. The audio is processed on the device. Audio leaving
  the device or reaching its storage, or the microphone staying open after the recitation ends or the
  app is left, is a bug.
- On Android its engine runs in a hidden WebView that loads only files packaged in the app and the
  downloaded model, from a local origin (`appassets.androidplatform.net`, never reached over the
  network). It has no JavaScript interface: the app talks to it over one message port. That WebView loading anything
  remote, or web content reaching the app another way, is a bug.
- In the web app the feature needs `'wasm-unsafe-eval'` in the Content-Security-Policy, which allows
  compiling WebAssembly from the app's own origin. `'unsafe-eval'` is not allowed. The downloaded
  model is checked against a pinned SHA-256 before it is used, in both apps.
- The web player's server binds to `127.0.0.1` only. Exposing it on a network is outside its
  intended use.
- Recitation audio, word audio, text and timings are fetched from third-party services
  (everyayah.com, Quran.com, QUL). Problems with those services should be reported to them.
