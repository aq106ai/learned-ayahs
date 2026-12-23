# Privacy Policy — Learned Ayahs

_Effective 23 October 2026_

This policy covers the **Learned Ayahs** Android app (package `com.quran.learnedayahs`), published
on Google Play from the open-source project at
[github.com/aq106ai/learned-ayahs](https://github.com/aq106ai/learned-ayahs). Because the source
is public, everything below can be checked against the code.

## In short

Learned Ayahs has no account, no ads, no analytics and no tracking. The developer does not
receive any information about you or how you use the app.

## What stays on your phone

- **Your learned ayahs, bookmarks and settings** are stored on your phone only.
- **Downloaded recitation audio** is stored in the app's private storage.
- **Crash reports.** If the app crashes, it saves a description of the error on your phone and
  shows it to you the next time it opens. It is only sent anywhere if you choose to copy or share
  it yourself.
- **Backups.** If Android backup is turned on, your learned ayahs, bookmarks and settings are
  included in your phone's own backup to your Google account, which Google handles under its
  policies. The developer has no access to it. Downloaded audio is left out of cloud backups.
- **Export and import.** When you export your list, it is saved to a file you choose. When you
  import, the app reads only the file you pick.

## What the app connects to

The app connects to the internet only to fetch Qur'an recitation and text:

| Service | What for |
| --- | --- |
| everyayah.com | Ayah recitation audio |
| audio.qurancdn.com (Quran.com) | Word-by-word audio |
| api.qurancdn.com (Quran.com) | Ayah text, if it is missing from the app |
| raw.githubusercontent.com (this project on GitHub) | Nature photos for video backgrounds, only if you choose them |
| tilawa.dev (**web app only**) | The listening model for Recite & review, once, only if you press its button and agree to the download |

These requests contain only what is needed to download the file (which ayah or word). Like any
internet request, they reveal your IP address and the app's name to that service, which handles
it under its own privacy policy. The app sends no identifiers, account details or usage data.

## Microphone

**The Android app** does not use the microphone and does not ask for permission to.

**The web app** uses it only for Recite & review, and only after you press its microphone button:

- **Your voice stays on your device.** The recitation is processed in your browser as you speak. It
  is never sent anywhere or saved to disk. The last two minutes, and a few seconds around each mistake,
  are held in memory so that you can hear yourself, and are gone when you leave the player.
- Words you got wrong, or needed to be reminded of, are kept in a list in your browser for you to
  review: which word, what was wrong and how often. The list is not part of your account and is not
  sent anywhere. You can clear it at any time, and signing out removes your account's list.
- The microphone stays on from ayah to ayah while you recite, including while a word is played to
  you, when nothing it picks up is used. It is turned off when you stop, reach the end of your list,
  close Recite & review, change ayah yourself or leave the player, or when nothing is heard for a
  while.
- The first time, after asking you, the app downloads a listening model (about 25 MB on phones and
  68 MB on computers) from **tilawa.dev**. Like any download, this shows that site your IP address,
  your browser's name and the web address of the app. The request says nothing about what you
  recite. The model is then kept in your browser; you can remove it in Settings. Whoever runs a copy
  of the web app can choose another place for the model.
- The listening engine can report anonymous usage counts to its makers. The app switches that off.

Earlier versions of both apps included a different Recite & review, which passed the audio to your
device's own speech recognition service. That was removed, and with it Android's `RECORD_AUDIO`
permission. If you are upgrading, Android may still list a microphone permission you granted to
an older version; you can revoke it in Android settings.

## Videos you make

"Make a video" builds the video on your phone. It downloads only what it needs: the recitation,
from the services listed above, and, if you choose nature photos as the background, those photos
from this project's own GitHub repository (raw.githubusercontent.com). The finished video stays on
your phone until you save it or share it with an app you choose.

## Notifications

The app shows a notification while it plays audio, so you can control playback from the
notification and lock screen. It sends no other notifications.

## Children

The app does not knowingly collect personal information from anyone, including children.

## Changes

If this policy changes, the new version will be published at this address with a new effective
date. The full history is visible in the project's repository.

## Contact

Questions about this policy can be raised at
[github.com/aq106ai/learned-ayahs/issues](https://github.com/aq106ai/learned-ayahs/issues).
