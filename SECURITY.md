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
  requests **no storage permissions** and, since Recite & review was removed from it,
  **no microphone permission**. Anything that reads or writes user files outside the Storage
  Access Framework is a bug.
- The web app asks the browser for the microphone only when someone turns on Recite & review
  (beta) in Settings and presses its button. The audio is processed on the device. Audio leaving
  the device, or the microphone staying open after the recitation ends, is a bug.
- That feature needs `'wasm-unsafe-eval'` in the web app's Content-Security-Policy, which allows
  compiling WebAssembly from the app's own origin. `'unsafe-eval'` is not allowed. The downloaded
  model is checked against a pinned SHA-256 before it is used.
- The web player's server binds to `127.0.0.1` only. Exposing it on a network is outside its
  intended use.
- Recitation audio, word audio, text and timings are fetched from third-party services
  (everyayah.com, Quran.com, QUL). Problems with those services should be reported to them.
