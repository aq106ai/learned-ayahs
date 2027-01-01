package com.quran.learnedplayer.recite

import com.quran.learnedplayer.data.AyahTrack

enum class ReciteWords { HIDDEN, DIMMED }
enum class ReciteRepeat { OFF, AYAH, SURAH }

/** Only asked with a repeat on: until the student stops, or until a time round without a mistake. */
enum class ReciteUntil { STOP, CLEAN }

/**
 * Recite & review's options. Left alone they are what it always did: words hidden, and on to the next ayah.
 * A port of web-app/static/js/core/reciteOptions.js; change both, with their tests.
 */
data class ReciteOptions(
    val words: ReciteWords = ReciteWords.HIDDEN,
    val repeat: ReciteRepeat = ReciteRepeat.OFF,
    val until: ReciteUntil = ReciteUntil.STOP,
)

/**
 * What the player has around an ayah. [surah]: the ayahs of its surah that are being recited, in order.
 * [following]: the ayah after it. [beyond]: the first one after its surah.
 */
class Around(val surah: List<AyahTrack>, val following: AyahTrack?, val beyond: AyahTrack?)

/** This time round a surah: [whole] when it began at the surah's first ayah, [clean] while nothing in it was wrong. */
data class Pass(val whole: Boolean, val clean: Boolean = true)

/** After this many times round with a mistake, there is a way on. */
const val TRIES = 3

/**
 * The ayah to go on to without being asked, once [track] is over, or null to end there. It may be the same
 * one. [clean]: no word of it was wrong, given or looked at; [pass] has this ayah in it already. [offers]:
 * not every ayah can be recited here; a surah on repeat goes past those, anything else ends there.
 */
fun afterAyah(options: ReciteOptions, track: AyahTrack, around: Around, clean: Boolean, pass: Pass, offers: (AyahTrack) -> Boolean): AyahTrack? =
    when {
        options.repeat == ReciteRepeat.AYAH && (options.until == ReciteUntil.STOP || !clean) -> track
        options.repeat == ReciteRepeat.SURAH -> {
            val ayahs = around.surah.filter(offers)
            ayahs.firstOrNull { it.globalId > track.globalId }
                ?: if (options.until == ReciteUntil.CLEAN && pass.whole && pass.clean) around.beyond?.takeIf(offers) else ayahs.firstOrNull()
        }
        else -> around.following?.takeIf(offers)
    }

/** Where "go on" leads someone whose tries keep having a mistake in them, or null while it is not offered. */
fun wayOn(options: ReciteOptions, around: Around, tries: Int, offers: (AyahTrack) -> Boolean): AyahTrack? =
    if (options.repeat == ReciteRepeat.OFF || options.until != ReciteUntil.CLEAN || tries < TRIES) null
    else (if (options.repeat == ReciteRepeat.AYAH) around.following else around.beyond)?.takeIf(offers)
