package com.quran.learnedplayer.data

/** The 30 juz (the Madinah mushaf's division, as Tanzil has it). The web's core/quran.js holds the same. */
object Juz {
    private val STARTS = arrayOf(
        1 to 1, 2 to 142, 2 to 253, 3 to 93, 4 to 24, 4 to 148, 5 to 82, 6 to 111, 7 to 88, 8 to 41,
        9 to 93, 11 to 6, 12 to 53, 15 to 1, 17 to 1, 18 to 75, 21 to 1, 23 to 1, 25 to 21, 27 to 56,
        29 to 46, 33 to 31, 36 to 28, 39 to 32, 41 to 47, 46 to 1, 51 to 31, 58 to 1, 67 to 1, 78 to 1,
    )

    val all = 1..STARTS.size

    private val ranges = STARTS.map { (surah, ayah) -> AyahMapping.surahAyahToGlobal(surah, ayah) }
        .let { firsts -> firsts.mapIndexed { i, first -> first..(firsts.getOrNull(i + 1)?.minus(1) ?: LearnedAyahsStore.TOTAL_AYAHS) } }

    /** The global ids of every ayah in [juz] (1..30). */
    fun ids(juz: Int): IntRange = ranges[juz - 1]
}
