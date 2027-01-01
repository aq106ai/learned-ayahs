# Changelog

Notable changes to the Learned Ayahs Android app and web app. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and the Android app uses
`versionName` from `android-app-quran-player/app/build.gradle.kts`.

## [Unreleased]

### Added (web)
- The web app moves to its own address, **learnedayahs.com**. At the old GitHub address a card offers **Take my list with me**, which opens the new one with your learned ayahs and pins; it shows what came and asks before adding it. The list travels inside the link and is sent to no server. The old address stays up. Settings, Mistakes to review and Words to check do not come along.
- **Links to a surah or an ayah**: learnedayahs.com/12 opens Surah Yusuf, and learnedayahs.com/67/12 opens ayah 12 of Al-Mulk, in Full Surah Mode and ready to play. Someone new goes straight there, without the welcome. The saved mode and the ayah you were at do not change.
- **About**, a page in the side panel, and on phones in Settings: what the app is for, why to revise, the sources and disclaimer, and the privacy policy. These are no longer at the end of Settings, and neither is **See the welcome guide again**.

### Added (Android)
- **Remove saved recitations**, in Settings under Offline, with how much space they take. It removes the saved ayahs of every reciter after asking; your learned list and the word clips stay.

### Fixed (Android)
- With a pause set before each repeat, choosing another ayah during that pause stopped the sound. It now plays on with the ayah you chose.
- Changing the reciter while **Save learned ayahs for offline** was still running could keep the rest of the ayahs in the old reciter's voice under the new reciter's name. Each ayah is now always kept under its own reciter, and changing the reciter stops the save and says so. **If you have done this before and hear the wrong voice, use Remove saved recitations and save again.**
- In Full Surah Mode on an ayah that is not marked, changing the reciter or opening the app again went to the first marked ayah, or to an empty player with nothing marked. The surah and the ayah now stay.
- An ayah unmarked since, or a pin outside your learned list, made the app open at the first learned ayah the next time. It now opens where you were in your list, and so does going back to **Revise Learned Ayahs** from such a pin.
- Opening the app while a recitation went on without it leaves that to play.
- **Repeat: Word** on one of the few ayahs without word timings stayed silent with an error. It now plays Quran.com's recording of the word, as the web app does.
- When **Save learned ayahs for offline** ended with a whole surah open, the next tap could play another ayah than the one shown.

### Fixed (web)
- With the app open in two tabs, the one opened earlier could write its old list over the ayahs, bookmarks and settings changed in the other. Tabs now take in each other's changes, unmarking included, and show them at once.
- On a copy of the app that runs its own server, when a sign-in ended by itself, ayahs marked since the last save were lost, and pressing **Sign out** after that could clear the list kept in the browser. Both are kept now: what was not saved yet goes to the account at the next sign-in.
- With Repeat: Surah on, going back to **Revise Learned Ayahs** from a surah with nothing learned, or unmarking the last learned ayah of the surah, emptied the player.
- A pin, a surah or a mistake to review outside your learned list no longer takes the place of where you were in it.
- On a copy of the app that runs its own server, signing in now goes to the ayah your account was at; it used to be replaced by the nearest one to this browser's.
- Audio saved for offline now plays offline on learnedayahs.com. It was saved, but only copies of the app that run their own server played it.

### Fixed (privacy policy)
- It now names api.quran.com, from which the Android app downloads the translations, word meanings and tafsir you choose.

### Changed (Android)
- A new install now starts in the **Light** theme. If you already use the app you keep the theme you have, and Dark is still in the Theme sheet.
- **The first Play starts at once.** It used to save up to three audio files first, and on a slow connection it seemed to do nothing. The sound is now streamed straight away, the Play button shows a ring while it loads, and the files are saved for offline use after that.

### Added (both apps)
- **Options in Recite & review**, in a button beside Finish. They are remembered, and if you leave them alone nothing changes.
  - **Words**: hidden, as before, or **dimmed**, so that they stay in sight until you recite them, with the translation you have chosen.
  - **Repeat** the ayah or its surah, until you stop, or until there are no mistakes. A word you looked at or were given counts as one; a word that was not clear does not. After three tries you can go on instead.
  - With a repeat on, a word that stays wrong after it was played twice no longer ends the reciting: it is kept under Mistakes to review, and you go on from the next word.
- **Pins, in place of bookmarks.** **Pin this ayah**, among the options of the ayah or in the player's three dots, pins the ayah you are on, and a pin then shows beside its name; tap it to change it. Give the pin a name, or leave it and it shows its ayah. When you get further, pin the new ayah and choose the pin that should come along: it moves there. You can have as many as you like, two on one ayah too.
  - The **Pinned** tab of the surah list has them all, and is there only when you have pinned something. The pencil beside a pin changes its name, moves it to any ayah or removes it, and a removed pin can be put back with **Undo**.
  - **Your bookmarks are pins now.** None is lost, and files exported before still bring theirs.
  - With an account on a copy of the web app that has its own server, pins, their names and their moves follow you between browsers. On Android they stay on the phone; **Export** and **Import** now carry them between the two.

### Changed (both apps)
- **A new, shorter welcome: three full-screen steps instead of six pages.** The first shows what the app does, listening and reciting from memory. The second asks **What do you know by heart?**, with big buttons for Al-Fatihah, the last 10 surahs, Juz 30 and the whole Qur'an; **Something else** has every other way of marking. The third begins your revision, with **Listen** or **Recite**. Every step after the first has **Back**, and a tap outside no longer closes it. If you have already seen the old welcome, this one does not appear by itself; it is in Settings on Android and under About on the web.
- **Skip** in the welcome opens the player on Al-Fatihah with nothing playing, or on what you had marked by then.
- **Short tips the first time**, after Skip or when you come by a link to an ayah: that you can recite with the microphone button, and where to mark what you have learned so that you can revise only that. Each points at its button and leaves by itself after a few seconds, or at one tap. Another, once for everyone, says that a swipe moves between ayahs, where the ayah leaves room for it.
- **A tap on the ayah shows its options**: the next ayah, **Play & Repeat**, tafsir, word by word, share and pin. It used to move on at once, which surprised people. In word by word they are about the word: the next one, and **Play & Repeat** plays the word you tapped again and again. Choose **Next ayah on every tap** and it does that from then on. **When you tap the ayah**, in Settings, has all three: show the options, go to the next ayah, or do nothing.
- **A shorter three-dot menu.** What is about the ayah is in the options above, and the three dots keep what is about the player. **Ayah options** there opens them too. If a tap does something else, everything is in the three dots as before.
- **Fit to screen / Auto scroll** is no longer in the menu, since it did nothing for most ayahs. It is a small button under the ayah, only when the ayah is too long for the screen.
- **The translation and word meanings follow the app's language.** Choose Urdu or Indonesian for the app, in the welcome or in Settings, and they change with it; they download the first time. In Arabic there is none to show, so both are hidden, and they come back with another language. Someone new gets them in the language of their phone or browser. If you already use the app, nothing changes until you choose a language, and you can still choose any other translation in Settings.
- **The three-dot menu from the ayah itself**: right-click it on a computer, or press and hold it on a phone.
- **Word clips** is now **Recite individual words**, below the reciter, which it turns off while it is on.
- With nothing marked yet, the surah list leads with one button, **Choose what you know**. Once something is marked, it has **Start revising**.
- With nothing marked yet, **Recite & review** says once, in a small card above the ayah, how to have the words hidden. **Revise Learned Ayahs** now answers with such a card when there is nothing to revise, and the surah goes on; it used to empty the player.
- The welcome no longer asks for the theme, background, translation or reciter. They are in Settings and the player as before, and the hadith about keeping what you have learned, **Why revise**, is in Settings on Android and on the new **About** page of the web app.
- The closing card of a shared video links to learnedayahs.com.
- **One surah list in the player, in place of the surahs panel and the playlist**, which looked nearly the same. One button, beside the three dots, opens a list on that side with the tabs **Learned** and **All surahs**, and **Pinned** once there is a pin. The microphone has moved to the other end of the header. What you choose in Learned revises your ayahs, and what you choose in All surahs recites the full surah.
  - The arrow beside a surah shows its ayah numbers. A long surah such as Al-Baqarah shows fifty at a time and opens at the ayah you are on.
  - The search takes an ayah too, as **2:255** or **Baqarah 255**, and surah names typed in Arabic.
  - Choosing an ayah no longer starts the sound on the web, as on Android: what was playing plays on from there, and what was silent stays silent until **Play**.
  - The star beside every ayah of the playlist is gone: an ayah is pinned from the player, and on the web also from its surah's page.
- On the web the page where you mark what you know is called **Mark** in the menu; it was **Manage**. The list opens on the other side of the page, clear of the menu.

### Changed (web)
- Someone opening the web app for the first time now starts in the **Light** theme. Anyone who used it before at the same address keeps the theme they had. **Take my list with me** does not carry settings, so someone on Dark who moves from the old GitHub address starts the new one in Light. Dark and Match system are still in the Theme sheet.

## [1.6.1] - 2026-12-26

### Added (Android)
- **Recite & review**, as in the web app and with the same engine and rules. A microphone button in the player's header covers the ayah on screen while you recite it from memory, and uncovers each word as it is heard. An ayah with no mistake leads straight to the next, a wrong word is played to you before it listens again from there, and if you are stuck for seven seconds it plays the next word. When you stop, every word is marked **correct**, **mistake**, **not reached** or **not sure**. Words you got wrong or forgot are kept under **Mistakes to review**. It runs on the phone: the voice is never sent or saved, and the first use downloads a 25 MB model after asking. It is a practice aid that misses some mistakes and does not judge tajweed. The app asks for the microphone only when you use this. Settings can hide the button.

### Added (both apps)
- A new mushaf style, **Madinah King Fahd**, now the default: the font of the King Fahd Glorious Qur'an Printing Complex, in which the Madinah mushaf is printed. Its letters are as large as before. **Scheherazade New**, the default until now, and **Classical Amiri** can be chosen in the welcome or in Settings. On the web, whoever already has saved settings keeps the font they have. It is used wherever the app shows the Qur'an, shared images and videos included. Copying, sharing as text and screen readers keep the text as it was.
- Recite & review: **Words to check**. Words the app was not sure it heard are now listed on their own, below Mistakes to review, with the word, your own voice and a button to recite from there. They are not counted as mistakes, nothing interrupts you for them, and you clear them when you have looked.
- **For huffaz**: the welcome can mark the whole Qur'an in one tap, with Undo, or juz by juz. The same two are under **Mark many ayahs at once**, which asks first if you already have ayahs marked, and before clearing everything. Nothing is ever marked unless you ask.
- The welcome has a page that shows how Recite & review works, with a short silent demonstration. Settings can open the welcome again.
- The app in **Indonesian** (Bahasa Indonesia).
- Once you mark your first ayahs, Play recites your learned ayahs instead of a whole surah. If you later choose Full surah, it stays.
- When a Recite & review session ends with mistakes to review, a small card offers to open the list.
- Recite & review: tap the covered words to see the next one when you have forgotten it. The word is kept under Mistakes to review.
- Recite & review: one way to end, **Finish**, which shows your marks. Back does the same while you recite, and leaves when pressed again, so the marks and the last mistake are not lost. The results have larger buttons.

### Added (web)
- **Get the Android app**: a page with the three steps for joining the app's early test on Google Play, in the side panel, and on phones in Settings. On an Android phone or tablet a small card at the top of the page offers it. It waits until the welcome is over, gives way to playing and to Recite & review, and once closed stays away for 30 days.

### Changed (both apps)
- A surah's page shows its ayahs at once, without waiting for word meanings in another language to download.
- Android: tapping Back twice quickly no longer leaves an empty screen.
- **Revise** on a surah's page plays the ayahs you have learned in it, in Learned ayahs mode. It used to switch to Full surah every time. A surah with nothing learned is still recited in full, and your mode stays as it was.
- **Full Surah Mode** stays in the player's menu after you have learned a whole surah, since it is also the way to the other surahs. It is left out only when the whole Qur'an is learned.
- **The welcome ends with marking what you know, and goes straight to the player.** Its last page now has every way of marking: **I'm a hafiz** marks the whole Qur'an, with Undo; **Mark surahs and ayahs myself** opens the surah list; and you can mark by juz, type the ayahs you know or import a file. The 30 juz open when you tap **Mark by juz**, here and under **Mark many ayahs at once**, so that the other ways stay in sight on a small phone. Once something is marked you can start revising at once, without passing through the surah list. If nothing is marked, the surah list opens as before.
- **Sources and disclaimer** now credits Tilawa, whose engine and model listen in Recite & review, and ONNX Runtime, which runs the model. In the web app the whole list is now translated.
- Recite & review in Full surah: an ayah that is not in your learned list is no longer covered. Its words are shown slightly dimmed for you to read aloud, brighten as you recite them, and are checked for mistakes like any other. Learned ayahs are covered as before.
- **Manage learned ayahs** is simpler: how much you have marked, one button for **Mark many ayahs at once**, and your surahs. The whole Qur'an, juz by juz, typing the ayahs you know and importing a file are together on that new page, and the welcome uses the same design. **Export is now in Settings**, and is offered before you unmark everything.
- Recite & review: a word that was not clear is now shown, underlined with dashes, once you have recited on past it. It is still not counted as a mistake.
- Arabic: marking an ayah is now called "تحديد", since the earlier word could be read as "teaching".
- Recite & review: when only a few sounds of your first word were caught as listening began, it is marked "not sure", not a mistake. The last word you say must be heard more clearly to be shown as correct.
- Listening opens with A'udhu billah and Bismillah once, before the first ayah you play after opening the app, whichever ayah it is. After that only Bismillah is said, before each new surah.

### Fixed (both apps)
- The Qur'an text: three slips that came with Quran.com's text are corrected to the King Fahd Complex's Madinah mushaf, with which Tanzil's text agrees. 11:13 ٱفْتَرَىٰهُ and 80:25 أَنَّا were spelled without their proper alif and hamza, and 5:52 دَآئِرَةٌ had a space inside it.
- **Start revising** at the end of the welcome guide always opens your learned ayahs, also when the guide was opened again from Settings.
- Recite & review: when you pause, the word played is the next one, not one you had just said that was not quite clear.
- Recite & review: **Hear yourself** now plays the recitation in which the word went wrong. When the word was marked wrong more than once, or the ayah was recited again, it used to play the latest one, which could sound right. For a word that was not heard at all, it says that the recording holds the words around it.
- Recite & review: a long ayah stopped scrolling with your recitation after a word that was not clear.
- Recite & review: mistakes already heard are kept under Mistakes to review however it ends, also when you pick another ayah, leave the player or something goes wrong. A word you had to be given at the very end of an ayah is kept too.
- The card that offers your mistakes no longer covers the microphone button, and a press just as it comes up does nothing.
- After you unmark everything, Play falls back to the whole surah instead of doing nothing.
- **Type the ayahs you know** reads what an Arabic or Urdu keyboard writes: its digits, commas and dashes, and surah names in Arabic script.
- In the Light theme the covered words can be seen, with a line round each.
- Messages and labels that were still in English in the Urdu, Arabic and Indonesian apps, and "1 ayahs".

- Recite & review could not be started for the first time: Tilawa removed the listening model from its site when a newer one came out. The same checked model is now kept in a release of this repository, with Tilawa's own release as the second choice. Android fetches it from there, and `server.py` and `--export-static` keep a copy (`--recite-model-files`, `--recite-models`).

### Fixed (Android)
- When one surah ran on into the next, a sliver of its first word could be heard before its opening.
- In Full Surah Mode, Next on a surah's last ayah started the next surah without its Bismillah.
- After changing reciter, the ayah on screen could be cut short by the last reciter's timings.
- A pause during A'udhu billah or Bismillah now sticks when the clip cannot be loaded, and the notification then offers Play.
- After an ayah whose recording runs on past its words, a slow phone could wait seconds before the next ayah.
- Playing a single ayah you have not marked, such as a bookmark, no longer changes Learned ayahs to Full Surah Mode for good.
- Marking an ayah while paused keeps your place in the one you were hearing. Importing a list no longer stops a surah that is playing.
- The welcome said that Word by word is in the player's header. It is in the three-dot menu.
- Word meanings that begin with a bracket were shown in the wrong order: "Allah (is)" for "(is) Allah".
- Recite & review: with little room, as on a phone held sideways, the word to look at could be partly out of sight.

### Added (web)
- **Recite & review.** A microphone button in the player's header covers the ayah on screen while you recite it from memory, and uncovers each word as it is heard. It keeps listening as you go: an ayah with no mistake leads straight to the next, even if you do not pause, and a wrong word is played to you before it listens again from there. If you are stuck for seven seconds, it plays the next word. When you stop, or a word stays wrong, every word is marked **correct**, **mistake**, **not reached** or **not sure**, with what was wrong in plain words and the word's own audio. Words you got wrong or forgot are kept in **Mistakes to review**, on this device, where you can hear the word, hear yourself (until you leave the player) and recite the ayah again. Settings can hide the button. It replaces the version withdrawn in 1.5.1 and works differently: a small model trained on Qur'an recitation ([Tilawa](https://github.com/yazinsai/tilawa)) runs on your device, so your voice never leaves it. The first use asks before downloading the model, once. It is a practice aid: it misses some mistakes and does not judge tajweed, it gives no scores and it never changes your learned list.
- `server.py --recite-models URL` (`LA_RECITE_MODELS`) fetches that model from a copy of your own.

### Fixed (web)
- Two devices signed in to one account no longer undo each other's changes: ayahs marked and unmarked on both, bookmarks and settings are put together, also after one was offline.
- Once a new user has marked their first ayahs, Play recites them after the surah that was playing is paused.
- Settings and the tab bar no longer make the page wider than a phone with long labels or large text.

## [1.5.1] - 2026-11-23

### Added (both apps)
- **Revise by Section**, from the player's surahs panel while revising learned ayahs: a full screen of every unbroken run of ayahs you have marked, surah by surah, numbered 1, 2, 3… within each surah and named by its ayah numbers alone — "Ayahs 255–257" — so you can recite each one from memory. It opens at the surah you are revising. Where the numbers are not prompt enough, a section peeks at its first word; Go to sends the player to that section's first ayah. The counts are the sections, not the ayahs: Al-Baqarah marked in eighteen separate places reads "18 sections", and a surah learned in full is one section. It is offered only when there is more than one section to pick between, and changes nothing else — the reader, the queue, Next and the repeat choices all work exactly as before.

### Changed (both apps)
- The player's surahs panel says how much of each surah you have marked — "9 of 286 learned" — instead of the bare count.
- **Long ayahs** (auto scroll, or shrink to fit the screen) moved out of Settings into the player's three-dot menu, beside the other switches for what is on screen. It is offered while the whole ayah is shown; the word reader pages a word at a time and never overflows.
- **Word meanings and the whole-ayah translation are switched on in the player's three-dot menu only.** Settings used to carry the same switches a second time (on the web, the "Show" choice), which left two places setting one thing. The welcome still asks, since there is no player open yet. Settings keeps the choices that are about *which* translation, word meanings and tafsir to use.
- **The playlist lists every surah in Full Surah Mode**, searchable, so the surah being recited can be changed without leaving it; a surah opens to all of its ayahs, learned or not, and tapping one streams that surah from there. Outside that mode the playlist still lists the surahs the queue covers. On Android "Go to surah" accepts any of the 114 in that mode instead of refusing a surah with nothing marked in it.
- Web: the playlist marks the ayah playing and its surah, and keeps up with playback while it is open — it opens at the ayah being recited and follows it into the next surah, unless you have scrolled off to read somewhere else. The Android playlist already did this.
- Videos made **one word at a time** now show A'udhu and Bismillah word by word too. The Bismillah is recited by the chosen reciter (their Al-Fatihah 1:1, with its word timings). A'udhu's words are timed from the recording itself, so they can be a little early or late.
- A'udhu and Bismillah in videos no longer carry the "Isti'adhah" / "Basmalah" label above the card.

### Fixed (Android)
- **Previous word and Next word really step words** while the whole ayah is on screen and words play one at a time. They used to move a whole ayah: only the word-by-word reader claimed the step, so in the other view the two inner buttons did the same as the outer pair.
- **The arrow that collapses the player's controls no longer scrolls out of reach** when the panel is open with the repeat row, the pause chips and the reciter in it. The expanded part scrolls on its own; the title row and the transport buttons stay put.
- The playlist closes with a cross, like the surahs panel, instead of a Back button.

### Removed (web)
- **Recite & review has been withdrawn from the web app too**, as it was from Android, and with it the developer lab that was rebuilding it: the Recite tab, the Recite button in the player, the beta switch and its two options, the `#/lab` page and all the speech recognition behind them. The browser's Arabic recognition does not reliably return short isolated words of Qur'anic recitation, which is the same wall the Android coach hit. The word-clip download stayed — word clips serve word-by-word *playback* — and now sits in a "Word audio" section, named for that.

### Fixed (web)
- Settings no longer prints a stray "null" above the word-meaning language, and neither do the Theme sheet (with no nature photos downloaded) nor a tafsir that covers a single ayah. A conditional row that was left out was being written as the text "null".

### Removed (Android)
- **Recite & review has been withdrawn from the Android app**, and with it the microphone permission — the app no longer asks for the microphone at all. The coach listened through the phone's general-purpose Arabic speech recognition, which does not reliably return short isolated words of Qur'anic recitation: reciting Al-Ikhlas 112:1 one word at a time, Google's Arabic model answers `والله` for قُل支 هُوَ ٱللَّهُ and never returns قُل支 at all, so a word recited correctly could be marked wrong indefinitely. The settings that belonged to it are gone too (Recite word by word, Auto-play audio on mistake, Auto-advance on success, offline Arabic). The code is kept on the `archive/recite-review-word-by-word` branch, and the feature is being rebuilt in the web app first, where recognition can be observed and measured. Word clips and word-by-word *playback* are unaffected; the Settings download for them moved to a "Word audio" section.

## [1.15.0] - 2026-11-16

### Added (both apps)
- **One word at a time** in the video maker: each word fills the card as it is recited, with its meaning, its place in the ayah ("2 / 4") and the translation beneath. Ayahs without word timings for the chosen reciter, A'udhu and Bismillah keep the whole-ayah layout. It is on already when a video or image is shared from the word-by-word reader.

### Changed (both apps)
- The menu's "Revise Full Surah" is now **Full Surah Mode**.
- With no ayahs marked, the player starts in Full Surah Mode instead of an empty learned list. On Android the choice is saved, as playing any ayah already did; on the web it lasts the session, so marking ayahs brings Revise back on the next visit.

### Fixed
- Web: revising no longer opens with nothing to play when the last ayah heard is in a surah with no learned ayahs under Repeat: Surah; it starts at the first learned ayah.

## [1.14.1] - 2026-11-13

### Fixed
- Shared videos recite ayahs back to back, gapless as in the player. They used to add 0.4 s of silence between ayahs (both apps), and on Android also kept each MP3's encoder padding.

## [1.14.0] - 2026-11-13

### Changed (both apps)
- The player is called **Revise** and the surah list **Manage**. The header has one row: surahs, where you are, the playlist and a three-dot menu.
- The menu holds Revise Full Surah / Revise Learned Ayahs (left out when the surah is learned in full), Word by Word / View Full Ayah, the translation and word-meaning switches, Tafsir, Share, Theme and Settings.
- Dark or Light moved from Settings into the **Theme** sheet with the backgrounds. A scene or photo now colours the whole app, in its dark or light version.
- The reciter is chosen in the player's controls only. **Word clips** (Quran.com) sits above it and replaces it when on.
- **Repeat** is one choice of Ayah, Surah (or "Surah learned ayahs"), Word or Off. Word repeats the word being recited in either mode and either view. While words play one at a time, swipe, tap, Previous and Next step words, and two outer buttons move by ayah.
- Choosing scenes or photos in the welcome shows them behind it straight away.
- On Android, an open surah has a play button that opens Revise, in place of the video button.
- The video end card names the app as a free, open-source tool and carries two codes: the Android app and the web app.

### Fixed
- An ayah whose recitation file also holds the next ayah (EveryAyah's Maher Al Muaiqly 2:258) now ends where its words do, in playback, repeats and videos. The words used to finish at a third of the slider while the next ayah played under the same screen.
- An audio error no longer replaces the ayah with an error screen; it shows above the controls.
- Play no longer stays disabled after an ayah without word timings under Repeat: Word.
- Leaving the word view no longer turns Word clips off.
- Copying an ayah's text no longer fails with an error and leaves the share dialog open.
- Web: word timings that finished loading after the learned list changed were dropped, so the ayah had no highlight.

## [1.12.2] - 2026-11-08

### Fixed
- The player could open with the ayah text off screen, header shoved down, after switching from word-by-word to learned ayahs (including while offline). The ayah stays in the visible reader.
- A missing audio clip while offline no longer skips through every following word. Playback pauses on that ayah instead.
- The surah title in the player header is shown on its own line, so the row of buttons no longer squeezes it away.

## [Unreleased]

### Translations and tafsir choices (both apps)
- The intro gains a "Read and listen" page: translation language and edition (124 from
  Quran.com, Saheeh International bundled), word meanings, full translation or both, the
  word-meaning language (English, Urdu, Indonesian, Bengali, Persian), an optional tafsir and
  the reciter. All of it is also in Settings, saved by catalog id.
- Chosen editions and word meanings download from Quran.com when needed, are cleaned to plain
  text, checked for completeness and kept for offline use; Saheeh International and the English
  meanings stay bundled and are shown when a download fails.
- Shared text, images and videos use the chosen edition and credit it by name.
- App languages: English, Urdu and Arabic (or the phone's/browser's), in the intro and Settings,
  with the layout mirrored right to left for Urdu and Arabic and surah names in Arabic script.
- Nine more reciters, each with word timings checked against its own recording: Alafasy, Abdul
  Basit (Mujawwad), Husary (Muallim and Mujawwad), Al-Minshawi (Murattal), Ash-Shatri, Saad Al-Ghamdi,
  Yasser Ad-Dussary, Khalifa Al-Tunaiji.
- Mushaf style: Uthmani in Scheherazade New or Amiri Quran (both open-licensed and bundled), in
  the intro and Settings; the reader, shared images and videos follow it.
- Tafsir: a Tafsir button in the player opens the chosen commentary on the current ayah, with its
  source and the ayahs it covers, kept for offline use once read. Provider markup is never shown;
  the text is rebuilt as plain headings, paragraphs and emphasis.
- A flaky browser test (scene colours after leaving the player) now waits for the route change.

Android 1.12.1 (versionCode 46), including the previous unreleased 1.12.0 changes.

### Sharing and review fixes
- Independent Bismillah and A'udhu options, plus an optional closing video card with a Play Store QR code.
- Share media without an automatic caption; share or copy Arabic, English, or both separately.
  Text ranges can be shared without creating a video first.
- Web word gestures suppress playback-follow while dragging, recover on cancellation and lost
  capture, and do not mistake a returning or disabled swipe for a tap.
- Clear scene colors when leaving the web player; close web-server database connections when
  request threads finish. Browser tests support Python on Windows.
- Content expansion and remaining device release checks are tracked in [docs/TODO.md](docs/TODO.md).

### Added
- **Choose the theme and the player's background while setting up** (Android and web app): the
  welcome now has a "Make it yours" page, applied as you pick, and changeable any time after.
- **Web app: the sidebar folds down to its icons** (the button at its foot; remembered in that
  browser), and over a player background the scene fills the whole window, with the sidebar and
  the phone tab bar translucent over it.
- **Android: backgrounds in the player.** The background button (in the playback panel) puts
  the video maker's scenes behind the ayah while it plays: matched to what each ayah is about,
  drawn or as nature photos, or one chosen for every ayah. It's off unless chosen; the scene
  moves only while the recitation plays, and the text stays light on it whatever the theme.
- **Android: the whole ayah's translation in the player** (Saheeh International), under the
  Arabic. Turned on with a background, or on its own in Settings → Reading.
- **Web app: make videos.** The video maker runs in the browser (Make a video, or Share → Video
  in the player): the same shapes, reciters, word meanings, translation, drawn scenes and nature
  photos as the Android app, encoded on the device with WebCodecs to MP4 (or WebM where the
  browser has no H.264). It works on the GitHub Pages site too.
- **Web app: backgrounds in the player, the whole ayah's translation, and Share** (a video or an
  image of the ayah as it looks now), as in the Android app.
- **Word timing audit** (`.setup/audit_timings.py`, `timing-audit.yml`): checks a reciter's word
  timings against everyayah's recordings, ayah by ayah, and writes which ayahs to shift and which
  to drop to `.setup/timing_fixes/`, which `make_timings.py` applies.

### Changed
- **No agreement screen on first launch** (Android and web app). The sources and disclaimer no
  longer stand between a new user and the app behind "I agree": they are linked from the
  welcome's last page and always in Settings. The content's licences ask for the sources to be
  credited, which that does, not agreed to.
- **Android: one Share button in the player**, in place of the film icon. It offers a video,
  which opens the video maker set up like the player (background, translation, word meanings),
  or an image of the ayah as it looks now, with the word being recited lit up, in any of the
  video shapes. The sources go in the message, as for videos.

### Fixed
- **Web app: the "Learned ayahs" label (and anything else using the light theme's colours) was
  unreadable over a player background in the light theme.** The player's dark colours over a
  scene now cover every colour, not most of them.
- **Sharing an image in Word by word with Word clips on lit the wrong word** (Android and web).
- **Web app: Share image did nothing when the browser stopped counting it as following the tap**
  (a slow drawing, or Safari); it now saves the image instead, and a second tap while drawing is
  ignored.
- **Android: the previous ayah's translation could show for a moment under the next ayah**, and a
  shared image could be deleted before the app it went to had read it.
- **Android: Word by word used more battery than it needed on short words** (the progress
  ticker spun every 15 ms through them).
- **Android: Next pressed in the first moment after opening the app could be undone** when the
  player finished starting up and reloaded the position from before the press.
- **Word highlighting that never reached the last word, or started early or late** (all five
  reciters, Android and web app). Checked against every recording:
  - For about 900 ayahs per reciter the timing data put the last word in the silence after the
    recitation, so the highlight never reached it and Word by word played the last two words as
    one. Its start is now estimated from the recording and the words' lengths, which is within
    0.15-0.3 s for half of ayahs, depending on the reciter.
  - The first word no longer lights up over the silence before the recitation starts.
  - Ayahs whose timings don't fit the recording at all (19 to 221 per reciter) show without
    highlighting rather than with the wrong word lit.
- **Android: words cut mid-word in Play → Word by word, and Next from a remote stepping from the
  wrong word.** With words cut from the ayah recording, a word's end was checked only every
  250 ms and each check moved the word counter on by one, so a word could run into the next and
  the counter fell behind the recitation through a run of short words. The word now stops on
  time, the counter follows the audio, and Next/Previous across an ayah during a repeat pause
  carries on playing.

## Android 1.10.0 (versionCode 42)

### Added
- **Android: share ayahs as a video.** "Make a video" (the film icon in the player and on a
  surah's page) turns one ayah, a range or a whole surah into an MP4 on the phone, to save or
  share:
  - shapes for Shorts and Reels (9:16), feed posts (4:5), square and YouTube (16:9);
  - any of the five reciters, with the word being recited lit up;
  - optional word-by-word meanings and the Saheeh International translation;
  - A'udhu and Bismillah before the first ayah;
  - a background matched to what each ayah is about, from 53 themes of two or three drawn
    backgrounds each, or one theme chosen for the whole video.
  - or nature photos instead: 45 CC0 photos from Wikimedia Commons in fifteen subjects (forest,
    waterfalls, mountain lakes, ocean, dunes, night sky and more), each checked by hand, matched to
    the ayahs the same way and downloaded only when used.
  Backgrounds show only sky, land, water, light and pattern, never people or animals, and the
  video carries the recitation alone, with no music. The picture stays clean, with only the
  surah and ayah; the sources go in the message the video is shared with, or under the text with
  "Credits on video".
- **Sources and disclaimer**, in the Android app and the web app. Before anything else, both
  list where all the Qur'an text, meanings, recitations and timings come from, and ask the user
  to agree to the disclaimer. Users updating from an earlier version are asked once too. The
  same text is always available in Settings.
- **Web app** (`web-app/`): the Android app's features in the browser.
  - Revision, Full surah and Word by word, with every repeat mode and the pause before repeat.
  - The intro rules, the five reciters and validated word highlighting.
  - The word-by-word reader, the surah and playlist panels, and gestures.
  - Media Session controls, Wake Lock and offline audio.
  - Recite & review (beta).
  - It adds accounts with sync across devices, user management for administrators, and
    import/export in the Android app's file format.
  - Runs from one standard-library Python file, or as a static build without accounts.
- Open-source release: MIT license, contributor docs, code of conduct, security policy,
  third-party notices, issue/PR templates and GitHub Actions CI.

### Changed
- `.setup/make_icon.py` finds the font relative to the repository instead of an absolute path.

### Fixed
- Android: tapping an ayah with nothing marked played A'udhu and then stopped instead of
  going on to the ayah.
- Android: the intro screen's last line had a stray "back to you." fragment appended.

### Removed
- The original desktop web player (`web-app-quran-player/`). The web app does everything it
  did, and can still import its `quran_library` exports.

## 1.9.2 — Android

### Fixed
- **A crash with a flood of notifications during playback.** Media3 and the app both ran the
  playback notification under the same id. Media3 also re-started the service on every player
  event, so a session (word-by-word above all) posted thousands of notifications. Media3 also
  dropped the foreground service on every pause, so the next promotion from the background, for
  example after a "pause before repeat" gap with the screen off, crashed the app on Android 12+.
  The app now owns its one notification and its foreground state, posts only when the content
  changes, never crashes entering the foreground, and no longer restarts itself in a crash loop.
- **On phones set to Arabic, Persian or Bengali, no audio could play.** File names were written with
  the phone's own digits ("٠٠٢٢٥٥.mp3"), so every recitation URL failed.
- Word by word: words are cut at the next word's start, so very short words are no longer skipped
  or looped silently under Repeat: Word; an ayah without timings plays once, not once per word.
- Ayah text in the word reader could stay on "Loading ayah text…". Changing reciter now reloads
  the word timings.
- An interrupted download could leave a truncated MP3 that was treated as saved. Downloads now
  complete into place and must be audio.
- Auto Backup stopped once saved audio pushed the app past Android's 25 MB limit. It now backs up
  only your learned ayahs, bookmarks and settings.
- 2:181: Recite & review can finish the ayah (its number was stored as a word), and its word
  highlighting is aligned. 8:6 and 13:37 had misaligned highlighting and are unhighlighted until
  their timings are regenerated.
- The notification and lock screen named Maher Al Muaiqly whatever the chosen reciter.
- With nothing marked yet, tapping an ayah in a surah did not play the surah; the player went
  back to "No ayahs marked yet". Full surah now plays without a learned list.
- With swiping turned off, a swipe across the reader still stepped it like a tap (tap to
  advance). A swipe is no longer a tap.

### Added
- Audio focus (pauses for calls and other apps), pausing when headphones are unplugged, and a
  wake lock for streaming with the screen off.
- The crash screen explains what happened and has Copy and Share buttons for the report.

### Changed
- Targets Android 16 (API 36), built with AGP 8.10, Gradle 8.11 and Kotlin 2.0. Screens stay inside
  the safe area under Android 15+'s edge-to-edge drawing.

### Removed
- Cleartext (HTTP) traffic permission; every source is HTTPS.

## 1.9.1

Earlier milestones, as recorded in the project's design notes:

- **1.9.0**: Added the As-Sudais and Ash-Shuraym reciters, each with validated word timings.
- **1.8.0**: Removed the bundled offline Whisper model (whisper.cpp + NDK). Recite & review now
  uses the platform speech service, and the APK shrank from about 125 MB to 21 MB.
- **1.4.0**: The learned list is now marked in-app only. Removed the personal "default
  supplement", the Downloads scan and all storage permissions. Import/export moved to the Storage
  Access Framework.
- **1.1.0**: File read failures show a friendly message instead of a raw error.
- **1.0.26 and earlier**: See [docs/PROJECT_HISTORY.md](docs/PROJECT_HISTORY.md).
