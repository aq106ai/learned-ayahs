package com.quran.learnedplayer.ui.home

import com.quran.learnedplayer.data.AyahMapping
import com.quran.learnedplayer.data.Juz
import com.quran.learnedplayer.data.LearnedAyahsStore

// The rules of the welcome guide, apart from its screens (WelcomeGuide.kt). The web's core/welcome.js is
// the same; change both.

const val GUIDE_STEPS = 3

/** The guide's pages, and which of its three steps each belongs to. Typing the ayahs is a screen of its own. */
enum class GuidePage(val step: Int) {
    WHAT(1), KNOW(2), MORE(2), START(3);

    /** Where Back leads. The first page has none. */
    val back: GuidePage?
        get() = when (this) {
            WHAT -> null
            KNOW -> WHAT
            MORE, START -> KNOW
        }
}

/**
 * Where the guide leads: revising by listening or by reciting; the player, quietly; Al-Fatihah recited as a
 * [SAMPLE] with nothing marked; the surah list; or [STAY], where it was opened.
 */
enum class GuideEnd { LISTEN, RECITE, PLAYER, SAMPLE, SURAHS, STAY }

/** "What do you know by heart?": the four big choices. */
enum class GuideChoice(range: IntRange) {
    FATIHA(1..7),
    LAST_10(AyahMapping.surahAyahToGlobal(105, 1)..LearnedAyahsStore.TOTAL_AYAHS),
    JUZ_30(Juz.ids(30).first()..Juz.ids(30).last()),
    WHOLE(1..LearnedAyahsStore.TOTAL_AYAHS);

    val ids: List<Int> = range.toList()
}

/** What a tap changes. [mine] is what taps on that choice have added so far, or null. */
data class ChoiceTap(val add: List<Int>, val remove: List<Int>, val mine: List<Int>?)

/**
 * What a tap on a choice does. It adds what is missing of it, and tapped again takes away what that tap had
 * added, so that ayahs marked in another way stay. A choice that is full because of other marks is cleared,
 * but never of what was marked before the guide was opened ([had]): then there is nothing to do.
 */
fun tapChoice(ids: List<Int>, learned: Set<Int>, had: Set<Int>, mine: List<Int>?): ChoiceTap {
    val missing = ids.filter { it !in learned }
    if (missing.isNotEmpty()) return ChoiceTap(missing, emptyList(), mine.orEmpty() + missing)
    return ChoiceTap(emptyList(), mine ?: ids.filter { it !in had }, null)
}

/**
 * Where Skip leads, or Close in a guide opened again. On a first run: the player with something to revise,
 * else the sample, so that whoever skips still hears what the app does. Opened again, it stays where it was.
 */
fun skipEnd(firstRun: Boolean, learned: Set<Int>): GuideEnd = when {
    !firstRun -> GuideEnd.STAY
    learned.isNotEmpty() -> GuideEnd.PLAYER
    else -> GuideEnd.SAMPLE
}
